package com.fmb.thali.cloud

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface UpdateInstallOutcome {
  data object InstallerLaunched : UpdateInstallOutcome
  data object NeedsInstallPermission : UpdateInstallOutcome
}

object AppUpdateHelper {

  private const val MAX_APK_BYTES = 120 * 1024 * 1024 // 120 MB safety cap
  private const val MAX_REDIRECTS = 5

  fun currentVersionCode(context: Context): Long {
    return runCatching {
      val info = context.packageManager.getPackageInfo(context.packageName, 0)
      PackageInfoCompat.getLongVersionCode(info)
    }.getOrDefault(0L)
  }

  fun currentVersionName(context: Context): String {
    return runCatching {
      val info = context.packageManager.getPackageInfo(context.packageName, 0)
      info.versionName ?: ""
    }.getOrDefault("")
  }

  suspend fun checkForUpdate(
    context: Context,
    cloudApi: CloudApiClient,
    serverUrl: String,
  ): Result<AppReleaseInfo?> {
    val cleanUrl = CloudAuthStore.normalizeServerUrl(serverUrl)
    if (cleanUrl.isBlank()) {
      return Result.failure(IllegalArgumentException("Cloud Server URL is not configured yet."))
    }
    val localCode = currentVersionCode(context)
    return cloudApi.fetchAppVersion(cleanUrl, FlavorConfig.appTarget).map { release ->
      if (release.latestVersionCode > localCode && release.apkUrl.isNotBlank()) release else null
    }
  }

  suspend fun downloadAndLaunchInstaller(
    context: Context,
    apkUrl: String,
    onProgress: (Int?) -> Unit,
  ): Result<UpdateInstallOutcome> {
    val downloadedFile = downloadApk(context, apkUrl, onProgress).getOrElse { err ->
      return Result.failure(err)
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
      !context.packageManager.canRequestPackageInstalls()
    ) {
      val permissionIntent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}"),
      ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(permissionIntent)
      return Result.success(UpdateInstallOutcome.NeedsInstallPermission)
    }

    return runCatching {
      val apkUri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        downloadedFile,
      )
      val installIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(apkUri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      context.startActivity(installIntent)
      UpdateInstallOutcome.InstallerLaunched
    }
  }

  fun launchCachedInstallerIfPresent(context: Context): Result<UpdateInstallOutcome> {
    val updatesDir = File(context.cacheDir, "updates")
    val cachedApk = File(updatesDir, "fmb-thali-update.apk")
    if (!cachedApk.exists() || cachedApk.length() <= 0L) {
      return Result.failure(IOException("Update package is not downloaded yet."))
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
      !context.packageManager.canRequestPackageInstalls()
    ) {
      return Result.success(UpdateInstallOutcome.NeedsInstallPermission)
    }
    return runCatching {
      val apkUri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        cachedApk,
      )
      val installIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(apkUri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      context.startActivity(installIntent)
      UpdateInstallOutcome.InstallerLaunched
    }
  }

  private suspend fun downloadApk(
    context: Context,
    apkUrl: String,
    onProgress: (Int?) -> Unit,
  ): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
      val allowHttp = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
      var currentUrl = apkUrl.trim()
      var connection: HttpURLConnection? = null

      try {
        var hops = 0
        while (true) {
          validateDownloadUrl(currentUrl, allowHttp)
          val url = URL(currentUrl)
          val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = false
          }
          val status = conn.responseCode
          if (status in listOf(301, 302, 303, 307, 308)) {
            val nextLocation = conn.getHeaderField("Location")
            conn.disconnect()
            if (nextLocation.isNullOrBlank() || hops >= MAX_REDIRECTS) {
              throw IOException("Too many redirects while downloading update.")
            }
            currentUrl = URL(url, nextLocation).toString()
            hops++
            continue
          }
          if (status !in 200..299) {
            conn.disconnect()
            throw IOException("Update download failed (HTTP $status).")
          }
          connection = conn
          break
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val targetFile = File(updatesDir, "fmb-thali-update.apk")
        val tempFile = File(updatesDir, "fmb-thali-update.tmp")
        val contentLength = connection.contentLengthLong

        connection.inputStream.use { input ->
          tempFile.outputStream().use { output ->
            val buffer = ByteArray(16 * 1024)
            var totalRead = 0L
            while (true) {
              val read = input.read(buffer)
              if (read == -1) break
              totalRead += read
              if (totalRead > MAX_APK_BYTES) {
                throw IOException("Downloaded APK exceeds size limit.")
              }
              output.write(buffer, 0, read)
              if (contentLength > 0L) {
                val pct = ((totalRead * 100L) / contentLength).toInt().coerceIn(0, 100)
                withContext(Dispatchers.Main) { onProgress(pct) }
              } else {
                withContext(Dispatchers.Main) { onProgress(null) }
              }
            }
            output.flush()
          }
        }

        if (targetFile.exists()) targetFile.delete()
        if (!tempFile.renameTo(targetFile)) {
          tempFile.copyTo(targetFile, overwrite = true)
          tempFile.delete()
        }
        targetFile
      } finally {
        connection?.disconnect()
      }
    }
  }

  private fun validateDownloadUrl(url: String, allowHttp: Boolean) {
    val parsed = runCatching { URL(url) }.getOrNull()
      ?: throw IllegalArgumentException("Invalid APK URL.")
    val protocol = parsed.protocol.lowercase()
    val valid = if (allowHttp) protocol == "https" || protocol == "http" else protocol == "https"
    if (!valid) {
      throw SecurityException("Update download requires a secure https:// URL.")
    }
  }
}
