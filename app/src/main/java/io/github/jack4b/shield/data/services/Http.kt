package io.github.jack4b.shield.data.services

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Odpowiedź HTTP (treść tylko do limitu — to małe odpowiedzi API). */
data class HttpResponse(val code: Int, val body: String, val location: String? = null)

/**
 * Minimalny klient HTTPS bez dodatkowych bibliotek. Klucze API zawsze w nagłówkach, nigdy w adresie.
 * Nie podąża za przekierowaniami (świadomie — patrz [io.github.jack4b.shield.data.links.Unshortener]).
 */
object Http {
    private const val MAX_BODY = 2 * 1024 * 1024

    suspend fun request(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        timeoutMs: Int = 15_000,
    ): HttpResponse = withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.instanceFollowRedirects = false
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.useCaches = false
            connection.setRequestProperty("User-Agent", "Tarcza (FOSS)")
            headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
            if (body != null) {
                connection.doOutput = true
                if (headers.keys.none { it.equals("Content-Type", ignoreCase = true) }) {
                    connection.setRequestProperty("Content-Type", "application/json")
                }
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            val stream = if (code >= 400) connection.errorStream else connection.inputStream
            val text = stream?.use { input ->
                val bytes = input.readNBytesCompat(MAX_BODY)
                bytes.decodeToString()
            }.orEmpty()
            HttpResponse(code, text, connection.getHeaderField("Location"))
        } catch (e: IOException) {
            throw e
        } finally {
            connection.disconnect()
        }
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}
