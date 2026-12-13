package com.fmb.thali.sync

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import com.fmb.thali.data.TiffinRepository
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BluetoothPeerDevice(
  val name: String,
  val address: String,
  val isPaired: Boolean,
  internal val device: BluetoothDevice,
)

data class BluetoothSyncUiState(
  val isSupported: Boolean = false,
  val isEnabled: Boolean = false,
  val isHosting: Boolean = false,
  val isScanning: Boolean = false,
  val isSyncing: Boolean = false,
  val pairedDevices: List<BluetoothPeerDevice> = emptyList(),
  val discoveredDevices: List<BluetoothPeerDevice> = emptyList(),
  val statusMessage: String = "",
)

class BluetoothSyncManager(
  private val context: Context,
  private val repository: TiffinRepository,
  private val scope: CoroutineScope,
) {
  private val adapter: BluetoothAdapter? =
    (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

  private val _state = MutableStateFlow(
    BluetoothSyncUiState(
      isSupported = adapter != null,
      isEnabled = adapter?.isEnabled == true,
    )
  )
  val state: StateFlow<BluetoothSyncUiState> = _state.asStateFlow()

  private var serverSocket: BluetoothServerSocket? = null
  private var hostJob: Job? = null
  private var discoveryReceiver: BroadcastReceiver? = null

  fun refreshAdapterState() {
    _state.update {
      it.copy(
        isSupported = adapter != null,
        isEnabled = adapter?.isEnabled == true,
      )
    }
  }

  @SuppressLint("MissingPermission")
  fun loadPairedDevices() {
    refreshAdapterState()
    val btAdapter = adapter ?: return
    if (!btAdapter.isEnabled) {
      _state.update { it.copy(statusMessage = "Turn on Bluetooth to view paired devices.") }
      return
    }
    val paired = runCatching {
      btAdapter.bondedDevices.orEmpty().map { dev ->
        BluetoothPeerDevice(
          name = dev.name ?: dev.address,
          address = dev.address,
          isPaired = true,
          device = dev,
        )
      }.sortedBy { it.name.lowercase() }
    }.getOrElse { err ->
      _state.update { it.copy(statusMessage = "Bluetooth permission needed: ${err.message}") }
      emptyList()
    }
    _state.update { it.copy(pairedDevices = paired) }
  }

  @SuppressLint("MissingPermission")
  fun startHosting() {
    refreshAdapterState()
    val btAdapter = adapter ?: run {
      _state.update { it.copy(statusMessage = "Bluetooth is not available on this phone.") }
      return
    }
    if (!btAdapter.isEnabled) {
      _state.update { it.copy(statusMessage = "Please turn on Bluetooth first.") }
      return
    }
    if (_state.value.isHosting) return

    hostJob = scope.launch(Dispatchers.IO) {
      val server = runCatching {
        btAdapter.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)
      }.getOrElse { err ->
        _state.update {
          it.copy(isHosting = false, statusMessage = "Could not host Bluetooth: ${err.message}")
        }
        return@launch
      }
      serverSocket = server
      _state.update {
        it.copy(
          isHosting = true,
          statusMessage = "Waiting for Bluetooth sync from another phone...",
        )
      }

      while (isActive) {
        val socket = try {
          server.accept()
        } catch (_: Exception) {
          break
        }
        try {
          _state.update {
            it.copy(isSyncing = true, statusMessage = "Syncing via Bluetooth...")
          }
          val report = SyncProtocol.executeServerExchange(
            input = socket.inputStream,
            output = socket.outputStream,
            repository = repository,
            localDeviceName = Build.MODEL.ifBlank { "Android Phone" },
          )
          _state.update {
            it.copy(
              isSyncing = false,
              statusMessage =
                "Synced with ${report.peerDeviceName}: ${report.receivedMerge.summaryText()}",
            )
          }
        } catch (e: Exception) {
          _state.update {
            it.copy(isSyncing = false, statusMessage = "Bluetooth sync failed: ${e.message}")
          }
        } finally {
          runCatching { socket.close() }
        }
      }
    }
  }

  fun stopHosting() {
    hostJob?.cancel()
    hostJob = null
    runCatching { serverSocket?.close() }
    serverSocket = null
    _state.update { it.copy(isHosting = false, isSyncing = false) }
  }

  @SuppressLint("MissingPermission")
  fun startDiscovery() {
    refreshAdapterState()
    val btAdapter = adapter ?: return
    if (!btAdapter.isEnabled) {
      _state.update { it.copy(statusMessage = "Please turn on Bluetooth first.") }
      return
    }
    stopDiscovery()

    val receiver = object : BroadcastReceiver() {
      @Suppress("DEPRECATION")
      override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
          BluetoothDevice.ACTION_FOUND -> {
            val device: BluetoothDevice? =
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
              } else {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
              }
            if (device != null) {
              val peer = BluetoothPeerDevice(
                name = device.name ?: device.address,
                address = device.address,
                isPaired = device.bondState == BluetoothDevice.BOND_BONDED,
                device = device,
              )
              _state.update { current ->
                val updated = current.discoveredDevices
                  .filterNot { it.address == peer.address } + peer
                current.copy(discoveredDevices = updated)
              }
            }
          }
          BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
            _state.update { it.copy(isScanning = false) }
          }
        }
      }
    }

    val filter = IntentFilter().apply {
      addAction(BluetoothDevice.ACTION_FOUND)
      addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
    }
    discoveryReceiver = receiver
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
    } else {
      @Suppress("UnspecifiedRegisterReceiverFlag")
      context.registerReceiver(receiver, filter)
    }

    runCatching {
      if (btAdapter.isDiscovering) btAdapter.cancelDiscovery()
      btAdapter.startDiscovery()
      _state.update {
        it.copy(
          isScanning = true,
          discoveredDevices = emptyList(),
          statusMessage = "Scanning for nearby Bluetooth phones...",
        )
      }
    }.onFailure { err ->
      stopDiscovery()
      _state.update { it.copy(statusMessage = "Bluetooth scan error: ${err.message}") }
    }
  }

  @SuppressLint("MissingPermission")
  fun stopDiscovery() {
    runCatching { adapter?.cancelDiscovery() }
    discoveryReceiver?.let { receiver ->
      runCatching { context.unregisterReceiver(receiver) }
    }
    discoveryReceiver = null
    _state.update { it.copy(isScanning = false) }
  }

  @SuppressLint("MissingPermission")
  fun syncWithDevice(
    peer: BluetoothPeerDevice,
    syncScope: SyncScope,
    twoWay: Boolean,
    onResult: (Result<SyncExchangeReport>) -> Unit,
  ) {
    scope.launch {
      _state.update {
        it.copy(isSyncing = true, statusMessage = "Connecting to ${peer.name}...")
      }
      val result = withContext(Dispatchers.IO) {
        runCatching {
          runCatching { adapter?.cancelDiscovery() }
          peer.device.createRfcommSocketToServiceRecord(SERVICE_UUID).use { socket ->
            socket.connect()
            SyncProtocol.executeClientExchange(
              input = socket.inputStream,
              output = socket.outputStream,
              repository = repository,
              scope = syncScope,
              twoWay = twoWay,
              localDeviceName = Build.MODEL.ifBlank { "Android Phone" },
            )
          }
        }
      }
      result
        .onSuccess { report ->
          _state.update {
            it.copy(
              isSyncing = false,
              statusMessage =
                "Synced with ${report.peerDeviceName}: ${report.receivedMerge.summaryText()}",
            )
          }
        }
        .onFailure { err ->
          _state.update {
            it.copy(
              isSyncing = false,
              statusMessage =
                "Bluetooth sync failed: ${err.message}. Ensure the other phone is Waiting on Bluetooth.",
            )
          }
        }
      onResult(result)
    }
  }

  fun stopAll() {
    stopHosting()
    stopDiscovery()
  }

  companion object {
    const val SERVICE_NAME = "FMBThaliSync"
    val SERVICE_UUID: UUID = UUID.fromString("8f3b2c40-6f4a-4b11-9c7e-52a4c1d9e001")
  }
}
