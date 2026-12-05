package io.github.jack4b.shield.data.security

import io.github.jack4b.shield.engine.security.HibpKAnonymity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Wynik sprawdzania wycieku hasła przez HIBP Pwned Passwords (k-anonymity). */
data class PasswordCheckResult(
    val breachCount: Int,
    val strength: HibpKAnonymity.PasswordStrength,
    val prefixSent: String,
)

/**
 * Klient Have I Been Pwned Pwned Passwords w modelu k-anonymity:
 * - hasło jest zamieniane na SHA-1 lokalnie i tablica znaków natychmiast zerowana,
 * - do API wysyłane są WYŁĄCZNIE pierwsze 5 znaków skrótu + nagłówek `Add-Padding: true`,
 * - dopasowanie pozostałych 35 znaków odbywa się w całości na telefonie.
 */
object HibpClient {

    suspend fun checkPassword(password: CharArray): Result<PasswordCheckResult> = withContext(Dispatchers.IO) {
        val strength = HibpKAnonymity.evaluateStrength(password)
        val sha1 = HibpKAnonymity.sha1Hex(password)
        val prefix = HibpKAnonymity.prefix(sha1)
        val suffix = HibpKAnonymity.suffix(sha1)
        runCatching {
            val conn = (URL("${HibpKAnonymity.RANGE_API}$prefix").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "Tarcza-Shield-Android")
                setRequestProperty("Add-Padding", "true")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) throw IOException("HTTP $code")
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val count = HibpKAnonymity.parseRangeResponse(body, suffix)
                PasswordCheckResult(count, strength, prefix)
            } finally {
                conn.disconnect()
            }
        }
    }
}
