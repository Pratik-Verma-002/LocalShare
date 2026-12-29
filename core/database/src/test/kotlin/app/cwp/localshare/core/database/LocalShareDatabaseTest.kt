package app.cwp.localshare.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cwp.localshare.core.common.model.ConnectionMethod
import app.cwp.localshare.core.common.model.DeviceInfo
import app.cwp.localshare.core.common.model.FileTransferProgress
import app.cwp.localshare.core.common.model.TransferDirection
import app.cwp.localshare.core.common.model.TransferSession
import app.cwp.localshare.core.common.model.TransferStatus
import app.cwp.localshare.core.database.repository.HistoryRepository
import app.cwp.localshare.core.database.repository.TrustedDeviceRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocalShareDatabaseTest {

    private lateinit var db: LocalShareDatabase
    private lateinit var historyRepo: HistoryRepository
    private lateinit var trustedRepo: TrustedDeviceRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, LocalShareDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        historyRepo = HistoryRepository(db.transferDao())
        trustedRepo = TrustedDeviceRepository(db.trustedDeviceDao(), db.deviceDao())
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `history persists transfers with files and deletes safely`() = runTest {
        val session = TransferSession(
            transferId = "tx-1",
            direction = TransferDirection.RECEIVE,
            peerDevice = DeviceInfo("peer-1", "Pixel 9", "Pixel", "15"),
            files = listOf(
                FileTransferProgress("f1", "photo.jpg", "photo.jpg", "image/jpeg", 2048L, 2048L, TransferStatus.COMPLETED)
            ),
            totalBytes = 2048L,
            bytesTransferred = 2048L,
            speedBytesPerSec = 1024L,
            etaSeconds = 0L,
            status = TransferStatus.COMPLETED,
            createdAt = 1000L,
            completedAt = 3000L,
            connectionMethod = ConnectionMethod.LAN_WIFI
        )
        historyRepo.saveSession(session)

        val all = historyRepo.observeAllHistory().first()
        assertEquals(1, all.size)
        val details = historyRepo.getTransferDetails("tx-1")
        assertNotNull(details)
        assertEquals(1, details?.files?.size)

        historyRepo.removeEntry("tx-1")
        assertTrue(historyRepo.observeAllHistory().first().isEmpty())
        assertNull(historyRepo.getTransferDetails("tx-1"))
    }

    @Test
    fun `trusted device verifies fingerprint match`() = runTest {
        val device = DeviceInfo(
            deviceId = "dev-1",
            deviceName = "Tablet",
            deviceModel = "Galaxy Tab",
            osVersion = "14",
            publicKeyFingerprint = "abc123fingerprint"
        )
        trustedRepo.trustDevice(device, "pubkey", "My Tablet", autoAccept = true)
        assertNotNull(trustedRepo.isTrustedAndVerified("dev-1", "abc123fingerprint"))
        assertNull(trustedRepo.isTrustedAndVerified("dev-1", "spoofed_fingerprint"))
    }
}
