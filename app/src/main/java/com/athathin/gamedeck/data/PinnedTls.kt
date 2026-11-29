package com.athathin.gamedeck.data

import android.annotation.SuppressLint
import android.util.Base64
import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Trusts exactly one certificate: the one whose SHA-256 fingerprint came in the QR code. GameDeck's certificate is its own (no
 * authority signed it), so the usual checks can't apply; comparing the whole certificate with the one shown on the PC's screen
 * is stricter than they are: nothing else on the network can pass for the PC. (Lint warns about every trust manager of an
 * app's own; this one rejects everything but that one certificate.)
 */
@SuppressLint("CustomX509TrustManager")
class PinnedTrustManager(private val fingerprint: String) : X509TrustManager {
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("No certificate")
        if (fingerprintOf(leaf.encoded) != fingerprint)
            throw CertificateException("This isn't the PC GameDeck was paired with")
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
        throw CertificateException("Not used")

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    companion object {
        /** SHA-256, base64url without padding: the same text GameDeck puts in the QR code. */
        fun fingerprintOf(der: ByteArray): String =
            Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(der), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

        /** An HTTP client that only talks to the pinned certificate. */
        fun client(fingerprint: String): OkHttpClient {
            val trust = PinnedTrustManager(fingerprint)
            val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), SecureRandom()) }

            return OkHttpClient.Builder()
                .sslSocketFactory(tls.socketFactory, trust)
                // the certificate carries no address (the PC's address changes): the pinned fingerprint is the check instead
                .hostnameVerifier { _, _ -> true }
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
        }
    }
}
