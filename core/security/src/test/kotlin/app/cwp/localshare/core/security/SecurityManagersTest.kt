package app.cwp.localshare.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec

class SecurityManagersTest {

    @Test
    fun `session token validates once when singleUse is true and rejects expired`() {
        val manager = SessionTokenManager()
        val token = manager.createToken(ttlMinutes = 5, singleUse = true)
        assertTrue(manager.validateAndConsume(token.token, token.createdAt + 1000L))
        assertFalse(manager.validateAndConsume(token.token, token.createdAt + 2000L))

        val multiToken = manager.createToken(ttlMinutes = 1, singleUse = false)
        assertFalse(manager.validateAndConsume(multiToken.token, multiToken.expiresAt + 1000L))
    }

    @Test
    fun `rate limiter blocks requests above threshold within window`() {
        val limiter = RateLimiter()
        val now = 1_000_000L
        repeat(3) {
            assertTrue(limiter.allowRequest("192.168.1.5", maxRequests = 3, windowMs = 10_000L, now = now))
        }
        assertFalse(limiter.allowRequest("192.168.1.5", maxRequests = 3, windowMs = 10_000L, now = now + 100))
        assertTrue(limiter.allowRequest("192.168.1.5", maxRequests = 3, windowMs = 10_000L, now = now + 11_000L))
    }

    @Test
    fun `self signed X509 certificate generates validly for ECDSA keypair`() {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val pair = kpg.generateKeyPair()
        val cert = LocalTlsManager.generateSelfSignedCertificate(pair, "test-device-123")
        assertNotNull(cert)
        assertEquals("SHA256withECDSA", cert.sigAlgName)
        cert.verify(pair.public)
    }
}
