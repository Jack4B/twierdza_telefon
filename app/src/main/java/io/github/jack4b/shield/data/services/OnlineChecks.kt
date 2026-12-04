package io.github.jack4b.shield.data.services

import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.AppText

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
            return OnlineVerdict(service, OnlineVerdict.Level.ERROR, AppText.get(R.string.oc_no_conn, "Google"), e.message)
        }
        return when (response.code) {
            200 -> parse(response.body)
            400, 401, 403 -> OnlineVerdict(service, OnlineVerdict.Level.ERROR, AppText.get(R.string.oc_google_key), AppText.get(R.string.oc_google_key_hint))
            429 -> OnlineVerdict(service, OnlineVerdict.Level.ERROR, AppText.get(R.string.oc_google_limit), AppText.get(R.string.oc_try_later))
            else -> OnlineVerdict(service, OnlineVerdict.Level.ERROR, AppText.get(R.string.oc_error_of, "Google Safe Browsing"), "HTTP ${response.code}")
        }
    }

    internal fun parse(body: String): OnlineVerdict {
        val service = ExternalService.GOOGLE_SAFE_BROWSING
        val matches = runCatching { JSONObject(body).optJSONArray("matches") }.getOrNull()
        if (matches == null || matches.length() == 0) {
            return OnlineVerdict(service, OnlineVerdict.Level.CLEAN, AppText.get(R.string.oc_google_clean))
        }
        val types = (0 until matches.length()).map { matches.getJSONObject(it).optString("threatType") }.toSet()
        return OnlineVerdict(service, OnlineVerdict.Level.MALICIOUS, AppText.get(R.string.oc_google_bad), types.joinToString { threatName(it) })
    }

    private fun threatName(type: String) = when (type) {
        "SOCIAL_ENGINEERING" -> AppText.get(R.string.oc_t_phishing)
        "MALWARE" -> AppText.get(R.string.oc_t_malware)
        "UNWANTED_SOFTWARE" -> AppText.get(R.string.oc_t_unwanted)
        "POTENTIALLY_HARMFUL_APPLICATION" -> AppText.get(R.string.oc_t_harmful)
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
            return OnlineVerdict(service, OnlineVerdict.Level.ERROR, AppText.get(R.string.oc_no_conn, "AbuseIPDB"), e.message)
        }
        return when (response.code) {
            200 -> parse(response.body, clean)
            401, 403 -> OnlineVerdict(service, OnlineVerdict.Level.ERROR, AppText.get(R.string.oc_abuseipdb_key))
            429 -> OnlineVerdict(service, OnlineVerdict.Level.ERROR, AppText.get(R.string.oc_abuseipdb_limit))
            else -> OnlineVerdict(service, OnlineVerdict.Level.ERROR, AppText.get(R.string.oc_error_of, "AbuseIPDB"), "HTTP ${response.code}")
        }
    }

    internal fun parse(body: String, ip: String): OnlineVerdict {
        val service = ExternalService.ABUSEIPDB
        val data = runCatching { JSONObject(body).getJSONObject("data") }.getOrNull()
            ?: return OnlineVerdict(service, OnlineVerdict.Level.ERROR, AppText.get(R.string.oc_unexpected, "AbuseIPDB"))
        val score = data.optInt("abuseConfidenceScore")
        val reports = data.optInt("totalReports")
        val where = listOf(data.optString("countryCode"), data.optString("isp")).filter { it.isNotBlank() && it != "null" }.joinToString(" · ")
        val detail = AppText.get(R.string.oc_abuse_reports, reports) + if (where.isNotEmpty()) " · $where" else ""
        val level = when {
            score >= 50 -> OnlineVerdict.Level.MALICIOUS
            score >= 10 -> OnlineVerdict.Level.SUSPICIOUS
            reports == 0 -> OnlineVerdict.Level.UNKNOWN
            else -> OnlineVerdict.Level.CLEAN
        }
        return OnlineVerdict(service, level, AppText.get(R.string.oc_abuse_title, score), detail, "https://www.abuseipdb.com/check/$ip")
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
            OnlineVerdict(s, level, AppText.get(R.string.oc_vt_found, flagged, total), AppText.get(R.string.oc_vt_detail, malicious, suspicious), reportUrl)
        }
        VirusTotalResult.NotFound -> OnlineVerdict(s, OnlineVerdict.Level.UNKNOWN, AppText.get(R.string.oc_vt_unknown), AppText.get(R.string.oc_vt_unknown_hint))
        VirusTotalResult.InvalidKey -> OnlineVerdict(s, OnlineVerdict.Level.ERROR, AppText.get(R.string.oc_vt_key))
        VirusTotalResult.RateLimited -> OnlineVerdict(s, OnlineVerdict.Level.ERROR, AppText.get(R.string.oc_vt_limit), AppText.get(R.string.oc_vt_limit_hint))
        is VirusTotalResult.Failure -> OnlineVerdict(s, OnlineVerdict.Level.ERROR, AppText.get(R.string.oc_vt_error), message)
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
            // Skrót pustego pliku: OpenTIP zna go (200) albo nie (404) — oba znaczą, że klucz działa.
            ExternalService.KASPERSKY_OPENTIP -> classify(
                Http.request("https://opentip.kaspersky.com/api/v1/search/hash?request=$EMPTY_SHA256", headers = mapOf("x-api-key" to key)).code,
                ok = setOf(200, 404),
            )
            ExternalService.KOODOUS -> classify(
                Http.request("https://developer.koodous.com/apks/$EMPTY_SHA256/", headers = mapOf("Authorization" to "Token $key")).code,
                ok = setOf(200, 404),
            )
            ExternalService.TELLOWS -> {
                val r = Http.request("https://www.tellows.pl/basic/num/732202060?json=1&partner=tarcza&apikey=$key")
                if (r.code == 200 && "\"score\"" in r.body) KeyTestResult.Valid else classify(r.code, ok = emptySet())
            }
            else -> KeyTestResult.Failed(AppText.get(R.string.oc_no_key_test))
        }
    } catch (e: IOException) {
        KeyTestResult.Failed(e.message ?: AppText.get(R.string.err_no_connection))
    }

    private const val EMPTY_SHA256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

    private fun classify(code: Int, ok: Set<Int>): KeyTestResult = when {
        code in ok -> KeyTestResult.Valid
        code == 401 || code == 403 -> KeyTestResult.Invalid
        else -> KeyTestResult.Failed(AppText.get(R.string.err_http, code))
    }
}
