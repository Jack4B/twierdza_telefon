package io.github.jack4b.shield.data.feeds

import io.github.jack4b.shield.data.db.FeedDao
import io.github.jack4b.shield.data.db.FeedEntryEntity
import io.github.jack4b.shield.data.db.FeedStatusEntity
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.engine.feed.FeedEntry
import io.github.jack4b.shield.engine.feed.FeedFormat
import io.github.jack4b.shield.engine.feed.FeedIndex
import io.github.jack4b.shield.engine.feed.FeedParser
import io.github.jack4b.shield.engine.link.DomainReputation
import io.github.jack4b.shield.engine.link.ReputationHit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream
import javax.net.ssl.HttpsURLConnection

/** Zapytanie o feed. Klucz zawsze w nagłówku — nigdy w adresie (adresy lądują w logach). */
data class FeedRequest(val url: String, val headers: Map<String, String> = emptyMap())

/** Feed pobierany do lokalnej bazy. */
enum class FeedSource(val service: ExternalService, val format: FeedFormat) {
    OPENPHISH(ExternalService.OPENPHISH, FeedFormat.PLAIN_URLS),

    /** API URLhaus: 1000 najnowszych adresów (ok. doby), od 10.2026 wymaga Auth-Key. */
    URLHAUS(ExternalService.URLHAUS, FeedFormat.URLHAUS_JSON),
    ;

    fun request(apiKey: String?): FeedRequest? = when (this) {
        OPENPHISH -> FeedRequest("https://openphish.com/feed.txt")
        URLHAUS -> apiKey?.trim()?.takeIf { it.isNotEmpty() }?.let {
            FeedRequest("https://urlhaus-api.abuse.ch/v1/urls/recent/", mapOf("Auth-Key" to it))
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
 * odbywa się w pamięci ([reputation]) — bez sieci.
 */
class FeedRepository(
    private val dao: FeedDao,
    private val clock: () -> Long = System::currentTimeMillis,
    private val download: suspend (FeedRequest) -> ByteArray = ::httpGet,
) {
    /** Indeks per źródło — żeby wyłączenie zgody na feed od razu go pomijało. */
    private val indexes = MutableStateFlow<Map<FeedSource, FeedIndex>>(emptyMap())
    private val loaded = CompletableDeferred<Unit>()

    /** Źródła, których użytkownik chce używać (zgoda w Serwisach zewnętrznych). */
    @Volatile
    var enabledSources: Set<FeedSource> = FeedSource.entries.toSet()

    val status: Flow<Map<FeedSource, FeedStatus>> = dao.observeStatus().map { list ->
        list.mapNotNull { e ->
            FeedSource.entries.firstOrNull { it.name == e.source }?.let { it to FeedStatus(it, e.updatedAt, e.entryCount) }
        }.toMap()
    }

    /** Reputacja dla LinkAnalyzer: zawsze aktualny stan indeksów, bez blokowania wątku. */
    val reputation = DomainReputation { host, path ->
        val current = indexes.value
        enabledSources.firstNotNullOfOrNull { source -> current[source]?.lookup(host, path) }
            ?.let { ReputationHit.Blocked(it.source) }
    }

    /** Wczytuje zapisane feedy do pamięci (raz, przy starcie). */
    suspend fun load() {
        if (loaded.isCompleted) return
        try {
            val rows = dao.allRows()
            indexes.value = rows.groupBy { it.source }.mapNotNull { (name, list) ->
                val source = FeedSource.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
                source to list.fold(FeedIndex.Builder()) { b, r -> b.add(FeedEntry(r.host, r.path), source.service.displayName) }.build()
            }.toMap()
        } finally {
            // Nawet przy błędzie odblokowujemy oczekujących — analiza ruszy bez feedów zamiast wisieć.
            loaded.complete(Unit)
        }
    }

    /** Czeka na wczytanie feedów, ale nie dłużej niż [timeoutMs] — sprawdzanie linku nigdy nie może utknąć. */
    suspend fun awaitLoaded(timeoutMs: Long = 2_000) {
        withTimeoutOrNull(timeoutMs) { loaded.await() }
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
        // API abuse.ch potrafi zwrócić 200 z błędem w treści.
        if (source.format == FeedFormat.URLHAUS_JSON && API_KEY_ERROR.containsMatchIn(text)) {
            return@withContext FeedUpdateResult.InvalidKey
        }
        val entries = FeedParser.parse(source.format, text)
        if (entries.isEmpty()) return@withContext FeedUpdateResult.Failure("Pobrany plik nie zawiera adresów")

        dao.replace(
            source.name,
            entries.map { FeedEntryEntity(source = source.name, host = it.host, path = it.path) },
            FeedStatusEntity(source.name, clock(), entries.size),
        )
        val index = entries.fold(FeedIndex.Builder()) { b, e -> b.add(e, source.service.displayName) }.build()
        indexes.value = indexes.value + (source to index)
        FeedUpdateResult.Success(entries.size)
    }

    suspend fun clear(source: FeedSource) {
        dao.clear(source.name)
        indexes.value = indexes.value - source
    }

    companion object {
        private val API_KEY_ERROR = Regex("\"query_status\"\\s*:\\s*\"(unknown_auth_key|no_auth_key|invalid_auth_key)\"")

        /** Twardy limit — feed większy niż to jest raczej błędem niż listą. */
        const val MAX_BYTES = 64 * 1024 * 1024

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
        connection.connectTimeout = 20_000
        connection.readTimeout = 60_000
        connection.useCaches = false
        connection.setRequestProperty("User-Agent", "Tarcza (FOSS)")
        request.headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
        val code = connection.responseCode
        if (code !in 200..299) throw HttpStatusException(code)
        connection.inputStream.use { it.readCapped() }
    } finally {
        connection.disconnect()
    }
}
