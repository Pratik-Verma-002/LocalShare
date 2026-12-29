package app.cwp.localshare.core.transfer

import app.cwp.localshare.core.common.model.ConflictPolicy
import kotlinx.serialization.Serializable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException

object FrameType {
    const val HELLO_REQ: Byte = 1
    const val HELLO_CHALLENGE: Byte = 2
    const val HELLO_VERIFY: Byte = 3
    const val TRANSFER_OFFER: Byte = 4
    const val TRANSFER_DECISION: Byte = 5
    const val FILE_START: Byte = 6
    const val FILE_RESUME_OFFSET: Byte = 7
    const val FILE_CHUNK: Byte = 8
    const val FILE_END: Byte = 9
    const val FILE_VERIFIED: Byte = 10
    const val TRANSFER_COMPLETE: Byte = 11
    const val TRANSFER_CANCEL: Byte = 12
    const val ERROR: Byte = 13
}

@Serializable
data class HelloRequest(
    val protocolVersion: Int = 1,
    val deviceId: String,
    val deviceName: String,
    val deviceModel: String,
    val osVersion: String,
    val publicKeyBase64: String,
    val publicKeyFingerprint: String,
    val pairingToken: String? = null
)

@Serializable
data class HelloChallenge(
    val challengeBase64: String,
    val receiverDeviceId: String,
    val receiverDeviceName: String,
    val receiverDeviceModel: String,
    val receiverPublicKeyFingerprint: String,
    val tokenAccepted: Boolean
)

@Serializable
data class HelloVerify(
    val signatureBase64: String
)

@Serializable
data class TransferOfferFile(
    val fileId: String,
    val name: String,
    val relativePath: String,
    val sizeBytes: Long,
    val mimeType: String,
    val sha256: String
)

@Serializable
data class TransferOffer(
    val transferId: String,
    val folderRootName: String? = null,
    val files: List<TransferOfferFile>,
    val totalBytes: Long
)

@Serializable
data class TransferDecision(
    val transferId: String,
    val accepted: Boolean,
    val conflictPolicy: ConflictPolicy = ConflictPolicy.RENAME,
    val reason: String? = null
)

@Serializable
data class FileStartHeader(
    val fileId: String,
    val relativePath: String,
    val sizeBytes: Long,
    val sha256: String
)

@Serializable
data class FileResumeResponse(
    val fileId: String,
    val resumeOffset: Long
)

@Serializable
data class FileVerifiedAck(
    val fileId: String,
    val verified: Boolean,
    val actualSha256: String,
    val message: String? = null
)

@Serializable
data class ProtocolError(
    val code: String,
    val message: String
)

object FrameCodec {
    private const val MAX_CONTROL_FRAME_BYTES = 8 * 1024 * 1024 // 8 MB safety bound
    private const val MAX_CHUNK_FRAME_BYTES = 4 * 1024 * 1024 // 4 MB safety bound

    fun writeFrame(out: DataOutputStream, type: Byte, payload: ByteArray) {
        out.writeByte(type.toInt())
        out.writeInt(payload.size)
        if (payload.isNotEmpty()) {
            out.write(payload)
        }
        out.flush()
    }

    fun writeTextFrame(out: DataOutputStream, type: Byte, text: String) {
        writeFrame(out, type, text.toByteArray(Charsets.UTF_8))
    }

    fun readFrame(input: DataInputStream): Pair<Byte, ByteArray> {
        val typeByte = try {
            input.readByte()
        } catch (eof: EOFException) {
            throw eof
        }
        val length = input.readInt()
        val limit = if (typeByte == FrameType.FILE_CHUNK) MAX_CHUNK_FRAME_BYTES else MAX_CONTROL_FRAME_BYTES
        require(length in 0..limit) { "Invalid frame length: $length for type $typeByte" }
        val payload = ByteArray(length)
        if (length > 0) {
            input.readFully(payload)
        }
        return typeByte to payload
    }
}
