package com.fmb.thali.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.fmb.thali.data.TiffinRepository
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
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

data class WifiDiscoveredPeer(
  val serviceName: String,
  val host: String,
  val port: Int,
)

data class WifiSyncUiState(
  val isHosting: Boolean = false,
  val isDiscovering: Boolean = false,
  val isSyncing: Boolean = false,
  val localIpAddress: String = "",
  val hostingPort: Int? = null,
  val discoveredPeers: List<WifiDiscoveredPeer> = emptyList(),
  val statusMessage: String = "",
)

class WifiSyncManager(
  private val context: Context,
  private val repository: TiffinRepository,
  private val scope: CoroutineScope,
) {
  private val nsdManager: NsdManager? =
    context.getSystemService(Context.NSD_SERVICE) as? NsdManager
  private val wifiManager: WifiManager? =
    context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

  private val _state = MutableStateFlow(
    WifiSyncUiState(localIpAddress = resolveLocalIpv4Address().orEmpty())
  )
  val state: StateFlow<WifiSyncUiState> = _state.asStateFlow()

  private var serverSocket: ServerSocket? = null
  private var hostJob: Job? = null
  private var registrationListener: NsdManager.RegistrationListener? = null
  private var discoveryListener: NsdManager.DiscoveryListener? = null
  private var multicastLock: WifiManager.MulticastLock? = null
  private var ownServiceName: String? = null

  fun refreshLocalIp() {
    _state.update { it.copy(localIpAddress = resolveLocalIpv4Address().orEmpty()) }
  }

  fun startHosting() {
    if (_state.value.isHosting) return
    stopDiscovery()
    refreshLocalIp()

    hostJob = scope.launch(Dispatchers.IO) {
      val server = runCatching { ServerSocket(0) }.getOrElse { err ->
        _state.update {
          it.copy(isHosting = false, statusMessage = "Could not start Wi-Fi host: ${err.message}")
        }
        return@launch
      }
      serverSocket = server
      val localPort = server.localPort
      val ip = resolveLocalIpv4Address().orEmpty()

      acquireMulticastLock()
      registerNsdService(localPort)

      _state.update {
        it.copy(
          isHosting = true,
          localIpAddress = ip,
          hostingPort = localPort,
          statusMessage = if (ip.isNotBlank()) {
            "Waiting on Wi-Fi ($ip:$localPort)..."
          } else {
            "Waiting on Wi-Fi port $localPort (connect both phones to same Wi-Fi or hotspot)..."
          },
        )
      }

      while (isActive && !server.isClosed) {
        val client = try {
          server.accept()
        } catch (_: Exception) {
          break
        }
        try {
          _state.update { it.copy(isSyncing = true, statusMessage = "Syncing with nearby phone...") }
          client.soTimeout = 30_000
          val report = SyncProtocol.executeServerExchange(
            input = client.getInputStream(),
            output = client.getOutputStream(),
            repository = repository,
            localDeviceName = deviceDisplayName(),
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
            it.copy(isSyncing = false, statusMessage = "Wi-Fi sync failed: ${e.message}")
          }
        } finally {
          runCatching { client.close() }
        }
      }
    }
  }

  fun stopHosting() {
    hostJob?.cancel()
    hostJob = null
    runCatching { serverSocket?.close() }
    serverSocket = null
    registrationListener?.let { listener ->
      runCatching { nsdManager?.unregisterService(listener) }
    }
    registrationListener = null
    ownServiceName = null
    releaseMulticastLockIfIdle()
    _state.update { it.copy(isHosting = false, hostingPort = null, isSyncing = false) }
  }

  fun startDiscovery() {
    if (_state.value.isDiscovering) return
    val manager = nsdManager ?: run {
      _state.update { it.copy(statusMessage = "NSD Wi-Fi discovery unavailable on this device.") }
      return
    }
    refreshLocalIp()
    acquireMulticastLock()

    val listener = object : NsdManager.DiscoveryListener {
      override fun onDiscoveryStarted(regType: String) {
        _state.update {
          it.copy(
            isDiscovering = true,
            discoveredPeers = emptyList(),
            statusMessage = "Scanning Wi-Fi for nearby FMB Thali phones...",
          )
        }
      }

      override fun onServiceFound(service: NsdServiceInfo) {
        if (!service.serviceType.contains("_fmbthali")) return
        if (service.serviceName == ownServiceName) return
        resolvePeerService(manager, service)
      }

      override fun onServiceLost(service: NsdServiceInfo) {
        _state.update { current ->
          current.copy(
            discoveredPeers = current.discoveredPeers.filterNot {
              it.serviceName == service.serviceName
            }
          )
        }
      }

      override fun onDiscoveryStopped(serviceType: String) {
        _state.update { it.copy(isDiscovering = false) }
      }

      override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
        runCatching { manager.stopServiceDiscovery(this) }
        _state.update {
          it.copy(
            isDiscovering = false,
            statusMessage = "Wi-Fi scan error ($errorCode). You can enter IP & Port manually.",
          )
        }
      }

      override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
        runCatching { manager.stopServiceDiscovery(this) }
        _state.update { it.copy(isDiscovering = false) }
      }
    }

    discoveryListener = listener
    runCatching {
      manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
    }.onFailure { err ->
      discoveryListener = null
      _state.update {
        it.copy(
          isDiscovering = false,
          statusMessage = "Could not start Wi-Fi scan: ${err.message}",
        )
      }
    }
  }

  @Suppress("DEPRECATION")
  private fun resolvePeerService(manager: NsdManager, service: NsdServiceInfo) {
    manager.resolveService(
      service,
      object : NsdManager.ResolveListener {
        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit

        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
          val hostAddress = serviceInfo.host?.hostAddress ?: return
          val peer = WifiDiscoveredPeer(
            serviceName = serviceInfo.serviceName,
            host = hostAddress,
            port = serviceInfo.port,
          )
          _state.update { current ->
            val updated = current.discoveredPeers
              .filterNot { it.serviceName == peer.serviceName } + peer
            current.copy(discoveredPeers = updated)
          }
        }
      },
    )
  }

  fun stopDiscovery() {
    discoveryListener?.let { listener ->
      runCatching { nsdManager?.stopServiceDiscovery(listener) }
    }
    discoveryListener = null
    releaseMulticastLockIfIdle()
    _state.update { it.copy(isDiscovering = false) }
  }

  fun syncWithHost(
    host: String,
    port: Int,
    syncScope: SyncScope,
    twoWay: Boolean,
    onResult: (Result<SyncExchangeReport>) -> Unit,
  ) {
    val cleanHost = host.trim()
    if (cleanHost.isEmpty() || port !in 1..65535) {
      onResult(Result.failure(IllegalArgumentException("Enter a valid Wi-Fi IP and port.")))
      return
    }
    scope.launch {
      _state.update { it.copy(isSyncing = true, statusMessage = "Connecting to $cleanHost:$port...") }
      val result = withContext(Dispatchers.IO) {
        runCatching {
          Socket().use { socket ->
            socket.connect(InetSocketAddress(cleanHost, port), 10_000)
            socket.soTimeout = 30_000
            SyncProtocol.executeClientExchange(
              input = socket.getInputStream(),
              output = socket.getOutputStream(),
              repository = repository,
              scope = syncScope,
              twoWay = twoWay,
              localDeviceName = deviceDisplayName(),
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
              statusMessage = "Wi-Fi connection failed: ${err.message}",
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

  private fun registerNsdService(port: Int) {
    val manager = nsdManager ?: return
    val desiredName = "FMB-Thali-${Build.MODEL.replace(" ", "-")}"
    val serviceInfo = NsdServiceInfo().apply {
      serviceName = desiredName
      serviceType = SERVICE_TYPE
      setPort(port)
    }
    val registered = AtomicBoolean(false)
    val listener = object : NsdManager.RegistrationListener {
      override fun onServiceRegistered(info: NsdServiceInfo) {
        ownServiceName = info.serviceName
        registered.set(true)
      }

      override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
      override fun onServiceUnregistered(arg0: NsdServiceInfo) = Unit
      override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
    }
    registrationListener = listener
    runCatching {
      manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
    }
  }

  private fun acquireMulticastLock() {
    if (multicastLock?.isHeld == true) return
    runCatching {
      multicastLock = wifiManager?.createMulticastLock("FmbThaliWifiSync")?.apply {
        setReferenceCounted(false)
        acquire()
      }
    }
  }

  private fun releaseMulticastLockIfIdle() {
    if (_state.value.isHosting || _state.value.isDiscovering) return
    runCatching {
      if (multicastLock?.isHeld == true) multicastLock?.release()
    }
    multicastLock = null
  }

  private fun resolveLocalIpv4Address(): String? {
    return runCatching {
      val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
      val candidates = mutableListOf<String>()
      while (interfaces.hasMoreElements()) {
        val ni = interfaces.nextElement()
        if (!ni.isUp || ni.isLoopback) continue
        val addrs = ni.inetAddresses
        while (addrs.hasMoreElements()) {
          val addr = addrs.nextElement()
          if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
            val host = addr.hostAddress ?: continue
            if (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")) {
              return@runCatching host
            }
            candidates.add(host)
          }
        }
      }
      candidates.firstOrNull()
    }.getOrNull()
  }

  private fun deviceDisplayName(): String = Build.MODEL.ifBlank { "Android Phone" }

  companion object {
    const val SERVICE_TYPE = "_fmbthali._tcp."
  }
}
