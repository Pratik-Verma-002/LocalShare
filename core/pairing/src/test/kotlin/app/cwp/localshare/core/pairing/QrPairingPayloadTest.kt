package app.cwp.localshare.core.pairing

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrPairingPayloadTest {

    @Test
    fun `qr payload expiration check enforces ttl`() {
        val payload = QrPairingPayload(
            deviceId = "d1",
            deviceName = "Pixel",
            deviceModel = "Pixel 9",
            ipAddress = "192.168.1.40",
            port = 52890,
            certFingerprint = "fp",
            publicKeyBase64 = "pub",
            ephemeralToken = "tok123",
            expiresAt = 50_000L
        )
        assertFalse(payload.isExpired(49_999L))
        assertTrue(payload.isExpired(50_001L))
    }
}
