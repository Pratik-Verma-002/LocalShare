package app.cwp.localshare.core.security

import android.content.Context
import app.cwp.localshare.core.common.util.Sha256Utils
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages the local device's cryptographic identity (ECDSA P-256 keypair + random UUID).
 * Never derives identity from guessable hardware identifiers or MAC addresses.
 */
@Singleton
class DeviceIdentityManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val identityDir: File by lazy {
        File(context.filesDir, "security_identity").apply { mkdirs() }
    }

    @Volatile
    private var cachedDeviceId: String? = null

    @Volatile
    private var cachedKeyPair: KeyPair? = null

    fun getDeviceId(): String {
        cachedDeviceId?.let { return it }
        synchronized(this) {
            cachedDeviceId?.let { return it }
            val file = File(identityDir, "device_id")
            val id = if (file.exists()) {
                file.readText().trim().ifEmpty { generateAndSaveId(file) }
            } else {
                generateAndSaveId(file)
            }
            cachedDeviceId = id
            return id
        }
    }

    private fun generateAndSaveId(file: File): String {
        val id = UUID.randomUUID().toString()
        file.writeText(id)
        return id
    }

    fun getOrCreateKeyPair(): KeyPair {
        cachedKeyPair?.let { return it }
        synchronized(this) {
            cachedKeyPair?.let { return it }
            val privFile = File(identityDir, "ec_private.key")
            val pubFile = File(identityDir, "ec_public.key")
            val pair = if (privFile.exists() && pubFile.exists()) {
                runCatching {
                    val kf = KeyFactory.getInstance("EC")
                    val privBytes = Base64.getDecoder().decode(privFile.readText().trim())
                    val pubBytes = Base64.getDecoder().decode(pubFile.readText().trim())
                    val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
                    val pub = kf.generatePublic(X509EncodedKeySpec(pubBytes))
                    KeyPair(pub, priv)
                }.getOrElse { generateAndSaveKeyPair(privFile, pubFile) }
            } else {
                generateAndSaveKeyPair(privFile, pubFile)
            }
            cachedKeyPair = pair
            return pair
        }
    }

    private fun generateAndSaveKeyPair(privFile: File, pubFile: File): KeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val pair = kpg.generateKeyPair()
        privFile.writeText(Base64.getEncoder().encodeToString(pair.private.encoded))
        pubFile.writeText(Base64.getEncoder().encodeToString(pair.public.encoded))
        return pair
    }

    fun getPublicKeyBase64(): String =
        Base64.getEncoder().encodeToString(getOrCreateKeyPair().public.encoded)

    fun getPublicKeyFingerprint(): String =
        Sha256Utils.digestBytes(getOrCreateKeyPair().public.encoded)

    fun signChallenge(challenge: ByteArray): String {
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(getOrCreateKeyPair().private)
        sig.update(challenge)
        return Base64.getEncoder().encodeToString(sig.sign())
    }

    fun verifyChallenge(publicKeyBase64: String, challenge: ByteArray, signatureBase64: String): Boolean {
        return runCatching {
            val pubBytes = Base64.getDecoder().decode(publicKeyBase64)
            val pubKey: PublicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(pubBytes))
            val sig = Signature.getInstance("SHA256withECDSA")
            sig.initVerify(pubKey)
            sig.update(challenge)
            sig.verify(Base64.getDecoder().decode(signatureBase64))
        }.getOrDefault(false)
    }

    fun computeFingerprint(publicKeyBase64: String): String? {
        return runCatching {
            val pubBytes = Base64.getDecoder().decode(publicKeyBase64)
            Sha256Utils.digestBytes(pubBytes)
        }.getOrNull()
    }
}
