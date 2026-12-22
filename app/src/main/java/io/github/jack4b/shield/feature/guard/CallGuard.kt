package io.github.jack4b.shield.feature.guard

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Process
import android.provider.Settings
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.jack4b.shield.R
import io.github.jack4b.shield.engine.call.CallAudio
import io.github.jack4b.shield.engine.call.CallGuardSession
import io.github.jack4b.shield.engine.call.GuardStep
import io.github.jack4b.shield.engine.call.GuardTarget
import io.github.jack4b.shield.engine.call.GuardWarning
import io.github.jack4b.shield.engine.call.OpenedApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Strażnik rozmowy (5.0): dzwoni ktoś nieznany, a w trakcie rozmowy otwiera się aplikacja banku albo zdalny pulpit —
 * tak wygląda oszustwo „na pracownika banku”. Tarcza ostrzega na całym ekranie i pozwala się rozłączyć.
 *
 * Czuwa tylko od dzwonka do końca rozmowy. Nie słucha rozmowy, niczego nie zapisuje ani nie wysyła; czyta wyłącznie
 * nazwę otwieranej aplikacji (dostęp do użycia, nadawany w ustawieniach systemu).
 */
class CallGuard(private val context: Context, private val scope: CoroutineScope) {

    private var job: Job? = null

    /** [number] == null: numer ukryty — też czuwamy. */
    @Synchronized
    fun start(number: String?) {
        if (!GuardAccess.usage(context)) return
        job?.cancel()
        job = scope.launch(Dispatchers.Default) {
            val session = CallGuardSession(System.currentTimeMillis())
            var since = System.currentTimeMillis()
            while (true) {
                val now = System.currentTimeMillis()
                val opened = if (session.answered) openedSince(since - OVERLAP_MS, now) else emptyList()
                when (val step = session.step(now, audio(), opened)) {
                    GuardStep.End -> break
                    is GuardStep.Warn -> warn(number, step.warning)
                    GuardStep.Wait -> Unit
                }
                since = now
                delay(POLL_MS)
            }
        }
    }

    private fun audio(): CallAudio = when (context.getSystemService(AudioManager::class.java)?.mode) {
        AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION -> CallAudio.IN_CALL
        AudioManager.MODE_RINGTONE -> CallAudio.RINGING
        else -> CallAudio.IDLE
    }

    private fun openedSince(from: Long, to: Long): List<OpenedApp> = runCatching {
        val events = context.getSystemService(UsageStatsManager::class.java).queryEvents(from, to)
        val out = ArrayList<OpenedApp>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) out += OpenedApp(e.packageName, e.timeStamp)
        }
        out
    }.getOrDefault(emptyList())

    private fun warn(number: String?, warning: GuardWarning) {
        val name = warning.appName ?: appName(warning.packageName)
        val intent = CallGuardActivity.intent(context, number, name, warning.target)
        notify(intent, name, warning.target)
        // Pełny ekran nad bankiem: Android pozwala otworzyć okno z tła tylko z „wyświetlaniem nad innymi”.
        if (GuardAccess.overlay(context)) {
            runCatching { context.startActivity(intent) }.onFailure { Log.w(TAG, "Nie udało się pokazać ostrzeżenia", it) }
        }
    }

    private fun appName(pkg: String): String = runCatching {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    private fun notify(intent: Intent, app: String, target: GuardTarget) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.cg_title), NotificationManager.IMPORTANCE_HIGH).apply {
                description = context.getString(R.string.cg_channel_desc)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 200, 400)
            },
        )
        val open = PendingIntent.getActivity(context, NOTIFICATION_ID, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val text = context.getString(if (target == GuardTarget.REMOTE) R.string.cg_n_remote else R.string.cg_n_bank, app)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(context.getString(R.string.cg_n_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(0xFFD93025.toInt())
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.cg_n_open), open)
            .build()
        if (NotificationManagerCompat.from(context).areNotificationsEnabled()) runCatching { nm.notify(NOTIFICATION_ID, n) }
    }

    companion object {
        private const val TAG = "CallGuard"
        private const val POLL_MS = 1_000L
        private const val OVERLAP_MS = 1_500L
        const val CHANNEL = "call_guard"
        const val NOTIFICATION_ID = 7_340
    }
}

/** Zgody strażnika: pierwsza konieczna, dwie kolejne robią z powiadomienia pełny ekran z działającym „Rozłącz”. */
object GuardAccess {
    fun usage(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        return runCatching {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    fun overlay(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun hangUp(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED

    fun usageIntents(context: Context): List<Intent> = listOf(
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
    )

    fun overlayIntents(context: Context): List<Intent> = listOf(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null)),
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
    )

    /** Kończy trwającą rozmowę; false, gdy brak zgody albo system odmówił. */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun endCall(context: Context): Boolean =
        hangUp(context) && runCatching { context.getSystemService(TelecomManager::class.java).endCall() }.getOrDefault(false)
}
