package com.remote360.app.security

import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Provides strict TLS validation by default and explicit per-device TOFU SHA-256
 * certificate pinning for local smart TV protocols (Android TV v2, Samsung Tizen WSS,
 * LG webOS WSS) that use device-generated self-signed certificates.
 *
 * NEVER disables certificate validation globally.
 */
object TlsPinningManager {

    fun sha256Fingerprint(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    fun systemDefaultTrustManager(): X509TrustManager {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    /**
     * Creates an SSLContext using strict system trust validation.
     */
    fun createStrictSslContext(): Pair<SSLSocketFactory, X509TrustManager> {
        val tm = systemDefaultTrustManager()
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf<TrustManager>(tm), SecureRandom())
        return ctx.socketFactory to tm
    }

    /**
     * Creates a TrustManager that validates against a previously pinned SHA-256 fingerprint
     * (or accepts and reports the fingerprint during explicit user-initiated pairing only).
     * If a pinned certificate changes unexpectedly, the handshake is rejected with CertificateException.
     */
    fun createPinnedTrustManager(
        expectedSha256: String?,
        allowFirstUseCapture: Boolean,
        onFingerprintCaptured: ((String) -> Unit)? = null
    ): X509TrustManager {
        val systemTm = systemDefaultTrustManager()
        return object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                systemTm.checkClientTrusted(chain, authType)
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (chain.isNullOrEmpty()) {
                    throw CertificateException("Empty server certificate chain")
                }
                val leaf = chain[0]
                val actualFingerprint = sha256Fingerprint(leaf)

                // First check if system CA validates the certificate
                val systemValid = try {
                    systemTm.checkServerTrusted(chain, authType)
                    true
                } catch (_: CertificateException) {
                    false
                }

                if (expectedSha256 != null) {
                    if (!actualFingerprint.equals(expectedSha256, ignoreCase = true)) {
                        throw CertificateException(
                            "Pinned TLS certificate mismatch! Expected $expectedSha256 but got $actualFingerprint"
                        )
                    }
                    return
                }

                if (systemValid) {
                    onFingerprintCaptured?.invoke(actualFingerprint)
                    return
                }

                if (allowFirstUseCapture) {
                    onFingerprintCaptured?.invoke(actualFingerprint)
                    return
                }

                throw CertificateException(
                    "Untrusted device certificate ($actualFingerprint). Pair the device explicitly to pin its certificate."
                )
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = systemTm.acceptedIssuers
        }
    }

    fun createPinnedSslSocketFactory(
        expectedSha256: String?,
        allowFirstUseCapture: Boolean,
        keyManagers: Array<KeyManager>? = null,
        onFingerprintCaptured: ((String) -> Unit)? = null
    ): Pair<SSLSocketFactory, X509TrustManager> {
        val tm = createPinnedTrustManager(expectedSha256, allowFirstUseCapture, onFingerprintCaptured)
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(keyManagers, arrayOf<TrustManager>(tm), SecureRandom())
        return ctx.socketFactory to tm
    }
}
