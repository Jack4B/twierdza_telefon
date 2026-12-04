package io.github.jack4b.shield.data.feeds

import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.AppText

import io.github.jack4b.shield.data.db.FeedDao
import io.github.jack4b.shield.data.db.FeedEntryEntity
import io.github.jack4b.shield.data.db.FeedStatusEntity
import io.github.jack4b.shield.data.db.MalwareHashDao
import io.github.jack4b.shield.data.db.MalwareHashEntity
import io.github.jack4b.shield.data.db.NumberReputationDao
import io.github.jack4b.shield.data.db.NumberReputationEntity
import io.github.jack4b.shield.engine.call.NumberReputation
import io.github.jack4b.shield.engine.call.ReputationVerdict
import io.github.jack4b.shield.engine.feed.HashFeedParser
import io.github.jack4b.shield.engine.feed.NumberEntry
import io.github.jack4b.shield.engine.feed.PhoneBlockParser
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

    /** Polskie Filtry (FiltersHeroes/KADhosts): plik hosts z przekrętami wymierzonymi w Polaków. */
    KADHOSTS(ExternalService.KADHOSTS, FeedFormat.HOSTS),

    /** HaGeZi Threat Intelligence Feeds, wersja mini (same domeny). */
    HAGEZI(ExternalService.HAGEZI, FeedFormat.PLAIN_DOMAINS),

    /** API URLhaus: 1000 najnowszych adresów (ok. doby), od 10.2026 wymaga Auth-Key. */
    URLHAUS(ExternalService.URLHAUS, FeedFormat.URLHAUS_JSON),

    /** API ThreatFox: wskaźniki z ostatnich 3 dni (ten sam Auth-Key co URLhaus). */
    THREATFOX(ExternalService.THREATFOX, FeedFormat.THREATFOX_JSON),

    /** Lista numerów spamowych PhoneBlock (token konta). Zapis do tabeli numerów, nie domen. */
    PHONEBLOCK(ExternalService.PHONEBLOCK, FeedFormat.PHONEBLOCK_JSON),

    /** Skróty najnowszych złośliwych APK (MalwareBazaar) — dla skanera. */
    MALWAREBAZAAR(ExternalService.MALWAREBAZAAR, FeedFormat.MALWAREBAZAAR_JSON),
    ;

    /** @param sinceVersion wersja listy do synchronizacji przyrostowej (tylko PhoneBlock). */
    fun request(apiKey: String?, sinceVersion: Long? = null): FeedRequest? {
        val key = apiKey?.trim()?.takeIf { it.isNotEmpty() }
        return when (this) {
            CERT_POLSKA -> FeedRequest("https://hole.cert.pl/domains/v2/domains.txt")
            OPENPHISH -> FeedRequest("https://openphish.com/feed.txt")
            KADHOSTS -> FeedRequest("https://raw.githubusercontent.com/FiltersHeroes/KADhosts/master/KADhosts.txt")
            HAGEZI -> FeedRequest("https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/tif.mini-onlydomains.txt")
            URLHAUS -> key?.let { FeedRequest("https://urlhaus-api.abuse.ch/v1/urls/recent/", mapOf("Auth-Key" to it)) }
            THREATFOX -> key?.let {
                FeedRequest(
                    "https://threatfox-api.abuse.ch/api/v1/",
                    mapOf("Auth-Key" to it, "Content-Type" to "application/json"),
                    method = "POST",
                    body = """{"query":"get_iocs","days":3}""",
                )
            }
            MALWAREBAZAAR -> key?.let {
                FeedRequest(
                    "https://mb-api.abuse.ch/api/v1/",
                    mapOf("Auth-Key" to it, "Content-Type" to "application/x-www-form-urlencoded"),
                    method = "POST",
                    body = "query=get_file_type&file_type=apk&limit=1000",
                )
            }
            PHONEBLOCK -> key?.let {
                val since = sinceVersion?.let { v -> "?since=$v" }.orEmpty()
                FeedRequest("https://phoneblock.net/phoneblock/api/blocklist$since", mapOf("Authorization" to "Bearer $it", "Accept" to "application/json"))
            }
        }
    }

    companion object {
        val LINK_SOURCES = listOf(
            FeedSource.CERT_POLSKA, FeedSource.KADHOSTS, FeedSource.HAGEZI,
            FeedSource.OPENPHISH, FeedSource.URLHAUS, FeedSource.THREATFOX,
        )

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
    private val numbers: NumberReputationDao? = null,
    private val hashes: MalwareHashDao? = null,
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

    /**
     * Reputacja numerów dla Call Shield — blokujące zapytanie do lokalnej tabeli (usługa filtrowania
     * działa poza wątkiem głównym). Obsługuje zarówno bazę PhoneBlock, jak i numery potwierdzone
     * lokalnie z polskich baz opinii lub zgłoszeń użytkownika.
     */
    val numberReputation = NumberReputation { number ->
        val entry = numbers?.find(number) ?: return@NumberReputation null
        if (entry.source == FeedSource.PHONEBLOCK.name) {
            if (FeedSource.PHONEBLOCK !in enabledSources) return@NumberReputation null
            ReputationVerdict(
                source = ExternalService.PHONEBLOCK.displayName,
                spam = entry.votes >= MIN_PHONEBLOCK_VOTES,
                votes = entry.votes,
                category = entry.rating,
            )
        } else {
            ReputationVerdict(
                source = entry.source,
                spam = entry.votes >= MIN_PHONEBLOCK_VOTES,
                votes = entry.votes,
                category = entry.rating,
            )
        }
    }

    /** Zapisuje potwierdzony spam w lokalnej bazie telefonu (działa offline przy kolejnych połączeniach i zasila ochronę puli /1000). */
    suspend fun saveConfirmedSpam(number: String, source: String, votes: Int, category: String?) {
        val dao = numbers ?: return
        val effectiveVotes = votes.coerceAtLeast(MIN_PHONEBLOCK_VOTES)
        withContext(Dispatchers.IO) {
            val existing = dao.find(number)
            // Nie nadpisujemy silniejszego wpisu PhoneBlock słabszym lokalnym, ale aktualizujemy głosy/kategorię.
            val mergedVotes = maxOf(existing?.votes ?: 0, effectiveVotes)
            val mergedSource = if (existing != null && existing.source == FeedSource.PHONEBLOCK.name) existing.source else source
            val mergedCategory = category?.takeIf(String::isNotBlank) ?: existing?.rating
            dao.upsert(NumberReputationEntity(number, mergedSource, mergedVotes, mergedCategory))
        }
    }

    /** Liczba innych numerów spamowych w lokalnej bazie z tego samego bloku /1000. */
    fun neighborSpamCount(number: String): Int {
        val pool = io.github.jack4b.shield.engine.call.CallScreeningEngine.neighborPoolPrefix(number) ?: return 0
        return runCatching { numbers?.countNeighbors(pool, number, MIN_PHONEBLOCK_VOTES) ?: 0 }.getOrDefault(0)
    }

    suspend fun update(source: FeedSource, apiKey: String?): FeedUpdateResult = withContext(Dispatchers.IO) {
        if (source == FeedSource.PHONEBLOCK) return@withContext updatePhoneBlock(apiKey)
        if (source == FeedSource.MALWAREBAZAAR) return@withContext updateHashes(source, apiKey)
        val request = source.request(apiKey) ?: return@withContext FeedUpdateResult.MissingKey
        val bytes = try {
            download(request)
        } catch (e: HttpStatusException) {
            return@withContext if (e.code == 401 || e.code == 403) {
                FeedUpdateResult.InvalidKey
            } else {
                FeedUpdateResult.Failure(AppText.get(R.string.err_http, e.code))
            }
        } catch (e: IOException) {
            return@withContext FeedUpdateResult.Failure(e.message ?: AppText.get(R.string.err_network))
        }
        val text = decode(bytes)
        // API abuse.ch potrafi zwrócić 200 z błędem klucza w treści.
        if (API_KEY_ERROR.containsMatchIn(text)) return@withContext FeedUpdateResult.InvalidKey

        val entries = FeedParser.parse(source.format, text)
        if (entries.isEmpty()) return@withContext FeedUpdateResult.Failure(AppText.get(R.string.fr_no_entries))
        if (source == FeedSource.THREATFOX) {
            hashes?.replace(source.name, HashFeedParser.threatFox(text).map { MalwareHashEntity(it.sha256, source.name, it.family) })
        }

        dao.replace(
            source.name,
            entries.map { FeedEntryEntity(source = source.name, host = it.host, path = it.path) },
            FeedStatusEntity(source.name, clock(), entries.size),
        )
        FeedUpdateResult.Success(entries.size)
    }

    /**
     * PhoneBlock: pełna lista przy pierwszym pobraniu (albo po [FULL_SYNC_INTERVAL_MS]), potem tylko zmiany
     * od ostatniej wersji (`?since=`) — zgodnie z zasadami API (pełna synchronizacja najwyżej raz w miesiącu).
     */
    private suspend fun updatePhoneBlock(apiKey: String?): FeedUpdateResult {
        val numberDao = numbers ?: return FeedUpdateResult.Failure(AppText.get(R.string.fr_no_numbers_db))
        val source = FeedSource.PHONEBLOCK
        val previous = dao.status(source.name)
        val incremental = previous?.version != null && previous.fullSyncAt != null &&
            clock() - previous.fullSyncAt < FULL_SYNC_INTERVAL_MS
        val request = source.request(apiKey, if (incremental) previous?.version else null) ?: return FeedUpdateResult.MissingKey

        val text = try {
            decode(download(request))
        } catch (e: HttpStatusException) {
            return if (e.code == 401 || e.code == 403) FeedUpdateResult.InvalidKey else FeedUpdateResult.Failure(AppText.get(R.string.err_http, e.code))
        } catch (e: IOException) {
            return FeedUpdateResult.Failure(e.message ?: AppText.get(R.string.err_network))
        }
        val feed = PhoneBlockParser.parse(text)
        if (feed.version == null) return FeedUpdateResult.Failure(AppText.get(R.string.fr_pb_unexpected))

        val toEntity = { e: NumberEntry -> NumberReputationEntity(e.number, source.name, e.votes, e.rating) }
        if (incremental) {
            numberDao.applyDiff(
                upserts = feed.entries.filter { it.votes > 0 }.map(toEntity),
                removals = feed.entries.filter { it.votes == 0 }.map { it.number },
            )
        } else {
            numberDao.replace(source.name, feed.entries.filter { it.votes > 0 }.map(toEntity))
        }
        val count = numberDao.count(source.name)
        dao.upsertStatus(
            FeedStatusEntity(
                source = source.name,
                updatedAt = clock(),
                entryCount = count,
                version = feed.version,
                fullSyncAt = if (incremental) previous?.fullSyncAt else clock(),
            ),
        )
        return FeedUpdateResult.Success(count)
    }

    /**
     * MalwareBazaar: najnowsze APK, 100 najnowszych próbek dowolnego typu i znane rodziny malware na Androida.
     * Od 1.1.0 skróty są **dopisywane** (baza rośnie z każdym odświeżeniem, nie tylko „ostatnie 1000”); powyżej
     * [MAX_ACCUMULATED_HASHES] baza zaczyna od nowa z bieżących danych, żeby nie rosła bez końca.
     * Eksport 48 h (`/v2/files/exports/<klucz>/…`) wymaga klucza w adresie URL — świadomie z niego nie korzystamy.
     */
    private suspend fun updateHashes(source: FeedSource, apiKey: String?): FeedUpdateResult {
        val hashDao = hashes ?: return FeedUpdateResult.Failure(AppText.get(R.string.fr_no_hash_db))
        val first = source.request(apiKey) ?: return FeedUpdateResult.MissingKey
        // Najnowsze APK + próbki znanych rodzin malware na Androida (do 1000 na rodzinę).
        val requests = listOf(first, first.copy(body = "query=get_recent&selector=100")) + ANDROID_FAMILIES.map { family ->
            first.copy(body = "query=get_siginfo&signature=$family&limit=1000")
        }
        val all = LinkedHashMap<String, io.github.jack4b.shield.engine.feed.HashEntry>()
        for ((index, request) in requests.withIndex()) {
            val text = try {
                decode(download(request))
            } catch (e: HttpStatusException) {
                if (index == 0) {
                    return if (e.code == 401 || e.code == 403) FeedUpdateResult.InvalidKey else FeedUpdateResult.Failure(AppText.get(R.string.err_http, e.code))
                }
                continue // pojedyncza rodzina nie psuje całości
            } catch (e: IOException) {
                if (index == 0) return FeedUpdateResult.Failure(e.message ?: AppText.get(R.string.err_network))
                continue
            }
            if (API_KEY_ERROR.containsMatchIn(text)) return FeedUpdateResult.InvalidKey
            HashFeedParser.malwareBazaar(text).forEach { all.putIfAbsent(it.sha256, it) }
            if (index < requests.lastIndex) kotlinx.coroutines.delay(REQUEST_PAUSE_MS)
        }
        val entries = all.values.toList()
        if (entries.isEmpty()) return FeedUpdateResult.Failure(AppText.get(R.string.fr_no_hashes))
        val rows = entries.map { MalwareHashEntity(it.sha256, source.name, it.family) }
        if (source == FeedSource.MALWAREBAZAAR && hashDao.countSource(source.name) + rows.size <= MAX_ACCUMULATED_HASHES) {
            hashDao.merge(rows)
        } else {
            hashDao.replace(source.name, rows)
        }
        val total = hashDao.countSource(source.name)
        dao.upsertStatus(FeedStatusEntity(source.name, clock(), total))
        return FeedUpdateResult.Success(total)
    }

    /** Skrót pliku w lokalnej bazie (tylko źródła z włączoną zgodą). */
    /** Host z włączonej bazy linków (CERT, OpenPhish…), który powinien zostać zablokowany — test działania. */
    suspend fun sampleBlockedHost(): Pair<FeedSource, String>? = withContext(Dispatchers.IO) {
        FeedSource.LINK_SOURCES.filter { it in enabledSources }.firstNotNullOfOrNull { source ->
            dao.sample(source.name)?.let { source to it.host }
        }
    }

    suspend fun findMalware(sha256: String): MalwareHashEntity? =
        hashes?.find(sha256.lowercase())?.takeIf { hit -> enabledSources.any { it.name == hit.source } }

    val malwareHashCount: Flow<Int> = hashes?.observeCount() ?: kotlinx.coroutines.flow.flowOf(0)

    suspend fun clear(source: FeedSource) {
        dao.clear(source.name)
        if (source == FeedSource.PHONEBLOCK) numbers?.deleteSource(source.name)
        if (source == FeedSource.MALWAREBAZAAR || source == FeedSource.THREATFOX) hashes?.deleteSource(source.name)
    }

    companion object {
        /** Rodziny malware na Androida pobierane z MalwareBazaar (`get_siginfo`, do 1000 próbek każda). */
        val ANDROID_FAMILIES = listOf(
            "SpyNote", "Hydra", "Joker", "Cerberus", "Coper", "Anubis", "Ermac", "Hook", "BRATA", "Medusa",
            "FluBot", "SharkBot", "AhMyth", "TeaBot", "GodFather", "Vultur", "Octo", "AndroRAT", "Chameleon", "CraxsRAT",
        )

        /** Górna granica kumulowanej bazy MalwareBazaar (~7 MB w Room). */
        const val MAX_ACCUMULATED_HASHES = 150_000

        /** Przerwa między zapytaniami do API (szacunek dla darmowej usługi). */
        internal var REQUEST_PAUSE_MS = 300L

        /** Próg z PhoneBlock: od tylu głosów numer uznajemy za spam. */
        const val MIN_PHONEBLOCK_VOTES = 4

        /** Pełna synchronizacja PhoneBlock najwyżej raz na 30 dni. */
        const val FULL_SYNC_INTERVAL_MS = 30L * 24 * 60 * 60 * 1000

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
        if (out.size() > FeedRepository.MAX_BYTES) throw IOException(AppText.get(R.string.fr_too_big))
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
