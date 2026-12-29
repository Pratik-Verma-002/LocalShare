package app.cwp.localshare.core.transfer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cwp.localshare.core.common.model.ConnectionMethod
import app.cwp.localshare.core.common.model.DeviceInfo
import app.cwp.localshare.core.common.model.FileItem
import app.cwp.localshare.core.common.model.IncomingRequestPolicy
import app.cwp.localshare.core.common.model.TransferStatus
import app.cwp.localshare.core.common.util.Sha256Utils
import app.cwp.localshare.core.database.LocalShareDatabase
import app.cwp.localshare.core.database.repository.HistoryRepository
import app.cwp.localshare.core.database.repository.TrustedDeviceRepository
import app.cwp.localshare.core.datastore.UserPreferencesRepository
import app.cwp.localshare.core.files.FileRepository
import app.cwp.localshare.core.notifications.LocalShareNotificationManager
import app.cwp.localshare.core.security.DeviceIdentityManager
import app.cwp.localshare.core.security.LocalTlsManager
import app.cwp.localshare.core.security.RateLimiter
import app.cwp.localshare.core.security.SessionTokenManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
class TransferEngineIntegrationTest {

    private lateinit var context: Context
    private lateinit var db: LocalShareDatabase
    private lateinit var tempWorkDir: File
    private lateinit var engine: TransferEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, LocalShareDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempWorkDir = createTempDirectory("ls_e2e").toFile()

        val identity = DeviceIdentityManager(context)
        val tls = LocalTlsManager(identity)
        val tokens = SessionTokenManager()
        val rateLimiter = RateLimiter()
        val fileRepo = FileRepository(context, Dispatchers.IO)
        val historyRepo = HistoryRepository(db.transferDao())
        val trustedRepo = TrustedDeviceRepository(db.trustedDeviceDao(), db.deviceDao())
        val prefsRepo = UserPreferencesRepository(context)
        val notif = LocalShareNotificationManager(context)
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        runBlocking {
            prefsRepo.setIncomingRequestPolicy(IncomingRequestPolicy.ALWAYS_ASK)
        }
        org.robolectric.shadows.ShadowStatFs.registerStats(
            context.filesDir.absolutePath,
            1024 * 1024,
            512 * 1024,
            512 * 1024
        )
        org.robolectric.shadows.ShadowStatFs.registerStats(
            (context.getExternalFilesDir(null) ?: context.filesDir).absolutePath,
            1024 * 1024,
            512 * 1024,
            512 * 1024
        )

        engine = TransferEngine(
            context = context,
            identityManager = identity,
            tlsManager = tls,
            tokenManager = tokens,
            rateLimiter = rateLimiter,
            fileRepository = fileRepo,
            historyRepository = historyRepo,
            trustedDeviceRepository = trustedRepo,
            preferencesRepository = prefsRepo,
            notificationManager = notif,
            json = json,
            ioDispatcher = Dispatchers.IO,
            appScope = scope
        )
    }

    @After
    fun tearDown() {
        engine.stopReceiverServer()
        db.close()
        tempWorkDir.deleteRecursively()
    }

    @Test
    fun `end to end loopback TLS transfer sends folder files and verifies SHA256`() = runBlocking {
        val port = engine.startReceiverServer(0)
        assertTrue(port > 0)

        val src1 = File(tempWorkDir, "hello.txt").apply { writeText("Hello LocalShare by CWP!") }
        val src2 = File(tempWorkDir, "data.bin").apply { writeBytes(ByteArray(128 * 1024) { (it % 251).toByte() }) }

        val items = listOf(
            FileItem(
                id = "f1",
                name = "hello.txt",
                uriString = android.net.Uri.fromFile(src1).toString(),
                path = src1.absolutePath,
                relativePath = "TripFolder/hello.txt",
                sizeBytes = src1.length(),
                mimeType = "text/plain",
                lastModified = src1.lastModified()
            ),
            FileItem(
                id = "f2",
                name = "data.bin",
                uriString = android.net.Uri.fromFile(src2).toString(),
                path = src2.absolutePath,
                relativePath = "TripFolder/Sub/data.bin",
                sizeBytes = src2.length(),
                mimeType = "application/octet-stream",
                lastModified = src2.lastModified()
            )
        )

        val target = DeviceInfo(
            deviceId = "self-loopback",
            deviceName = "Loopback Receiver",
            deviceModel = "Test",
            osVersion = "14",
            ipAddress = "127.0.0.1",
            port = port,
            connectionMethod = ConnectionMethod.LAN_WIFI
        )

        val ids = engine.sendFilesToDevices(listOf(target), items, folderRootName = "TripFolder")
        assertEquals(1, ids.size)

        // Wait for incoming approval request and accept it
        var approved = false
        for (i in 0 until 40) {
            val req = engine.incomingRequests.value.firstOrNull()
            if (req != null) {
                engine.respondToIncomingRequest(req.transferId, accepted = true)
                approved = true
                break
            }
            delay(100)
        }
        val errDetail = engine.sessions.value.joinToString { "${it.status}:${it.errorMessage}" } + " | srv=${engine.lastServerError.value}"
        assertTrue("Incoming request was not surfaced for explicit consent ($errDetail)", approved)

        // Wait for transfer completion
        var completed = false
        for (i in 0 until 60) {
            val sessions = engine.sessions.value
            val sendDone = sessions.any { it.transferId == ids.first() && it.status == TransferStatus.COMPLETED }
            if (sendDone) {
                completed = true
                break
            }
            delay(100)
        }
        assertTrue("Loopback TLS transfer did not complete with SHA-256 verification", completed)

        val receivedDir = FileRepository(context, Dispatchers.IO).getAppReceivedDirectory()
        val out1 = File(receivedDir, "TripFolder/hello.txt")
        val out2 = File(receivedDir, "TripFolder/Sub/data.bin")
        assertTrue(out1.exists())
        assertTrue(out2.exists())
        assertEquals(Sha256Utils.digestBytes(src2.readBytes()), Sha256Utils.digestBytes(out2.readBytes()))
    }
}
