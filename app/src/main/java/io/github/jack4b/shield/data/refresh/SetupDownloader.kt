package io.github.jack4b.shield.data.refresh

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.AppText
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.adblock.AdblockRuntime
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.FilterCatalog
import io.github.jack4b.shield.data.adblock.FilterList
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.data.feeds.FeedUpdateResult
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicBoolean

/** Jedna baza albo lista, której brakuje na telefonie. */
sealed interface DownloadItem {
    val name: String

    data class Feed(val source: FeedSource) : DownloadItem {
        override val name get() = source.service.displayName
    }

    data class Blocklist(val list: FilterList) : DownloadItem {
        override val name get() = list.displayName
    }
}

/**
 * Czego brakuje. [items] da się pobrać od razu, [missingKeys] czekają na klucz API,
 * [recommended] to bazy bez klucza zaproponowane na pustym telefonie — zgodą na nie jest dopiero dotknięcie przycisku.
 */
data class DownloadPlan(
    val items: List<DownloadItem> = emptyList(),
    val missingKeys: List<ExternalService> = emptyList(),
    val recommended: Set<FeedSource> = emptySet(),
)

object DownloadPlanner {
    private val RECOMMENDED = listOf(FeedSource.CERT_POLSKA, FeedSource.KADHOSTS, FeedSource.HAGEZI)

    fun plan(
        consent: Set<ExternalService>,
        savedKeys: Set<ExternalService>,
        downloaded: Set<FeedSource>,
        adblock: AdblockSettings,
        downloadedLists: Set<String>,
        /** Podpowiedz podstawowe bazy, gdy na telefonie nie ma żadnej i żadnej nie wybrano. */
        suggest: Boolean = true,
    ): DownloadPlan {
        val keyIds = savedKeys.map { it.keyId }.toSet()
        val missing = FeedSource.entries.filter { it.service in consent && it !in downloaded }
        val (ready, locked) = missing.partition { !needsKey(it) || it.service.keyId in keyIds }
        val recommended = if (suggest && downloaded.isEmpty() && FeedSource.entries.none { it.service in consent }) RECOMMENDED else emptyList()
        val lists = (
            adblock.allLists.filter { it.id in adblock.lists && it.id !in adblock.hiddenLists } +
                adblock.neededCategories.mapNotNull { it.listId }.mapNotNull(FilterCatalog::byId)
            ).distinctBy { it.id }.filter { it.id !in downloadedLists }
        return DownloadPlan(
            items = (recommended + ready).map(DownloadItem::Feed) + lists.map(DownloadItem::Blocklist),
            missingKeys = locked.map { it.service },
            recommended = recommended.toSet(),
        )
    }

    fun needsKey(source: FeedSource): Boolean = source.request(null) == null
}

data class DownloadFailure(val name: String, val reason: String)

data class DownloadProgress(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val current: Set<String> = emptySet(),
    val failed: List<DownloadFailure> = emptyList(),
)

/**
 * Pobiera za jednym razem wszystko, co użytkownik ma włączone, a czego nie ma na telefonie: bazy ze zgodą
 * i włączone listy blokera. Używany po wczytaniu kopii (wtedy sam) i przez przycisk „Pobierz wszystko”.
 *
 * Działa poza ekranem. Gdy telefon zamknie Tarczę albo zabraknie internetu, resztę dokańcza [SetupDownloadJobService]
 * po powrocie sieci — najwyżej [MAX_ATTEMPTS] razy, żeby lista, która zniknęła z internetu, nie była pobierana bez końca.
 */
class SetupDownloader(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settings: SettingsRepository,
    private val feeds: FeedRepository,
    private val keys: ApiKeyStore,
    private val adblock: AdblockRepository,
    private val runtime: AdblockRuntime,
    private val downloadList: suspend (FilterList) -> Result<Int> = adblock::download,
) {
    private val prefs by lazy { context.getSharedPreferences("setup_download", Context.MODE_PRIVATE) }
    private val mutex = Mutex()

    private val _progress = MutableStateFlow(DownloadProgress())
    val progress: StateFlow<DownloadProgress> = _progress.asStateFlow()

    val plan: Flow<DownloadPlan> = combine(settings.settings, keys.savedKeys, feeds.status, adblock.settings, adblock.listStatus) { s, k, f, a, l ->
        DownloadPlanner.plan(s.serviceConsent, k, f.keys, a, l.keys)
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    val pending: Boolean get() = prefs.getBoolean(PENDING, false)

    /** Dotknięcie przycisku albo wczytana kopia: zaczyna od razu i pamięta, że trzeba dokończyć. */
    fun start(suggest: Boolean = true) {
        prefs.edit().putBoolean(PENDING, true).putInt(ATTEMPTS, 0).apply()
        runCatching { schedule(context) }
        scope.launch { run(suggest) }
    }

    /** Dokończenie po zamknięciu procesu; bez podpowiedzi, bo nikt teraz niczego nie dotknął. */
    suspend fun resumeIfPending(): Boolean {
        // Start procesu i zadanie systemowe potrafią przyjść razem — drugie tylko czeka na wynik pierwszego.
        if (mutex.isLocked) mutex.withLock { } else if (pending) run(suggest = false)
        return !pending
    }

    suspend fun run(suggest: Boolean): DownloadProgress = mutex.withLock {
        keys.load()
        val s = settings.settings.first()
        val plan = DownloadPlanner.plan(
            s.serviceConsent, keys.savedKeys.value, feeds.status.first().keys, adblock.current(), adblock.listStatus.value.keys, suggest,
        )
        if (plan.items.isEmpty()) {
            finish()
            return@withLock _progress.updateAndRead { DownloadProgress(done = it.done, total = it.total) }
        }
        _progress.value = DownloadProgress(running = true, total = plan.items.size)
        val retry = AtomicBoolean(false)
        try {
            val feedGate = Semaphore(1)
            val listGate = Semaphore(PARALLEL_LISTS)
            coroutineScope {
                plan.items.map { item ->
                    async(Dispatchers.IO) {
                        (if (item is DownloadItem.Feed) feedGate else listGate).withPermit {
                            _progress.update { it.copy(current = it.current + item.name) }
                            val error = download(item, consent = item is DownloadItem.Feed && item.source in plan.recommended)
                            if (error?.temporary == true) retry.set(true)
                            _progress.update {
                                it.copy(
                                    done = it.done + 1,
                                    current = it.current - item.name,
                                    failed = if (error == null) it.failed else it.failed + DownloadFailure(item.name, error.reason),
                                )
                            }
                        }
                    }
                }.awaitAll()
            }
            if (runtime.state.value.status == VpnStatus.ON) {
                val f = adblock.rebuild()
                runtime.update { it.copy(blockedDomains = f.blockedCount) }
            }
            // Próba bez sieci się nie liczy: inaczej kilka otwarć aplikacji offline skończyłoby dokańczanie.
            val attempts = prefs.getInt(ATTEMPTS, 0) + if (online()) 1 else 0
            prefs.edit().putInt(ATTEMPTS, attempts).apply()
            if (!retry.get() || attempts >= MAX_ATTEMPTS) finish()
        } finally {
            _progress.update { it.copy(running = false, current = emptySet()) }
        }
        _progress.value
    }

    private class Failed(val reason: String, val temporary: Boolean)

    private suspend fun download(item: DownloadItem, consent: Boolean): Failed? = try {
        when (item) {
            is DownloadItem.Feed -> when (val r = feeds.update(item.source, keys.get(item.source.service))) {
                is FeedUpdateResult.Success -> {
                    if (consent) settings.setServiceConsent(item.source.service, true)
                    null
                }
                // Złego klucza nie naprawi ponowna próba.
                FeedUpdateResult.InvalidKey -> Failed(AppText.get(R.string.dl_bad_key), temporary = false)
                FeedUpdateResult.MissingKey -> Failed(AppText.get(R.string.dl_no_key), temporary = false)
                is FeedUpdateResult.Failure -> Failed(r.message, temporary = true)
            }
            is DownloadItem.Blocklist -> downloadList(item.list).fold({ null }, { Failed(it.message ?: AppText.get(R.string.err_download), temporary = true) })
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Failed(e.message ?: AppText.get(R.string.err_download), temporary = true)
    }

    private fun online(): Boolean =
        runCatching { context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null }.getOrDefault(true)

    private fun finish() {
        // Zaplanowane zadanie zostaje: obudzi się raz, zobaczy, że nic nie czeka, i skończy.
        prefs.edit().remove(PENDING).remove(ATTEMPTS).apply()
    }

    private inline fun MutableStateFlow<DownloadProgress>.updateAndRead(f: (DownloadProgress) -> DownloadProgress): DownloadProgress {
        update(f)
        return value
    }

    companion object {
        private const val JOB_ID = 4_101
        private const val PENDING = "pending"
        private const val ATTEMPTS = "attempts"
        /** Bazy (do 170 tys. wpisów wczytywanych do pamięci) idą pojedynczo, a listy, czytane wierszami, po dwie obok nich. */
        private const val PARALLEL_LISTS = 2
        const val MAX_ATTEMPTS = 5

        private fun schedule(context: Context) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            js.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, SetupDownloadJobService::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setMinimumLatency(2L * 60 * 1000)
                    .setBackoffCriteria(10L * 60 * 1000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}

/** Dokańcza pobieranie po wczytaniu kopii, gdy telefon zamknął Tarczę albo nie było internetu. */
class SetupDownloadJobService : JobService() {
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val c = applicationContext.appContainer
        job = c.applicationScope.launch {
            val done = try {
                c.setupDownloader.resumeIfPending()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            jobFinished(params, !done)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        job?.cancel()
        return true
    }
}
