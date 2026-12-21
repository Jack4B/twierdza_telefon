package io.github.jack4b.shield.data.adblock

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Klient DNS-over-TLS (DoT, RFC 7858 — port 853) z weryfikacją certyfikatu i nazwy hosta (SNI).
 * Alternatywa dla DoH w sieciach, które blokują DoH po HTTPS/443.
 */
object DotClient {
    private const val DOT_PORT = 853
    private const val TIMEOUT_MS = 4_000
    private const val MAX_RESPONSE = 4_096

    /** Czas odpowiedzi serwera (ms) na zapytanie o example.com albo null. */
    fun probe(host: String): Long? {
        val start = System.nanoTime()
        return query(host, DohClient.aQuery("example.com"))?.let { (System.nanoTime() - start) / 1_000_000 }
    }

    fun query(host: String, dnsPayload: ByteArray): ByteArray? = runCatching {
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val socket = (factory.createSocket() as SSLSocket)
        socket.use { s ->
            s.soTimeout = TIMEOUT_MS
            s.connect(InetSocketAddress(host, DOT_PORT), TIMEOUT_MS)
            s.startHandshake()
            val verified = HttpsURLConnection.getDefaultHostnameVerifier().verify(host, s.session)
            if (!verified) return@runCatching null

            val out = DataOutputStream(s.outputStream)
            out.writeShort(dnsPayload.size)
            out.write(dnsPayload)
            out.flush()

            val input = DataInputStream(s.inputStream)
            val len = input.readUnsignedShort()
            if (len <= 0 || len > MAX_RESPONSE) return@runCatching null
            val response = ByteArray(len)
            input.readFully(response)
            response
        }
    }.getOrNull()
}
