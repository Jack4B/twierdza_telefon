package io.github.jack4b.shield.feature.adblock

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.VpnService
import android.util.Log
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.VpnStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Przywraca bloker, który miał działać, a nie działa: telefon zamknął Tarczę w tle (także wtedy, gdy czekała na
 * rozłączenie innego VPN-u) albo system odmówił startu. Sprawdza przy starcie procesu, otwarciu aplikacji i co 15 minut.
 */
object VpnKeeper {
    private const val JOB_ID = 4_301
    private const val PERIOD_MS = 15L * 60 * 1000

    fun schedule(context: Context, on: Boolean) {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (!on) { js.cancel(JOB_ID); return }
        if (js.getPendingJob(JOB_ID) != null) return
        js.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, VpnKeeperJobService::class.java))
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build(),
        )
    }

    /** Czy wolno uruchomić bloker bez udziału użytkownika. */
    fun keepsAlive(s: AdblockSettings): Boolean = s.enabled && s.autostart && s.autoResumeAfterVpn

    /** [byUser] = użytkownik właśnie otworzył Tarczę, więc wystarczy, że bloker jest włączony. */
    suspend fun restoreIfStopped(context: Context, byUser: Boolean = false) {
        val app = context.applicationContext
        val c = app.appContainer
        val s = c.adblockRepository.current()
        if (!s.enabled || !byUser && !keepsAlive(s)) return
        val status = c.adblockRuntime.state.value.status
        if (status != VpnStatus.OFF && status != VpnStatus.ERROR) return
        // prepare() odbiera połączenie temu, kto je ma, więc przy innym VPN-ie wolno tylko poczekać w gotowości.
        val allowed = if (ShieldVpnService.hasOtherVpn(app)) s.autoResumeAfterVpn else VpnService.prepare(app) == null
        if (!allowed) return
        runCatching { ShieldVpnService.resume(app) }.onFailure { Log.w("VpnKeeper", "resume", it) }
    }
}

class VpnKeeperJobService : JobService() {
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        job = applicationContext.appContainer.applicationScope.launch {
            try {
                VpnKeeper.restoreIfStopped(applicationContext)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        job?.cancel()
        return false
    }
}
