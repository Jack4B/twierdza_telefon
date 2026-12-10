package io.github.jack4b.shield.data.adblock

import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * DNS przez HTTPS (RFC 8484, POST `application/dns-message`). Połączenie nie jest zamykane po zapytaniu
 * (`disconnect()` zrywałby keep-alive), więc kolejne zapytania nie powtarzają uzgadniania TLS.
 * Wywoływane z procesu Tarczy, który omija własny VPN.
 */
object DohClient {

    fun query(url: String, payload: ByteArray, timeoutMs: Int = 4_000): ByteArray? =
        queryOnce(url, payload, timeoutMs, forceClose = false)
            ?: queryOnce(url, payload, timeoutMs, forceClose = true)

    private fun queryOnce(url: String, payload: ByteArray, timeoutMs: Int, forceClose: Boolean): ByteArray? = runCatching {
        val c = URL(url).openConnection() as HttpsURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.doOutput = true
        c.useCaches = false
        c.setRequestProperty("Content-Type", "application/dns-message")
        c.setRequestProperty("Accept", "application/dns-message")
        if (forceClose) c.setRequestProperty("Connection", "close")
        c.outputStream.use { it.write(payload) }
        if (c.responseCode != 200) {
            c.errorStream?.use { it.readBytes() } // opróżnij, żeby połączenie wróciło do puli
            return@runCatching null
        }
        c.inputStream.use { it.readBytes() }.takeIf { it.size >= 12 }
    }.getOrNull()

    /** Czy adres wygląda jak serwer DoH (https, host, ścieżka). */
    fun isValidUrl(url: String): Boolean = runCatching {
        val u = URL(url.trim())
        u.protocol == "https" && u.host.contains('.') && u.query == null
    }.getOrDefault(false)

    /** Test: zapytanie A o [host]; czas odpowiedzi w ms albo null. */
    fun probe(url: String, host: String = "example.com"): Long? {
        val start = System.nanoTime()
        val answer = query(url, aQuery(host), timeoutMs = 5_000) ?: return null
        val rcode = answer[3].toInt() and 0x0F
        val isResponse = answer[2].toInt() and 0x80 != 0
        return if (isResponse && rcode == 0) (System.nanoTime() - start) / 1_000_000 else null
    }

    /** Minimalne zapytanie DNS typu A (id 0 — zalecane w RFC 8484 dla pamięci podręcznej). */
    internal fun aQuery(host: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0, 0, 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0))
        host.trimEnd('.').split('.').forEach { label ->
            val bytes = label.toByteArray(Charsets.US_ASCII)
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0)
        out.write(byteArrayOf(0, 1, 0, 1))
        return out.toByteArray()
    }
}
