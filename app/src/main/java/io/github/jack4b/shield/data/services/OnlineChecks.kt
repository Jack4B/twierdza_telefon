package io.github.jack4b.shield.data.services

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Base64

/** Wspólny wynik sprawdzenia online — jeden język dla VirusTotal, Safe Browsing i AbuseIPDB. */
data class OnlineVerdict(
    val service: ExternalService,
    val level: Level,
    val title: String,
    val detail: String? = null,
    val reportUrl: String? = null,
) {
    enum class Level { CLEAN, SUSPICIOUS, MALICIOUS, UNKNOWN, ERROR }
}

/** Google Safe Browsing Lookup API v4. Klucz w nagłówku `X-Goog-Api-Key` (nie w adresie). */
class SafeBrowsingClient {

    suspend fun check(apiKey: String, url: String): OnlineVerdict {
        val service = ExternalService.GOOGLE_SAFE_BROWSING
        val body = JSONObject()
            .put("client", JSONObject().put("clientId", "tarcza-foss").put("clientVersion", "1"))
            .put(
                "threatInfo",
                JSONObject()
                    .put("threatTypes", JSONArray(THREAT_TYPES))
                    .put("platformTypes", JSONArray(listOf("ANY_PLATFORM")))
                    .put("threatEntryTypes", JSONArray(listOf("URL")))
                    .put("threatEntries", JSONArray().put(JSONObject().put("url", url))),
            )
            .toString()
        val response = try {
            Http.request(ENDPOINT, "POST", mapOf("X-Goog-Api-Key" to apiKey), body)
        } catch (e: IOException) {
            return OnlineVerdict(service, OnlineVerdict.Level.ERROR, "Brak połączenia z Google", e.message)
        }
        return when (response.code) {
            200 -> parse(response.body)
            400, 401, 403 -> OnlineVerdict(service, OnlineVerdict.Level.ERROR, "Klucz Google odrzucony", "Sprawdź, czy Safe Browsing API jest włączone dla tego klucza.")
            429 -> OnlineVerdict(service, OnlineVerdict.Level.ERROR, "Limit zapytań Google", "Spróbuj za chwilę.")
            else -> OnlineVerdict(service, OnlineVerdict.Level.ERROR, "Błąd Google Safe Browsing", "HTTP ${response.code}")
        }
    }

    internal fun parse(body: String): OnlineVerdict {
        val service = ExternalService.GOOGLE_SAFE_BROWSING
        val matches = runCatching { JSONObject(body).optJSONArray("matches") }.getOrNull()
        if (matches == null || matches.length() == 0) {
            return OnlineVerdict(service, OnlineVerdict.Level.CLEAN, "Google: brak na liście zagrożeń")
        }
        val types = (0 until matches.length()).map { matches.getJSONObject(it).optString("threatType") }.toSet()
        return OnlineVerdict(service, OnlineVerdict.Level.MALICIOUS, "Google: niebezpieczna strona", types.joinToString { threatName(it) })
    }

    private fun threatName(type: String) = when (type) {
        "SOCIAL_ENGINEERING" -> "phishing / oszustwo"
        "MALWARE" -> "złośliwe oprogramowanie"
        "UNWANTED_SOFTWARE" -> "niechciane oprogramowanie"
        "POTENTIALLY_HARMFUL_APPLICATION" -> "szkodliwa aplikacja"
        else -> type.lowercase()
    }

    companion object {
        const val ENDPOINT = "https://safebrowsing.googleapis.com/v4/threatMatches:find"
        private val THREAT_TYPES = listOf("MALWARE", "SOCIAL_ENGINEERING", "UNWANTED_SOFTWARE", "POTENTIALLY_HARMFUL_APPLICATION")

        /** Oficjalny adres testowy Google — zawsze zwraca trafienie (do testu klucza). */
        const val TEST_URL = "http://testsafebrowsing.appspot.com/s/phishing.html"
    }
}

/** AbuseIPDB v2 — reputacja adresu IP. Klucz w nagłówku `Key`. */
class AbuseIpDbClient {

    suspend fun check(apiKey: String, ip: String): OnlineVerdict {
        val service = ExternalService.ABUSEIPDB
        val clean = ip.trim('[', ']')
        val response = try {
            Http.request(
                "https://api.abuseipdb.com/api/v2/check?ipAddress=${java.net.URLEncoder.encode(clean, "UTF-8")}&maxAgeInDays=90",
                headers = mapOf("Key" to apiKey, "Accept" to "application/json"),
            )
        } catch (e: IOException) {
            return OnlineVerdict(service, OnlineVerdict.Level.ERROR, "Brak połączenia z AbuseIPDB", e.message)
        }
        return when (response.code) {
            200 -> parse(response.body, clean)
            401, 403 -> OnlineVerdict(service, OnlineVerdict.Level.ERROR, "Klucz AbuseIPDB odrzucony")
            429 -> OnlineVerdict(service, OnlineVerdict.Level.ERROR, "Dzienny limit AbuseIPDB wyczerpany")
            else -> OnlineVerdict(service, OnlineVerdict.Level.ERROR, "Błąd AbuseIPDB", "HTTP ${response.code}")
        }
    }

    internal fun parse(body: String, ip: String): OnlineVerdict {
        val service = ExternalService.ABUSEIPDB
        val data = runCatching { JSONObject(body).getJSONObject("data") }.getOrNull()
            ?: return OnlineVerdict(service, OnlineVerdict.Level.ERROR, "Nieoczekiwana odpowiedź AbuseIPDB")
        val score = data.optInt("abuseConfidenceScore")
        val reports = data.optInt("totalReports")
        val where = listOf(data.optString("countryCode"), data.optString("isp")).filter { it.isNotBlank() && it != "null" }.joinToString(" · ")
        val detail = "Zgłoszeń: $reports" + if (where.isNotEmpty()) " · $where" else ""
        val level = when {
            score >= 50 -> OnlineVerdict.Level.MALICIOUS
            score >= 10 -> OnlineVerdict.Level.SUSPICIOUS
            reports == 0 -> OnlineVerdict.Level.UNKNOWN
            else -> OnlineVerdict.Level.CLEAN
        }
        return OnlineVerdict(service, level, "AbuseIPDB: $score% pewności nadużyć", detail, "https://www.abuseipdb.com/check/$ip")
    }
}

/** VirusTotal → wspólny format. */
fun VirusTotalResult.toVerdict(): OnlineVerdict {
    val s = ExternalService.VIRUSTOTAL
    return when (this) {
        is VirusTotalResult.Found -> {
            val flagged = malicious + suspicious
            val level = when {
                malicious > 0 -> OnlineVerdict.Level.MALICIOUS
                suspicious > 0 -> OnlineVerdict.Level.SUSPICIOUS
                else -> OnlineVerdict.Level.CLEAN
            }
            OnlineVerdict(s, level, "VirusTotal: $flagged z $total silników ostrzega", "Złośliwe: $malicious, podejrzane: $suspicious", reportUrl)
        }
        VirusTotalResult.NotFound -> OnlineVerdict(s, OnlineVerdict.Level.UNKNOWN, "VirusTotal nie zna tego linku", "Nowy link to też sygnał — zachowaj ostrożność.")
        VirusTotalResult.InvalidKey -> OnlineVerdict(s, OnlineVerdict.Level.ERROR, "Klucz VirusTotal odrzucony")
        VirusTotalResult.RateLimited -> OnlineVerdict(s, OnlineVerdict.Level.ERROR, "Limit VirusTotal", "Darmowy klucz: 4 zapytania na minutę.")
        is VirusTotalResult.Failure -> OnlineVerdict(s, OnlineVerdict.Level.ERROR, "VirusTotal: błąd", message)
    }
}

sealed interface KeyTestResult {
    data object Valid : KeyTestResult
    data object Invalid : KeyTestResult
    data class Failed(val message: String) : KeyTestResult
}

/** Lekkie sprawdzenie, czy klucz działa — wywoływane tylko przyciskiem „Testuj klucz”. */
object KeyTester {
    suspend fun test(service: ExternalService, key: String): KeyTestResult = try {
        when (service) {
            ExternalService.VIRUSTOTAL -> {
                val id = Base64.getUrlEncoder().withoutPadding().encodeToString("https://www.google.com/".toByteArray())
                classify(Http.request("https://www.virustotal.com/api/v3/urls/$id", headers = mapOf("x-apikey" to key)).code, ok = setOf(200, 404))
            }
            ExternalService.URLHAUS -> {
                val r = Http.request("https://urlhaus-api.abuse.ch/v1/urls/recent/limit/1/", headers = mapOf("Auth-Key" to key))
                if (r.code == 200 && "\"ok\"" in r.body) KeyTestResult.Valid else classify(r.code, ok = emptySet())
            }
            ExternalService.THREATFOX -> {
                val r = Http.request(
                    "https://threatfox-api.abuse.ch/api/v1/", "POST", mapOf("Auth-Key" to key),
                    """{"query":"search_ioc","search_term":"127.0.0.1"}""",
                )
                if (r.code == 200 && "query_status" in r.body && "auth_key" !in r.body) KeyTestResult.Valid else classify(r.code, ok = emptySet())
            }
            ExternalService.GOOGLE_SAFE_BROWSING -> {
                val v = SafeBrowsingClient().check(key, SafeBrowsingClient.TEST_URL)
                if (v.level == OnlineVerdict.Level.MALICIOUS) KeyTestResult.Valid
                else if (v.title.contains("odrzucony")) KeyTestResult.Invalid else KeyTestResult.Failed(v.title)
            }
            ExternalService.MALWAREBAZAAR -> {
                val r = Http.request(
                    "https://mb-api.abuse.ch/api/v1/", "POST",
                    mapOf("Auth-Key" to key, "Content-Type" to "application/x-www-form-urlencoded"),
                    "query=get_file_type&file_type=apk&limit=1",
                )
                if (r.code == 200 && "\"ok\"" in r.body) KeyTestResult.Valid else classify(r.code, ok = emptySet())
            }
            ExternalService.PHONEBLOCK -> {
                val r = Http.request("https://phoneblock.net/phoneblock/api/test", headers = mapOf("Authorization" to "Bearer $key"))
                classify(r.code, ok = setOf(200))
            }
            ExternalService.ABUSEIPDB -> classify(
                Http.request("https://api.abuseipdb.com/api/v2/check?ipAddress=127.0.0.1", headers = mapOf("Key" to key, "Accept" to "application/json")).code,
                ok = setOf(200),
            )
            else -> KeyTestResult.Failed("Ten serwis nie ma testu klucza")
        }
    } catch (e: IOException) {
        KeyTestResult.Failed(e.message ?: "Brak połączenia")
    }

    private fun classify(code: Int, ok: Set<Int>): KeyTestResult = when {
        code in ok -> KeyTestResult.Valid
        code == 401 || code == 403 -> KeyTestResult.Invalid
        else -> KeyTestResult.Failed("Serwer odpowiedział: HTTP $code")
    }
}
