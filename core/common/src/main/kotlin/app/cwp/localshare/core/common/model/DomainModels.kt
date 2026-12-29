package app.cwp.localshare.core.common.model

import kotlinx.serialization.Serializable

@Serializable
enum class ConnectionMethod {
    LAN_WIFI,
    WIFI_DIRECT,
    LOCAL_HOTSPOT,
    QR_PAIRING,
    NEARBY_CONNECTIONS
}

@Serializable
enum class TransferDirection {
    SEND,
    RECEIVE
}

@Serializable
enum class TransferStatus {
    PENDING_APPROVAL,
    QUEUED,
    CONNECTING,
    IN_PROGRESS,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED,
    CANCELLED,
    DECLINED
}

@Serializable
enum class ConflictPolicy {
    ASK,
    RENAME,
    SKIP,
    REPLACE
}

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Serializable
enum class IncomingRequestPolicy {
    ALWAYS_ASK,
    AUTO_ACCEPT_TRUSTED,
    REJECT_UNKNOWN
}

@Serializable
enum class FileCategory {
    PHOTOS,
    VIDEOS,
    MUSIC,
    APPS,
    DOCUMENTS,
    DOWNLOADS,
    ARCHIVES,
    ALL_FILES,
    FOLDERS,
    RECENT,
    RECEIVED,
    SENT
}

@Serializable
data class DeviceInfo(
    val deviceId: String,
    val deviceName: String,
    val deviceModel: String,
    val osVersion: String,
    val ipAddress: String? = null,
    val port: Int = 52890,
    val publicKeyFingerprint: String = "",
    val connectionMethod: ConnectionMethod = ConnectionMethod.LAN_WIFI,
    val isTrusted: Boolean = false,
    val autoAccept: Boolean = false,
    val isOnline: Boolean = true,
    val lastSeenTimestamp: Long = System.currentTimeMillis(),
    val endpointId: String? = null,
    val wifiDirectMac: String? = null
)

@Serializable
data class FileItem(
    val id: String,
    val name: String,
    val uriString: String,
    val path: String? = null,
    val relativePath: String = name,
    val sizeBytes: Long,
    val mimeType: String,
    val lastModified: Long,
    val isDirectory: Boolean = false,
    val childCount: Int = 0,
    val category: FileCategory = FileCategory.ALL_FILES,
    val sha256: String? = null,
    val packageName: String? = null,
    val versionName: String? = null,
    val versionCode: Long? = null,
    val isSplitApk: Boolean = false,
    val splitPaths: List<String> = emptyList()
)

@Serializable
data class FileTransferProgress(
    val fileId: String,
    val fileName: String,
    val relativePath: String,
    val mimeType: String,
    val totalBytes: Long,
    val bytesTransferred: Long,
    val status: TransferStatus,
    val sha256Expected: String? = null,
    val sha256Actual: String? = null,
    val destinationUri: String? = null,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes <= 0L) 0f else (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

@Serializable
data class TransferSession(
    val transferId: String,
    val direction: TransferDirection,
    val peerDevice: DeviceInfo,
    val files: List<FileTransferProgress>,
    val totalBytes: Long,
    val bytesTransferred: Long,
    val speedBytesPerSec: Long,
    val etaSeconds: Long,
    val status: TransferStatus,
    val createdAt: Long,
    val completedAt: Long? = null,
    val connectionMethod: ConnectionMethod = ConnectionMethod.LAN_WIFI,
    val folderRootName: String? = null,
    val errorMessage: String? = null,
    val canResume: Boolean = false
) {
    val progressFraction: Float
        get() = if (totalBytes <= 0L) 0f else (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
}

@Serializable
data class IncomingTransferRequest(
    val transferId: String,
    val sender: DeviceInfo,
    val files: List<FileItem>,
    val totalBytes: Long,
    val folderRootName: String? = null,
    val isTrustedDevice: Boolean = false,
    val receivedAt: Long = System.currentTimeMillis()
)

@Serializable
data class StorageInfo(
    val totalBytes: Long,
    val availableBytes: Long,
    val usedBytes: Long,
    val receivedBytes: Long = 0L
) {
    val usedFraction: Float
        get() = if (totalBytes <= 0L) 0f else (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

@Serializable
data class WifiDiagnosticsInfo(
    val isWifiEnabled: Boolean,
    val isWifiConnected: Boolean,
    val ssid: String?,
    val ipAddresses: List<String>,
    val linkSpeedMbps: Int,
    val frequencyMhz: Int,
    val isWifiP2pSupported: Boolean,
    val isLocalHotspotActive: Boolean,
    val isNsdAvailable: Boolean,
    val isPlayServicesNearbyAvailable: Boolean,
    val tlsServerRunning: Boolean,
    val tlsServerPort: Int,
    val webServerRunning: Boolean,
    val webServerUrl: String?
)
