package app.cwp.localshare.core.security

import app.cwp.localshare.core.common.util.Sha256Utils
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Security
import java.security.cert.X509Certificate
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Provides TLS 1.2/1.3 SSLContext backed by an X.509 certificate tied to the device's ECDSA identity.
 * Supports fingerprint pinning when peer fingerprint is known from QR or NSD TXT records.
 */
@Singleton
class LocalTlsManager @Inject constructor(
    private val identityManager: DeviceIdentityManager
) {
    private val random = SecureRandom()

    init {
        if (Security.getProvider("BC") == null) {
            Security.addProvider(BouncyCastleProvider())
        }
    }

    @Volatile
    private var cachedCertificate: X509Certificate? = null

    fun getOrCreateCertificate(): X509Certificate {
        cachedCertificate?.let { cert ->
            if (cert.notAfter.time > System.currentTimeMillis() + 3600_000L) {
                return cert
            }
        }
        synchronized(this) {
            val keyPair = identityManager.getOrCreateKeyPair()
            val cert = generateSelfSignedCertificate(keyPair, identityManager.getDeviceId())
            cachedCertificate = cert
            return cert
        }
    }

    fun getCertificateFingerprint(): String =
        Sha256Utils.digestBytes(getOrCreateCertificate().encoded)

    fun createServerSslContext(): SSLContext {
        val keyPair = identityManager.getOrCreateKeyPair()
        val cert = getOrCreateCertificate()
        val password = CharArray(0)
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, password)
            setKeyEntry("localshare", keyPair.private, password, arrayOf(cert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keyStore, password)
        }
        return createTlsContext().apply {
            init(kmf.keyManagers, null, random)
        }
    }

    fun createClientSslContext(expectedCertFingerprint: String? = null): SSLContext {
        val keyPair = identityManager.getOrCreateKeyPair()
        val cert = getOrCreateCertificate()
        val password = CharArray(0)
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, password)
            setKeyEntry("localshare", keyPair.private, password, arrayOf(cert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keyStore, password)
        }
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val peerCert = chain?.firstOrNull()
                    ?: throw java.security.cert.CertificateException("Missing peer TLS certificate")
                if (!expectedCertFingerprint.isNullOrBlank()) {
                    val actual = Sha256Utils.digestBytes(peerCert.encoded)
                    if (!actual.equals(expectedCertFingerprint, ignoreCase = true)) {
                        throw java.security.cert.CertificateException(
                            "Peer TLS certificate fingerprint mismatch"
                        )
                    }
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return createTlsContext().apply {
            init(kmf.keyManagers, arrayOf<TrustManager>(trustManager), random)
        }
    }

    fun configureServerSocket(serverSocket: SSLServerSocket) {
        val supported = serverSocket.supportedProtocols.toSet()
        val preferred = listOf("TLSv1.3", "TLSv1.2").filter { it in supported }
        if (preferred.isNotEmpty()) {
            serverSocket.enabledProtocols = preferred.toTypedArray()
        }
    }

    fun configureClientSocket(socket: SSLSocket) {
        val supported = socket.supportedProtocols.toSet()
        val preferred = listOf("TLSv1.3", "TLSv1.2").filter { it in supported }
        if (preferred.isNotEmpty()) {
            socket.enabledProtocols = preferred.toTypedArray()
        }
    }

    private fun createTlsContext(): SSLContext =
        runCatching { SSLContext.getInstance("TLSv1.3") }
            .getOrElse { SSLContext.getInstance("TLSv1.2") }

    companion object {
        fun generateSelfSignedCertificate(keyPair: KeyPair, deviceId: String): X509Certificate {
            val now = System.currentTimeMillis()
            val notBefore = Date(now - 60_000L)
            val notAfter = Date(now + 7L * 24L * 3600L * 1000L)
            val subject = X500Name("CN=LocalShare-$deviceId, O=CWP, OU=LocalShare")
            val serial = BigInteger(64, SecureRandom()).abs().max(BigInteger.ONE)
            val builder = JcaX509v3CertificateBuilder(
                subject,
                serial,
                notBefore,
                notAfter,
                subject,
                keyPair.public
            )
            val signer = JcaContentSignerBuilder("SHA256withECDSA")
                .build(keyPair.private)
            val holder = builder.build(signer)
            return JcaX509CertificateConverter().getCertificate(holder)
        }
    }
}
