package app.cwp.localshare.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import app.cwp.localshare.core.database.entity.AppSettingsEntity
import app.cwp.localshare.core.database.entity.DeviceEntity
import app.cwp.localshare.core.database.entity.FileTransferEntity
import app.cwp.localshare.core.database.entity.TransferEntity
import app.cwp.localshare.core.database.entity.TransferQueueEntity
import app.cwp.localshare.core.database.entity.TrustedDeviceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TransferDao {
    @Query("SELECT * FROM transfers ORDER BY createdAt DESC")
    fun observeAllTransfers(): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers WHERE direction = :direction ORDER BY createdAt DESC")
    fun observeTransfersByDirection(direction: String): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers WHERE status IN (:statuses) ORDER BY createdAt DESC")
    fun observeTransfersByStatuses(statuses: List<String>): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecentTransfers(limit: Int): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers WHERE transferId = :transferId")
    suspend fun getTransferById(transferId: String): TransferEntity?

    @Query("SELECT * FROM file_transfers WHERE transferId = :transferId")
    suspend fun getFilesForTransfer(transferId: String): List<FileTransferEntity>

    @Query("SELECT * FROM file_transfers WHERE transferId = :transferId")
    fun observeFilesForTransfer(transferId: String): Flow<List<FileTransferEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransfer(transfer: TransferEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFileTransfers(files: List<FileTransferEntity>)

    @Transaction
    suspend fun upsertTransferWithFiles(transfer: TransferEntity, files: List<FileTransferEntity>) {
        upsertTransfer(transfer)
        upsertFileTransfers(files)
    }

    @Query("DELETE FROM transfers WHERE transferId = :transferId")
    suspend fun deleteTransferById(transferId: String)

    @Query("DELETE FROM transfers")
    suspend fun clearAllTransfers()
}

@Dao
interface DeviceDao {
    @Query("SELECT * FROM devices ORDER BY lastSeenAt DESC")
    fun observeKnownDevices(): Flow<List<DeviceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevice(device: DeviceEntity)

    @Query("DELETE FROM devices WHERE deviceId = :deviceId")
    suspend fun deleteDevice(deviceId: String)
}

@Dao
interface TrustedDeviceDao {
    @Query("SELECT * FROM trusted_devices ORDER BY lastConnectedAt DESC")
    fun observeTrustedDevices(): Flow<List<TrustedDeviceEntity>>

    @Query("SELECT * FROM trusted_devices WHERE deviceId = :deviceId LIMIT 1")
    suspend fun getByDeviceId(deviceId: String): TrustedDeviceEntity?

    @Query("SELECT * FROM trusted_devices WHERE publicKeyFingerprint = :fingerprint LIMIT 1")
    suspend fun getByFingerprint(fingerprint: String): TrustedDeviceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrustedDevice(device: TrustedDeviceEntity)

    @Update
    suspend fun updateTrustedDevice(device: TrustedDeviceEntity)

    @Query("UPDATE trusted_devices SET autoAccept = :autoAccept WHERE deviceId = :deviceId")
    suspend fun setAutoAccept(deviceId: String, autoAccept: Boolean)

    @Query("UPDATE trusted_devices SET nickname = :nickname WHERE deviceId = :deviceId")
    suspend fun renameTrustedDevice(deviceId: String, nickname: String)

    @Query("UPDATE trusted_devices SET lastConnectedAt = :timestamp WHERE deviceId = :deviceId")
    suspend fun touchLastConnected(deviceId: String, timestamp: Long)

    @Query("DELETE FROM trusted_devices WHERE deviceId = :deviceId")
    suspend fun removeTrustedDevice(deviceId: String)
}

@Dao
interface TransferQueueDao {
    @Query("SELECT * FROM transfer_queue ORDER BY priority DESC, createdAt ASC")
    fun observeQueue(): Flow<List<TransferQueueEntity>>

    @Query("SELECT * FROM transfer_queue WHERE state IN ('QUEUED', 'PAUSED') ORDER BY priority DESC, createdAt ASC")
    suspend fun getPendingItems(): List<TransferQueueEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQueueItem(item: TransferQueueEntity)

    @Query("UPDATE transfer_queue SET state = :state, updatedAt = :updatedAt WHERE queueId = :queueId")
    suspend fun updateState(queueId: String, state: String, updatedAt: Long)

    @Query("DELETE FROM transfer_queue WHERE queueId = :queueId")
    suspend fun deleteQueueItem(queueId: String)

    @Query("DELETE FROM transfer_queue WHERE state = 'COMPLETED'")
    suspend fun clearCompleted()
}

@Dao
interface AppSettingsDao {
    @Query("SELECT * FROM app_settings")
    fun observeAll(): Flow<List<AppSettingsEntity>>

    @Query("SELECT * FROM app_settings WHERE `key` = :key LIMIT 1")
    suspend fun getValue(key: String): AppSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putValue(setting: AppSettingsEntity)

    @Query("DELETE FROM app_settings")
    suspend fun clearAll()
}
