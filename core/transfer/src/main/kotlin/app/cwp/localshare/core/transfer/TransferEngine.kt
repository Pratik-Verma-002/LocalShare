package app.cwp.localshare.core.transfer

import android.content.Context
import android.os.Build
import app.cwp.localshare.core.common.di.ApplicationScope
import app.cwp.localshare.core.common.di.IoDispatcher
import app.cwp.localshare.core.common.model.ConflictPolicy
import app.cwp.localshare.core.common.model.ConnectionMethod
import app.cwp.localshare.core.common.model.DeviceInfo
import app.cwp.localshare.core.common.model.FileItem
import app.cwp.localshare.core.common.model.FileTransferProgress
import app.cwp.localshare.core.common.model.IncomingRequestPolicy
import app.cwp.localshare.core.common.model.IncomingTransferRequest
import app.cwp.localshare.core.common.model.TransferDirection
import app.cwp.localshare.core.common.model.TransferSession
import app.cwp.localshare.core.common.model.TransferStatus
import app.cwp.localshare.core.common.util.FilenameSanitizer
import app.cwp.localshare.core.common.util.Sha256Utils
import app.cwp.localshare.core.database.repository.HistoryRepository
import app.cwp.localshare.core.database.repository.TrustedDeviceRepository
import app.cwp.localshare.core.datastore.UserPreferencesRepository
import app.cwp.localshare.core.files.FileRepository
import app.cwp.localshare.core.notifications.LocalShareNotificationManager
import app.cwp.localshare.core.security.DeviceIdentityManager
import app.cwp.localshare.core.security.LocalTlsManager
import app.cwp.localshare.core.security.RateLimiter
import app.cwp.localshare.core.security.SessionTokenManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

data class OutgoingTransferJobSpec(
    val transferId: String,
    val targetDevice: DeviceInfo,
    val files: List<FileItem>,
    val folderRootName: String? = null,
    val pairingToken: String? = null
)

@Singleton
class TransferEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identityManager: DeviceIdentityManager,
    private val tlsManager: LocalTlsManager,
    private val tokenManager: SessionTokenManager,
    private val rateLimiter: RateLimiter,
    private val fileRepository: FileRepository,
    private val historyRepository: HistoryRepository,
    private val trustedDeviceRepository: TrustedDeviceRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val notificationManager: LocalShareNotificationManager,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope private val appScope: CoroutineScope
) {
    private val _sessions = MutableStateFlow<List<TransferSession>>(emptyList())
    val sessions: StateFlow<List<TransferSession>> = _sessions.asStateFlow()

    private val _incomingRequests = MutableStateFlow<List<IncomingTransferRequest>>(emptyList())
    val incomingRequests: StateFlow<List<IncomingTransferRequest>> = _incomingRequests.asStateFlow()

    private val _serverPort = MutableStateFlow(DEFAULT_PORT)
    val serverPort: StateFlow<Int> = _serverPort.asStateFlow()

    private val _isServerListening = MutableStateFlow(false)
    val isServerListening: StateFlow<Boolean> = _isServerListening.asStateFlow()

    private val _lastServerError = MutableStateFlow<String?>(null)
    val lastServerError: StateFlow<String?> = _lastServerError.asStateFlow()

    private val pendingApprovals = ConcurrentHashMap<String, CompletableDeferred<TransferDecision>>()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeSockets = ConcurrentHashMap<String, SSLSocket>()
    private val outgoingSpecs = ConcurrentHashMap<String, OutgoingTransferJobSpec>()
    private val pausedIds = ConcurrentHashMap.newKeySet<String>()
    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()
    private val random = SecureRandom()

    private var serverSocket: SSLServerSocket? = null
    private var acceptLoopJob: Job? = null

    @Synchronized
    fun startReceiverServer(preferredPort: Int = DEFAULT_PORT): Int {
        if (_isServerListening.value && serverSocket?.isClosed == false) {
            return _serverPort.value
        }
        val sslContext = tlsManager.createServerSslContext()
        val factory = sslContext.serverSocketFactory
        val boundSocket: SSLServerSocket = runCatching {
            (factory.createServerSocket(preferredPort, 32) as SSLServerSocket)
        }.getOrElse {
            (factory.createServerSocket(0, 32) as SSLServerSocket)
        }
        tlsManager.configureServerSocket(boundSocket)
        serverSocket = boundSocket
        _serverPort.value = boundSocket.localPort
        _isServerListening.value = true

        acceptLoopJob = appScope.launch(ioDispatcher) {
            while (isActive && !boundSocket.isClosed) {
                val client = runCatching { boundSocket.accept() as SSLSocket }.getOrNull() ?: break
                launch(ioDispatcher) { handleIncomingConnection(client) }
            }
            _isServerListening.value = false
        }
        return boundSocket.localPort
    }

    @Synchronized
    fun stopReceiverServer() {
        acceptLoopJob?.cancel()
        acceptLoopJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _isServerListening.value = false
    }

    fun sendFilesToDevices(
        targets: List<DeviceInfo>,
        files: List<FileItem>,
        folderRootName: String? = null,
        pairingToken: String? = null
    ): List<String> {
        if (targets.isEmpty() || files.isEmpty()) return emptyList()
        val targetPairs = targets.map { it to UUID.randomUUID().toString() }
        val createdIds = targetPairs.map { it.second }

        appScope.launch(ioDispatcher) {
            val prefs = preferencesRepository.preferences.first()
            val preparedFiles = files.map { fileRepository.prepareAppForTransfer(it) }
            val semaphore = Semaphore(prefs.maxConcurrentJobs.coerceIn(1, 4))

            targetPairs.forEach { (target, transferId) ->
                val spec = OutgoingTransferJobSpec(
                    transferId = transferId,
                    targetDevice = target,
                    files = preparedFiles,
                    folderRootName = folderRootName,
                    pairingToken = pairingToken
                )
                outgoingSpecs[transferId] = spec
                val initialSession = TransferSession(
                    transferId = transferId,
                    direction = TransferDirection.SEND,
                    peerDevice = target,
                    files = preparedFiles.map { f ->
                        FileTransferProgress(
                            fileId = f.id,
                            fileName = f.name,
                            relativePath = f.relativePath,
                            mimeType = f.mimeType,
                            totalBytes = f.sizeBytes,
                            bytesTransferred = 0L,
                            status = TransferStatus.QUEUED
                        )
                    },
                    totalBytes = preparedFiles.sumOf { it.sizeBytes },
                    bytesTransferred = 0L,
                    speedBytesPerSec = 0L,
                    etaSeconds = 0L,
                    status = TransferStatus.QUEUED,
                    createdAt = System.currentTimeMillis(),
                    connectionMethod = target.connectionMethod,
                    folderRootName = folderRootName,
                    canResume = true
                )
                upsertSession(initialSession)
                val job = launch(ioDispatcher) {
                    semaphore.withPermit {
                        executeOutgoingTransfer(spec, prefs.chunkSizeKb * 1024)
                    }
                }
                activeJobs[transferId] = job
            }
        }
        return createdIds
    }

    fun respondToIncomingRequest(
        transferId: String,
        accepted: Boolean,
        conflictPolicy: ConflictPolicy = ConflictPolicy.RENAME
    ) {
        _incomingRequests.update { list -> list.filterNot { it.transferId == transferId } }
        pendingApprovals.remove(transferId)?.complete(
            TransferDecision(
                transferId = transferId,
                accepted = accepted,
                conflictPolicy = conflictPolicy,
                reason = if (accepted) null else "Declined by recipient"
            )
        )
    }

    fun pauseTransfer(transferId: String) {
        pausedIds.add(transferId)
        activeJobs[transferId]?.cancel()
        runCatching { activeSockets.remove(transferId)?.close() }
        updateSession(transferId) {
            it.copy(status = TransferStatus.PAUSED, speedBytesPerSec = 0L, canResume = true)
        }
    }

    fun resumeTransfer(transferId: String) {
        val spec = outgoingSpecs[transferId] ?: return
        pausedIds.remove(transferId)
        cancelledIds.remove(transferId)
        appScope.launch(ioDispatcher) {
            val prefs = preferencesRepository.preferences.first()
            updateSession(transferId) { it.copy(status = TransferStatus.QUEUED, errorMessage = null) }
            val job = launch(ioDispatcher) {
                executeOutgoingTransfer(spec, prefs.chunkSizeKb * 1024)
            }
            activeJobs[transferId] = job
        }
    }

    fun cancelTransfer(transferId: String) {
        cancelledIds.add(transferId)
        pausedIds.remove(transferId)
        activeJobs.remove(transferId)?.cancel()
        runCatching { activeSockets.remove(transferId)?.close() }
        updateSession(transferId) {
            it.copy(
                status = TransferStatus.CANCELLED,
                speedBytesPerSec = 0L,
                completedAt = System.currentTimeMillis(),
                canResume = false
            )
        }
        appScope.launch(ioDispatcher) {
            currentSession(transferId)?.let { historyRepository.saveSession(it) }
            cleanupPartFiles(transferId)
        }
    }

    fun retryTransfer(transferId: String) {
        val spec = outgoingSpecs[transferId] ?: return
        cancelledIds.remove(transferId)
        pausedIds.remove(transferId)
        resumeTransfer(spec.transferId)
    }

    private suspend fun executeOutgoingTransfer(spec: OutgoingTransferJobSpec, chunkSizeBytes: Int) {
        val transferId = spec.transferId
        val targetIp = spec.targetDevice.ipAddress
        if (targetIp.isNullOrBlank()) {
            failTransfer(transferId, "Target device has no reachable IP address on local network")
            return
        }

        val prefs = preferencesRepository.preferences.first()
        val sourceUris = spec.files.associate { it.id to it.uriString }
        updateSession(transferId) { it.copy(status = TransferStatus.CONNECTING) }

        var socket: SSLSocket? = null
        try {
            // Compute SHA-256 digests streaming before offer so receiver can validate integrity
            val offerFiles = spec.files.map { item ->
                val digest = item.sha256 ?: fileRepository.computeSha256(item.uriString)
                TransferOfferFile(
                    fileId = item.id,
                    name = item.name,
                    relativePath = item.relativePath,
                    sizeBytes = item.sizeBytes,
                    mimeType = item.mimeType,
                    sha256 = digest
                )
            }
            val digestMap = offerFiles.associate { it.fileId to it.sha256 }

            val expectedFp = spec.targetDevice.publicKeyFingerprint.takeIf { it.isNotBlank() }
            val sslCtx = tlsManager.createClientSslContext(expectedFp)
            socket = (sslCtx.socketFactory.createSocket() as SSLSocket).apply {
                soTimeout = 30_000
                connect(InetSocketAddress(targetIp, spec.targetDevice.port), 12_000)
                tlsManager.configureClientSocket(this)
                startHandshake()
            }
            activeSockets[transferId] = socket

            val input = DataInputStream(BufferedInputStream(socket.inputStream, 65536))
            val output = DataOutputStream(BufferedOutputStream(socket.outputStream, 65536))

            // 1. Handshake
            val hello = HelloRequest(
                deviceId = identityManager.getDeviceId(),
                deviceName = prefs.deviceName,
                deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                osVersion = "Android ${Build.VERSION.RELEASE}",
                publicKeyBase64 = identityManager.getPublicKeyBase64(),
                publicKeyFingerprint = identityManager.getPublicKeyFingerprint(),
                pairingToken = spec.pairingToken
            )
            FrameCodec.writeTextFrame(output, FrameType.HELLO_REQ, json.encodeToString(hello))

            val (chalType, chalPayload) = FrameCodec.readFrame(input)
            if (chalType == FrameType.ERROR) {
                val err = json.decodeFromString<ProtocolError>(chalPayload.decodeToString())
                throw IllegalStateException(err.message)
            }
            require(chalType == FrameType.HELLO_CHALLENGE) { "Unexpected handshake frame" }
            val challenge = json.decodeFromString<HelloChallenge>(chalPayload.decodeToString())
            val sig = identityManager.signChallenge(Base64.getDecoder().decode(challenge.challengeBase64))
            FrameCodec.writeTextFrame(output, FrameType.HELLO_VERIFY, json.encodeToString(HelloVerify(sig)))

            // 2. Send Offer
            val offer = TransferOffer(
                transferId = transferId,
                folderRootName = spec.folderRootName,
                files = offerFiles,
                totalBytes = offerFiles.sumOf { it.sizeBytes }
            )
            updateSession(transferId) { it.copy(status = TransferStatus.PENDING_APPROVAL) }
            FrameCodec.writeTextFrame(output, FrameType.TRANSFER_OFFER, json.encodeToString(offer))

            // Wait for receiver consent
            socket.soTimeout = 120_000
            val (decType, decPayload) = FrameCodec.readFrame(input)
            require(decType == FrameType.TRANSFER_DECISION) { "Expected transfer decision" }
            val decision = json.decodeFromString<TransferDecision>(decPayload.decodeToString())
            if (!decision.accepted) {
                updateSession(transferId) {
                    it.copy(
                        status = TransferStatus.DECLINED,
                        errorMessage = decision.reason ?: "Declined by receiver",
                        completedAt = System.currentTimeMillis()
                    )
                }
                currentSession(transferId)?.let { historyRepository.saveSession(it, sourceUris) }
                return
            }

            // 3. Stream each file
            socket.soTimeout = 30_000
            var totalSent = 0L
            val startTime = System.currentTimeMillis()
            val chunkBuffer = ByteArray(chunkSizeBytes.coerceIn(16384, 1024 * 1024))
            updateSession(transferId) { it.copy(status = TransferStatus.IN_PROGRESS) }

            for (item in spec.files) {
                if (pausedIds.contains(transferId) || cancelledIds.contains(transferId)) return
                val expectedSha = digestMap[item.id].orEmpty()
                val header = FileStartHeader(
                    fileId = item.id,
                    relativePath = item.relativePath,
                    sizeBytes = item.sizeBytes,
                    sha256 = expectedSha
                )
                FrameCodec.writeTextFrame(output, FrameType.FILE_START, json.encodeToString(header))

                val (resType, resPayload) = FrameCodec.readFrame(input)
                require(resType == FrameType.FILE_RESUME_OFFSET) { "Expected resume offset frame" }
                val resumeResp = json.decodeFromString<FileResumeResponse>(resPayload.decodeToString())
                val offset = resumeResp.resumeOffset.coerceIn(0L, item.sizeBytes)

                var fileSent = offset
                totalSent += offset

                fileRepository.openInputStream(item.uriString).use { rawStream ->
                    var skipped = 0L
                    while (skipped < offset) {
                        val s = rawStream.skip(offset - skipped)
                        if (s <= 0) {
                            if (rawStream.read() == -1) break else skipped++
                        } else {
                            skipped += s
                        }
                    }
                    var lastReport = System.currentTimeMillis()
                    while (true) {
                        if (pausedIds.contains(transferId) || cancelledIds.contains(transferId)) {
                            FrameCodec.writeTextFrame(output, FrameType.TRANSFER_CANCEL, transferId)
                            return
                        }
                        val read = rawStream.read(chunkBuffer)
                        if (read <= 0) break
                        val frameBytes = if (read == chunkBuffer.size) chunkBuffer else chunkBuffer.copyOf(read)
                        FrameCodec.writeFrame(output, FrameType.FILE_CHUNK, frameBytes)
                        fileSent += read
                        totalSent += read

                        val now = System.currentTimeMillis()
                        if (now - lastReport >= 180L || fileSent >= item.sizeBytes) {
                            lastReport = now
                            val elapsedSec = ((now - startTime).coerceAtLeast(1L)) / 1000.0
                            val speed = (totalSent / elapsedSec).toLong()
                            val totalBytes = offer.totalBytes
                            val remaining = (totalBytes - totalSent).coerceAtLeast(0L)
                            val eta = if (speed > 0L) remaining / speed else 0L
                            updateFileAndSessionProgress(transferId, item.id, fileSent, totalSent, speed, eta, TransferStatus.IN_PROGRESS)
                            updateForegroundProgress(transferId, "Sending ${item.name}", totalSent, totalBytes, speed)
                        }
                    }
                }

                FrameCodec.writeTextFrame(output, FrameType.FILE_END, item.id)
                updateSession(transferId) { it.copy(status = TransferStatus.VERIFYING) }

                val (verType, verPayload) = FrameCodec.readFrame(input)
                if (verType == FrameType.ERROR) {
                    val err = json.decodeFromString<ProtocolError>(verPayload.decodeToString())
                    throw IllegalStateException(err.message)
                }
                require(verType == FrameType.FILE_VERIFIED) { "Expected verification acknowledgement" }
                val verifiedAck = json.decodeFromString<FileVerifiedAck>(verPayload.decodeToString())
                if (!verifiedAck.verified) {
                    throw IllegalStateException(verifiedAck.message ?: "SHA-256 verification failed on receiver")
                }
                updateFileStatus(transferId, item.id, TransferStatus.COMPLETED, verifiedAck.actualSha256)
            }

            FrameCodec.writeTextFrame(output, FrameType.TRANSFER_COMPLETE, transferId)
            val completedAt = System.currentTimeMillis()
            val durationSec = ((completedAt - startTime).coerceAtLeast(1L)) / 1000.0
            val avgSpeed = (offer.totalBytes / durationSec).toLong()

            updateSession(transferId) {
                it.copy(
                    bytesTransferred = it.totalBytes,
                    speedBytesPerSec = avgSpeed,
                    etaSeconds = 0L,
                    status = TransferStatus.COMPLETED,
                    completedAt = completedAt,
                    canResume = false
                )
            }
            currentSession(transferId)?.let { historyRepository.saveSession(it, sourceUris) }
            notificationManager.showTransferCompletedNotification(
                transferId,
                "Sent to ${spec.targetDevice.deviceName}",
                "${spec.files.size} file(s) verified and delivered"
            )
        } catch (e: Exception) {
            if (pausedIds.contains(transferId) || cancelledIds.contains(transferId)) return
            val detail = "${e::class.java.simpleName}: ${e.message ?: e.cause?.message ?: "Connection interrupted"}"
            failTransfer(transferId, detail)
            currentSession(transferId)?.let { historyRepository.saveSession(it, sourceUris) }
            notificationManager.showTransferFailedNotification(
                transferId,
                "Transfer failed",
                detail
            )
        } finally {
            activeSockets.remove(transferId)
            activeJobs.remove(transferId)
            runCatching { socket?.close() }
        }
    }

    private suspend fun handleIncomingConnection(socket: SSLSocket) {
        val remoteIp = socket.inetAddress?.hostAddress ?: "unknown"
        if (!rateLimiter.allowRequest("tls:$remoteIp", maxRequests = 30, windowMs = 60_000L)) {
            runCatching { socket.close() }
            return
        }

        var transferIdForSession: String? = null
        try {
            socket.soTimeout = 30_000
            tlsManager.configureClientSocket(socket)
            socket.startHandshake()

            val input = DataInputStream(BufferedInputStream(socket.inputStream, 65536))
            val output = DataOutputStream(BufferedOutputStream(socket.outputStream, 65536))
            val prefs = preferencesRepository.preferences.first()

            val (helloType, helloBytes) = FrameCodec.readFrame(input)
            require(helloType == FrameType.HELLO_REQ) { "Invalid initial handshake frame" }
            val hello = json.decodeFromString<HelloRequest>(helloBytes.decodeToString())

            val computedFp = identityManager.computeFingerprint(hello.publicKeyBase64)
            if (computedFp == null || !computedFp.equals(hello.publicKeyFingerprint, ignoreCase = true)) {
                FrameCodec.writeTextFrame(output, FrameType.ERROR, json.encodeToString(ProtocolError("BAD_ID", "Invalid device identity key")))
                return
            }

            val tokenValid = if (!hello.pairingToken.isNullOrBlank()) {
                tokenManager.validateAndConsume(hello.pairingToken)
            } else false

            val challengeBytes = ByteArray(32).also { random.nextBytes(it) }
            val challenge = HelloChallenge(
                challengeBase64 = Base64.getEncoder().encodeToString(challengeBytes),
                receiverDeviceId = identityManager.getDeviceId(),
                receiverDeviceName = prefs.deviceName,
                receiverDeviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                receiverPublicKeyFingerprint = identityManager.getPublicKeyFingerprint(),
                tokenAccepted = tokenValid
            )
            FrameCodec.writeTextFrame(output, FrameType.HELLO_CHALLENGE, json.encodeToString(challenge))

            val (verType, verBytes) = FrameCodec.readFrame(input)
            require(verType == FrameType.HELLO_VERIFY) { "Missing identity signature" }
            val verify = json.decodeFromString<HelloVerify>(verBytes.decodeToString())
            if (!identityManager.verifyChallenge(hello.publicKeyBase64, challengeBytes, verify.signatureBase64)) {
                FrameCodec.writeTextFrame(output, FrameType.ERROR, json.encodeToString(ProtocolError("BAD_SIG", "Challenge signature verification failed")))
                return
            }

            val (offerType, offerBytes) = FrameCodec.readFrame(input)
            require(offerType == FrameType.TRANSFER_OFFER) { "Expected transfer offer" }
            val offer = json.decodeFromString<TransferOffer>(offerBytes.decodeToString())
            transferIdForSession = offer.transferId
            activeSockets[offer.transferId] = socket

            // Check storage space before accepting
            val storage = fileRepository.getStorageInfo()
            if (offer.totalBytes > storage.availableBytes) {
                val reject = TransferDecision(offer.transferId, accepted = false, reason = "Insufficient storage space on receiver")
                FrameCodec.writeTextFrame(output, FrameType.TRANSFER_DECISION, json.encodeToString(reject))
                return
            }

            val trusted = trustedDeviceRepository.isTrustedAndVerified(hello.deviceId, hello.publicKeyFingerprint)
            val senderDevice = DeviceInfo(
                deviceId = hello.deviceId,
                deviceName = trusted?.nickname ?: hello.deviceName,
                deviceModel = hello.deviceModel,
                osVersion = hello.osVersion,
                ipAddress = remoteIp,
                publicKeyFingerprint = hello.publicKeyFingerprint,
                connectionMethod = if (tokenValid) ConnectionMethod.QR_PAIRING else ConnectionMethod.LAN_WIFI,
                isTrusted = trusted != null,
                autoAccept = trusted?.autoAccept == true
            )

            // Explicit consent policy enforcement: never auto-accept unknown devices
            val decision: TransferDecision = when {
                prefs.incomingRequestPolicy == IncomingRequestPolicy.REJECT_UNKNOWN && trusted == null -> {
                    TransferDecision(offer.transferId, accepted = false, reason = "Unknown devices blocked by privacy policy")
                }
                (trusted != null && trusted.autoAccept) ||
                    (prefs.incomingRequestPolicy == IncomingRequestPolicy.AUTO_ACCEPT_TRUSTED && trusted != null) -> {
                    TransferDecision(offer.transferId, accepted = true, conflictPolicy = prefs.conflictPolicy)
                }
                else -> {
                    val deferred = CompletableDeferred<TransferDecision>()
                    pendingApprovals[offer.transferId] = deferred
                    val requestModel = IncomingTransferRequest(
                        transferId = offer.transferId,
                        sender = senderDevice,
                        files = offer.files.map { f ->
                            FileItem(
                                id = f.fileId,
                                name = f.name,
                                uriString = "",
                                relativePath = f.relativePath,
                                sizeBytes = f.sizeBytes,
                                mimeType = f.mimeType,
                                lastModified = System.currentTimeMillis(),
                                sha256 = f.sha256
                            )
                        },
                        totalBytes = offer.totalBytes,
                        folderRootName = offer.folderRootName,
                        isTrustedDevice = trusted != null
                    )
                    _incomingRequests.update { it + requestModel }
                    notificationManager.showIncomingRequestNotification(
                        senderName = senderDevice.deviceName,
                        fileCount = offer.files.size,
                        totalBytes = offer.totalBytes,
                        transferId = offer.transferId
                    )
                    val awaited = withTimeoutOrNull(90_000L) { deferred.await() }
                    pendingApprovals.remove(offer.transferId)
                    _incomingRequests.update { list -> list.filterNot { it.transferId == offer.transferId } }
                    awaited ?: TransferDecision(offer.transferId, accepted = false, reason = "Approval timed out")
                }
            }

            FrameCodec.writeTextFrame(output, FrameType.TRANSFER_DECISION, json.encodeToString(decision))
            if (!decision.accepted) return

            if (trusted != null) {
                trustedDeviceRepository.touchConnection(trusted.deviceId)
            }

            val receiveSession = TransferSession(
                transferId = offer.transferId,
                direction = TransferDirection.RECEIVE,
                peerDevice = senderDevice,
                files = offer.files.map { f ->
                    FileTransferProgress(
                        fileId = f.fileId,
                        fileName = f.name,
                        relativePath = f.relativePath,
                        mimeType = f.mimeType,
                        totalBytes = f.sizeBytes,
                        bytesTransferred = 0L,
                        status = TransferStatus.IN_PROGRESS,
                        sha256Expected = f.sha256
                    )
                },
                totalBytes = offer.totalBytes,
                bytesTransferred = 0L,
                speedBytesPerSec = 0L,
                etaSeconds = 0L,
                status = TransferStatus.IN_PROGRESS,
                createdAt = System.currentTimeMillis(),
                connectionMethod = senderDevice.connectionMethod,
                folderRootName = offer.folderRootName
            )
            upsertSession(receiveSession)

            var totalReceived = 0L
            val startTime = System.currentTimeMillis()
            val effectivePolicy = if (decision.conflictPolicy == ConflictPolicy.ASK) ConflictPolicy.RENAME else decision.conflictPolicy

            while (true) {
                val (frameType, payload) = FrameCodec.readFrame(input)
                when (frameType) {
                    FrameType.TRANSFER_COMPLETE -> {
                        val completedAt = System.currentTimeMillis()
                        val durationSec = ((completedAt - startTime).coerceAtLeast(1L)) / 1000.0
                        val avgSpeed = (offer.totalBytes / durationSec).toLong()
                        updateSession(offer.transferId) {
                            it.copy(
                                bytesTransferred = it.totalBytes,
                                speedBytesPerSec = avgSpeed,
                                etaSeconds = 0L,
                                status = TransferStatus.COMPLETED,
                                completedAt = completedAt
                            )
                        }
                        currentSession(offer.transferId)?.let { historyRepository.saveSession(it) }
                        notificationManager.showTransferCompletedNotification(
                            offer.transferId,
                            "Received from ${senderDevice.deviceName}",
                            "${offer.files.size} file(s) verified via SHA-256"
                        )
                        return
                    }
                    FrameType.TRANSFER_CANCEL -> {
                        cancelTransfer(offer.transferId)
                        return
                    }
                    FrameType.FILE_START -> {
                        val startHdr = json.decodeFromString<FileStartHeader>(payload.decodeToString())
                        val tempPart = getPartFile(offer.transferId, startHdr.fileId)
                        val existingLen = if (tempPart.exists() && tempPart.length() <= startHdr.sizeBytes) tempPart.length() else {
                            tempPart.delete()
                            0L
                        }
                        FrameCodec.writeTextFrame(
                            output,
                            FrameType.FILE_RESUME_OFFSET,
                            json.encodeToString(FileResumeResponse(startHdr.fileId, existingLen))
                        )

                        val md = MessageDigest.getInstance("SHA-256")
                        if (existingLen > 0L) {
                            BufferedInputStream(FileInputStream(tempPart), 65536).use { existingIn ->
                                val buf = ByteArray(65536)
                                while (true) {
                                    val r = existingIn.read(buf)
                                    if (r <= 0) break
                                    md.update(buf, 0, r)
                                }
                            }
                        }

                        var fileReceived = existingLen
                        totalReceived += existingLen
                        var lastUiUpdate = System.currentTimeMillis()
                        val offerFile = offer.files.firstOrNull { it.fileId == startHdr.fileId }
                        val mimeType = offerFile?.mimeType ?: "application/octet-stream"

                        FileOutputStream(tempPart, existingLen > 0L).use { fos ->
                            while (true) {
                                val (cType, cPayload) = FrameCodec.readFrame(input)
                                when (cType) {
                                    FrameType.FILE_CHUNK -> {
                                        fos.write(cPayload)
                                        md.update(cPayload)
                                        fileReceived += cPayload.size
                                        totalReceived += cPayload.size
                                        val now = System.currentTimeMillis()
                                        if (now - lastUiUpdate >= 180L) {
                                            lastUiUpdate = now
                                            val elapsedSec = ((now - startTime).coerceAtLeast(1L)) / 1000.0
                                            val speed = (totalReceived / elapsedSec).toLong()
                                            val eta = if (speed > 0L) (offer.totalBytes - totalReceived).coerceAtLeast(0L) / speed else 0L
                                            updateFileAndSessionProgress(
                                                offer.transferId,
                                                startHdr.fileId,
                                                fileReceived,
                                                totalReceived,
                                                speed,
                                                eta,
                                                TransferStatus.IN_PROGRESS
                                            )
                                        }
                                    }
                                    FrameType.FILE_END -> break
                                    FrameType.TRANSFER_CANCEL -> {
                                        tempPart.delete()
                                        cancelTransfer(offer.transferId)
                                        return
                                    }
                                    else -> throw IllegalStateException("Unexpected frame during file transfer: $cType")
                                }
                            }
                            fos.flush()
                        }

                        val actualSha = with(Sha256Utils) { md.digest().toHexString() }
                        val matches = actualSha.equals(startHdr.sha256, ignoreCase = true) && fileReceived == startHdr.sizeBytes
                        if (!matches) {
                            tempPart.delete()
                            val ack = FileVerifiedAck(
                                fileId = startHdr.fileId,
                                verified = false,
                                actualSha256 = actualSha,
                                message = "Integrity checksum mismatch"
                            )
                            FrameCodec.writeTextFrame(output, FrameType.FILE_VERIFIED, json.encodeToString(ack))
                            throw IllegalStateException("SHA-256 verification failed for ${startHdr.relativePath}")
                        }

                        val destUri = fileRepository.commitVerifiedReceivedFile(
                            tempFile = tempPart,
                            relativePath = FilenameSanitizer.sanitizeRelativePath(startHdr.relativePath),
                            mimeType = mimeType,
                            customTreeUri = prefs.defaultReceiveFolderUri,
                            conflictPolicy = effectivePolicy,
                            autoOrganize = prefs.autoOrganizeReceived
                        )

                        updateFileStatus(
                            offer.transferId,
                            startHdr.fileId,
                            TransferStatus.COMPLETED,
                            actualSha,
                            destUri.toString()
                        )
                        FrameCodec.writeTextFrame(
                            output,
                            FrameType.FILE_VERIFIED,
                            json.encodeToString(FileVerifiedAck(startHdr.fileId, true, actualSha))
                        )
                    }
                    else -> throw IllegalStateException("Unexpected frame: $frameType")
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            val tid = transferIdForSession
            if (tid != null) {
                if (!cancelledIds.contains(tid)) {
                    failTransfer(tid, "${e::class.java.simpleName}: ${e.message ?: "Incoming transfer interrupted"}")
                    currentSession(tid)?.let { historyRepository.saveSession(it) }
                }
            } else {
                _lastServerError.value = "${e::class.java.simpleName}: ${e.message ?: e.stackTraceToString().take(250)}"
            }
        } finally {
            transferIdForSession?.let { activeSockets.remove(it) }
            runCatching { socket.close() }
        }
    }

    private fun getPartFile(transferId: String, fileId: String): File {
        val dir = File(fileRepository.getTempDirectory(), "parts_${FilenameSanitizer.sanitizeFilename(transferId)}")
        dir.mkdirs()
        val key = Sha256Utils.digestBytes(fileId.toByteArray()).take(16)
        return File(dir, "$key.part")
    }

    private fun cleanupPartFiles(transferId: String) {
        val dir = File(fileRepository.getTempDirectory(), "parts_${FilenameSanitizer.sanitizeFilename(transferId)}")
        dir.deleteRecursively()
    }

    private fun updateForegroundProgress(
        transferId: String,
        title: String,
        transferred: Long,
        total: Long,
        speed: Long
    ) {
        // Notification manager updates progress notification if permission is granted
        val notif = notificationManager.buildTransferProgressNotification(transferId, title, transferred, total, speed)
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            nm.notify(app.cwp.localshare.core.notifications.NotificationContracts.FG_TRANSFER_NOTIFICATION_ID, notif)
        }
    }

    private fun upsertSession(session: TransferSession) {
        _sessions.update { list ->
            val idx = list.indexOfFirst { it.transferId == session.transferId }
            if (idx >= 0) list.toMutableList().apply { set(idx, session) } else listOf(session) + list
        }
    }

    private fun updateSession(transferId: String, transform: (TransferSession) -> TransferSession) {
        _sessions.update { list ->
            list.map { if (it.transferId == transferId) transform(it) else it }
        }
    }

    private fun updateFileAndSessionProgress(
        transferId: String,
        fileId: String,
        fileBytes: Long,
        sessionBytes: Long,
        speed: Long,
        eta: Long,
        status: TransferStatus
    ) {
        updateSession(transferId) { session ->
            session.copy(
                bytesTransferred = sessionBytes.coerceAtMost(session.totalBytes),
                speedBytesPerSec = speed,
                etaSeconds = eta,
                status = status,
                files = session.files.map { f ->
                    if (f.fileId == fileId) f.copy(bytesTransferred = fileBytes.coerceAtMost(f.totalBytes), status = status) else f
                }
            )
        }
    }

    private fun updateFileStatus(
        transferId: String,
        fileId: String,
        status: TransferStatus,
        actualSha256: String? = null,
        destinationUri: String? = null
    ) {
        updateSession(transferId) { session ->
            session.copy(
                files = session.files.map { f ->
                    if (f.fileId == fileId) {
                        f.copy(
                            status = status,
                            bytesTransferred = if (status == TransferStatus.COMPLETED) f.totalBytes else f.bytesTransferred,
                            sha256Actual = actualSha256 ?: f.sha256Actual,
                            destinationUri = destinationUri ?: f.destinationUri
                        )
                    } else f
                }
            )
        }
    }

    private fun failTransfer(transferId: String, reason: String) {
        updateSession(transferId) {
            it.copy(
                status = TransferStatus.FAILED,
                speedBytesPerSec = 0L,
                errorMessage = reason,
                completedAt = System.currentTimeMillis(),
                canResume = true
            )
        }
    }

    private fun currentSession(transferId: String): TransferSession? =
        _sessions.value.firstOrNull { it.transferId == transferId }

    companion object {
        const val DEFAULT_PORT = 52890
    }
}
