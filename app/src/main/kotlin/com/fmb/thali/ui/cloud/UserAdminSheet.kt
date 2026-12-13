package com.fmb.thali.ui.cloud

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fmb.thali.R
import com.fmb.thali.cloud.AppUpdateHelper
import com.fmb.thali.cloud.CloudApiClient
import com.fmb.thali.cloud.CloudApiException
import com.fmb.thali.cloud.CloudAuthStore
import com.fmb.thali.cloud.CloudSession
import com.fmb.thali.cloud.CloudUserDto
import com.fmb.thali.cloud.CreateUserRequest
import com.fmb.thali.cloud.PublishAppReleaseRequest
import com.fmb.thali.cloud.UpdateUserRequest
import com.fmb.thali.data.TiffinRepository
import com.fmb.thali.model.TiffinMember
import com.fmb.thali.sync.SyncScope
import com.fmb.thali.ui.theme.GoldSoftBorder
import com.fmb.thali.ui.theme.GoldSoftContainer
import com.fmb.thali.ui.theme.GoldText
import com.fmb.thali.ui.theme.LocalStatusPalette
import com.fmb.thali.ui.theme.NavyHeader
import com.fmb.thali.util.DateTimeUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val adminCloudSyncMutex = Mutex()

/**
 * Shared two-way Cloud Sync (Admin pushes local data to D1 and merges merged D1 snapshot locally).
 */
internal suspend fun performAdminCloudSync(
  cloudApi: CloudApiClient,
  authStore: CloudAuthStore,
  repository: TiffinRepository,
  session: CloudSession,
): Result<String> = adminCloudSyncMutex.withLock {
  val deviceName = Build.MODEL.ifBlank { "Admin Phone" }
  val localPayload = repository.buildSyncPayload(
    scope = SyncScope.AllData,
    deviceName = deviceName,
    twoWay = true,
  )
  val remoteResult = cloudApi.syncAdmin(session, localPayload)
  return@withLock remoteResult.mapCatching { response ->
    val localMerge = repository.mergeSyncPayload(response.payload)
    authStore.updateLastSyncedMillis(System.currentTimeMillis())
    val stats = response.stats
    val cloudTotal = stats?.let {
      it.membersAdded + it.membersUpdated + it.membersDeleted +
        it.dailyLogsAdded + it.dailyLogsUpdated + it.paymentsAdded + it.paymentsUpdated
    } ?: 0
    "Cloud synced (${response.payload.members.size} people, ${response.payload.dailyLogs.size} logs • " +
      "pushed $cloudTotal, pulled: ${localMerge.summaryText()})"
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserAdminSheet(
  session: CloudSession,
  cloudApi: CloudApiClient,
  authStore: CloudAuthStore,
  repository: TiffinRepository,
  onSyncCompletedMessage: (String) -> Unit,
  onSessionExpired: (String) -> Unit,
  onSwitchToCloudLogin: () -> Unit,
  onCheckAppUpdate: () -> Unit = {},
  onLogout: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val coroutineScope = rememberCoroutineScope()
  val sheetContext = androidx.compose.ui.platform.LocalContext.current

  var users by remember { mutableStateOf<List<CloudUserDto>>(emptyList()) }
  var revealedPasswords by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
  var revealingUserIds by remember { mutableStateOf<Set<String>>(emptySet()) }
  var isLoadingUsers by remember { mutableStateOf(false) }
  var isSyncing by remember { mutableStateOf(false) }
  var statusBanner by remember { mutableStateOf<String?>(null) }
  var isErrorBanner by remember { mutableStateOf(false) }

  var showCreateDialog by remember { mutableStateOf(false) }
  var resetPasswordUser by remember { mutableStateOf<CloudUserDto?>(null) }
  var deleteConfirmUser by remember { mutableStateOf<CloudUserDto?>(null) }
  var showChangeOwnPassword by remember { mutableStateOf(false) }
  var showPublishUpdateDialog by remember { mutableStateOf(false) }

  fun handleFailure(err: Throwable, prefix: String) {
    val apiErr = err as? CloudApiException
    if (apiErr?.statusCode == 401) {
      onSessionExpired(apiErr.message)
      return
    }
    isErrorBanner = true
    statusBanner = "$prefix: ${err.message ?: "Request failed"}"
  }

  fun refreshUsers() {
    if (!session.isCloudAdmin) return
    coroutineScope.launch {
      isLoadingUsers = true
      cloudApi.listUsers(session)
        .onSuccess { list ->
          users = list
        }
        .onFailure { err ->
          handleFailure(err, "Could not load users")
        }
      isLoadingUsers = false
    }
  }

  LaunchedEffect(session.token, session.serverUrl, session.isCloudAdmin) {
    if (session.isCloudAdmin) {
      refreshUsers()
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .navigationBarsPadding()
        .imePadding()
        .padding(horizontal = 20.dp)
        .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = "Account & User Admin",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = NavyHeader,
      )

      // Account status card
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = GoldSoftContainer,
        border = BorderStroke(1.dp, GoldSoftBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (session.isOfflineAdmin) {
            Text(
              text = "Offline Admin Mode (This Device Only)",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = NavyHeader,
            )
            Text(
              text = "Sign in to your Cloudflare Worker + D1 server to sync between phones and manage Member logins.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.size(2.dp))
            Button(
              onClick = onSwitchToCloudLogin,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Sign In to Cloud Server")
            }
          } else {
            Text(
              text = "${session.user.displayName.ifBlank { session.user.username }} (@${session.user.username})",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = NavyHeader,
            )
            Text(
              text = "Cloud Server: ${session.serverUrl}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (session.lastSyncedMillis > 0L) {
              Text(
                text = "Last Cloud Sync: ${DateTimeUtils.formatFriendlyDateTime(session.lastSyncedMillis)} • Auto-sync: 5 min",
                style = MaterialTheme.typography.labelSmall,
                color = GoldText,
                fontWeight = FontWeight.Medium,
              )
            } else {
              Text(
                text = "Auto-sync: push & pull every 5 min while open",
                style = MaterialTheme.typography.labelSmall,
                color = GoldText,
                fontWeight = FontWeight.Medium,
              )
            }
            Spacer(modifier = Modifier.size(2.dp))
            Button(
              onClick = {
                coroutineScope.launch {
                  isSyncing = true
                  isErrorBanner = false
                  val res = performAdminCloudSync(cloudApi, authStore, repository, session)
                  isSyncing = false
                  res.onSuccess { msg ->
                    isErrorBanner = false
                    statusBanner = msg
                    onSyncCompletedMessage(msg)
                  }.onFailure { err ->
                    handleFailure(err, "Cloud Sync failed")
                  }
                }
              },
              enabled = !isSyncing,
              modifier = Modifier.fillMaxWidth(),
            ) {
              if (isSyncing) {
                CircularProgressIndicator(
                  modifier = Modifier.size(16.dp),
                  strokeWidth = 2.dp,
                  color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(modifier = Modifier.width(8.dp))
              } else {
                Icon(
                  painter = painterResource(R.drawable.ic_cloud),
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
              }
              Text("Cloud Sync Now (Push & Pull)")
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = { showChangeOwnPassword = true },
                modifier = Modifier.weight(1f),
              ) {
                Text("Change Password", maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              OutlinedButton(
                onClick = onLogout,
                modifier = Modifier.weight(1f),
              ) {
                Text("Log Out", color = MaterialTheme.colorScheme.error)
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = { showPublishUpdateDialog = true },
                modifier = Modifier.weight(1f),
              ) {
                Text("Publish Update", maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              OutlinedButton(
                onClick = onCheckAppUpdate,
                modifier = Modifier.weight(1f),
              ) {
                Text("Check Update", maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }
      }

      if (!statusBanner.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (isErrorBanner) {
            MaterialTheme.colorScheme.errorContainer
          } else {
            MaterialTheme.colorScheme.primaryContainer
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = statusBanner!!,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = if (isErrorBanner) {
              MaterialTheme.colorScheme.onErrorContainer
            } else {
              MaterialTheme.colorScheme.onPrimaryContainer
            },
            modifier = Modifier.padding(12.dp),
          )
        }
      }

      if (session.isCloudAdmin) {
        HorizontalDivider()

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "User Logins (${users.size})",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = NavyHeader,
            )
            Text(
              text = "Create Member logins linked to a Thaali person or extra Admins.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { refreshUsers() }, enabled = !isLoadingUsers) {
              Icon(
                painter = painterResource(R.drawable.ic_sync),
                contentDescription = "Refresh users",
                modifier = Modifier.size(20.dp),
              )
            }
            Button(onClick = { showCreateDialog = true }) {
              Text("+ Add User")
            }
          }
        }

        if (isLoadingUsers && users.isEmpty()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
          ) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
          }
        } else {
          users.forEach { user ->
            CloudUserRowCard(
              user = user,
              isSelf = user.id == session.user.id,
              revealedPassword = revealedPasswords[user.id],
              isRevealingPassword = user.id in revealingUserIds,
              onToggleRevealPassword = {
                if (revealedPasswords.containsKey(user.id)) {
                  revealedPasswords = revealedPasswords - user.id
                } else {
                  coroutineScope.launch {
                    revealingUserIds = revealingUserIds + user.id
                    cloudApi.revealUserPassword(session, user.id)
                      .onSuccess { pwd ->
                        revealedPasswords = revealedPasswords + (user.id to pwd)
                      }
                      .onFailure { err ->
                        handleFailure(err, "Could not reveal password")
                      }
                    revealingUserIds = revealingUserIds - user.id
                  }
                }
              },
              onToggleActive = { enabled ->
                coroutineScope.launch {
                  cloudApi.updateUser(
                    session = session,
                    userId = user.id,
                    request = UpdateUserRequest(isActive = enabled),
                  ).onSuccess { updated ->
                    users = users.map { if (it.id == updated.id) updated else it }
                    isErrorBanner = false
                    statusBanner =
                      "${updated.username} is now ${if (updated.isActive) "Active" else "Disabled"}."
                  }.onFailure { err ->
                    handleFailure(err, "Update failed")
                  }
                }
              },
              onResetPassword = { resetPasswordUser = user },
              onDelete = { deleteConfirmUser = user },
            )
          }
        }
      } else {
        OutlinedButton(
          onClick = onLogout,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Back to Login Screen")
        }
      }
    }
  }

  if (showCreateDialog && session.isCloudAdmin) {
    CreateCloudUserDialog(
      repository = repository,
      onCreateUser = { req ->
        // Ensure local Thaali list exists in D1 before linking a Member user.
        if (req.role == CloudUserDto.ROLE_MEMBER) {
          val syncRes = performAdminCloudSync(cloudApi, authStore, repository, session)
          if (syncRes.isFailure) {
            return@CreateCloudUserDialog Result.failure(
              syncRes.exceptionOrNull() ?: Exception("Could not sync roster to Cloud first."),
            )
          }
        }
        cloudApi.createUser(session, req).onSuccess { created ->
          users = users + created
          isErrorBanner = false
          statusBanner = "Created login @${created.username} (${created.role})."
        }
      },
      onDismiss = { showCreateDialog = false },
    )
  }

  resetPasswordUser?.let { target ->
    ResetCloudPasswordDialog(
      targetUser = target,
      onSubmit = { newPass ->
        cloudApi.updateUser(
          session = session,
          userId = target.id,
          request = UpdateUserRequest(newPassword = newPass),
        ).onSuccess { updated ->
          users = users.map { if (it.id == updated.id) updated else it }
          revealedPasswords = revealedPasswords - target.id
          isErrorBanner = false
          statusBanner = "Updated password for @${target.username}."
        }.map { Unit }
      },
      onDismiss = { resetPasswordUser = null },
    )
  }

  if (showPublishUpdateDialog && session.isCloudAdmin) {
    val curCode = AppUpdateHelper.currentVersionCode(sheetContext)
    val curName = AppUpdateHelper.currentVersionName(sheetContext)
    PublishAppUpdateDialog(
      defaultVersionCode = curCode + 1,
      defaultVersionName = curName,
      onPublish = { req ->
        cloudApi.publishAppUpdate(session, req).onSuccess { saved ->
          isErrorBanner = false
          statusBanner =
            "Published update v${saved.latestVersionName} (build ${saved.latestVersionCode}) for all users."
        }.map { Unit }
      },
      onDismiss = { showPublishUpdateDialog = false },
    )
  }

  deleteConfirmUser?.let { target ->
    AlertDialog(
      onDismissRequest = { deleteConfirmUser = null },
      title = { Text("Delete @${target.username}?", fontWeight = FontWeight.Bold) },
      text = {
        Text("They will immediately lose access to Cloud sync and login. Their Thaali roster record will stay intact.")
      },
      confirmButton = {
        Button(
          onClick = {
            coroutineScope.launch {
              val deleting = target
              deleteConfirmUser = null
              cloudApi.deleteUser(session, deleting.id)
                .onSuccess {
                  users = users.filterNot { it.id == deleting.id }
                  isErrorBanner = false
                  statusBanner = "Deleted login @${deleting.username}."
                }
                .onFailure { err ->
                  handleFailure(err, "Delete failed")
                }
            }
          },
        ) {
          Text("Delete")
        }
      },
      dismissButton = {
        TextButton(onClick = { deleteConfirmUser = null }) {
          Text("Cancel")
        }
      },
    )
  }

  if (showChangeOwnPassword && session.isCloudAdmin) {
    ChangeOwnPasswordDialog(
      onSubmit = { currentPass, newPass ->
        cloudApi.changeOwnPassword(session, currentPass, newPass).onSuccess {
          isErrorBanner = false
          statusBanner = "Your Admin password has been updated."
        }
      },
      onDismiss = { showChangeOwnPassword = false },
    )
  }
}

@Composable
private fun CloudUserRowCard(
  user: CloudUserDto,
  isSelf: Boolean,
  revealedPassword: String?,
  isRevealingPassword: Boolean,
  onToggleRevealPassword: () -> Unit,
  onToggleActive: (Boolean) -> Unit,
  onResetPassword: () -> Unit,
  onDelete: () -> Unit,
) {
  val palette = LocalStatusPalette.current

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = Color.White,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = user.displayName.ifBlank { user.username },
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = NavyHeader,
          )
          val roleDesc =
            if (user.isAdmin) {
              "@${user.username} • Admin"
            } else {
              val tiffin = user.memberTiffinNumber?.let { "#$it" } ?: "No Thaali"
              "@${user.username} • Member ($tiffin)"
            }
          Text(
            text = roleDesc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Surface(
          shape = RoundedCornerShape(20.dp),
          color = if (user.isActive) palette.submittedContainer else palette.notSubmittedContainer,
        ) {
          Text(
            text = if (user.isActive) "Active" else "Disabled",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (user.isActive) palette.submittedContent else palette.notSubmittedContent,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }

      if (revealedPassword != null) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = GoldSoftContainer,
          border = BorderStroke(1.dp, GoldSoftBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Password / PIN: $revealedPassword",
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.Bold,
              color = NavyHeader,
            )
            TextButton(onClick = onToggleRevealPassword) {
              Text("Hide")
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = if (isSelf) "Current Admin" else "Enabled",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Switch(
            checked = user.isActive,
            onCheckedChange = onToggleActive,
            enabled = !isSelf,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          if (!user.isAdmin && user.hasRecoverablePassword && revealedPassword == null) {
            TextButton(onClick = onToggleRevealPassword, enabled = !isRevealingPassword) {
              if (isRevealingPassword) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
              } else {
                Text("Show PIN")
              }
            }
          }
          TextButton(onClick = onResetPassword) {
            Text("Reset PIN")
          }
          if (!isSelf) {
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
              Icon(
                painter = painterResource(R.drawable.ic_delete),
                contentDescription = "Delete user",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PublishAppUpdateDialog(
  defaultVersionCode: Long,
  defaultVersionName: String,
  onPublish: suspend (PublishAppReleaseRequest) -> Result<Unit>,
  onDismiss: () -> Unit,
) {
  var isMemberTarget by remember { mutableStateOf(true) }
  var versionCodeText by remember { mutableStateOf(defaultVersionCode.toString()) }
  var versionName by remember { mutableStateOf(defaultVersionName) }
  var apkUrl by remember { mutableStateOf("") }
  var releaseNotes by remember { mutableStateOf("") }
  var isMandatory by remember { mutableStateOf(false) }
  var errorMsg by remember { mutableStateOf<String?>(null) }
  var isBusy by remember { mutableStateOf(false) }
  var pendingSave by remember { mutableStateOf(false) }

  LaunchedEffect(pendingSave) {
    if (!pendingSave) return@LaunchedEffect
    isBusy = true
    val code = versionCodeText.trim().toLongOrNull() ?: 0L
    val res = onPublish(
      PublishAppReleaseRequest(
        appTarget = if (isMemberTarget) "member" else "admin",
        latestVersionCode = code,
        latestVersionName = versionName.trim(),
        apkUrl = apkUrl.trim(),
        releaseNotes = releaseNotes.trim(),
        isMandatory = isMandatory,
      ),
    )
    isBusy = false
    pendingSave = false
    res.onSuccess {
      onDismiss()
    }.onFailure { err ->
      errorMsg = err.message ?: "Failed to publish update."
    }
  }

  AlertDialog(
    onDismissRequest = { if (!isBusy) onDismiss() },
    title = { Text("Publish In-App Update", fontWeight = FontWeight.Bold) },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          listOf("FMB Thali", "FMB Admin").forEachIndexed { idx, label ->
            val selected = (idx == 0 && isMemberTarget) || (idx == 1 && !isMemberTarget)
            SegmentedButton(
              selected = selected,
              onClick = { isMemberTarget = (idx == 0) },
              shape = SegmentedButtonDefaults.itemShape(index = idx, count = 2),
              label = { Text(label, maxLines = 1) },
            )
          }
        }
        OutlinedTextField(
          value = versionCodeText,
          onValueChange = { versionCodeText = it },
          label = { Text("New Version Code (e.g. $defaultVersionCode)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = versionName,
          onValueChange = { versionName = it },
          label = { Text("Version Name (e.g. 1.2)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = apkUrl,
          onValueChange = { apkUrl = it },
          label = { Text("Direct HTTPS APK URL") },
          placeholder = { Text("https://.../FMB-Thali-v1.2.apk") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = releaseNotes,
          onValueChange = { releaseNotes = it },
          label = { Text("What's New (optional)") },
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Require Update", style = MaterialTheme.typography.bodyMedium)
          Switch(checked = isMandatory, onCheckedChange = { isMandatory = it })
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
      Button(
        onClick = {
          val parsedCode = versionCodeText.trim().toLongOrNull()
          when {
            parsedCode == null || parsedCode < 1L ->
              errorMsg = "Enter a valid numeric Version Code."
            versionName.trim().isEmpty() ->
              errorMsg = "Enter a Version Name."
            !apkUrl.trim().startsWith("https://", ignoreCase = true) ->
              errorMsg = "Enter a secure https:// APK download link."
            else -> {
              errorMsg = null
              pendingSave = true
            }
          }
        },
        enabled = !isBusy,
      ) {
        Text("Publish")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, enabled = !isBusy) {
        Text("Cancel")
      }
    },
  )
}

@Composable
private fun CreateCloudUserDialog(
  repository: TiffinRepository,
  onCreateUser: suspend (CreateUserRequest) -> Result<CloudUserDto>,
  onDismiss: () -> Unit,
) {
  var members by remember { mutableStateOf<List<TiffinMember>>(emptyList()) }
  var isMemberRole by remember { mutableStateOf(true) }
  var memberSearch by remember { mutableStateOf("") }
  var selectedMember by remember { mutableStateOf<TiffinMember?>(null) }
  var username by remember { mutableStateOf("") }
  var usernameEditedManually by remember { mutableStateOf(false) }
  var displayName by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }
  var errorMsg by remember { mutableStateOf<String?>(null) }
  var isSaving by remember { mutableStateOf(false) }
  var pendingSave by remember { mutableStateOf(false) }

  LaunchedEffect(repository) {
    val snap = repository.snapshot.first()
    members = snap.members.sortedWith { a, b ->
      DateTimeUtils.naturalTiffinNumberComparator.compare(a.tiffinNumber, b.tiffinNumber)
    }
  }

  LaunchedEffect(pendingSave) {
    if (!pendingSave) return@LaunchedEffect
    isSaving = true
    val req = CreateUserRequest(
      username = username.trim(),
      password = password,
      displayName = displayName.trim().ifBlank { selectedMember?.name ?: username.trim() },
      role = if (isMemberRole) CloudUserDto.ROLE_MEMBER else CloudUserDto.ROLE_ADMIN,
      memberSyncUid = if (isMemberRole) selectedMember?.syncUid else null,
      memberName = if (isMemberRole) selectedMember?.name else null,
      memberTiffinNumber = if (isMemberRole) selectedMember?.tiffinNumber else null,
    )
    val res = onCreateUser(req)
    isSaving = false
    pendingSave = false
    res.onSuccess {
      onDismiss()
    }.onFailure { err ->
      errorMsg = err.message ?: "Could not create user."
    }
  }

  val filteredMembers = remember(members, memberSearch) {
    val q = memberSearch.trim()
    if (q.isEmpty()) members
    else members.filter {
      it.name.contains(q, ignoreCase = true) || it.tiffinNumber.contains(q, ignoreCase = true)
    }
  }

  AlertDialog(
    onDismissRequest = { if (!isSaving) onDismiss() },
    title = { Text("Create User Login", fontWeight = FontWeight.Bold) },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          listOf("Member", "Admin").forEachIndexed { idx, label ->
            val selected = (idx == 0 && isMemberRole) || (idx == 1 && !isMemberRole)
            SegmentedButton(
              selected = selected,
              onClick = { isMemberRole = (idx == 0) },
              shape = SegmentedButtonDefaults.itemShape(index = idx, count = 2),
              label = { Text(label, maxLines = 1) },
            )
          }
        }

        if (isMemberRole) {
          OutlinedTextField(
            value = memberSearch,
            onValueChange = { memberSearch = it },
            label = { Text("Search Thaali Person") },
            placeholder = { Text("Name or Thaali no (e.g. D-G09)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )

          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 150.dp),
          ) {
            LazyColumn {
              items(filteredMembers, key = { it.syncUid }) { m ->
                val isSelected = selectedMember?.syncUid == m.syncUid
                Surface(
                  color = if (isSelected) GoldSoftContainer else Color.Transparent,
                  modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                      selectedMember = m
                      displayName = m.name
                      if (!usernameEditedManually) {
                        username = suggestMemberUsername(m)
                      }
                    },
                ) {
                  Text(
                    text = "#${m.tiffinNumber} • ${m.name}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = NavyHeader,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }

        OutlinedTextField(
          value = username,
          onValueChange = {
            usernameEditedManually = true
            username = it
          },
          label = { Text("Username") },
          placeholder = { Text("e.g. dg09") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
          enabled = !isSaving,
          modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
          value = displayName,
          onValueChange = { displayName = it },
          label = { Text("Display Name") },
          singleLine = true,
          enabled = !isSaving,
          modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
          value = password,
          onValueChange = { password = it },
          label = { Text("Password / PIN (min 4 chars)") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          enabled = !isSaving,
          modifier = Modifier.fillMaxWidth(),
        )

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
      Button(
        onClick = {
          when {
            isMemberRole && selectedMember == null ->
              errorMsg = "Please select a Thaali person to link this Member account."
            username.trim().length < 2 ->
              errorMsg = "Enter a username (min 2 chars)."
            password.length < 4 ->
              errorMsg = "Password / PIN must be at least 4 characters."
            else -> {
              errorMsg = null
              pendingSave = true
            }
          }
        },
        enabled = !isSaving,
      ) {
        if (isSaving) {
          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          Spacer(modifier = Modifier.width(6.dp))
        }
        Text("Create User")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, enabled = !isSaving) {
        Text("Cancel")
      }
    },
  )
}

@Composable
private fun ResetCloudPasswordDialog(
  targetUser: CloudUserDto,
  onSubmit: suspend (String) -> Result<Unit>,
  onDismiss: () -> Unit,
) {
  var newPass by remember { mutableStateOf("") }
  var errorMsg by remember { mutableStateOf<String?>(null) }
  var isBusy by remember { mutableStateOf(false) }
  var pendingSave by remember { mutableStateOf(false) }

  LaunchedEffect(pendingSave) {
    if (!pendingSave) return@LaunchedEffect
    isBusy = true
    val res = onSubmit(newPass)
    isBusy = false
    pendingSave = false
    res.onSuccess {
      onDismiss()
    }.onFailure { err ->
      errorMsg = err.message ?: "Failed to reset password."
    }
  }

  AlertDialog(
    onDismissRequest = { if (!isBusy) onDismiss() },
    title = { Text("Reset Password (@${targetUser.username})", fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = newPass,
          onValueChange = { newPass = it },
          label = { Text("New Password / PIN (min 4 chars)") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          enabled = !isBusy,
          modifier = Modifier.fillMaxWidth(),
        )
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
      Button(
        onClick = {
          if (newPass.length < 4) {
            errorMsg = "Must be at least 4 characters."
          } else {
            errorMsg = null
            pendingSave = true
          }
        },
        enabled = !isBusy && newPass.isNotEmpty(),
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, enabled = !isBusy) {
        Text("Cancel")
      }
    },
  )
}

private fun suggestMemberUsername(member: TiffinMember): String {
  val cleanNum = member.tiffinNumber
    .lowercase()
    .replace(Regex("[^a-z0-9]"), "")
  if (cleanNum.length >= 2) return cleanNum
  val cleanName = member.name
    .lowercase()
    .split(Regex("\\s+"))
    .firstOrNull { it.isNotBlank() }
    ?.replace(Regex("[^a-z0-9]"), "")
    .orEmpty()
  return cleanName.ifBlank { "member" }
}
