package io.github.jack4b.shield.data.feeds

import io.github.jack4b.shield.data.db.FeedDao
import io.github.jack4b.shield.data.db.FeedEntryEntity
import io.github.jack4b.shield.data.db.FeedStatusEntity
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.engine.feed.FeedFormat
import io.github.jack4b.shield.engine.feed.FeedMatcher
import io.github.jack4b.shield.engine.feed.FeedParser
import io.github.jack4b.shield.engine.link.DomainReputation
import io.github.jack4b.shield.engine.link.ReputationHit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream
import javax.net.ssl.HttpsURLConnection

/** Zapytanie o feed. Klucz zawsze w nagłówku — nigdy w adresie (adresy lądują w logach). */
data class FeedRequest(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val method: String = "GET",
    val body: String? = null,
)

/** Feed pobierany do lokalnej bazy. */
enum class FeedSource(val service: ExternalService, val format: FeedFormat) {
    CERT_POLSKA(ExternalService.CERT_POLSKA, FeedFormat.PLAIN_DOMAINS),
    OPENPHISH(ExternalService.OPENPHISH, FeedFormat.PLAIN_URLS),

    /** API URLhaus: 1000 najnowszych adresów (ok. doby), od 10.2026 wymaga Auth-Key. */
    URLHAUS(ExternalService.URLHAUS, FeedFormat.URLHAUS_JSON),

    /** API ThreatFox: wskaźniki z ostatnich 3 dni (ten sam Auth-Key co URLhaus). */
    THREATFOX(ExternalService.THREATFOX, FeedFormat.THREATFOX_JSON),
    ;

    fun request(apiKey: String?): FeedRequest? {
        val key = apiKey?.trim()?.takeIf { it.isNotEmpty() }
        return when (this) {
            CERT_POLSKA -> FeedRequest("https://hole.cert.pl/domains/v2/domains.txt")
            OPENPHISH -> FeedRequest("https://openphish.com/feed.txt")
            URLHAUS -> key?.let { FeedRequest("https://urlhaus-api.abuse.ch/v1/urls/recent/", mapOf("Auth-Key" to it)) }
            THREATFOX -> key?.let {
                FeedRequest(
                    "https://threatfox-api.abuse.ch/api/v1/",
                    mapOf("Auth-Key" to it, "Content-Type" to "application/json"),
                    method = "POST",
                    body = """{"query":"get_iocs","days":3}""",
                )
            }
        }
    }

    companion object {
        fun of(service: ExternalService): FeedSource? = entries.firstOrNull { it.service == service }
    }
}

data class FeedStatus(val source: FeedSource, val updatedAt: Long, val entryCount: Int)

sealed interface FeedUpdateResult {
    data class Success(val entryCount: Int) : FeedUpdateResult
    data object MissingKey : FeedUpdateResult
    data object InvalidKey : FeedUpdateResult
    data class Failure(val message: String) : FeedUpdateResult
}

/**
 * Lokalna baza feedów. Pobieranie WYŁĄCZNIE na żądanie użytkownika; sprawdzanie linków
 * odbywa się zapytaniem do zaindeksowanej tabeli (bez sieci). Dzięki temu duże listy
 * (CERT Polska: ~130 tys. domen) nie zajmują pamięci i nie spowalniają startu.
 */
class FeedRepository(
    private val dao: FeedDao,
    private val clock: () -> Long = System::currentTimeMillis,
    private val download: suspend (FeedRequest) -> ByteArray = ::httpGet,
) {
    /** Źródła, których użytkownik chce używać (zgoda w Serwisach zewnętrznych). */
    @Volatile
    var enabledSources: Set<FeedSource> = FeedSource.entries.toSet()

    val status: Flow<Map<FeedSource, FeedStatus>> = dao.observeStatus().map { list ->
        list.mapNotNull { e ->
            FeedSource.entries.firstOrNull { it.name == e.source }?.let { it to FeedStatus(it, e.updatedAt, e.entryCount) }
        }.toMap()
    }

    /** Reputacja dla LinkAnalyzer — blokujące zapytanie do bazy (analiza zawsze poza wątkiem głównym). */
    val reputation = DomainReputation { host, path ->
        val enabled = enabledSources
        if (enabled.isEmpty()) return@DomainReputation null
        val rows = dao.findByHosts(FeedMatcher.candidates(host))
        rows.firstOrNull { row ->
            enabled.any { it.name == row.source } && FeedMatcher.matches(row.host, row.path, host, path)
        }?.let { row ->
            ReputationHit.Blocked(FeedSource.entries.first { it.name == row.source }.service.displayName)
        }
    }

    suspend fun update(source: FeedSource, apiKey: String?): FeedUpdateResult = withContext(Dispatchers.IO) {
        val request = source.request(apiKey) ?: return@withContext FeedUpdateResult.MissingKey
        val bytes = try {
            download(request)
        } catch (e: HttpStatusException) {
            return@withContext if (e.code == 401 || e.code == 403) {
                FeedUpdateResult.InvalidKey
            } else {
                FeedUpdateResult.Failure("Serwer odpowiedział: HTTP ${e.code}")
            }
        } catch (e: IOException) {
            return@withContext FeedUpdateResult.Failure(e.message ?: "Błąd sieci")
        }
        val text = decode(bytes)
        // API abuse.ch potrafi zwrócić 200 z błędem klucza w treści.
        if (API_KEY_ERROR.containsMatchIn(text)) return@withContext FeedUpdateResult.InvalidKey

        val entries = FeedParser.parse(source.format, text)
        if (entries.isEmpty()) return@withContext FeedUpdateResult.Failure("Pobrany plik nie zawiera adresów")

        dao.replace(
            source.name,
            entries.map { FeedEntryEntity(source = source.name, host = it.host, path = it.path) },
            FeedStatusEntity(source.name, clock(), entries.size),
        )
        FeedUpdateResult.Success(entries.size)
    }

    suspend fun clear(source: FeedSource) = dao.clear(source.name)

    companion object {
        /** Twardy limit — feed większy niż to jest raczej błędem niż listą. */
        const val MAX_BYTES = 64 * 1024 * 1024

        private val API_KEY_ERROR = Regex("\"query_status\"\\s*:\\s*\"(unknown_auth_key|no_auth_key|invalid_auth_key)\"")

        /** Rozpakowuje gzip/zip, jeśli serwer tak odda plik. */
        internal fun decode(bytes: ByteArray): String = when {
            bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte() ->
                GZIPInputStream(bytes.inputStream()).use { it.readCapped().decodeToString() }
            bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() ->
                ZipInputStream(bytes.inputStream()).use { zip ->
                    if (zip.nextEntry == null) "" else zip.readCapped().decodeToString()
                }
            else -> bytes.decodeToString()
        }
    }
}

class HttpStatusException(val code: Int) : IOException("HTTP $code")

private fun InputStream.readCapped(): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        out.write(buffer, 0, n)
        if (out.size() > FeedRepository.MAX_BYTES) throw IOException("Plik feedu jest za duży")
    }
    return out.toByteArray()
}

private suspend fun httpGet(request: FeedRequest): ByteArray = withContext(Dispatchers.IO) {
    val connection = URL(request.url).openConnection() as HttpsURLConnection
    try {
        connection.requestMethod = request.method
        connection.connectTimeout = 20_000
        connection.readTimeout = 90_000
        connection.useCaches = false
        connection.setRequestProperty("User-Agent", "Tarcza (FOSS)")
        request.headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
        if (request.body != null) {
            connection.doOutput = true
            connection.outputStream.use { it.write(request.body.toByteArray()) }
        }
        val code = connection.responseCode
        if (code !in 200..299) throw HttpStatusException(code)
        connection.inputStream.use { it.readCapped() }
    } finally {
        connection.disconnect()
    }
}
