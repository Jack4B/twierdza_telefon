package io.github.jack4b.shield.data.refresh

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.IsoFields

/** Dane podsumowania tygodnia. */
data class WeekSummary(val calls: Int, val messages: Int, val links: Int, val ads: Int) {
    val total: Int get() = calls + messages + links + ads

    fun text(r: android.content.res.Resources): String = buildList {
        if (calls > 0) add(r.getQuantityString(R.plurals.ws_calls, calls, calls))
        if (messages > 0) add(r.getQuantityString(R.plurals.ws_messages, messages, messages))
        if (links > 0) add(r.getQuantityString(R.plurals.ws_links, links, links))
        if (ads > 0) add(r.getQuantityString(R.plurals.ws_ads, ads, "%,d".format(ads).replace(',', '\u00A0')))
    }.joinToString(", ").ifBlank { r.getString(R.string.ws_quiet) }
}

/**
 * Codzienne zadanie (bez sieci): w niedzielę wieczorem — ciche powiadomienie
 * „W tym tygodniu Tarcza zatrzymała…”. Raz na tydzień, można wyłączyć.
 */
object WeeklySummary {
    private const val JOB_ID = 4_101
    private const val CHANNEL = "weekly_summary"
    private const val NOTIFICATION_ID = 4_102

    fun schedule(context: Context, enabled: Boolean) {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (!enabled) { js.cancel(JOB_ID); return }
        if (js.getPendingJob(JOB_ID) != null) return
        js.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, WeeklySummaryJobService::class.java))
                .setPeriodic(6L * 3600 * 1000) // sprawdza kilka razy dziennie; publikuje raz w tygodniu
                .setPersisted(true)
                .build(),
        )
    }

    suspend fun compute(context: Context): WeekSummary {
        val c = context.appContainer
        val since = LocalDate.now().minusDays(6).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val ads = c.adblockStats.week().sumOf { it.blocked }.coerceAtLeast(c.adblockRuntime.today.value.blockedSum)
        return WeekSummary(
            c.callShieldRepository.blockedSince(since).first(),
            c.messageShieldRepository.flaggedSince(since).first(),
            c.linkHistoryRepository.flaggedSince(since).first(),
            ads,
        )
    }

    /** Publikuje w niedzielę od 18:00, najwyżej raz na tydzień ISO. */
    suspend fun maybePost(context: Context, force: Boolean = false) {
        val c = context.appContainer
        if (!force && !c.settingsRepository.settings.first().weeklySummary) return
        val now = java.time.LocalDateTime.now()
        val prefs = context.getSharedPreferences("weekly_summary", Context.MODE_PRIVATE)
        val week = now.get(IsoFields.WEEK_BASED_YEAR) * 100 + now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        if (!force && (now.dayOfWeek != DayOfWeek.SUNDAY || now.hour < 18 || prefs.getInt("week", 0) == week)) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val summary = compute(context)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.ch_weekly), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.ch_weekly_desc)
            },
        )
        val open = PendingIntent.getActivity(
            context, NOTIFICATION_ID, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val text = summary.text(context.resources)
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_shield)
                .setContentTitle(context.getString(if (summary.total > 0) R.string.ws_title else R.string.ws_title_quiet))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
        prefs.edit().putInt("week", week).apply()
    }
}

class WeeklySummaryJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            runCatching { WeeklySummary.maybePost(applicationContext) }
            jobFinished(params, false)
        }
        return true
    }
    override fun onStopJob(params: JobParameters) = true
}
