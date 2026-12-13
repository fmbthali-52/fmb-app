package com.fmb.thali.ui.main

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fmb.thali.R
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import com.fmb.thali.cloud.CloudSession
import com.fmb.thali.data.TiffinRepository
import com.fmb.thali.sync.BluetoothSyncManager
import com.fmb.thali.sync.SyncFileHelper
import com.fmb.thali.sync.SyncPayload
import com.fmb.thali.sync.SyncScope
import com.fmb.thali.sync.WifiSyncManager
import com.fmb.thali.ui.theme.GoldSoftBorder
import com.fmb.thali.ui.theme.GoldSoftContainer
import com.fmb.thali.ui.theme.NavyHeader
import com.fmb.thali.util.DateTimeUtils
import com.fmb.thali.util.DawoodiBohraHijriCalendar
import kotlinx.coroutines.launch

private enum class SyncTransport(val label: String) {
  SYNC_FILE("Sync File"),
  WIFI("Wi-Fi"),
  BLUETOOTH("Bluetooth"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncSheet(
  repository: TiffinRepository,
  initialDateKey: String,
  todayDateKey: String,
  totalMembers: Int,
  totalLogs: Int,
  totalPayments: Int,
  onSyncCompletedMessage: (String) -> Unit,
  onDismiss: () -> Unit,
  cloudSession: CloudSession? = null,
  onCloudSyncNow: (suspend () -> Result<String>)? = null,
  onOpenCloudLogin: (() -> Unit)? = null,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  val wifiSync = remember(repository) { WifiSyncManager(context, repository, scope) }
  val btSync = remember(repository) { BluetoothSyncManager(context, repository, scope) }

  DisposableEffect(wifiSync, btSync) {
    onDispose {
      wifiSync.stopAll()
      btSync.stopAll()
    }
  }

  val wifiState by wifiSync.state.collectAsStateWithLifecycle()
  val btState by btSync.state.collectAsStateWithLifecycle()

  var transport by remember { mutableStateOf(SyncTransport.SYNC_FILE) }
  var syncAllData by remember { mutableStateOf(true) }
  var particularDateKey by remember { mutableStateOf(initialDateKey) }
  var twoWaySync by remember { mutableStateOf(true) }
  var showHijriPicker by remember { mutableStateOf(false) }
  var manualIp by remember { mutableStateOf("") }
  var manualPort by remember { mutableStateOf("") }
  var lastResultBanner by remember { mutableStateOf<String?>(null) }
  var isFileBusy by remember { mutableStateOf(false) }
  var isFileMerging by remember { mutableStateOf(false) }
  var pendingSaveScope by remember { mutableStateOf<SyncScope?>(null) }
  var pendingImportPayload by remember { mutableStateOf<SyncPayload?>(null) }

  val sheetContext = LocalContext.current
  val uiCoroutineScope = rememberCoroutineScope()

  val activeSyncScope: SyncScope =
    if (syncAllData) SyncScope.AllData else SyncScope.ParticularDay(particularDateKey)

  val saveSyncFileLauncher =
    rememberLauncherForActivityResult(
      ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
      val exportScope = pendingSaveScope ?: activeSyncScope
      pendingSaveScope = null
      if (uri == null) return@rememberLauncherForActivityResult
      isFileBusy = true
      uiCoroutineScope.launch {
        val result = exportSyncFileToUri(sheetContext, repository, exportScope, uri)
        isFileBusy = false
        lastResultBanner =
          result.getOrElse { err ->
            "Could not save sync file: ${err.message ?: "Unknown error"}"
          }
      }
    }

  val openSyncFileLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult
      isFileBusy = true
      uiCoroutineScope.launch {
        val result = readSyncPayloadFromUri(sheetContext, uri)
        isFileBusy = false
        result
          .onSuccess { payload -> pendingImportPayload = payload }
          .onFailure { err ->
            lastResultBanner =
              "Could not open sync file: ${err.message ?: "Invalid sync file"}"
          }
      }
    }

  val btPermissions = remember {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      arrayOf(
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_ADVERTISE,
      )
    } else {
      arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
  }

  val wifiPermissions = remember {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
    } else {
      emptyArray()
    }
  }

  fun hasAllPermissions(perms: Array<String>): Boolean =
    perms.all {
      ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

  val btPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestMultiplePermissions()
  ) { results ->
    if (results.values.all { it }) {
      btSync.loadPairedDevices()
    }
  }

  val wifiPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestMultiplePermissions()
  ) { results ->
    if (results.values.all { it }) {
      wifiSync.startDiscovery()
    }
  }

  val enableBtLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.StartActivityForResult()
  ) {
    btSync.loadPairedDevices()
  }

  LaunchedEffect(transport) {
    if (transport == SyncTransport.BLUETOOTH && hasAllPermissions(btPermissions)) {
      btSync.loadPairedDevices()
    } else if (transport == SyncTransport.WIFI) {
      wifiSync.refreshLocalIp()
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
        text = "Sync Between Phones",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )

      if (cloudSession != null && (cloudSession.isCloudAdmin || onOpenCloudLogin != null)) {
        var isCloudBusy by remember { mutableStateOf(false) }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = GoldSoftContainer,
          border = BorderStroke(1.dp, GoldSoftBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = if (cloudSession.isCloudAdmin) "Cloudflare D1 Sync" else "Cloud Sync Offline",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = NavyHeader,
              )
              Text(
                text = if (cloudSession.isCloudAdmin) {
                  cloudSession.serverUrl
                } else {
                  "Sign in to sync online & manage Members"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (cloudSession.isCloudAdmin && onCloudSyncNow != null) {
              Button(
                onClick = {
                  isCloudBusy = true
                  uiCoroutineScope.launch {
                    val res = onCloudSyncNow()
                    isCloudBusy = false
                    res.onSuccess { msg ->
                      lastResultBanner = msg
                      onSyncCompletedMessage(msg)
                    }.onFailure { err ->
                      lastResultBanner = "Cloud sync failed: ${err.message ?: "Error"}"
                    }
                  }
                },
                enabled = !isCloudBusy,
              ) {
                if (isCloudBusy) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                  )
                } else {
                  Text("Sync Now", maxLines = 1)
                }
              }
            } else if (onOpenCloudLogin != null) {
              TextButton(onClick = onOpenCloudLogin) {
                Text("Sign In")
              }
            }
          }
        }
      }

      // Scope choice: All Data vs Particular Day
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = "1. Choose Data to Sync",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val scopeLabels = listOf("All Data", "Particular Day")
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          scopeLabels.forEachIndexed { idx, label ->
            val selected = (idx == 0 && syncAllData) || (idx == 1 && !syncAllData)
            SegmentedButton(
              selected = selected,
              onClick = { syncAllData = (idx == 0) },
              shape = SegmentedButtonDefaults.itemShape(index = idx, count = scopeLabels.size),
              label = { Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
            )
          }
        }

        if (syncAllData) {
          Text(
            text = "Includes $totalMembers people, $totalLogs daily logs, and $totalPayments monthly Hijri payments.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          val hijri = DawoodiBohraHijriCalendar.fromDateKey(particularDateKey)
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
              .fillMaxWidth()
              .clickable { showHijriPicker = true },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column {
                Text(
                  text = "Syncing Particular Day",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = "${hijri.formattedFull()} (${DateTimeUtils.formatDateKey(particularDateKey)})",
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.SemiBold,
                )
              }
              TextButton(onClick = { showHijriPicker = true }) {
                Text("Change")
              }
            }
          }
        }
      }

      HorizontalDivider()

      // Transport selector: Sync File vs Wi-Fi vs Bluetooth
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "2. Connection Method",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          SyncTransport.entries.forEachIndexed { idx, mode ->
            val selected = transport == mode
            val iconRes = when (mode) {
              SyncTransport.SYNC_FILE -> R.drawable.ic_file_sync
              SyncTransport.WIFI -> R.drawable.ic_wifi
              SyncTransport.BLUETOOTH -> R.drawable.ic_bluetooth
            }
            SegmentedButton(
              selected = selected,
              onClick = { transport = mode },
              shape = SegmentedButtonDefaults.itemShape(
                index = idx,
                count = SyncTransport.entries.size,
              ),
              icon = {
                Icon(
                  painter = painterResource(iconRes),
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
              },
              label = {
                Text(
                  text = mode.label,
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis,
                )
              },
            )
          }
        }
      }

      if (transport != SyncTransport.SYNC_FILE) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Two-way merge",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "Both phones share updates and keep the newest entries",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(checked = twoWaySync, onCheckedChange = { twoWaySync = it })
        }
      }

      lastResultBanner?.let { banner ->
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = banner,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(12.dp),
          )
        }
      }

      when (transport) {
        SyncTransport.SYNC_FILE -> {
          val scopeDesc =
            if (syncAllData) {
              "All Data ($totalMembers people, $totalLogs logs)"
            } else {
              "${DawoodiBohraHijriCalendar.fromDateKey(particularDateKey).formattedShort()} (${DateTimeUtils.formatDateKey(particularDateKey)})"
            }
          val suggestedFileName = SyncFileHelper.buildSuggestedFileName(activeSyncScope)
          SyncFileSection(
            scopeDescription = scopeDesc,
            suggestedFileName = suggestedFileName,
            isBusy = isFileBusy,
            onShareFile = {
              isFileBusy = true
              uiCoroutineScope.launch {
                val result = exportAndShareSyncFile(sheetContext, repository, activeSyncScope)
                isFileBusy = false
                lastResultBanner =
                  result.getOrElse { err ->
                    "Could not share sync file: ${err.message ?: "Unknown error"}"
                  }
              }
            },
            onSaveFile = {
              pendingSaveScope = activeSyncScope
              runCatching {
                saveSyncFileLauncher.launch(suggestedFileName)
              }.onFailure { err ->
                pendingSaveScope = null
                lastResultBanner = "Could not open file picker: ${err.message ?: "Unavailable"}"
              }
            },
            onImportFile = {
              runCatching {
                openSyncFileLauncher.launch(arrayOf("*/*"))
              }.onFailure { err ->
                lastResultBanner = "Could not open file picker: ${err.message ?: "Unavailable"}"
              }
            },
          )
        }
        SyncTransport.WIFI -> {
          WifiSyncSection(
            wifiState = wifiState,
            manualIp = manualIp,
            manualPort = manualPort,
            onManualIpChange = { manualIp = it },
            onManualPortChange = { manualPort = it },
            onToggleHost = {
              if (wifiState.isHosting) {
                wifiSync.stopHosting()
              } else {
                btSync.stopHosting()
                wifiSync.startHosting()
              }
            },
            onScanWifi = {
              if (wifiPermissions.isNotEmpty() && !hasAllPermissions(wifiPermissions)) {
                wifiPermissionLauncher.launch(wifiPermissions)
              } else if (wifiState.isDiscovering) {
                wifiSync.stopDiscovery()
              } else {
                wifiSync.startDiscovery()
              }
            },
            onConnectPeer = { host, port ->
              wifiSync.syncWithHost(host, port, activeSyncScope, twoWaySync) { res ->
                res.onSuccess { report ->
                  val msg = "Wi-Fi synced with ${report.peerDeviceName}: ${report.receivedMerge.summaryText()}"
                  lastResultBanner = msg
                  onSyncCompletedMessage(msg)
                }.onFailure { err ->
                  lastResultBanner = "Wi-Fi sync failed: ${err.message}"
                }
              }
            },
          )
        }
        SyncTransport.BLUETOOTH -> {
          BluetoothSyncSection(
            btState = btState,
            hasPermissions = hasAllPermissions(btPermissions),
            onRequestPermissions = { btPermissionLauncher.launch(btPermissions) },
            onEnableBluetooth = {
              enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            },
            onMakeDiscoverable = {
              val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
              }
              enableBtLauncher.launch(intent)
            },
            onToggleHost = {
              if (!hasAllPermissions(btPermissions)) {
                btPermissionLauncher.launch(btPermissions)
              } else if (btState.isHosting) {
                btSync.stopHosting()
              } else {
                wifiSync.stopHosting()
                btSync.startHosting()
              }
            },
            onScanNearby = {
              if (!hasAllPermissions(btPermissions)) {
                btPermissionLauncher.launch(btPermissions)
              } else if (btState.isScanning) {
                btSync.stopDiscovery()
              } else {
                btSync.loadPairedDevices()
                btSync.startDiscovery()
              }
            },
            onConnectDevice = { peer ->
              btSync.syncWithDevice(peer, activeSyncScope, twoWaySync) { res ->
                res.onSuccess { report ->
                  val msg = "Bluetooth synced with ${report.peerDeviceName}: ${report.receivedMerge.summaryText()}"
                  lastResultBanner = msg
                  onSyncCompletedMessage(msg)
                }.onFailure { err ->
                  lastResultBanner = "Bluetooth sync failed: ${err.message}"
                }
              }
            },
          )
        }
      }
    }
  }

  if (showHijriPicker) {
    HijriCalendarDialog(
      initialDateKey = particularDateKey,
      todayDateKey = todayDateKey,
      onSelectDateKey = { picked ->
        particularDateKey = picked
        showHijriPicker = false
      },
      onDismiss = { showHijriPicker = false },
    )
  }

  pendingImportPayload?.let { payload ->
    SyncImportConfirmDialog(
      payload = payload,
      isMerging = isFileMerging,
      onConfirm = {
        isFileMerging = true
        uiCoroutineScope.launch {
          val mergeResult = mergeImportedSyncPayload(repository, payload)
          isFileMerging = false
          pendingImportPayload = null
          mergeResult
            .onSuccess { msg ->
              lastResultBanner = msg
              onSyncCompletedMessage(msg)
            }
            .onFailure { err ->
              lastResultBanner = "Import failed: ${err.message ?: "Unknown error"}"
            }
        }
      },
      onDismiss = { pendingImportPayload = null },
    )
  }
}

@Composable
private fun WifiSyncSection(
  wifiState: com.fmb.thali.sync.WifiSyncUiState,
  manualIp: String,
  manualPort: String,
  onManualIpChange: (String) -> Unit,
  onManualPortChange: (String) -> Unit,
  onToggleHost: () -> Unit,
  onScanWifi: () -> Unit,
  onConnectPeer: (String, Int) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(
      text = "Connect both phones to the same Wi-Fi or mobile hotspot. Tap \"Wait on This Phone\" on one phone, then scan & tap it on the other.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (wifiState.statusMessage.isNotBlank()) {
      Text(
        text = wifiState.statusMessage,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.primary,
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      OutlinedButton(
        onClick = onToggleHost,
        modifier = Modifier.weight(1f),
      ) {
        Text(if (wifiState.isHosting) "Stop Waiting" else "Wait on This Phone")
      }
      Button(
        onClick = onScanWifi,
        enabled = !wifiState.isSyncing,
        modifier = Modifier.weight(1f),
      ) {
        if (wifiState.isDiscovering || wifiState.isSyncing) {
          CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
          )
          Spacer(modifier = Modifier.width(6.dp))
        }
        Text(if (wifiState.isDiscovering) "Stop Scan" else "Find Phones")
      }
    }

    if (wifiState.isHosting && wifiState.hostingPort != null) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = if (wifiState.localIpAddress.isNotBlank()) {
            "Ready on Wi-Fi: IP ${wifiState.localIpAddress}  •  Port ${wifiState.hostingPort}"
          } else {
            "Listening on Port ${wifiState.hostingPort}"
          },
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(12.dp),
        )
      }
    }

    if (wifiState.discoveredPeers.isNotEmpty()) {
      Text(
        text = "Nearby Phones on Wi-Fi (Tap to Sync)",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      wifiState.discoveredPeers.forEach { peer ->
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !wifiState.isSyncing) {
              onConnectPeer(peer.host, peer.port)
            },
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column {
              Text(peer.serviceName, fontWeight = FontWeight.SemiBold)
              Text(
                text = "${peer.host}:${peer.port}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text = "Sync",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    }

    // Manual IP:Port fallback if hotspot blocks mDNS
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedTextField(
        value = manualIp,
        onValueChange = onManualIpChange,
        label = { Text("Manual IP") },
        placeholder = { Text("192.168.1.5") },
        singleLine = true,
        modifier = Modifier.weight(1.4f),
      )
      OutlinedTextField(
        value = manualPort,
        onValueChange = onManualPortChange,
        label = { Text("Port") },
        placeholder = { Text("12345") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.weight(0.9f),
      )
      Button(
        onClick = {
          val p = manualPort.trim().toIntOrNull() ?: 0
          onConnectPeer(manualIp, p)
        },
        enabled = !wifiState.isSyncing && manualIp.isNotBlank() && manualPort.isNotBlank(),
      ) {
        Text("Go")
      }
    }
  }
}

@Composable
private fun BluetoothSyncSection(
  btState: com.fmb.thali.sync.BluetoothSyncUiState,
  hasPermissions: Boolean,
  onRequestPermissions: () -> Unit,
  onEnableBluetooth: () -> Unit,
  onMakeDiscoverable: () -> Unit,
  onToggleHost: () -> Unit,
  onScanNearby: () -> Unit,
  onConnectDevice: (com.fmb.thali.sync.BluetoothPeerDevice) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    if (!btState.isSupported) {
      Text(
        text = "Bluetooth hardware is not available on this device.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
      )
      return
    }

    if (!hasPermissions) {
      Text(
        text = "Grant Nearby Devices / Bluetooth permission to sync over Bluetooth.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
        Text("Allow Bluetooth Permission")
      }
      return
    }

    if (!btState.isEnabled) {
      Text(
        text = "Bluetooth is turned off. Turn it on to connect with a nearby phone.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Button(onClick = onEnableBluetooth, modifier = Modifier.fillMaxWidth()) {
        Text("Turn On Bluetooth")
      }
      return
    }

    if (btState.statusMessage.isNotBlank()) {
      Text(
        text = btState.statusMessage,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.primary,
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedButton(
        onClick = onToggleHost,
        modifier = Modifier.weight(1f),
      ) {
        Text(if (btState.isHosting) "Stop Waiting" else "Wait for Sync")
      }
      Button(
        onClick = onScanNearby,
        enabled = !btState.isSyncing,
        modifier = Modifier.weight(1f),
      ) {
        if (btState.isScanning || btState.isSyncing) {
          CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
          )
          Spacer(modifier = Modifier.width(6.dp))
        }
        Text(if (btState.isScanning) "Stop Scan" else "Scan Devices")
      }
    }

    TextButton(
      onClick = onMakeDiscoverable,
      modifier = Modifier.align(Alignment.End),
    ) {
      Text("Make This Phone Discoverable (2 min)")
    }

    val combinedPeers = (btState.pairedDevices + btState.discoveredDevices)
      .distinctBy { it.address }

    if (combinedPeers.isNotEmpty()) {
      Text(
        text = "Tap a Phone to Sync via Bluetooth",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      combinedPeers.forEach { peer ->
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !btState.isSyncing) { onConnectDevice(peer) },
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column {
              Text(peer.name, fontWeight = FontWeight.SemiBold)
              Text(
                text = if (peer.isPaired) "Paired • ${peer.address}" else "Nearby • ${peer.address}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text = "Sync",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    } else {
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = "No paired or scanned phones listed yet. Tap \"Scan Devices\" or pair both phones in Android Bluetooth settings.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
