package com.fmb.thali.ui.cloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fmb.thali.cloud.AppReleaseInfo
import com.fmb.thali.cloud.AppUpdateHelper
import com.fmb.thali.cloud.FlavorConfig
import com.fmb.thali.cloud.UpdateInstallOutcome
import kotlinx.coroutines.launch

@Composable
fun AppUpdateDialog(
  release: AppReleaseInfo,
  currentVersionCode: Long,
  currentVersionName: String,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var isDownloading by remember { mutableStateOf(false) }
  var progressPct by remember { mutableStateOf<Int?>(null) }
  var needsPermission by remember { mutableStateOf(false) }
  var errorMsg by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = { if (!isDownloading && !release.isMandatory) onDismiss() },
    title = {
      Text(
        text = "Update Available (v${release.latestVersionName})",
        fontWeight = FontWeight.Bold,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "Current: v$currentVersionName (build $currentVersionCode) -> New: v${release.latestVersionName} (build ${release.latestVersionCode})",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (release.releaseNotes.isNotBlank()) {
          Text(
            text = release.releaseNotes,
            style = MaterialTheme.typography.bodyMedium,
          )
        }
        if (isDownloading) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (progressPct != null) {
              LinearProgressIndicator(
                progress = { (progressPct ?: 0) / 100f },
                modifier = Modifier.fillMaxWidth(),
              )
              Text(
                text = "Downloading update: ${progressPct}%",
                style = MaterialTheme.typography.bodySmall,
              )
            } else {
              LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
              Text(
                text = "Downloading update...",
                style = MaterialTheme.typography.bodySmall,
              )
            }
          }
        }
        if (needsPermission) {
          Text(
            text = "Enable \"Allow from this source\" in Android Settings for ${FlavorConfig.appDisplayName}, then return here and tap Install Downloaded APK.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium,
          )
        }
        if (!errorMsg.isNullOrBlank()) {
          Text(
            text = errorMsg!!,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
    },
    confirmButton = {
      if (needsPermission) {
        Button(
          onClick = {
            errorMsg = null
            AppUpdateHelper.launchCachedInstallerIfPresent(context)
              .onSuccess { outcome ->
                if (outcome == UpdateInstallOutcome.InstallerLaunched) {
                  needsPermission = false
                  onDismiss()
                } else {
                  errorMsg = "Please turn on \"Allow from this source\" first."
                }
              }
              .onFailure { err ->
                errorMsg = err.message ?: "Could not open installer."
                needsPermission = false
              }
          },
          enabled = !isDownloading,
        ) {
          Text("Install Downloaded APK")
        }
      } else {
        Button(
          onClick = {
            errorMsg = null
            isDownloading = true
            progressPct = null
            scope.launch {
              val res = AppUpdateHelper.downloadAndLaunchInstaller(
                context = context,
                apkUrl = release.apkUrl,
                onProgress = { pct -> progressPct = pct },
              )
              isDownloading = false
              res.onSuccess { outcome ->
                when (outcome) {
                  UpdateInstallOutcome.InstallerLaunched -> onDismiss()
                  UpdateInstallOutcome.NeedsInstallPermission -> needsPermission = true
                }
              }.onFailure { err ->
                errorMsg = err.message ?: "Update failed."
              }
            }
          },
          enabled = !isDownloading,
        ) {
          if (isDownloading) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
              Spacer(modifier = Modifier.width(6.dp))
              Text("Downloading...")
            }
          } else {
            Text("Update Now")
          }
        }
      }
    },
    dismissButton = {
      if (!release.isMandatory && !isDownloading) {
        TextButton(onClick = onDismiss) {
          Text("Later")
        }
      }
    },
  )
}
