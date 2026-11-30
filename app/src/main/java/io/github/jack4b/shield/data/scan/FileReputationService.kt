package io.github.jack4b.shield.data.scan

import android.content.Context
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.AppText
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.Http
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.scan.FileReputation
import io.github.jack4b.shield.engine.scan.FileSource
import io.github.jack4b.shield.engine.scan.FileVerdict
import io.github.jack4b.shield.engine.scan.SourceLevel
import io.github.jack4b.shield.engine.scan.SourceResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.time.LocalDate
import javax.net.ssl.HttpsURLConnection

/** Wynik sprawdzenia pliku we wszystkich gotowych źródłach. */
data class FileReputationReport(
    val sha256: String,
    val results: List<SourceResult>,
    val checkedAt: Long,
) {
    val verdict: FileVerdict get() = FileReputation.combine(results)
    val online: List<SourceResult> get() = results.filter { it.source != FileSource.LOCAL }
}

/**
 * Ocena pliku z kilku źródeł (1.1.0): lokalna baza skrótów → VirusTotal → Kaspersky OpenTIP → Koodous (APK) →
 * CIRCL hashlookup (znane pliki). Wysyłany jest **tylko skrót SHA-256**; sam plik wyłącznie przez [uploadToVirusTotal]
 * po jawnej zgodzie. Źródło online działa tylko z kluczem (gdy wymagany) i zgodą w Serwisach zewnętrznych.
 *
 * Darmowe limity: VirusTotal 4 zapytania/min i 500/dzień — zapytania są rozstawione co ≥ 15 s, a po 480 dziennie
 * VirusTotal jest pomijany do jutra. Wyniki są zapamiętywane (złośliwe 30 dni, pozostałe 3 dni), więc ten sam plik
 * nie zużywa limitu drugi raz.
 */
class FileReputationService(
    context: Context,
    private val feeds: FeedRepository,
    private val keys: ApiKeyStore,
    private val settings: SettingsRepository,
) {
    private val prefs = context.getSharedPreferences("file_reputation", Context.MODE_PRIVATE)
    private val vtGate = Mutex()
    @Volatile private var lastVtCall = 0L

    /** Źródła online gotowe do użycia (klucz, gdy wymagany, + zgoda). */
    suspend fun readyServices(): List<ExternalService> {
        val consent = settings.settings.first().serviceConsent
        val saved = keys.savedKeys.value
        return ExternalService.entries.filter { s ->
            s.checksFiles && s in consent && (s.keyRequirement != io.github.jack4b.shield.data.services.KeyRequirement.REQUIRED || s in saved)
        }
    }

    fun cached(sha256: String): FileReputationReport? {
        val raw = prefs.getString(sha256.lowercase(), null) ?: return null
        val report = runCatching { decode(sha256.lowercase(), JSONObject(raw)) }.getOrNull() ?: return null
        val ttl = if (report.verdict == FileVerdict.DANGEROUS) 30L * DAY else 3L * DAY
        return report.takeIf { System.currentTimeMillis() - it.checkedAt < ttl }
    }

    /**
     * Sprawdza skrót we wszystkich gotowych źródłach równolegle (VirusTotal z zachowaniem limitu).
     * [isApk] — Koodous zna tylko aplikacje na Androida. [force] — pomiń pamięć wyników.
     */
    suspend fun check(sha256: String, isApk: Boolean, force: Boolean = false): FileReputationReport {
        val sha = sha256.lowercase()
        if (!force) cached(sha)?.let { return it }
        val local = feeds.findMalware(sha)?.let { hit ->
            SourceResult(FileSource.LOCAL, SourceLevel.MALICIOUS, listOfNotNull(hit.family, sourceName(hit.source)).joinToString(" · "))
        } ?: SourceResult(FileSource.LOCAL, SourceLevel.UNKNOWN)
        val services = readyServices().filter { it != ExternalService.KOODOUS || isApk }
        val online = coroutineScope {
            services.map { service -> async { runCatching { query(service, sha) }.getOrElse { SourceResult(sourceOf(service), SourceLevel.ERROR, it.message) } } }.awaitAll()
        }
        val report = FileReputationReport(sha, listOf(local) + online, System.currentTimeMillis())
        if (online.isNotEmpty() && online.none { it.level == SourceLevel.ERROR }) store(report)
        return report
    }

    private suspend fun query(service: ExternalService, sha: String): SourceResult = when (service) {
        ExternalService.VIRUSTOTAL -> virusTotal(sha)
        ExternalService.KASPERSKY_OPENTIP -> {
            val key = keys.get(service) ?: return SourceResult(FileSource.OPENTIP, SourceLevel.ERROR, AppText.get(R.string.err_no_key, service.displayName))
            val r = Http.request("$OPENTIP/api/v1/search/hash?request=$sha", headers = mapOf("x-api-key" to key))
            when (r.code) {
                200 -> FileReputation.parseOpenTip(r.body, sha)
                404 -> SourceResult(FileSource.OPENTIP, SourceLevel.UNKNOWN)
                401 -> SourceResult(FileSource.OPENTIP, SourceLevel.ERROR, AppText.get(R.string.fr2_bad_key))
                403 -> SourceResult(FileSource.OPENTIP, SourceLevel.ERROR, AppText.get(R.string.fr2_limit))
                else -> SourceResult(FileSource.OPENTIP, SourceLevel.ERROR, AppText.get(R.string.err_http, r.code))
            }
        }
        ExternalService.KOODOUS -> {
            val headers = keys.get(service)?.let { mapOf("Authorization" to "Token $it") }.orEmpty()
            val r = Http.request("$KOODOUS/apks/$sha/", headers = headers)
            when (r.code) {
                200 -> FileReputation.parseKoodous(r.body, sha)
                404 -> SourceResult(FileSource.KOODOUS, SourceLevel.UNKNOWN)
                401, 403 -> SourceResult(FileSource.KOODOUS, SourceLevel.ERROR, AppText.get(R.string.fr2_bad_key))
                429 -> SourceResult(FileSource.KOODOUS, SourceLevel.ERROR, AppText.get(R.string.fr2_limit))
                else -> SourceResult(FileSource.KOODOUS, SourceLevel.ERROR, AppText.get(R.string.err_http, r.code))
            }
        }
        ExternalService.CIRCL_HASHLOOKUP -> {
            val r = Http.request("$CIRCL/lookup/sha256/$sha", headers = mapOf("Accept" to "application/json"))
            when (r.code) {
                200 -> FileReputation.parseCircl(r.body)
                404 -> SourceResult(FileSource.CIRCL, SourceLevel.UNKNOWN)
                else -> SourceResult(FileSource.CIRCL, SourceLevel.ERROR, AppText.get(R.string.err_http, r.code))
            }
        }
        else -> SourceResult(sourceOf(service), SourceLevel.ERROR)
    }

    /** VirusTotal z limitem darmowego klucza: ≥ 15 s między zapytaniami, maks. [VT_DAILY] dziennie. */
    private suspend fun virusTotal(sha: String): SourceResult {
        val key = keys.get(ExternalService.VIRUSTOTAL)
            ?: return SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR, AppText.get(R.string.err_no_key, "VirusTotal"))
        return vtGate.withLock {
            if (!takeVtQuota()) return@withLock SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR, AppText.get(R.string.fr2_vt_daily))
            val wait = lastVtCall + VT_SPACING_MS - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            lastVtCall = System.currentTimeMillis()
            val r = Http.request("$VT/files/$sha", headers = mapOf("x-apikey" to key, "Accept" to "application/json"))
            when (r.code) {
                200 -> FileReputation.parseVirusTotal(r.body, sha)
                404 -> SourceResult(FileSource.VIRUSTOTAL, SourceLevel.UNKNOWN, reportUrl = null)
                401, 403 -> SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR, AppText.get(R.string.fr2_bad_key))
                429 -> SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR, AppText.get(R.string.fr2_limit))
                else -> SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR, AppText.get(R.string.err_http, r.code))
            }
        }
    }

    /** Dzienny licznik zapytań VirusTotal (część wspólnego limitu 500/dzień zostawiamy na ręczne sprawdzenia linków). */
    private fun takeVtQuota(): Boolean {
        val today = LocalDate.now().toString()
        val used = if (prefs.getString(KEY_VT_DAY, null) == today) prefs.getInt(KEY_VT_COUNT, 0) else 0
        if (used >= VT_DAILY) return false
        prefs.edit().putString(KEY_VT_DAY, today).putInt(KEY_VT_COUNT, used + 1).apply()
        return true
    }

    /**
     * Wysłanie całego pliku do VirusTotal (tylko po jawnej zgodzie — plik staje się dostępny dla płatnych klientów
     * VirusTotal). Do 32 MB zwykły `POST /files`, większe przez `upload_url` (do 650 MB). Potem odpytywanie analizy
     * co 20 s, maks. ok. 4 min. [onProgress] dostaje etap: 0 = wysyłanie, 1 = analiza.
     */
    suspend fun uploadToVirusTotal(
        sha256: String,
        name: String,
        size: Long,
        open: () -> InputStream,
        onProgress: (Int) -> Unit = {},
    ): SourceResult = withContext(Dispatchers.IO) {
        val key = keys.get(ExternalService.VIRUSTOTAL)
            ?: return@withContext SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR, AppText.get(R.string.err_no_key, "VirusTotal"))
        if (size > VT_MAX_UPLOAD) return@withContext SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR, AppText.get(R.string.fr2_too_big))
        try {
            onProgress(0)
            val target = if (size > VT_DIRECT_UPLOAD) {
                vtGate.withLock { lastVtCall = System.currentTimeMillis() }
                val r = Http.request("$VT/files/upload_url", headers = mapOf("x-apikey" to key))
                if (r.code != 200) return@withContext SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR, AppText.get(R.string.err_http, r.code))
                FileReputation.parseVirusTotalUploadUrl(r.body) ?: return@withContext SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR)
            } else {
                "$VT/files"
            }
            val analysisId = multipartUpload(target, key, name, size, open)
                ?: return@withContext SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR, AppText.get(R.string.fr2_upload_failed))
            onProgress(1)
            repeat(12) {
                delay(VT_POLL_MS)
                val r = vtGate.withLock {
                    lastVtCall = System.currentTimeMillis()
                    Http.request("$VT/analyses/$analysisId", headers = mapOf("x-apikey" to key))
                }
                if (r.code == 200) {
                    FileReputation.parseVirusTotalAnalysis(r.body, sha256)?.let { result ->
                        invalidate(sha256)
                        return@withContext result
                    }
                }
            }
            SourceResult(FileSource.VIRUSTOTAL, SourceLevel.UNKNOWN, AppText.get(R.string.fr2_analysis_pending), "https://www.virustotal.com/gui/file/$sha256")
        } catch (e: IOException) {
            SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR, e.message ?: AppText.get(R.string.err_network))
        }
    }

    private fun multipartUpload(url: String, key: String, name: String, size: Long, open: () -> InputStream): String? {
        val boundary = "tarcza-" + java.util.UUID.randomUUID().toString().replace("-", "")
        val safeName = name.replace(Regex("[\"\\r\\n]"), "_").ifBlank { "file" }
        val head = "--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$safeName\"\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray()
        val tail = "\r\n--$boundary--\r\n".toByteArray()
        val c = URL(url).openConnection() as HttpsURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 30_000
            c.readTimeout = 120_000
            c.setFixedLengthStreamingMode(head.size + size + tail.size)
            c.setRequestProperty("x-apikey", key)
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            c.outputStream.use { out ->
                out.write(head)
                open().use { it.copyTo(out, 256 * 1024) }
                out.write(tail)
            }
            if (c.responseCode !in 200..299) return null
            return FileReputation.parseVirusTotalUpload(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }

    fun invalidate(sha256: String) = prefs.edit().remove(sha256.lowercase()).apply()

    private fun store(report: FileReputationReport) {
        val o = JSONObject().put("t", report.checkedAt).put("r", JSONArray().apply {
            report.results.forEach { r ->
                put(JSONObject().put("s", r.source.name).put("l", r.level.name).put("d", r.detail).put("u", r.reportUrl).put("n", r.detections).put("e", r.engines))
            }
        })
        val editor = prefs.edit().putString(report.sha256, o.toString())
        // Pamięć ograniczona do ~400 plików: najstarsze wpisy znikają.
        val entries = prefs.all.filterKeys { it.length == 64 }
        if (entries.size > MAX_CACHE) {
            entries.mapNotNull { (k, v) -> runCatching { k to JSONObject(v as String).getLong("t") }.getOrNull() }
                .sortedBy { it.second }.take(entries.size - MAX_CACHE).forEach { editor.remove(it.first) }
        }
        editor.apply()
    }

    private fun decode(sha: String, o: JSONObject): FileReputationReport {
        val arr = o.getJSONArray("r")
        val results = (0 until arr.length()).map { i ->
            val r = arr.getJSONObject(i)
            SourceResult(
                FileSource.valueOf(r.getString("s")), SourceLevel.valueOf(r.getString("l")),
                r.optString("d").takeIf { r.has("d") && it.isNotEmpty() }, r.optString("u").takeIf { r.has("u") && it.isNotEmpty() },
                r.optInt("n"), r.optInt("e"),
            )
        }
        return FileReputationReport(sha, results, o.getLong("t"))
    }

    private fun sourceName(source: String) =
        runCatching { io.github.jack4b.shield.data.feeds.FeedSource.valueOf(source).service.displayName }.getOrDefault(source)

    companion object {
        private const val VT = "https://www.virustotal.com/api/v3"
        private const val OPENTIP = "https://opentip.kaspersky.com"
        private const val KOODOUS = "https://developer.koodous.com"
        private const val CIRCL = "https://hashlookup.circl.lu"
        private const val DAY = 24L * 3600 * 1000
        private const val MAX_CACHE = 400
        private const val KEY_VT_DAY = "_vt_day"
        private const val KEY_VT_COUNT = "_vt_count"
        const val VT_DAILY = 480
        internal var VT_SPACING_MS = 15_000L
        internal var VT_POLL_MS = 20_000L
        const val VT_DIRECT_UPLOAD = 32L * 1024 * 1024
        const val VT_MAX_UPLOAD = 650L * 1024 * 1024

        fun sourceOf(service: ExternalService): FileSource = when (service) {
            ExternalService.VIRUSTOTAL -> FileSource.VIRUSTOTAL
            ExternalService.KASPERSKY_OPENTIP -> FileSource.OPENTIP
            ExternalService.KOODOUS -> FileSource.KOODOUS
            ExternalService.CIRCL_HASHLOOKUP -> FileSource.CIRCL
            else -> FileSource.LOCAL
        }
    }
}
