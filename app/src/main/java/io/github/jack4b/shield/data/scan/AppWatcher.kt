package io.github.jack4b.shield.data.scan

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Skan nowo instalowanych i aktualizowanych aplikacji (jak Hypatia — bez działania w tle na stałe):
 * - natychmiast, gdy działa usługa powiadomień (odbiornik rejestrowany w niej),
 * - przy każdym starcie Tarczy przez `getChangedPackages()` — nic nie umyka, nawet gdy usługa spała.
 */
class AppWatcher(
    private val context: Context,
    private val scanner: MalwareScanner,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private var receiver: BroadcastReceiver? = null
    private val prefs by lazy { context.getSharedPreferences("app_watcher", Context.MODE_PRIVATE) }

    fun register(host: Context) {
        if (receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val pkg = intent.data?.schemeSpecificPart ?: return
                scope.launch { scanPackages(listOf(pkg)) }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        // Rozgłoszenia systemowe docierają mimo RECEIVER_NOT_EXPORTED.
        ContextCompat.registerReceiver(host, r, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiver = r
    }

    fun unregister(host: Context) {
        receiver?.let { runCatching { host.unregisterReceiver(it) } }
        receiver = null
    }

    /** Aplikacje zmienione od ostatniego sprawdzenia (instalacje i aktualizacje). */
    fun checkChangedSinceLastRun() {
        scope.launch {
            val pm = context.packageManager
            val last = prefs.getInt(KEY_SEQUENCE, -1)
            if (last < 0) {
                // Pierwsze uruchomienie: zapamiętaj stan, pełny skan robi użytkownik z ekranu Skanera.
                prefs.edit { putInt(KEY_SEQUENCE, pm.getChangedPackages(0)?.sequenceNumber ?: 0) }
                return@launch
            }
            val changed = pm.getChangedPackages(last) ?: return@launch
            prefs.edit { putInt(KEY_SEQUENCE, changed.sequenceNumber) }
            scanPackages(changed.packageNames)
        }
    }

    private suspend fun scanPackages(packages: List<String>) {
        if (!settings.settings.first().scanNewApps) return
        val targets = scanner.appTargets(includeSystem = true).filter { it.packageName in packages }
        for (target in targets) {
            val detection = runCatching { scanner.scanSingle(target) }.getOrNull() ?: continue
            if (detection.source == MalwareScanner.TEST_SOURCE) continue
            notifyDetection(target, detection)
        }
    }

    private fun notifyDetection(target: ScanTarget.App, detection: Detection) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.ch_threats), NotificationManager.IMPORTANCE_HIGH).apply {
                description = context.getString(R.string.ch_threats_desc)
            },
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Wykryto ${target.packageName}, ale brak zgody na powiadomienia")
            return
        }
        val id = 30_000 + (target.packageName.hashCode() and 0xFFF)
        val uninstall = PendingIntent.getActivity(
            context, id,
            Intent(Intent.ACTION_DELETE, "package:${target.packageName}".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            context, id + 1,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_SCANNER, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val family = detection.family?.let { " ($it)" }.orEmpty()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(
            id,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_shield)
                .setContentTitle(context.getString(R.string.aw_title, target.label))
                .setContentText(context.getString(R.string.aw_text, family))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setColor(0xFFB5242F.toInt())
                .setContentIntent(open)
                .addAction(0, context.getString(R.string.action_uninstall), uninstall)
                .setAutoCancel(true)
                .build(),
        )
    }

    companion object {
        private const val TAG = "AppWatcher"
        const val CHANNEL = "scan_alerts"
        private const val KEY_SEQUENCE = "changed_packages_sequence"
    }
}
