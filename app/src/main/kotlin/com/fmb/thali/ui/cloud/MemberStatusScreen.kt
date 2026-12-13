package com.fmb.thali.ui.cloud

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fmb.thali.R
import com.fmb.thali.cloud.CloudSession
import com.fmb.thali.model.PaymentStatus
import com.fmb.thali.model.TiffinStatus
import com.fmb.thali.sync.SyncPayload
import com.fmb.thali.ui.theme.GoldHighlight
import com.fmb.thali.ui.theme.GoldSoftBorder
import com.fmb.thali.ui.theme.GoldSoftContainer
import com.fmb.thali.ui.theme.GoldText
import com.fmb.thali.ui.theme.LocalStatusPalette
import com.fmb.thali.ui.theme.NavyHeader
import com.fmb.thali.ui.theme.NavyHeaderElevated
import com.fmb.thali.util.DateTimeUtils
import com.fmb.thali.util.DawoodiBohraHijriCalendar
import com.fmb.thali.util.HijriMonthYear

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemberStatusScreen(
  session: CloudSession,
  payload: SyncPayload?,
  isRefreshing: Boolean,
  errorMessage: String?,
  onRefresh: () -> Unit,
  onChangePassword: suspend (currentPass: String, newPass: String) -> Result<Unit>,
  onCheckAppUpdate: () -> Unit = {},
  onLogout: () -> Unit,
) {
  val palette = LocalStatusPalette.current
  val todayKey = DateTimeUtils.toDateKey(System.currentTimeMillis())
  val currentHijri = DawoodiBohraHijriCalendar.fromDateKey(todayKey)
  var selectedMonth by remember { mutableStateOf(HijriMonthYear(currentHijri.year, currentHijri.month)) }
  var showMenu by remember { mutableStateOf(false) }
  var showChangePassword by remember { mutableStateOf(false) }

  LaunchedEffect(session.token, session.serverUrl) {
    onRefresh()
  }

  val member = payload?.members?.firstOrNull()
  val logs = payload?.dailyLogs.orEmpty().sortedByDescending { it.dateKey }
  val todayLog = logs.firstOrNull { it.dateKey == todayKey }
  val selectedMonthPayment = payload?.monthlyPayments
    .orEmpty()
    .firstOrNull { it.hijriMonthKey == selectedMonth.monthKey }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = NavyHeader,
          titleContentColor = GoldHighlight,
          actionIconContentColor = Color(0xFFF6EED4),
        ),
        title = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = NavyHeaderElevated,
              border = BorderStroke(1.dp, GoldHighlight.copy(alpha = 0.45f)),
              modifier = Modifier.size(34.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  painter = painterResource(R.drawable.ic_tiffin_box),
                  contentDescription = null,
                  tint = GoldHighlight,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
            Column {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = "FMB Thali",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = GoldHighlight,
                )
                Surface(
                  shape = RoundedCornerShape(6.dp),
                  color = NavyHeaderElevated,
                  border = BorderStroke(0.8.dp, GoldHighlight.copy(alpha = 0.5f)),
                ) {
                  Text(
                    text = "Member",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFF5ECD0),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                  )
                }
              }
              Text(
                text = "@${session.user.username} • ${currentHijri.formattedShort()}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFDAD4C4),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        },
        actions = {
          IconButton(onClick = onRefresh, enabled = !isRefreshing) {
            if (isRefreshing) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = GoldHighlight,
              )
            } else {
              Icon(
                painter = painterResource(R.drawable.ic_sync),
                contentDescription = "Refresh status",
              )
            }
          }
          Box {
            IconButton(onClick = { showMenu = true }) {
              Icon(
                painter = painterResource(R.drawable.ic_more_vert),
                contentDescription = "Account menu",
              )
            }
            DropdownMenu(
              expanded = showMenu,
              onDismissRequest = { showMenu = false },
            ) {
              DropdownMenuItem(
                text = { Text("Check for App Update") },
                onClick = {
                  showMenu = false
                  onCheckAppUpdate()
                },
              )
              DropdownMenuItem(
                text = { Text("Change Password") },
                onClick = {
                  showMenu = false
                  showChangePassword = true
                },
              )
              DropdownMenuItem(
                text = { Text("Log Out", color = MaterialTheme.colorScheme.error) },
                onClick = {
                  showMenu = false
                  onLogout()
                },
              )
            }
          }
        },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (!errorMessage.isNullOrBlank()) {
        item {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = errorMessage,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.padding(12.dp),
            )
          }
        }
      }

      if (member == null) {
        item {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(20.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Text(
                text = if (isRefreshing) "Loading your Thaali status..." else "No Thaali Status Yet",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = NavyHeader,
              )
              Text(
                text = "Tap Refresh once Admin has synced your Thaali details to Cloudflare.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              OutlinedButton(onClick = onRefresh, enabled = !isRefreshing) {
                Text("Refresh Now")
              }
            }
          }
        }
      } else {
        // 1. Member Thaali Profile Card
        item {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = GoldSoftContainer,
                border = BorderStroke(1.dp, GoldSoftBorder),
                modifier = Modifier.padding(end = 14.dp),
              ) {
                Column(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                  Text(
                    text = "TIFFIN",
                    style = MaterialTheme.typography.labelSmall,
                    color = GoldText.copy(alpha = 0.85f),
                  )
                  Text(
                    text = "#${member.tiffinNumber}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = NavyHeader,
                  )
                }
              }

              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Text(
                  text = member.name,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = NavyHeader,
                )
                if (member.defaultNote.isNotBlank()) {
                  Text(
                    text = member.defaultNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                val syncStatusText = if (session.lastSyncedMillis > 0L) {
                  "Synced ${DateTimeUtils.formatFriendlyDateTime(session.lastSyncedMillis)} • Auto-sync: 2 min"
                } else {
                  "Auto-sync: every 2 min while open"
                }
                Text(
                  text = syncStatusText,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        // 2. Today's Tiffin Status Card (Read-only)
        item {
          val todayStatus =
            todayLog?.let { TiffinStatus.fromStorageValue(it.status) } ?: TiffinStatus.NOT_SUBMITTED
          val isSubmitted = todayStatus == TiffinStatus.SUBMITTED

          Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Text(
                text = "Today's Thaali Status",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = NavyHeader,
              )
              Text(
                text = "${currentHijri.formattedFull()} (${DateTimeUtils.formatDateKey(todayKey)})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )

              Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isSubmitted) palette.submittedContainer else palette.notSubmittedContainer,
                border = BorderStroke(
                  1.dp,
                  if (isSubmitted) palette.submittedBorder else palette.notSubmittedBorder,
                ),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(
                    painter = painterResource(
                      if (isSubmitted) R.drawable.ic_check_circle else R.drawable.ic_pending
                    ),
                    contentDescription = null,
                    tint = if (isSubmitted) palette.submittedContent else palette.notSubmittedContent,
                    modifier = Modifier.size(22.dp),
                  )
                  Column {
                    Text(
                      text = todayStatus.label,
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.Bold,
                      color = if (isSubmitted) palette.submittedContent else palette.notSubmittedContent,
                    )
                    val detailText =
                      if (todayLog != null && todayLog.dateTimeMillis > 0L) {
                        val noteSuffix = if (todayLog.note.isNotBlank()) " • ${todayLog.note}" else ""
                        "Marked at ${DateTimeUtils.formatTime(todayLog.dateTimeMillis)}$noteSuffix"
                      } else {
                        "Not marked submitted for today yet"
                      }
                    Text(
                      text = detailText,
                      style = MaterialTheme.typography.bodySmall,
                      color = if (isSubmitted) palette.submittedContent else palette.notSubmittedContent,
                    )
                  }
                }
              }
            }
          }
        }

        // 3. Monthly Hijri Payment Status Card (Read-only)
        item {
          val payStatus =
            selectedMonthPayment?.let { PaymentStatus.fromStorageValue(it.status) }
              ?: PaymentStatus.NOT_RECEIVED
          val isPaid = payStatus == PaymentStatus.RECEIVED
          val amountText =
            selectedMonthPayment?.amount?.ifBlank { member.defaultAmount } ?: member.defaultAmount

          Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "Monthly Hijri Status",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = NavyHeader,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                  IconButton(
                    onClick = { selectedMonth = selectedMonth.shifted(-1) },
                    modifier = Modifier.size(32.dp),
                  ) {
                    Icon(
                      painter = painterResource(R.drawable.ic_chevron_left),
                      contentDescription = "Previous Hijri month",
                    )
                  }
                  IconButton(
                    onClick = { selectedMonth = selectedMonth.shifted(1) },
                    modifier = Modifier.size(32.dp),
                  ) {
                    Icon(
                      painter = painterResource(R.drawable.ic_chevron_right),
                      contentDescription = "Next Hijri month",
                    )
                  }
                }
              }

              Text(
                text = "${selectedMonth.arabicMonthName} • ${selectedMonth.formattedTitle()}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = GoldText,
              )

              Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isPaid) palette.submittedContainer else GoldSoftContainer,
                border = BorderStroke(
                  1.dp,
                  if (isPaid) palette.submittedBorder else GoldSoftBorder,
                ),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Icon(
                      painter = painterResource(R.drawable.ic_payments),
                      contentDescription = null,
                      tint = if (isPaid) palette.submittedContent else GoldText,
                      modifier = Modifier.size(20.dp),
                    )
                    Text(
                      text = payStatus.label,
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
                      color = if (isPaid) palette.submittedContent else NavyHeader,
                    )
                  }
                  if (amountText.isNotBlank()) {
                    Text(
                      text = amountText,
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
                      color = if (isPaid) palette.submittedContent else NavyHeader,
                    )
                  }
                }
              }
            }
          }
        }

        // 4. Daily History Section (Read-only)
        item {
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = "Submission History (${logs.size})",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = NavyHeader,
          )
        }

        if (logs.isEmpty()) {
          item {
            Text(
              text = "No past submission logs synced yet.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        } else {
          items(logs, key = { it.dateKey }) { log ->
            val st = TiffinStatus.fromStorageValue(log.status)
            val sub = st == TiffinStatus.SUBMITTED
            val logHijri = DawoodiBohraHijriCalendar.fromDateKey(log.dateKey)

            Surface(
              shape = RoundedCornerShape(12.dp),
              color = Color.White,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "${logHijri.formattedShort()} • ${DateTimeUtils.formatDateKey(log.dateKey)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = NavyHeader,
                  )
                  val timePart =
                    if (log.dateTimeMillis > 0L) DateTimeUtils.formatTime(log.dateTimeMillis) else ""
                  val notePart = log.note.trim()
                  val subLine = listOf(timePart, notePart).filter { it.isNotBlank() }.joinToString(" • ")
                  if (subLine.isNotBlank()) {
                    Text(
                      text = subLine,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                Surface(
                  shape = RoundedCornerShape(20.dp),
                  color = if (sub) palette.submittedContainer else palette.notSubmittedContainer,
                  border = BorderStroke(
                    1.dp,
                    if (sub) palette.submittedBorder else palette.notSubmittedBorder,
                  ),
                ) {
                  Text(
                    text = st.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (sub) palette.submittedContent else palette.notSubmittedContent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  if (showChangePassword) {
    ChangeOwnPasswordDialog(
      onSubmit = onChangePassword,
      onDismiss = { showChangePassword = false },
    )
  }
}

@Composable
internal fun ChangeOwnPasswordDialog(
  onSubmit: suspend (currentPass: String, newPass: String) -> Result<Unit>,
  onDismiss: () -> Unit,
) {
  var currentPass by remember { mutableStateOf("") }
  var newPass by remember { mutableStateOf("") }
  var errorMsg by remember { mutableStateOf<String?>(null) }
  var isBusy by remember { mutableStateOf(false) }
  var pendingSubmit by remember { mutableStateOf(false) }

  LaunchedEffect(pendingSubmit) {
    if (!pendingSubmit) return@LaunchedEffect
    isBusy = true
    val res = onSubmit(currentPass, newPass)
    isBusy = false
    pendingSubmit = false
    res.onSuccess {
      onDismiss()
    }.onFailure { err ->
      errorMsg = err.message ?: "Failed to update password."
    }
  }

  AlertDialog(
    onDismissRequest = { if (!isBusy) onDismiss() },
    title = { Text("Change Password / PIN", fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = currentPass,
          onValueChange = { currentPass = it },
          label = { Text("Current Password / PIN") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          enabled = !isBusy,
          modifier = Modifier.fillMaxWidth(),
        )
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
            errorMsg = "New password / PIN must be at least 4 characters."
          } else {
            errorMsg = null
            pendingSubmit = true
          }
        },
        enabled = !isBusy && currentPass.isNotEmpty() && newPass.isNotEmpty(),
      ) {
        if (isBusy) {
          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          Spacer(modifier = Modifier.width(6.dp))
        }
        Text("Update")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, enabled = !isBusy) {
        Text("Cancel")
      }
    },
  )
}
