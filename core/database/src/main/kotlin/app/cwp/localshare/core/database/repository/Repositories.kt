package app.cwp.localshare.core.database.repository

import app.cwp.localshare.core.common.model.ConnectionMethod
import app.cwp.localshare.core.common.model.DeviceInfo
import app.cwp.localshare.core.common.model.FileTransferProgress
import app.cwp.localshare.core.common.model.TransferDirection
import app.cwp.localshare.core.common.model.TransferSession
import app.cwp.localshare.core.common.model.TransferStatus
import app.cwp.localshare.core.database.dao.DeviceDao
import app.cwp.localshare.core.database.dao.TransferDao
import app.cwp.localshare.core.database.dao.TrustedDeviceDao
import app.cwp.localshare.core.database.entity.DeviceEntity
import app.cwp.localshare.core.database.entity.FileTransferEntity
import app.cwp.localshare.core.database.entity.TransferEntity
import app.cwp.localshare.core.database.entity.TrustedDeviceEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class TransferHistoryRecord(
    val transfer: TransferEntity,
    val files: List<FileTransferEntity>
)

@Singleton
class HistoryRepository @Inject constructor(
    private val transferDao: TransferDao
) {
    fun observeAllHistory(): Flow<List<TransferEntity>> = transferDao.observeAllTransfers()

    fun observeRecentTransfers(limit: Int = 6): Flow<List<TransferEntity>> =
        transferDao.observeRecentTransfers(limit)

    fun observeSentHistory(): Flow<List<TransferEntity>> =
        transferDao.observeTransfersByDirection(TransferDirection.SEND.name)

    fun observeReceivedHistory(): Flow<List<TransferEntity>> =
        transferDao.observeTransfersByDirection(TransferDirection.RECEIVE.name)

    fun observeFailedHistory(): Flow<List<TransferEntity>> =
        transferDao.observeTransfersByStatuses(listOf(TransferStatus.FAILED.name, TransferStatus.DECLINED.name))

    fun observeCancelledHistory(): Flow<List<TransferEntity>> =
        transferDao.observeTransfersByStatuses(listOf(TransferStatus.CANCELLED.name))

    fun observeFilesForTransfer(transferId: String): Flow<List<FileTransferEntity>> =
        transferDao.observeFilesForTransfer(transferId)

    suspend fun getTransferDetails(transferId: String): TransferHistoryRecord? {
        val transfer = transferDao.getTransferById(transferId) ?: return null
        val files = transferDao.getFilesForTransfer(transferId)
        return TransferHistoryRecord(transfer, files)
    }

    suspend fun saveSession(session: TransferSession, sourceUris: Map<String, String> = emptyMap()) {
        val entity = TransferEntity(
            transferId = session.transferId,
            direction = session.direction.name,
            peerDeviceId = session.peerDevice.deviceId,
            peerDeviceName = session.peerDevice.deviceName,
            peerDeviceModel = session.peerDevice.deviceModel,
            totalBytes = session.totalBytes,
            bytesTransferred = session.bytesTransferred,
            fileCount = session.files.size,
            status = session.status.name,
            connectionMethod = session.connectionMethod.name,
            folderRootName = session.folderRootName,
            errorMessage = session.errorMessage,
            createdAt = session.createdAt,
            completedAt = session.completedAt,
            avgSpeedBytesPerSec = session.speedBytesPerSec
        )
        val fileEntities = session.files.map { file ->
            FileTransferEntity(
                id = "${session.transferId}_${file.fileId}",
                transferId = session.transferId,
                fileName = file.fileName,
                relativePath = file.relativePath,
                mimeType = file.mimeType,
                totalBytes = file.totalBytes,
                bytesTransferred = file.bytesTransferred,
                status = file.status.name,
                sha256Expected = file.sha256Expected,
                sha256Actual = file.sha256Actual,
                sourceUri = sourceUris[file.fileId],
                destinationUri = file.destinationUri,
                errorMessage = file.errorMessage
            )
        }
        transferDao.upsertTransferWithFiles(entity, fileEntities)
    }

    /**
     * Deletes only the Room history entry; never deletes actual user files on disk.
     */
    suspend fun removeEntry(transferId: String) {
        transferDao.deleteTransferById(transferId)
    }

    suspend fun clearAllHistory() {
        transferDao.clearAllTransfers()
    }
}

@Singleton
class TrustedDeviceRepository @Inject constructor(
    private val trustedDeviceDao: TrustedDeviceDao,
    private val deviceDao: DeviceDao
) {
    fun observeTrustedDevices(): Flow<List<TrustedDeviceEntity>> =
        trustedDeviceDao.observeTrustedDevices()

    suspend fun isTrustedAndVerified(deviceId: String, publicKeyFingerprint: String): TrustedDeviceEntity? {
        if (publicKeyFingerprint.isBlank()) return null
        val byId = trustedDeviceDao.getByDeviceId(deviceId) ?: return null
        return if (byId.publicKeyFingerprint.equals(publicKeyFingerprint, ignoreCase = true)) byId else null
    }

    suspend fun trustDevice(
        device: DeviceInfo,
        publicKeyBase64: String,
        nickname: String = device.deviceName,
        autoAccept: Boolean = false
    ) {
        require(device.publicKeyFingerprint.isNotBlank()) {
            "Cannot trust a device without a verified cryptographic fingerprint"
        }
        val now = System.currentTimeMillis()
        trustedDeviceDao.upsertTrustedDevice(
            TrustedDeviceEntity(
                deviceId = device.deviceId,
                nickname = nickname.trim().ifBlank { device.deviceName },
                deviceModel = device.deviceModel,
                publicKeyBase64 = publicKeyBase64,
                publicKeyFingerprint = device.publicKeyFingerprint,
                autoAccept = autoAccept,
                addedAt = now,
                lastConnectedAt = now
            )
        )
    }

    suspend fun setAutoAccept(deviceId: String, autoAccept: Boolean) {
        trustedDeviceDao.setAutoAccept(deviceId, autoAccept)
    }

    suspend fun renameDevice(deviceId: String, nickname: String) {
        if (nickname.isNotBlank()) {
            trustedDeviceDao.renameTrustedDevice(deviceId, nickname.trim().take(48))
        }
    }

    suspend fun touchConnection(deviceId: String) {
        trustedDeviceDao.touchLastConnected(deviceId, System.currentTimeMillis())
    }

    suspend fun removeTrustedDevice(deviceId: String) {
        trustedDeviceDao.removeTrustedDevice(deviceId)
    }

    suspend fun recordSeenDevice(device: DeviceInfo) {
        deviceDao.upsertDevice(
            DeviceEntity(
                deviceId = device.deviceId,
                deviceName = device.deviceName,
                deviceModel = device.deviceModel,
                osVersion = device.osVersion,
                lastIpAddress = device.ipAddress,
                lastPort = device.port,
                publicKeyFingerprint = device.publicKeyFingerprint,
                connectionMethod = device.connectionMethod.name,
                lastSeenAt = System.currentTimeMillis()
            )
        )
    }
}
