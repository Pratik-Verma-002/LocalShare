package app.cwp.localshare.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "transfers")
data class TransferEntity(
    @PrimaryKey val transferId: String,
    val direction: String,
    val peerDeviceId: String,
    val peerDeviceName: String,
    val peerDeviceModel: String,
    val totalBytes: Long,
    val bytesTransferred: Long,
    val fileCount: Int,
    val status: String,
    val connectionMethod: String,
    val folderRootName: String? = null,
    val errorMessage: String? = null,
    val createdAt: Long,
    val completedAt: Long? = null,
    val avgSpeedBytesPerSec: Long = 0L
)

@Entity(
    tableName = "file_transfers",
    foreignKeys = [
        ForeignKey(
            entity = TransferEntity::class,
            parentColumns = ["transferId"],
            childColumns = ["transferId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("transferId")]
)
data class FileTransferEntity(
    @PrimaryKey val id: String,
    val transferId: String,
    val fileName: String,
    val relativePath: String,
    val mimeType: String,
    val totalBytes: Long,
    val bytesTransferred: Long,
    val status: String,
    val sha256Expected: String? = null,
    val sha256Actual: String? = null,
    val sourceUri: String? = null,
    val destinationUri: String? = null,
    val errorMessage: String? = null
)

@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val deviceId: String,
    val deviceName: String,
    val deviceModel: String,
    val osVersion: String,
    val lastIpAddress: String? = null,
    val lastPort: Int = 52890,
    val publicKeyFingerprint: String,
    val connectionMethod: String,
    val lastSeenAt: Long
)

@Entity(tableName = "trusted_devices")
data class TrustedDeviceEntity(
    @PrimaryKey val deviceId: String,
    val nickname: String,
    val deviceModel: String,
    val publicKeyBase64: String,
    val publicKeyFingerprint: String,
    val autoAccept: Boolean = false,
    val addedAt: Long,
    val lastConnectedAt: Long
)

@Entity(tableName = "transfer_queue")
data class TransferQueueEntity(
    @PrimaryKey val queueId: String,
    val transferId: String,
    val targetDeviceId: String,
    val targetIp: String?,
    val targetPort: Int,
    val payloadJson: String,
    val priority: Int = 0,
    val state: String,
    val retryCount: Int = 0,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val key: String,
    val value: String,
    val updatedAt: Long
)
