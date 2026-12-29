package app.cwp.localshare.core.discovery

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import app.cwp.localshare.core.common.di.ApplicationScope
import app.cwp.localshare.core.common.di.IoDispatcher
import app.cwp.localshare.core.common.model.ConnectionMethod
import app.cwp.localshare.core.common.model.DeviceInfo
import app.cwp.localshare.core.datastore.UserPreferencesRepository
import app.cwp.localshare.core.network.NetworkDiagnosticsRepository
import app.cwp.localshare.core.permissions.PermissionGroup
import app.cwp.localshare.core.permissions.PermissionManager
import app.cwp.localshare.core.security.DeviceIdentityManager
import app.cwp.localshare.core.security.LocalTlsManager
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class LanBeaconPacket(
    val deviceId: String,
    val deviceName: String,
    val deviceModel: String,
    val osVersion: String,
    val tcpPort: Int,
    val certFingerprint: String,
    val publicKeyBase64: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

data class HotspotInfo(
    val isActive: Boolean = false,
    val ssid: String? = null,
    val passphrase: String? = null,
    val error: String? = null
)

data class DiscoveryState(
    val isDiscovering: Boolean = false,
    val isAdvertising: Boolean = false,
    val nearbyDevices: List<DeviceInfo> = emptyList(),
    val hotspotInfo: HotspotInfo = HotspotInfo(),
    val activeMethods: Set<ConnectionMethod> = emptySet(),
    val statusMessage: String? = null
)

@Singleton
class DiscoveryManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identityManager: DeviceIdentityManager,
    private val tlsManager: LocalTlsManager,
    private val preferencesRepository: UserPreferencesRepository,
    private val networkDiagnostics: NetworkDiagnosticsRepository,
    private val permissionManager: PermissionManager,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope private val appScope: CoroutineScope
) {
    private val _state = MutableStateFlow(DiscoveryState())
    val state: StateFlow<DiscoveryState> = _state.asStateFlow()

    private val discoveredMap = ConcurrentHashMap<String, DeviceInfo>()

    private val nsdManager: NsdManager? by lazy {
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    }
    private val wifiManager: WifiManager? by lazy {
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    }
    private val wifiP2pManager: WifiP2pManager? by lazy {
        context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    }

    private var p2pChannel: WifiP2pManager.Channel? = null
    private var p2pReceiverRegistered = false
    private var nsdRegListener: NsdManager.RegistrationListener? = null
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var beaconSendJob: Job? = null
    private var beaconListenJob: Job? = null
    private var pruneJob: Job? = null
    private var discoveryTimeoutJob: Job? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var hotspotReservation: WifiManager.LocalOnlyHotspotReservation? = null
    private var activeTcpPort: Int = 52890

    private val p2pReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (permissionManager.isGranted(PermissionGroup.DISCOVERY)) {
                        val channel = p2pChannel ?: return
                        wifiP2pManager?.requestPeers(channel) { peers ->
                            val now = System.currentTimeMillis()
                            peers.deviceList.forEach { p2pDev ->
                                val id = "p2p_${p2pDev.deviceAddress}"
                                upsertDevice(
                                    DeviceInfo(
                                        deviceId = id,
                                        deviceName = p2pDev.deviceName.ifBlank { "Wi-Fi Direct Device" },
                                        deviceModel = "Wi-Fi Direct",
                                        osVersion = "Android",
                                        ipAddress = null,
                                        port = activeTcpPort,
                                        connectionMethod = ConnectionMethod.WIFI_DIRECT,
                                        isOnline = p2pDev.status == WifiP2pDevice.AVAILABLE ||
                                            p2pDev.status == WifiP2pDevice.CONNECTED ||
                                            p2pDev.status == WifiP2pDevice.INVITED,
                                        lastSeenTimestamp = now,
                                        wifiDirectMac = p2pDev.deviceAddress
                                    )
                                )
                            }
                        }
                    }
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val channel = p2pChannel ?: return
                    wifiP2pManager?.requestConnectionInfo(channel) { info ->
                        val ownerIp = info?.groupOwnerAddress?.hostAddress
                        if (info?.groupFormed == true && !ownerIp.isNullOrBlank() && !info.isGroupOwner) {
                            upsertDevice(
                                DeviceInfo(
                                    deviceId = "p2p_owner_$ownerIp",
                                    deviceName = "Wi-Fi Direct Host",
                                    deviceModel = "Group Owner",
                                    osVersion = "Android",
                                    ipAddress = ownerIp,
                                    port = activeTcpPort,
                                    connectionMethod = ConnectionMethod.WIFI_DIRECT,
                                    lastSeenTimestamp = System.currentTimeMillis()
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    fun isPlayServicesNearbyAvailable(): Boolean = runCatching {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }.getOrDefault(false)

    fun startAdvertising(tcpPort: Int) {
        activeTcpPort = tcpPort
        if (_state.value.isAdvertising) return
        _state.update { it.copy(isAdvertising = true) }

        appScope.launch(ioDispatcher) {
            val prefs = preferencesRepository.preferences.first()
            if (!prefs.isDiscoverable) {
                _state.update { it.copy(statusMessage = "Device visibility is set to Hidden in Privacy settings") }
                return@launch
            }
            registerNsdService(prefs.deviceName, tcpPort)
            startBeaconBroadcaster(prefs.deviceName, tcpPort)
            if (prefs.preferredConnectionMethod == ConnectionMethod.NEARBY_CONNECTIONS && isPlayServicesNearbyAvailable()) {
                startNearbyAdvertising(prefs.deviceName)
            }
        }
    }

    fun stopAdvertising() {
        _state.update { it.copy(isAdvertising = false) }
        beaconSendJob?.cancel()
        beaconSendJob = null
        nsdRegListener?.let { listener -> runCatching { nsdManager?.unregisterService(listener) } }
        nsdRegListener = null
        if (isPlayServicesNearbyAvailable()) {
            runCatching { Nearby.getConnectionsClient(context).stopAdvertising() }
        }
    }

    fun startDiscovery(tcpPort: Int = 52890, timeoutMs: Long = 120_000L) {
        activeTcpPort = tcpPort
        _state.update { it.copy(isDiscovering = true, statusMessage = "Scanning local network...") }
        startNsdDiscovery()
        startBeaconListener()
        startPruneLoop()

        if (permissionManager.isGranted(PermissionGroup.DISCOVERY) && networkDiagnostics.isWifiP2pSupported()) {
            startWifiDirectDiscovery()
        }
        if (isPlayServicesNearbyAvailable()) {
            startNearbyDiscovery()
        }

        discoveryTimeoutJob?.cancel()
        discoveryTimeoutJob = appScope.launch {
            delay(timeoutMs)
            // Battery-conscious discovery timeout
            stopDiscovery(keepFoundDevices = true)
        }
    }

    fun stopDiscovery(keepFoundDevices: Boolean = true) {
        discoveryTimeoutJob?.cancel()
        discoveryTimeoutJob = null
        beaconListenJob?.cancel()
        beaconListenJob = null
        pruneJob?.cancel()
        pruneJob = null
        nsdDiscoveryListener?.let { listener -> runCatching { nsdManager?.stopServiceDiscovery(listener) } }
        nsdDiscoveryListener = null
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        if (p2pReceiverRegistered) {
            runCatching { context.unregisterReceiver(p2pReceiver) }
            p2pReceiverRegistered = false
        }
        if (isPlayServicesNearbyAvailable()) {
            runCatching { Nearby.getConnectionsClient(context).stopDiscovery() }
        }
        if (!keepFoundDevices) {
            discoveredMap.clear()
            _state.update { it.copy(nearbyDevices = emptyList()) }
        }
        _state.update { it.copy(isDiscovering = false, statusMessage = null) }
    }

    fun upsertManualOrQrDevice(device: DeviceInfo) {
        upsertDevice(device)
    }

    @SuppressLint("MissingPermission")
    fun connectWifiDirect(macAddress: String, onResult: (Result<Unit>) -> Unit) {
        val manager = wifiP2pManager
        val channel = p2pChannel ?: manager?.initialize(context, Looper.getMainLooper(), null).also { p2pChannel = it }
        if (manager == null || channel == null) {
            onResult(Result.failure(IllegalStateException("Wi-Fi Direct unavailable on this device")))
            return
        }
        if (!permissionManager.isGranted(PermissionGroup.DISCOVERY)) {
            onResult(Result.failure(SecurityException("Discovery permission required for Wi-Fi Direct")))
            return
        }
        val config = WifiP2pConfig().apply { deviceAddress = macAddress }
        manager.connect(channel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() = onResult(Result.success(Unit))
            override fun onFailure(reason: Int) = onResult(Result.failure(IllegalStateException("Wi-Fi Direct connect failed ($reason)")))
        })
    }

    @SuppressLint("MissingPermission")
    fun startLocalHotspot() {
        val wm = wifiManager ?: return
        if (!permissionManager.isGranted(PermissionGroup.DISCOVERY)) {
            _state.update { it.copy(hotspotInfo = HotspotInfo(error = "Location / Nearby Wi-Fi permission required for Local Hotspot")) }
            return
        }
        runCatching {
            wm.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation?) {
                    hotspotReservation = reservation
                    val config = reservation?.softApConfiguration
                    val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        config?.wifiSsid?.toString()
                    } else {
                        @Suppress("DEPRECATION")
                        reservation?.wifiConfiguration?.SSID
                    }
                    val pass = config?.passphrase ?: run {
                        @Suppress("DEPRECATION")
                        reservation?.wifiConfiguration?.preSharedKey
                    }
                    _state.update {
                        it.copy(
                            hotspotInfo = HotspotInfo(isActive = true, ssid = ssid, passphrase = pass),
                            activeMethods = it.activeMethods + ConnectionMethod.LOCAL_HOTSPOT
                        )
                    }
                }

                override fun onFailed(reason: Int) {
                    _state.update {
                        it.copy(hotspotInfo = HotspotInfo(isActive = false, error = "Hotspot failed (code $reason)"))
                    }
                }

                override fun onStopped() {
                    hotspotReservation = null
                    _state.update {
                        it.copy(
                            hotspotInfo = HotspotInfo(isActive = false),
                            activeMethods = it.activeMethods - ConnectionMethod.LOCAL_HOTSPOT
                        )
                    }
                }
            }, Handler(Looper.getMainLooper()))
        }.onFailure { err ->
            _state.update { it.copy(hotspotInfo = HotspotInfo(error = err.message)) }
        }
    }

    fun stopLocalHotspot() {
        runCatching { hotspotReservation?.close() }
        hotspotReservation = null
        _state.update {
            it.copy(
                hotspotInfo = HotspotInfo(isActive = false),
                activeMethods = it.activeMethods - ConnectionMethod.LOCAL_HOTSPOT
            )
        }
    }

    private fun registerNsdService(deviceName: String, port: Int) {
        val manager = nsdManager ?: return
        val info = NsdServiceInfo().apply {
            serviceName = "LocalShare-${deviceName.take(20)}"
            serviceType = NSD_SERVICE_TYPE
            setPort(port)
            setAttribute("id", identityManager.getDeviceId())
            setAttribute("name", deviceName.take(32))
            setAttribute("model", "${Build.MANUFACTURER} ${Build.MODEL}".take(32))
            setAttribute("fp", tlsManager.getCertificateFingerprint().take(32))
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                _state.update { it.copy(activeMethods = it.activeMethods + ConnectionMethod.LAN_WIFI) }
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        nsdRegListener = listener
        runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun startNsdDiscovery() {
        val manager = nsdManager ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _state.update { it.copy(activeMethods = it.activeMethods + ConnectionMethod.LAN_WIFI) }
            }
            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceType.contains("localshare", ignoreCase = true)) {
                    @Suppress("DEPRECATION")
                    runCatching {
                        manager.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                            override fun onServiceResolved(resolved: NsdServiceInfo) {
                                val id = resolved.attributes["id"]?.decodeToString() ?: resolved.serviceName
                                if (id == identityManager.getDeviceId()) return
                                val ip = resolved.host?.hostAddress ?: return
                                val name = resolved.attributes["name"]?.decodeToString() ?: resolved.serviceName
                                val model = resolved.attributes["model"]?.decodeToString() ?: "Android"
                                val fp = resolved.attributes["fp"]?.decodeToString() ?: ""
                                upsertDevice(
                                    DeviceInfo(
                                        deviceId = id,
                                        deviceName = name,
                                        deviceModel = model,
                                        osVersion = "Android",
                                        ipAddress = ip,
                                        port = resolved.port,
                                        publicKeyFingerprint = fp,
                                        connectionMethod = ConnectionMethod.LAN_WIFI,
                                        lastSeenTimestamp = System.currentTimeMillis()
                                    )
                                )
                            }
                        })
                    }
                }
            }
            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        nsdDiscoveryListener = listener
        runCatching { manager.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun startBeaconBroadcaster(deviceName: String, tcpPort: Int) {
        beaconSendJob?.cancel()
        beaconSendJob = appScope.launch(ioDispatcher) {
            val socket = runCatching { DatagramSocket().apply { broadcast = true } }.getOrNull() ?: return@launch
            socket.use { sock ->
                while (isActive) {
                    runCatching {
                        val packetModel = LanBeaconPacket(
                            deviceId = identityManager.getDeviceId(),
                            deviceName = deviceName,
                            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                            osVersion = "Android ${Build.VERSION.RELEASE}",
                            tcpPort = tcpPort,
                            certFingerprint = tlsManager.getCertificateFingerprint(),
                            publicKeyBase64 = identityManager.getPublicKeyBase64()
                        )
                        val bytes = json.encodeToString(packetModel).toByteArray(Charsets.UTF_8)
                        val mcastAddr = InetAddress.getByName(MULTICAST_GROUP)
                        sock.send(DatagramPacket(bytes, bytes.size, mcastAddr, UDP_BEACON_PORT))
                        val bcastAddr = InetAddress.getByName("255.255.255.255")
                        sock.send(DatagramPacket(bytes, bytes.size, bcastAddr, UDP_BEACON_PORT))
                    }
                    delay(2500L)
                }
            }
        }
    }

    private fun startBeaconListener() {
        beaconListenJob?.cancel()
        beaconListenJob = appScope.launch(ioDispatcher) {
            runCatching {
                multicastLock = wifiManager?.createMulticastLock("LocalShareBeacon")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
            val mSocket = runCatching {
                MulticastSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(UDP_BEACON_PORT))
                    joinGroup(InetAddress.getByName(MULTICAST_GROUP))
                    soTimeout = 3000
                }
            }.getOrNull() ?: return@launch

            mSocket.use { sock ->
                val buffer = ByteArray(4096)
                while (isActive) {
                    val pkt = DatagramPacket(buffer, buffer.size)
                    val ok = runCatching { sock.receive(pkt) }.isSuccess
                    if (!ok) continue
                    val senderIp = pkt.address?.hostAddress ?: continue
                    val payload = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    val decoded = runCatching { json.decodeFromString<LanBeaconPacket>(payload) }.getOrNull() ?: continue
                    if (decoded.deviceId == identityManager.getDeviceId()) continue
                    upsertDevice(
                        DeviceInfo(
                            deviceId = decoded.deviceId,
                            deviceName = decoded.deviceName,
                            deviceModel = decoded.deviceModel,
                            osVersion = decoded.osVersion,
                            ipAddress = senderIp,
                            port = decoded.tcpPort,
                            publicKeyFingerprint = decoded.certFingerprint,
                            connectionMethod = if (_state.value.hotspotInfo.isActive) ConnectionMethod.LOCAL_HOTSPOT else ConnectionMethod.LAN_WIFI,
                            lastSeenTimestamp = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startWifiDirectDiscovery() {
        val manager = wifiP2pManager ?: return
        val channel = p2pChannel ?: manager.initialize(context, Looper.getMainLooper(), null).also { p2pChannel = it }
        if (channel == null) return
        if (!p2pReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(p2pReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                context.registerReceiver(p2pReceiver, filter)
            }
            p2pReceiverRegistered = true
        }
        manager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _state.update { it.copy(activeMethods = it.activeMethods + ConnectionMethod.WIFI_DIRECT) }
            }
            override fun onFailure(reason: Int) = Unit
        })
    }

    private fun startNearbyAdvertising(deviceName: String) {
        runCatching {
            val client = Nearby.getConnectionsClient(context)
            val options = AdvertisingOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build()
            client.startAdvertising(
                deviceName,
                NEARBY_SERVICE_ID,
                object : ConnectionLifecycleCallback() {
                    override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) = Unit
                    override fun onConnectionResult(endpointId: String, result: ConnectionResolution) = Unit
                    override fun onDisconnected(endpointId: String) = Unit
                },
                options
            )
        }
    }

    private fun startNearbyDiscovery() {
        runCatching {
            val client = Nearby.getConnectionsClient(context)
            val options = DiscoveryOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build()
            client.startDiscovery(
                NEARBY_SERVICE_ID,
                object : EndpointDiscoveryCallback() {
                    override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                        upsertDevice(
                            DeviceInfo(
                                deviceId = "nearby_$endpointId",
                                deviceName = info.endpointName,
                                deviceModel = "Nearby Peer",
                                osVersion = "Android",
                                endpointId = endpointId,
                                connectionMethod = ConnectionMethod.NEARBY_CONNECTIONS,
                                lastSeenTimestamp = System.currentTimeMillis()
                            )
                        )
                    }
                    override fun onEndpointLost(endpointId: String) {
                        discoveredMap.remove("nearby_$endpointId")
                        publishDevices()
                    }
                },
                options
            ).addOnSuccessListener {
                _state.update { it.copy(activeMethods = it.activeMethods + ConnectionMethod.NEARBY_CONNECTIONS) }
            }
        }
    }

    private fun startPruneLoop() {
        pruneJob?.cancel()
        pruneJob = appScope.launch(ioDispatcher) {
            while (isActive) {
                delay(5000L)
                val cutoff = System.currentTimeMillis() - 18_000L
                val removed = discoveredMap.entries.removeIf { it.value.lastSeenTimestamp < cutoff }
                if (removed) publishDevices()
            }
        }
    }

    private fun upsertDevice(device: DeviceInfo) {
        val existing = discoveredMap[device.deviceId]
        val merged = if (existing != null) {
            existing.copy(
                deviceName = device.deviceName,
                ipAddress = device.ipAddress ?: existing.ipAddress,
                port = if (device.port > 0) device.port else existing.port,
                publicKeyFingerprint = device.publicKeyFingerprint.ifBlank { existing.publicKeyFingerprint },
                lastSeenTimestamp = device.lastSeenTimestamp,
                isOnline = true
            )
        } else device
        discoveredMap[device.deviceId] = merged
        publishDevices()
    }

    private fun publishDevices() {
        _state.update { it.copy(nearbyDevices = discoveredMap.values.sortedByDescending { d -> d.lastSeenTimestamp }) }
    }

    companion object {
        const val NSD_SERVICE_TYPE = "_localshare._tcp."
        const val NEARBY_SERVICE_ID = "app.cwp.localshare.nearby"
        const val MULTICAST_GROUP = "239.255.77.77"
        const val UDP_BEACON_PORT = 52891
    }
}
