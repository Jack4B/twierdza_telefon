package io.github.jack4b.shield.desktop

import io.github.jack4b.shield.engine.call.CallSourceResult
import io.github.jack4b.shield.engine.call.CallVerdictLevel
import io.github.jack4b.shield.engine.call.CombinedCallReputation
import io.github.jack4b.shield.engine.call.PolishCallReputation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import kotlin.math.log2

/**
 * Dodatkowe sprawdzanie online na żądanie użytkownika:
 * 1) Polskie bazy spamu telefonicznego (OdebraćTelefon.pl, Nieznany-Numer.pl, Tellows.pl, PhoneBlock)
 * 2) Prywatne sprawdzanie wycieku hasła metodą k-anonimowości (Have I Been Pwned — wysyłane tylko 5 znaków SHA-1!)
 */
object DesktopOnlineChecks {

    private fun fetchHtml(url: String, headers: Map<String, String> = emptyMap()): String? = runCatching {
        val c = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 10_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Tarcza-FOSS/$appVersion")
            c.setRequestProperty("Accept-Language", "pl-PL,pl;q=0.9,en;q=0.5")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (c.responseCode !in 200..299) return@runCatching null
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    /** Równoległe sprawdzanie numeru w polskich bazach spamu + opcjonalnie PhoneBlock (wyłącznie na żądanie). */
    suspend fun checkPhoneReputation(e164: String, store: Store): CombinedCallReputation = withContext(Dispatchers.IO) {
        val nat = PolishCallReputation.nationalPl(e164)
        val results = coroutineScope {
            val jobs = buildList {
                if (nat != null) {
                    add(async {
                        fetchHtml("https://www.odebractelefon.pl/numer-telefonu/$nat")
                            ?.let(PolishCallReputation::parseOdebracTelefon)
                    })
                    add(async {
                        fetchHtml("https://www.nieznany-numer.pl/numer/$nat")
                            ?.let(PolishCallReputation::parseNieznanyNumer)
                    })
                    add(async {
                        fetchHtml("https://www.tellows.pl/num/$nat")
                            ?.let(PolishCallReputation::parseTellows)
                    })
                }
                store.apiKey("phoneblock")?.let { token ->
                    add(async { queryPhoneBlock(e164, token) })
                }
            }
            jobs.awaitAll().filterNotNull()
        }
        PolishCallReputation.combine(e164, results, checkedAt = System.currentTimeMillis())
    }

    private fun queryPhoneBlock(e164: String, token: String): CallSourceResult? {
        val clean = e164.replace("+", "%2B")
        val body = fetchHtml(
            "https://phoneblock.net/phoneblock/api/num/$clean?format=json",
            mapOf("Authorization" to "Bearer $token", "Accept" to "application/json"),
        ) ?: return null
        return runCatching {
            val j = JSONObject(body)
            val votes = j.optInt("votes", 0)
            val white = j.optBoolean("whiteListed", false)
            val rating = j.optString("rating", "").takeIf { it.isNotBlank() && it != "A_LEGITIMATE" }
            val level = when {
                white -> CallVerdictLevel.SAFE
                votes >= 4 -> CallVerdictLevel.SPAM
                votes >= 1 -> CallVerdictLevel.SUSPICIOUS
                else -> CallVerdictLevel.NEUTRAL
            }
            CallSourceResult(
                sourceId = PolishCallReputation.SOURCE_PHONEBLOCK,
                sourceName = "PhoneBlock",
                level = level,
                negativeCount = if (white) 0 else votes,
                positiveCount = if (white) 1 else 0,
                category = rating,
            )
        }.getOrNull()
    }

    // ---------------- Sprawdzanie siły hasła (offline) + wycieków HIBP (k-anonymity, tylko 5 znaków SHA-1) ----------------

    data class PasswordStrength(
        val length: Int,
        val entropyBits: Int,
        val score: Int, // 0..4
        val label: String,
        val tips: List<String>,
    )

    fun evaluatePasswordStrength(password: String): PasswordStrength {
        val hasLower = password.any { it in 'a'..'z' }
        val hasUpper = password.any { it in 'A'..'Z' }
        val hasDigit = password.any { it.isDigit() }
        val hasSymbol = password.any { !it.isLetterOrDigit() }
        var pool = 0
        if (hasLower) pool += 26
        if (hasUpper) pool += 26
        if (hasDigit) pool += 10
        if (hasSymbol) pool += 32
        val entropy = if (pool > 0 && password.isNotEmpty()) (password.length * log2(pool.toDouble())).toInt() else 0
        val tips = buildList {
            if (password.length < 12) add("Użyj co najmniej 12–16 znaków (długie hasło jest wielokrotnie trudniejsze do złamania).")
            if (!hasUpper || !hasLower) add("Połącz małe i wielkie litery.")
            if (!hasDigit) add("Dodaj cyfry.")
            if (!hasSymbol) add("Dodaj znak specjalny (np. !, #, %, -).")
        }
        val score = when {
            password.length < 8 || entropy < 35 -> 0
            password.length < 10 || entropy < 50 -> 1
            password.length < 12 || entropy < 65 -> 2
            entropy < 85 -> 3
            else -> 4
        }
        val label = when (score) {
            0 -> "Bardzo słabe"
            1 -> "Słabe"
            2 -> "Średnie"
            3 -> "Mocne"
            else -> "Bardzo mocne"
        }
        return PasswordStrength(password.length, entropy, score, label, tips)
    }

    /**
     * Sprawdza hasło w bazie wycieków Have I Been Pwned metodą k-anonimowości:
     * lokalnie liczy SHA-1 i wysyła TYLKO pierwsze 5 znaków skrótu (hasło nigdy nie opuszcza komputera).
     * Zwraca liczbę wycieków (0 = nie znaleziono).
     */
    suspend fun checkPasswordBreach(password: String): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val sha1 = MessageDigest.getInstance("SHA-1")
                .digest(password.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02X".format(it) }
            val prefix = sha1.substring(0, 5)
            val suffix = sha1.substring(5)
            val c = URI("https://api.pwnedpasswords.com/range/$prefix").toURL().openConnection() as HttpURLConnection
            val body = try {
                c.connectTimeout = 10_000
                c.readTimeout = 10_000
                c.setRequestProperty("User-Agent", "Tarcza-Windows/$appVersion (FOSS)")
                c.setRequestProperty("Add-Padding", "true")
                require(c.responseCode in 200..299) { "HIBP HTTP ${c.responseCode}" }
                c.inputStream.bufferedReader().use { it.readText() }
            } finally {
                c.disconnect()
            }
            parseHibpRange(body, suffix)
        }
    }

    internal fun parseHibpRange(body: String, suffix: String): Long {
        val target = suffix.uppercase()
        body.lineSequence().forEach { line ->
            val sep = line.indexOf(':')
            if (sep > 0 && line.substring(0, sep).trim().equals(target, ignoreCase = true)) {
                return line.substring(sep + 1).trim().toLongOrNull() ?: 0L
            }
        }
        return 0L
    }
}
