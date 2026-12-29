package app.cwp.localshare.core.pairing

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import app.cwp.localshare.core.common.model.ConnectionMethod
import app.cwp.localshare.core.common.model.DeviceInfo
import app.cwp.localshare.core.security.DeviceIdentityManager
import app.cwp.localshare.core.security.LocalTlsManager
import app.cwp.localshare.core.security.SessionTokenManager
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class QrPairingPayload(
    val version: Int = 1,
    val deviceId: String,
    val deviceName: String,
    val deviceModel: String,
    val ipAddress: String,
    val port: Int,
    val certFingerprint: String,
    val publicKeyBase64: String,
    val ephemeralToken: String,
    val expiresAt: Long,
    val singleUse: Boolean = true
) {
    fun isExpired(now: Long = System.currentTimeMillis()): Boolean = now > expiresAt

    fun toDeviceInfo(): DeviceInfo = DeviceInfo(
        deviceId = deviceId,
        deviceName = deviceName,
        deviceModel = deviceModel,
        osVersion = "Android",
        ipAddress = ipAddress,
        port = port,
        publicKeyFingerprint = certFingerprint,
        connectionMethod = ConnectionMethod.QR_PAIRING
    )
}

@Singleton
class QrPairingManager @Inject constructor(
    private val identityManager: DeviceIdentityManager,
    private val tlsManager: LocalTlsManager,
    private val tokenManager: SessionTokenManager,
    private val json: Json
) {
    fun createPairingPayload(
        deviceName: String,
        deviceModel: String,
        ipAddress: String,
        port: Int,
        ttlMinutes: Int = 10,
        singleUse: Boolean = false
    ): QrPairingPayload {
        val token = tokenManager.createToken(ttlMinutes = ttlMinutes, singleUse = singleUse)
        return QrPairingPayload(
            deviceId = identityManager.getDeviceId(),
            deviceName = deviceName,
            deviceModel = deviceModel,
            ipAddress = ipAddress,
            port = port,
            certFingerprint = tlsManager.getCertificateFingerprint(),
            publicKeyBase64 = identityManager.getPublicKeyBase64(),
            ephemeralToken = token.token,
            expiresAt = token.expiresAt,
            singleUse = singleUse
        )
    }

    fun encodePayloadUri(payload: QrPairingPayload): String {
        val rawJson = json.encodeToString(payload)
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(rawJson.toByteArray(Charsets.UTF_8))
        return "localshare://pair?d=$encoded"
    }

    fun decodePayloadUri(rawText: String, now: Long = System.currentTimeMillis()): Result<QrPairingPayload> = runCatching {
        val trimmed = rawText.trim()
        val encoded = if (trimmed.startsWith("localshare://pair")) {
            Uri.parse(trimmed).getQueryParameter("d")
                ?: throw IllegalArgumentException("Missing pairing payload data")
        } else {
            trimmed
        }
        val jsonStr = if (encoded.startsWith("{")) {
            encoded
        } else {
            String(Base64.getUrlDecoder().decode(encoded), Charsets.UTF_8)
        }
        val payload = json.decodeFromString<QrPairingPayload>(jsonStr)
        require(payload.version == 1) { "Unsupported pairing protocol version" }
        require(payload.ipAddress.isNotBlank() && payload.port in 1024..65535) { "Invalid endpoint in QR" }
        require(payload.ephemeralToken.isNotBlank()) { "Missing pairing token" }
        require(!payload.isExpired(now)) { "QR pairing session has expired" }
        payload
    }

    fun generateQrBitmap(content: String, sizePx: Int = 640): Bitmap {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val width = bitMatrix.width
        val height = bitMatrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (bitMatrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    fun decodeYuvFrame(
        yuvBytes: ByteArray,
        width: Int,
        height: Int
    ): String? {
        return runCatching {
            val source = PlanarYUVLuminanceSource(
                yuvBytes,
                width,
                height,
                0,
                0,
                width,
                height,
                false
            )
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            MultiFormatReader().decode(bitmap).text
        }.getOrNull()
    }
}
