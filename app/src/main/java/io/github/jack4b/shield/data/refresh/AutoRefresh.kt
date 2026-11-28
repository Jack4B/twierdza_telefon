package io.github.jack4b.shield.data.refresh

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.adblock.AdblockRuntime
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.data.feeds.FeedUpdateResult
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class RefreshResult(val time: Long, val updated: Int, val failed: List<String>, val entries: Int)

/**
 * Automatyczne odświeżanie baz: tylko tych, które użytkownik już pobrał i na które wyraził zgodę
 * (bazy linków, PhoneBlock, sygnatury skanera) oraz włączonych list blokera reklam.
 * Uruchamiane przez systemowy JobScheduler: domyślnie raz na dobę, tylko przez Wi-Fi i przy nieniskiej baterii.
 */
class Refresher(
    private val context: Context,
    private val settings: SettingsRepository,
    private val feeds: FeedRepository,
    private val keys: ApiKeyStore,
    private val adblock: AdblockRepository,
    private val adblockRuntime: AdblockRuntime,
) {
    private val prefs by lazy { context.getSharedPreferences("auto_refresh", Context.MODE_PRIVATE) }
    private val _last = MutableStateFlow(readLast())
    val last: StateFlow<RefreshResult?> = _last.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    suspend fun runAll(): RefreshResult {
        _running.value = true
        try {
            val s = settings.settings.first()
            val status = feeds.status.first()
            var updated = 0
            var entries = 0
            val failed = mutableListOf<String>()
            // Bazy, które są pobrane i mają zgodę — bez nowych pobrań „na zapas”.
            for (source in FeedSource.entries) {
                if (source.service !in s.serviceConsent || source !in status) continue
                when (val r = feeds.update(source, keys.get(source.service))) {
                    is FeedUpdateResult.Success -> { updated++; entries += r.entryCount }
                    else -> failed += source.service.displayName
                }
            }
            // Listy blokera reklam (gdy moduł jest używany i odświeżanie list jest włączone).
            val a = adblock.current()
            if (a.enabled && a.autoRefresh) {
                adblock.staleLists(a, 20L * 3600 * 1000).forEach { l ->
                    adblock.download(l).onSuccess { updated++; entries += it }.onFailure { failed += l.displayName }
                }
                if (adblockRuntime.state.value.status == VpnStatus.ON) {
                    val f = adblock.rebuild()
                    adblockRuntime.update { it.copy(blockedDomains = f.blockedCount) }
                }
            }
            val result = RefreshResult(System.currentTimeMillis(), updated, failed, entries)
            prefs.edit().putLong("time", result.time).putInt("updated", updated).putInt("entries", entries)
                .putString("failed", failed.joinToString("\n")).apply()
            _last.value = result
            return result
        } finally {
            _running.value = false
        }
    }

    private fun readLast(): RefreshResult? {
        val t = prefs.getLong("time", 0)
        if (t == 0L) return null
        return RefreshResult(t, prefs.getInt("updated", 0), prefs.getString("failed", "").orEmpty().lines().filter { it.isNotBlank() }, prefs.getInt("entries", 0))
    }

    companion object {
        private const val JOB_ID = 4_100

        /** Planowanie (albo anulowanie) zadania okresowego wg ustawień. */
        fun schedule(context: Context, enabled: Boolean, days: Int, wifiOnly: Boolean) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            if (!enabled) {
                js.cancel(JOB_ID)
                return
            }
            val period = days.coerceIn(1, 7) * 24L * 3600 * 1000
            val existing = js.getPendingJob(JOB_ID)
            val networkType = if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
            if (existing != null && existing.intervalMillis == period && existing.networkType == networkType) return
            js.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, RefreshJobService::class.java))
                    .setPeriodic(period, 4L * 3600 * 1000)
                    .setRequiredNetworkType(networkType)
                    .setRequiresBatteryNotLow(true)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}

/** Usługa JobScheduler — uruchamia [Refresher] w tle. */
class RefreshJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        job = scope.launch {
            val ok = runCatching { applicationContext.appContainer.refresher.runAll() }.isSuccess
            jobFinished(params, !ok)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        job?.cancel()
        return true
    }
}
