package io.github.jack4b.shield.data.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.IntentCompat
import io.github.jack4b.shield.BuildConfig
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.shizuku.ShizukuStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

/**
 * Aktualizacje w tle, domyślnie wyłączone. Raz dziennie po Wi-Fi Tarcza pyta GitHuba o nową wersję i instaluje ją sama:
 * przez Shizuku, a bez niego wbudowanym mechanizmem Androida 12+. Gdy system zażąda potwierdzenia, zostaje powiadomienie.
 *
 * W tle zasady są ostrzejsze niż przy ręcznej aktualizacji: bez zgodnej sumy SHA-256 **i** zgodnego podpisu nic się nie
 * instaluje. Instalacja zamyka Tarczę na kilka sekund, dlatego czeka na wygaszony ekran i koniec rozmowy.
 */
object AutoUpdater {
    private const val TAG = "AutoUpdater"
    private const val JOB_ID = 4_302
    private const val PREFS = "auto_update"
    private const val DAY_MS = 24L * 3600 * 1000
    private const val RETRY_MS = 30L * 60 * 1000
    private const val CHANNEL = "app_updates"
    private const val NOTIFICATION_ID = 4_302
    /** Tyle razy próbuje zainstalować tę samą wersję; dalej tylko powiadomienie, żeby nie pobierać jej codziennie. */
    const val MAX_TRIES = 3

    fun schedule(context: Context, on: Boolean) {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (!on) { js.cancel(JOB_ID); return }
        if (js.getPendingJob(JOB_ID) != null) return
        js.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, AutoUpdateJobService::class.java))
                .setPeriodic(DAY_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setRequiresBatteryNotLow(true)
                .setPersisted(true)
                .setBackoffCriteria(RETRY_MS, JobInfo.BACKOFF_POLICY_LINEAR)
                .build(),
        )
    }

    /** Czy pobrany plik wolno zainstalować bez pytania. */
    fun trusted(apk: DownloadedApk, apkPackage: String?, ownPackage: String): Boolean =
        apk.sha256Verified && apk.signatureMatches == true && apkPackage == ownPackage

    /** Zwraca true, gdy trzeba spróbować ponownie za jakiś czas (telefon w użyciu, brak sieci). */
    suspend fun run(context: Context): Boolean {
        val c = context.appContainer
        if (!c.settingsRepository.settings.first().autoUpdate) return false
        if (inUse(context)) return true
        val release = when (val r = AppUpdater.check(BuildConfig.VERSION_NAME)) {
            is UpdateCheckResult.Available -> r.release
            is UpdateCheckResult.UpToDate -> return false
            is UpdateCheckResult.Error -> return true
        }
        if (tries(context, release.version) >= MAX_TRIES) {
            notifyAvailable(context, release.version)
            return false
        }
        val apk = (AppUpdater.downloadAndVerify(context, release) { _, _ -> } as? DownloadResult.Ready)?.apk ?: return true
        if (!trusted(apk, AppUpdater.packageOf(context, apk.file), context.packageName)) {
            Log.w(TAG, "rejected ${release.version}")
            apk.file.delete()
            countTry(context, release.version)
            return false
        }
        if (inUse(context)) return true
        countTry(context, release.version)
        // Przez Shizuku proces znika w trakcie instalacji: wszystko, co ma przetrwać, jest już zapisane.
        val shizuku = c.shizukuManager.apply { refresh() }
        if (shizuku.status.value is ShizukuStatus.Ready && shizuku.installUpdate(apk.file)) return false
        if (!installBySystem(context, apk.file)) notifyAvailable(context, release.version)
        return false
    }

    /** Sesja instalatora z prośbą o pominięcie okna. Odpowiedź przychodzi do [UpdateStatusReceiver]. */
    private fun installBySystem(context: Context, apk: File): Boolean {
        if (!AppUpdater.canInstallPackages(context)) return false
        val installer = context.packageManager.packageInstaller
        return runCatching {
            installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apk.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            installer.openSession(installer.createSession(params)).use { session ->
                session.openWrite("tarcza", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                // Instalator dopisuje wynik do tej intencji, więc musi być zmienialna; jest jawna i tylko dla tej aplikacji.
                val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val status = PendingIntent.getBroadcast(
                    context, 0, Intent(context, UpdateStatusReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or mutable,
                )
                session.commit(status.intentSender)
            }
        }.onFailure { Log.w(TAG, "session", it) }.isSuccess
    }

    private fun inUse(context: Context): Boolean {
        val screenOn = context.getSystemService(PowerManager::class.java)?.isInteractive == true
        val calling = context.getSystemService(AudioManager::class.java)?.mode?.let { it != AudioManager.MODE_NORMAL } == true
        return screenOn || calling
    }

    /** Pierwsze uruchomienie po aktualizacji. Ręczna aktualizacja nie zostawia śladu w [PREFS], więc nie ma powiadomienia. */
    fun onUpdated(context: Context) {
        val p = prefs(context)
        val version = p.getString("version", null)
        p.edit().clear().apply()
        File(context.cacheDir, "updates").listFiles()?.forEach { it.delete() }
        if (version != BuildConfig.VERSION_NAME) return
        notify(context, context.getString(R.string.au_done, version), context.getString(R.string.au_done_text), openUpdates(context))
    }

    internal fun tries(context: Context, version: String): Int =
        prefs(context).let { if (it.getString("version", null) == version) it.getInt("tries", 0) else 0 }

    internal fun countTry(context: Context, version: String) {
        prefs(context).edit().putInt("tries", tries(context, version) + 1).putString("version", version).apply()
    }

    /** Raz na wersję: kto świadomie nie aktualizuje, nie dostaje przypomnienia codziennie. */
    fun notifyAvailable(context: Context, version: String, confirm: Intent? = null) {
        if (prefs(context).getString("told", null) == version) return
        prefs(context).edit().putString("told", version).apply()
        val open = confirm?.let {
            PendingIntent.getActivity(context, NOTIFICATION_ID + 1, it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        notify(context, context.getString(R.string.au_ready, version), context.getString(R.string.au_ready_text), open ?: openUpdates(context))
    }

    internal fun pendingVersion(context: Context): String? = prefs(context).getString("version", null)

    private fun openUpdates(context: Context) = PendingIntent.getActivity(
        context, NOTIFICATION_ID,
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_UPDATES, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun notify(context: Context, title: String, text: String, open: PendingIntent) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.au_channel), NotificationManager.IMPORTANCE_LOW))
        val n: Notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // Bez zgody na powiadomienia system po prostu go nie pokaże.
        nm.notify(NOTIFICATION_ID, n)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

class AutoUpdateJobService : JobService() {
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        job = applicationContext.appContainer.applicationScope.launch {
            val again = runCatching { AutoUpdater.run(applicationContext) }.getOrDefault(true)
            jobFinished(params, again)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        job?.cancel()
        return true
    }
}

/** Odpowiedź instalatora. Sukces i tak zamyka proces, więc ważna jest tylko prośba o potwierdzenie i błąd. */
class UpdateStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val version = AutoUpdater.pendingVersion(context) ?: return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                AutoUpdater.notifyAvailable(context, version, IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java))
            else -> {
                Log.w("AutoUpdater", "install: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
                AutoUpdater.notifyAvailable(context, version)
            }
        }
    }
}
