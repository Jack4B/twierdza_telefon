package io.github.jack4b.shield.data.calls

import android.content.Context
import android.util.Log
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.Http
import io.github.jack4b.shield.data.services.HttpResponse
import io.github.jack4b.shield.data.services.PhoneBlockCheck
import io.github.jack4b.shield.data.services.PhoneBlockLookup
import io.github.jack4b.shield.data.services.PhoneBlockReporter
import io.github.jack4b.shield.data.services.SpamCategory
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.call.CallSourceResult
import io.github.jack4b.shield.engine.call.CallVerdictLevel
import io.github.jack4b.shield.engine.call.CombinedCallReputation
import io.github.jack4b.shield.engine.call.PolishCallReputation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/**
 * Równoległe sprawdzanie numeru w polskich bazach opinii (OdebraćTelefon.pl, Nieznany-Numer.pl,
 * Tellows.pl) oraz PhoneBlock (k-anonimowo), z lokalnym cache i automatycznym zapisem
 * potwierdzonego spamu do lokalnej bazy w telefonie (Room) oraz opcjonalnie publicznej bazy PhoneBlock.
 */
class CallLookupService(
    context: Context,
    private val settingsRepository: SettingsRepository,
    private val apiKeyStore: ApiKeyStore,
    private val feedRepository: FeedRepository,
    private val phoneBlockLookup: PhoneBlockLookup = PhoneBlockLookup(),
    private val phoneBlockReporter: PhoneBlockReporter = PhoneBlockReporter(),
    private val fetcher: suspend (url: String, timeoutMs: Int) -> HttpResponse? = ::defaultFetch,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val reportedPrefs = context.applicationContext.getSharedPreferences(REPORTED_PREFS, Context.MODE_PRIVATE)

    /** Zwraca świeży wynik z lokalnego cache (< 1 ms, bez sieci) lub `null`. */
    fun cached(number: String): CombinedCallReputation? {
        val raw = prefs.getString(number, null) ?: return null
        val parsed = runCatching { decode(number, raw) }.getOrNull() ?: return null
        val ttl = if (parsed.isSpam) SPAM_TTL_MS else CLEAN_TTL_MS
        return if (clock() - parsed.checkedAt <= ttl) parsed else null
    }

    /**
     * Szybkie sprawdzenie podczas nadchodzącego połączenia (tylko spoza kontaktów, opt-in).
     * Zwraca wynik z cache albo odpytuje równolegle włączone bazy w budżecie [timeoutMs] (domyślnie 1,8 s).
     */
    suspend fun lookupLive(number: String, timeoutMs: Long = LIVE_TIMEOUT_MS): CombinedCallReputation? {
        cached(number)?.let { return it }
        val settings = settingsRepository.settings.first()
        val enabled = settings.serviceConsent.filter { it.checksCalls }.toSet()
        if (enabled.isEmpty()) return null
        val result = querySources(number, enabled, timeoutMs)
        if (result.sources.isNotEmpty()) {
            persistResult(result, autoReport = settings.callPolicy.autoReportSpam)
        }
        return result.takeIf { it.sources.isNotEmpty() }
    }

    /**
     * Ręczne sprawdzenie z zakładki Połączenia (dłuższy timeout, odświeża cache).
     * Jeśli użytkownik nie wybrał jeszcze żadnego źródła połączeń w ustawieniach,
     * jednorazowo odpytuje darmowe polskie bazy bez klucza (świadome tapnięcie „Sprawdź w bazach PL”).
     */
    suspend fun lookupManual(number: String, forceRefresh: Boolean = true): CombinedCallReputation {
        if (!forceRefresh) cached(number)?.let { return it }
        val settings = settingsRepository.settings.first()
        val enabled = settings.serviceConsent.filter { it.checksCalls }.toSet()
            .ifEmpty { DEFAULT_MANUAL_SOURCES }
        val result = querySources(number, enabled, MANUAL_TIMEOUT_MS)
        if (result.sources.isNotEmpty()) {
            persistResult(result, autoReport = settings.callPolicy.autoReportSpam)
        }
        return result
    }

    /**
     * Zapisuje numer potwierdzony jako spam do lokalnej bazy w telefonie (Room)
     * i — jeśli włączone + jest klucz PhoneBlock — wysyła głos do publicznej bazy PhoneBlock.
     */
    suspend fun recordConfirmedSpam(
        number: String,
        source: String,
        votes: Int = 5,
        category: String? = null,
        comments: List<String> = emptyList(),
        autoReportPublic: Boolean = false,
    ) {
        feedRepository.saveConfirmedSpam(number, source, votes, category)
        if (autoReportPublic) {
            maybeAutoReportPhoneBlock(number, category, comments)
        }
    }

    /** Sugerowana kategoria PhoneBlock na podstawie polskich opinii. */
    fun suggestCategory(reputation: CombinedCallReputation): SpamCategory {
        val code = PolishCallReputation.suggestPhoneBlockRating(reputation.primaryCategory, reputation.comments)
        return SpamCategory.entries.firstOrNull { it.apiName == code } ?: SpamCategory.ADVERTISING
    }

    private suspend fun querySources(
        number: String,
        sources: Set<ExternalService>,
        timeoutMs: Long,
    ): CombinedCallReputation = withContext(Dispatchers.IO) {
        val perSourceMs = timeoutMs.toInt().coerceIn(800, 6_000)
        val collected = coroutineScope {
            val jobs = sources.map { service ->
                async {
                    withTimeoutOrNull(timeoutMs) {
                        runCatching { queryOne(service, number, perSourceMs) }
                            .onFailure { Log.d(TAG, "${service.id}: ${it.message}") }
                            .getOrNull()
                    }
                }
            }
            jobs.mapNotNull { it.await() }
        }
        PolishCallReputation.combine(number, collected, clock())
    }

    private suspend fun queryOne(service: ExternalService, number: String, timeoutMs: Int): CallSourceResult? {
        val nationalPl = PolishCallReputation.nationalPl(number)
        val digits = number.filter(Char::isDigit)
        return when (service) {
            ExternalService.ODEBRAC_TELEFON -> {
                val url = if (nationalPl != null) {
                    "https://www.odebractelefon.pl/numer-telefonu/$nationalPl"
                } else {
                    "https://www.shouldianswer.net/phone-number/$digits"
                }
                val r = fetcher(url, timeoutMs) ?: return null
                if (r.code !in 200..299) null else PolishCallReputation.parseOdebracTelefon(r.body)
            }
            ExternalService.NIEZNANY_NUMER -> {
                val pl = nationalPl ?: return null
                val r = fetcher("https://www.nieznany-numer.pl/Numer/$pl", timeoutMs) ?: return null
                if (r.code !in 200..299) null else PolishCallReputation.parseNieznanyNumer(r.body)
            }
            ExternalService.TELLOWS -> {
                val queryNum = nationalPl ?: digits
                val apiKey = apiKeyStore.get(ExternalService.TELLOWS)?.trim()?.takeIf { it.isNotEmpty() }
                val url = if (apiKey != null) {
                    "https://www.tellows.pl/basic/num/$queryNum?json=1&partner=tarcza&apikey=$apiKey&showcallername=1"
                } else {
                    "https://www.tellows.pl/num/$queryNum"
                }
                val r = fetcher(url, timeoutMs) ?: return null
                if (r.code !in 200..299) null else PolishCallReputation.parseTellows(r.body)
            }
            ExternalService.PHONEBLOCK -> {
                val key = apiKeyStore.get(ExternalService.PHONEBLOCK) ?: return null
                when (val check = phoneBlockLookup.check(key, number)) {
                    is PhoneBlockCheck.Listed -> {
                        val level = when {
                            check.whitelisted -> CallVerdictLevel.SAFE
                            check.votes >= FeedRepository.MIN_PHONEBLOCK_VOTES -> CallVerdictLevel.SPAM
                            check.votes > 0 -> CallVerdictLevel.SUSPICIOUS
                            else -> CallVerdictLevel.NEUTRAL
                        }
                        CallSourceResult(
                            sourceId = PolishCallReputation.SOURCE_PHONEBLOCK,
                            sourceName = ExternalService.PHONEBLOCK.displayName,
                            level = level,
                            negativeCount = if (check.whitelisted) 0 else check.votes,
                            positiveCount = if (check.whitelisted) 1 else 0,
                            category = check.rating,
                        )
                    }
                    PhoneBlockCheck.NotListed -> CallSourceResult(
                        sourceId = PolishCallReputation.SOURCE_PHONEBLOCK,
                        sourceName = ExternalService.PHONEBLOCK.displayName,
                        level = CallVerdictLevel.NEUTRAL,
                    )
                    else -> null
                }
            }
            else -> null
        }
    }

    private suspend fun persistResult(result: CombinedCallReputation, autoReport: Boolean) {
        saveCache(result)
        if (result.isSpam) {
            val source = result.primarySource ?: "Polskie bazy"
            feedRepository.saveConfirmedSpam(
                number = result.number,
                source = source,
                votes = result.totalReports.coerceAtLeast(FeedRepository.MIN_PHONEBLOCK_VOTES),
                category = result.primaryCategory,
            )
            // Automatyczne zgłoszenie do publicznej bazy PhoneBlock tylko przy mocnym potwierdzeniu
            val strongSpam = result.totalReports >= AUTO_REPORT_MIN_REPORTS ||
                result.sources.count { it.level == CallVerdictLevel.SPAM } >= 2
            val alreadyInPhoneBlock = result.sources.any {
                it.sourceId == PolishCallReputation.SOURCE_PHONEBLOCK && it.negativeCount >= FeedRepository.MIN_PHONEBLOCK_VOTES
            }
            if (autoReport && strongSpam && !alreadyInPhoneBlock) {
                maybeAutoReportPhoneBlock(result.number, result.primaryCategory, result.comments)
            }
        }
    }

    private suspend fun maybeAutoReportPhoneBlock(number: String, category: String?, comments: List<String>) {
        val last = reportedPrefs.getLong(number, 0L)
        if (last > 0L && clock() - last < AUTO_REPORT_COOLDOWN_MS) return
        val key = apiKeyStore.get(ExternalService.PHONEBLOCK)?.takeIf { it.isNotBlank() } ?: return
        val code = PolishCallReputation.suggestPhoneBlockRating(category, comments)
        val spamCat = SpamCategory.entries.firstOrNull { it.apiName == code } ?: SpamCategory.ADVERTISING
        runCatching {
            val res = phoneBlockReporter.report(key, number, spamCat)
            if (res == io.github.jack4b.shield.data.services.ReportResult.Sent) {
                reportedPrefs.edit().putLong(number, clock()).apply()
            }
        }
    }

    private fun saveCache(result: CombinedCallReputation) {
        val editor = prefs.edit()
        if (prefs.all.size > MAX_CACHE_ENTRIES) {
            // Usuń najstarszą ćwiartkę wpisów, żeby cache nie rósł bez końca
            val oldest = prefs.all.entries
                .mapNotNull { (k, v) ->
                    val ts = runCatching { JSONObject(v as String).optLong("checkedAt", 0L) }.getOrDefault(0L)
                    k to ts
                }
                .sortedBy { it.second }
                .take(MAX_CACHE_ENTRIES / 4)
            oldest.forEach { editor.remove(it.first) }
        }
        editor.putString(result.number, encode(result)).apply()
    }

    private fun encode(r: CombinedCallReputation): String = JSONObject().apply {
        put("level", r.level.name)
        put("totalReports", r.totalReports)
        put("primaryCategory", r.primaryCategory)
        put("primarySource", r.primarySource)
        put("operatorHint", r.operatorHint)
        put("checkedAt", r.checkedAt)
        put("comments", JSONArray(r.comments))
        put("sources", JSONArray().apply {
            r.sources.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.sourceId)
                    put("name", s.sourceName)
                    put("level", s.level.name)
                    put("neg", s.negativeCount)
                    put("pos", s.positiveCount)
                    if (s.score != null) put("score", s.score)
                    put("searches", s.searches)
                    put("category", s.category)
                    put("op", s.operatorHint)
                })
            }
        })
    }.toString()

    private fun decode(number: String, raw: String): CombinedCallReputation {
        val o = JSONObject(raw)
        val sourcesArr = o.optJSONArray("sources") ?: JSONArray()
        val sources = buildList {
            for (i in 0 until sourcesArr.length()) {
                val s = sourcesArr.getJSONObject(i)
                add(
                    CallSourceResult(
                        sourceId = s.optString("id"),
                        sourceName = s.optString("name"),
                        level = runCatching { CallVerdictLevel.valueOf(s.optString("level")) }.getOrDefault(CallVerdictLevel.NEUTRAL),
                        negativeCount = s.optInt("neg"),
                        positiveCount = s.optInt("pos"),
                        score = if (s.has("score")) s.optInt("score") else null,
                        searches = s.optInt("searches"),
                        category = s.optString("category").takeIf { it.isNotEmpty() },
                        operatorHint = s.optString("op").takeIf { it.isNotEmpty() },
                    ),
                )
            }
        }
        val commentsArr = o.optJSONArray("comments") ?: JSONArray()
        val comments = buildList {
            for (i in 0 until commentsArr.length()) {
                commentsArr.optString(i).takeIf { it.isNotEmpty() }?.let(::add)
            }
        }
        return CombinedCallReputation(
            number = number,
            level = runCatching { CallVerdictLevel.valueOf(o.optString("level")) }.getOrDefault(CallVerdictLevel.NEUTRAL),
            totalReports = o.optInt("totalReports"),
            primaryCategory = o.optString("primaryCategory").takeIf { it.isNotEmpty() },
            primarySource = o.optString("primarySource").takeIf { it.isNotEmpty() },
            operatorHint = o.optString("operatorHint").takeIf { it.isNotEmpty() },
            sources = sources,
            comments = comments,
            checkedAt = o.optLong("checkedAt"),
        )
    }

    companion object {
        private const val TAG = "CallLookup"
        private const val PREFS_NAME = "call_lookup_cache"
        private const val REPORTED_PREFS = "call_reported_public"
        private const val MAX_CACHE_ENTRIES = 400
        private const val SPAM_TTL_MS = 7L * 24 * 60 * 60 * 1000L
        private const val CLEAN_TTL_MS = 3L * 24 * 60 * 60 * 1000L
        private const val AUTO_REPORT_COOLDOWN_MS = 30L * 24 * 60 * 60 * 1000L
        private const val AUTO_REPORT_MIN_REPORTS = 8
        const val LIVE_TIMEOUT_MS = 1_800L
        const val MANUAL_TIMEOUT_MS = 6_000L

        val DEFAULT_MANUAL_SOURCES = setOf(
            ExternalService.ODEBRAC_TELEFON,
            ExternalService.NIEZNANY_NUMER,
            ExternalService.TELLOWS,
        )

        private val BROWSER_HEADERS = mapOf(
            "User-Agent" to "Mozilla/5.0 (Linux; Android 15; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
            "Accept" to "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8",
            "Accept-Language" to "pl-PL,pl;q=0.9,en;q=0.5",
        )

        /** Pobiera stronę/API z obsługą maks. 2 bezpiecznych przekierowań HTTPS. */
        suspend fun defaultFetch(url: String, timeoutMs: Int): HttpResponse? {
            var current = url
            repeat(3) {
                val r = runCatching { Http.request(current, headers = BROWSER_HEADERS, timeoutMs = timeoutMs) }.getOrNull() ?: return null
                if (r.code in setOf(301, 302, 303, 307, 308) && !r.location.isNullOrBlank()) {
                    val next = runCatching { URI(current).resolve(r.location).toString() }.getOrNull() ?: return r
                    if (!next.startsWith("https://")) return r
                    current = next
                } else {
                    return r
                }
            }
            return null
        }
    }
}
