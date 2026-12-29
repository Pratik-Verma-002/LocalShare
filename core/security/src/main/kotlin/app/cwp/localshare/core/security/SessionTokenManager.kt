package app.cwp.localshare.core.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class EphemeralSessionToken(
    val token: String,
    val createdAt: Long,
    val expiresAt: Long,
    val singleUse: Boolean = false
) {
    fun isExpired(now: Long = System.currentTimeMillis()): Boolean = now > expiresAt
}

/**
 * Generates and validates short-lived, cryptographically random pairing and web-sharing tokens.
 */
@Singleton
class SessionTokenManager @Inject constructor() {
    private val random = SecureRandom()
    private val activeTokens = ConcurrentHashMap<String, EphemeralSessionToken>()

    fun createToken(ttlMinutes: Int = 10, singleUse: Boolean = false): EphemeralSessionToken {
        cleanupExpired()
        val bytes = ByteArray(24)
        random.nextBytes(bytes)
        val tokenStr = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val now = System.currentTimeMillis()
        val sessionToken = EphemeralSessionToken(
            token = tokenStr,
            createdAt = now,
            expiresAt = now + ttlMinutes.coerceIn(1, 120) * 60_000L,
            singleUse = singleUse
        )
        activeTokens[tokenStr] = sessionToken
        return sessionToken
    }

    fun validateAndConsume(candidate: String?, now: Long = System.currentTimeMillis()): Boolean {
        if (candidate.isNullOrBlank()) return false
        cleanupExpired(now)
        for ((storedKey, tokenObj) in activeTokens) {
            if (constantTimeEquals(storedKey, candidate)) {
                if (tokenObj.isExpired(now)) {
                    activeTokens.remove(storedKey)
                    return false
                }
                if (tokenObj.singleUse) {
                    activeTokens.remove(storedKey)
                }
                return true
            }
        }
        return false
    }

    fun revokeToken(token: String) {
        activeTokens.remove(token)
    }

    fun revokeAll() {
        activeTokens.clear()
    }

    fun cleanupExpired(now: Long = System.currentTimeMillis()) {
        activeTokens.entries.removeIf { it.value.isExpired(now) }
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        val aBytes = a.toByteArray(Charsets.UTF_8)
        val bBytes = b.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(aBytes, bBytes)
    }
}

/**
 * Per-source sliding-window rate limiter to mitigate connection flooding and brute-force attempts.
 */
@Singleton
class RateLimiter @Inject constructor() {
    private val windows = ConcurrentHashMap<String, ArrayDeque<Long>>()

    fun allowRequest(
        sourceKey: String,
        maxRequests: Int = 30,
        windowMs: Long = 60_000L,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        val queue = windows.getOrPut(sourceKey) { ArrayDeque() }
        synchronized(queue) {
            while (queue.isNotEmpty() && now - queue.first() > windowMs) {
                queue.removeFirst()
            }
            if (queue.size >= maxRequests) {
                return false
            }
            queue.addLast(now)
            return true
        }
    }

    fun clear() {
        windows.clear()
    }
}
