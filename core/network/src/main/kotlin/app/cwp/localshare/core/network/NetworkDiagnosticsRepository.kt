package app.cwp.localshare.core.network

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import app.cwp.localshare.core.common.model.WifiDiagnosticsInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.Inet4Address
import java.net.NetworkInterface
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetworkDiagnosticsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val wifiManager: WifiManager? by lazy {
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    }
    private val connectivityManager: ConnectivityManager? by lazy {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }

    fun getLocalIpv4Addresses(): List<String> {
        val result = mutableListOf<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                for (addr in intf.inetAddresses) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        addr.hostAddress?.let { result.add(it) }
                    }
                }
            }
        }
        return result.distinct()
    }

    fun getPreferredLocalIp(): String? =
        getLocalIpv4Addresses().firstOrNull { ip ->
            ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")
        } ?: getLocalIpv4Addresses().firstOrNull()

    fun isWifiConnected(): Boolean {
        val cm = connectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun isWifiP2pSupported(): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)

    @Suppress("DEPRECATION")
    fun collectDiagnostics(
        isLocalHotspotActive: Boolean,
        isPlayServicesNearbyAvailable: Boolean,
        tlsServerRunning: Boolean,
        tlsServerPort: Int,
        webServerRunning: Boolean,
        webServerUrl: String?
    ): WifiDiagnosticsInfo {
        val wm = wifiManager
        val isWifiEnabled = wm?.isWifiEnabled == true
        val connInfo = wm?.connectionInfo
        val ssid = connInfo?.ssid?.trim('"')?.takeIf { it != "<unknown ssid>" && it.isNotBlank() }
        val linkSpeed = connInfo?.linkSpeed ?: -1
        val freq = connInfo?.frequency ?: -1
        return WifiDiagnosticsInfo(
            isWifiEnabled = isWifiEnabled,
            isWifiConnected = isWifiConnected(),
            ssid = ssid,
            ipAddresses = getLocalIpv4Addresses(),
            linkSpeedMbps = linkSpeed,
            frequencyMhz = freq,
            isWifiP2pSupported = isWifiP2pSupported(),
            isLocalHotspotActive = isLocalHotspotActive,
            isNsdAvailable = true,
            isPlayServicesNearbyAvailable = isPlayServicesNearbyAvailable,
            tlsServerRunning = tlsServerRunning,
            tlsServerPort = tlsServerPort,
            webServerRunning = webServerRunning,
            webServerUrl = webServerUrl
        )
    }

    fun exportDiagnosticsText(info: WifiDiagnosticsInfo): String = buildString {
        appendLine("LocalShare Network & Engine Diagnostics (by CWP)")
        appendLine("Generated At: ${java.util.Date()}")
        appendLine("Android API: ${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE})")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Wi-Fi Enabled: ${info.isWifiEnabled}")
        appendLine("Wi-Fi Connected: ${info.isWifiConnected}")
        appendLine("SSID: ${info.ssid ?: "Unavailable / Permission not granted"}")
        appendLine("Local IPv4 Addresses: ${info.ipAddresses.joinToString().ifBlank { "None" }}")
        appendLine("Link Speed: ${if (info.linkSpeedMbps > 0) "${info.linkSpeedMbps} Mbps" else "Unknown"}")
        appendLine("Frequency: ${if (info.frequencyMhz > 0) "${info.frequencyMhz} MHz" else "Unknown"}")
        appendLine("Wi-Fi Direct Supported: ${info.isWifiP2pSupported}")
        appendLine("Local-Only Hotspot Active: ${info.isLocalHotspotActive}")
        appendLine("Play Services Nearby Available: ${info.isPlayServicesNearbyAvailable}")
        appendLine("TLS Transfer Server: ${if (info.tlsServerRunning) "Listening on port ${info.tlsServerPort}" else "Stopped"}")
        appendLine("Web Local Sharing Server: ${info.webServerUrl ?: "Stopped"}")
    }
}
