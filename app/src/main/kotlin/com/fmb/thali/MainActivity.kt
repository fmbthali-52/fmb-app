package com.fmb.thali

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.fmb.thali.cloud.AppReleaseInfo
import com.fmb.thali.cloud.AppUpdateHelper
import com.fmb.thali.cloud.CloudApiException
import com.fmb.thali.cloud.CloudAuthStore
import com.fmb.thali.cloud.CloudConfig
import com.fmb.thali.cloud.CloudSession
import com.fmb.thali.cloud.FlavorConfig
import com.fmb.thali.sync.SyncPayload
import com.fmb.thali.ui.cloud.AppUpdateDialog
import com.fmb.thali.ui.cloud.CloudLoginScreen
import com.fmb.thali.ui.cloud.MemberStatusScreen
import com.fmb.thali.ui.cloud.performAdminCloudSync
import com.fmb.thali.ui.main.SyncImportConfirmDialog
import com.fmb.thali.ui.main.TiffinTrackerRoute
import com.fmb.thali.ui.main.TiffinViewModel
import com.fmb.thali.ui.main.mergeImportedSyncPayload
import com.fmb.thali.ui.main.readSyncPayloadFromUri
import com.fmb.thali.ui.theme.FMBThaliTheme
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MainActivity : ComponentActivity() {

  private val app by lazy { application as FmbThaliApplication }
  private val repository by lazy { app.tiffinRepository }
  private val cloudAuthStore by lazy { app.cloudAuthStore }
  private val cloudApiClient by lazy { app.cloudApiClient }
  private val memberSyncMutex = Mutex()

  private val viewModel: TiffinViewModel by viewModels {
    TiffinViewModel.factory(repository)
  }

  private var pendingExternalSyncPayload by mutableStateOf<SyncPayload?>(null)
  private var isExternalSyncMerging by mutableStateOf(false)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    // Keep app permanently in the fixed light navy/gold/cream theme even if system Dark Mode is on.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      window.decorView.isForceDarkAllowed = false
    }

    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.parseColor("#081E38")),
      navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE),
    )

    if (savedInstanceState == null) {
      handleIncomingIntent(intent)
    }

    setContent {
      FMBThaliTheme {
        val session by cloudAuthStore.session.collectAsStateWithLifecycle()
        val memberPayload by cloudAuthStore.memberPayload.collectAsStateWithLifecycle()
        val lastServerUrl by cloudAuthStore.lastServerUrl.collectAsStateWithLifecycle()

        var isLoginBusy by remember { mutableStateOf(false) }
        var loginError by remember { mutableStateOf<String?>(null) }
        var isMemberRefreshing by remember { mutableStateOf(false) }
        var memberError by remember { mutableStateOf<String?>(null) }
        var availableRelease by remember { mutableStateOf<AppReleaseInfo?>(null) }

        fun checkAppUpdate(manual: Boolean) {
          val url = cloudAuthStore.effectiveServerUrl()
          if (url.isBlank()) {
            if (manual) {
              Toast.makeText(
                this@MainActivity,
                "Deploy or set Cloud Server URL first.",
                Toast.LENGTH_SHORT,
              ).show()
            }
            return
          }
          lifecycleScope.launch {
            AppUpdateHelper.checkForUpdate(this@MainActivity, cloudApiClient, url)
              .onSuccess { rel ->
                if (rel != null) {
                  availableRelease = rel
                } else if (manual) {
                  Toast.makeText(
                    this@MainActivity,
                    "${FlavorConfig.appDisplayName} is already up to date (v${AppUpdateHelper.currentVersionName(this@MainActivity)}).",
                    Toast.LENGTH_SHORT,
                  ).show()
                }
              }
              .onFailure { err ->
                if (manual) {
                  Toast.makeText(
                    this@MainActivity,
                    "Update check failed: ${err.message ?: "Offline"}",
                    Toast.LENGTH_SHORT,
                  ).show()
                }
              }
          }
        }

        val activeSession = session
        LaunchedEffect(activeSession?.serverUrl, lastServerUrl) {
          if (cloudAuthStore.effectiveServerUrl().isNotBlank()) {
            checkAppUpdate(manual = false)
          }
        }

        // Foreground auto-sync while the app is open:
        // - FMB Admin pushes + pulls every 5 minutes
        // - FMB Thali (Member) pulls latest status every 2 minutes
        val lifecycleOwner = LocalLifecycleOwner.current
        LaunchedEffect(
          activeSession?.serverUrl,
          activeSession?.token,
          activeSession?.isOfflineAdmin,
          activeSession?.user?.role,
        ) {
          val current = activeSession ?: return@LaunchedEffect
          val intervalMs = when {
            current.isCloudAdmin && !FlavorConfig.isMemberOnly ->
              CloudConfig.ADMIN_AUTO_SYNC_INTERVAL_MS
            current.isCloudMember ->
              CloudConfig.MEMBER_AUTO_SYNC_INTERVAL_MS
            else -> return@LaunchedEffect
          }
          lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
              val latest = cloudAuthStore.session.value ?: break
              if (latest.isCloudAdmin && !FlavorConfig.isMemberOnly) {
                performAdminCloudSync(cloudApiClient, cloudAuthStore, repository, latest)
                  .onFailure { err ->
                    val apiErr = err as? CloudApiException
                    if (apiErr != null && apiErr.isUnauthorized) {
                      loginError = apiErr.message
                      cloudAuthStore.logout()
                    }
                  }
              } else if (latest.isCloudMember) {
                memberSyncMutex.withLock {
                  cloudApiClient.syncMember(latest)
                    .onSuccess { memberRes ->
                      cloudAuthStore.saveMemberPayload(memberRes.payload)
                      memberError = null
                    }
                    .onFailure { err ->
                      val apiErr = err as? CloudApiException
                      if (apiErr != null && apiErr.isUnauthorized) {
                        loginError = apiErr.message
                        cloudAuthStore.logout()
                      }
                    }
                }
              }
              delay(intervalMs)
            }
          }
        }

        if (activeSession == null || (FlavorConfig.isMemberOnly && !activeSession.isCloudMember)) {
          if (activeSession != null && FlavorConfig.isMemberOnly && !activeSession.isCloudMember) {
            LaunchedEffect(activeSession.token) {
              cloudAuthStore.logout()
            }
          }
          CloudLoginScreen(
            initialServerUrl = lastServerUrl,
            isBusy = isLoginBusy,
            errorMessage = loginError,
            onLogin = { serverUrl, username, password ->
              isLoginBusy = true
              loginError = null
              lifecycleScope.launch {
                val deviceName = Build.MODEL.ifBlank { "Android" }
                val normalizedUrl = CloudAuthStore.normalizeServerUrl(serverUrl)
                val res = cloudApiClient.login(normalizedUrl, username, password, deviceName)
                isLoginBusy = false
                res.onSuccess { authRes ->
                  if (FlavorConfig.isMemberOnly && authRes.user.isAdmin) {
                    val tempSession = CloudSession(
                      serverUrl = normalizedUrl,
                      token = authRes.token,
                      expiresAtMillis = authRes.expiresAtMillis,
                      user = authRes.user,
                      isOfflineAdmin = false,
                    )
                    launch { cloudApiClient.logout(tempSession) }
                    loginError = "Admin accounts must sign in using the FMB Admin app."
                  } else {
                    val newSession = CloudSession(
                      serverUrl = normalizedUrl,
                      token = authRes.token,
                      expiresAtMillis = authRes.expiresAtMillis,
                      user = authRes.user,
                      isOfflineAdmin = false,
                    )
                    cloudAuthStore.saveCloudSession(newSession)
                  }
                }.onFailure { err ->
                  loginError = err.message ?: "Login failed."
                }
              }
            },
            onUseOfflineAdmin = { serverUrl ->
              if (!FlavorConfig.isMemberOnly) {
                loginError = null
                cloudAuthStore.enterOfflineAdmin(serverUrl)
              }
            },
          )
        } else if (activeSession.isCloudMember) {
          MemberStatusScreen(
            session = activeSession,
            payload = memberPayload,
            isRefreshing = isMemberRefreshing,
            errorMessage = memberError,
            onRefresh = {
              isMemberRefreshing = true
              memberError = null
              lifecycleScope.launch {
                val res = memberSyncMutex.withLock {
                  cloudApiClient.syncMember(activeSession)
                }
                isMemberRefreshing = false
                res.onSuccess { memberRes ->
                  cloudAuthStore.saveMemberPayload(memberRes.payload)
                }.onFailure { err ->
                  val apiErr = err as? CloudApiException
                  if (apiErr != null && apiErr.isUnauthorized) {
                    loginError = apiErr.message
                    cloudAuthStore.logout()
                  } else {
                    memberError = err.message ?: "Could not refresh from Cloud."
                  }
                }
              }
            },
            onChangePassword = { currentPass, newPass ->
              cloudApiClient.changeOwnPassword(activeSession, currentPass, newPass).also { res ->
                res.onSuccess {
                  Toast.makeText(
                    this@MainActivity,
                    "Password updated.",
                    Toast.LENGTH_SHORT,
                  ).show()
                }
              }
            },
            onCheckAppUpdate = { checkAppUpdate(manual = true) },
            onLogout = {
              lifecycleScope.launch {
                cloudApiClient.logout(activeSession)
                cloudAuthStore.logout()
              }
            },
          )
        } else {
          LaunchedEffect(activeSession.isCloudAdmin, activeSession.token) {
            if (activeSession.isCloudAdmin) {
              cloudApiClient.fetchMe(activeSession)
                .onSuccess { latestUser ->
                  cloudAuthStore.updateSessionUser(latestUser)
                }
                .onFailure { err ->
                  val apiErr = err as? CloudApiException
                  if (apiErr != null && apiErr.isUnauthorized) {
                    loginError = apiErr.message
                    cloudAuthStore.logout()
                  }
                }
            }
          }

          TiffinTrackerRoute(
            viewModel = viewModel,
            repository = repository,
            onShareTextReport = ::shareTextReport,
            onShareCsvReport = ::shareCsvFile,
            cloudSession = activeSession,
            cloudApi = cloudApiClient,
            cloudAuthStore = cloudAuthStore,
            onCloudSessionExpired = { reason ->
              loginError = reason
              cloudAuthStore.logout()
            },
            onSwitchToCloudLogin = {
              loginError = null
              cloudAuthStore.logout()
            },
            onCheckAppUpdate = { checkAppUpdate(manual = true) },
            onCloudLogout = {
              lifecycleScope.launch {
                cloudApiClient.logout(activeSession)
                cloudAuthStore.logout()
              }
            },
          )

          pendingExternalSyncPayload?.let { payload ->
            SyncImportConfirmDialog(
              payload = payload,
              isMerging = isExternalSyncMerging,
              onConfirm = {
                isExternalSyncMerging = true
                lifecycleScope.launch {
                  val res = mergeImportedSyncPayload(repository, payload)
                  isExternalSyncMerging = false
                  pendingExternalSyncPayload = null
                  val message =
                    res.getOrElse { err ->
                      "Could not merge sync file: ${err.message ?: "Unknown error"}"
                    }
                  Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
                }
              },
              onDismiss = { pendingExternalSyncPayload = null },
            )
          }
        }

        availableRelease?.let { release ->
          AppUpdateDialog(
            release = release,
            currentVersionCode = AppUpdateHelper.currentVersionCode(this@MainActivity),
            currentVersionName = AppUpdateHelper.currentVersionName(this@MainActivity),
            onDismiss = { availableRelease = null },
          )
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIncomingIntent(intent)
  }

  private fun handleIncomingIntent(incoming: Intent?) {
    if (FlavorConfig.isMemberOnly) return
    val uri = extractIncomingSyncUri(incoming) ?: return
    val currentSession = cloudAuthStore.session.value
    if (currentSession == null || !currentSession.user.isAdmin) {
      Toast.makeText(
        this,
        "Sign in as Admin to import .fmbsync files.",
        Toast.LENGTH_LONG,
      ).show()
      return
    }
    lifecycleScope.launch {
      readSyncPayloadFromUri(this@MainActivity, uri)
        .onSuccess { payload ->
          pendingExternalSyncPayload = payload
        }
        .onFailure { err ->
          Toast.makeText(
            this@MainActivity,
            "Could not open sync file: ${err.message ?: "Invalid file"}",
            Toast.LENGTH_LONG,
          ).show()
        }
    }
  }

  private fun extractIncomingSyncUri(incoming: Intent?): Uri? {
    return when (incoming?.action) {
      Intent.ACTION_VIEW -> incoming.data
      Intent.ACTION_SEND ->
        IntentCompat.getParcelableExtra(incoming, Intent.EXTRA_STREAM, Uri::class.java)
      else -> null
    }
  }

  private fun shareTextReport(reportText: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_SUBJECT, "FMB Thali Report")
      putExtra(Intent.EXTRA_TEXT, reportText)
    }
    startActivity(Intent.createChooser(sendIntent, "Share Report"))
  }

  private fun shareCsvFile(csvContent: String) {
    try {
      val exportsDir = File(cacheDir, "exports").apply { mkdirs() }
      val csvFile = File(exportsDir, "fmb_thali_entries.csv")
      csvFile.writeText(csvContent, Charsets.UTF_8)
      val uri = FileProvider.getUriForFile(
        this,
        "$packageName.fileprovider",
        csvFile,
      )
      val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_SUBJECT, "FMB Thali Entries (CSV)")
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      startActivity(Intent.createChooser(shareIntent, "Export CSV"))
    } catch (e: Exception) {
      Toast.makeText(this, "Could not export CSV: ${e.message}", Toast.LENGTH_SHORT).show()
    }
  }
}
