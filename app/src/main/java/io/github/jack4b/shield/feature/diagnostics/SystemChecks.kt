package io.github.jack4b.shield.feature.diagnostics

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.selftest.SelfTestBus
import io.github.jack4b.shield.feature.links.LinkInterceptActivity
import io.github.jack4b.shield.feature.messages.ShieldNotificationListener

/** Odczyty stanu systemu potrzebne do testu działania. Bez efektów ubocznych (poza [postSelfTest]). */
object SystemChecks {

    fun notificationsAllowed(context: Context): Boolean =
        (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            ) && NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun ignoringBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    /** Prośba o wyłączenie optymalizacji baterii — od razu okno systemowe, a gdy go brak — lista ustawień. */
    @SuppressLint("BatteryLife")
    fun batteryIntents(context: Context): List<Intent> = listOf(
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri()),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()),
    )

    fun notificationSettingsIntents(context: Context): List<Intent> =
        listOf(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))

    fun isDefaultBrowser(context: Context): Boolean =
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_BROWSER) == true

    fun browserRoleIntents(context: Context): List<Intent> = buildList {
        val rm = context.getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER)) add(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
        add(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
    }

    /** Czy Tarcza jest widoczna w "Otwórz za pomocą" dla linków (komponent włączony przełącznikiem Link Shield). */
    fun linkHandlerVisible(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, "https://example.com/".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        @Suppress("DEPRECATION")
        val handlers = context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        return handlers.any { it.activityInfo.packageName == context.packageName }
    }

    fun tryLinkIntent(context: Context): Intent =
        Intent(context, LinkInterceptActivity::class.java)
            .setAction(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, TEST_LINK)

    /** Kanał testowy wyciszony przez użytkownika = powiadomienie nie zostanie opublikowane. */
    fun selfTestChannelBlocked(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(SELF_TEST_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE

    fun requestListenerRebind(context: Context) {
        runCatching { NotificationListenerService.requestRebind(ComponentName(context, ShieldNotificationListener::class.java)) }
    }

    /** Testowe powiadomienie w stylu SMS-a. Usługa Tarczy je przechwyci, oceni i od razu usunie. */
    fun postSelfTest(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel(OLD_SELF_TEST_CHANNEL)
        nm.createNotificationChannel(
            // Zwykła (nie „cicha”) ważność: część systemów nie przekazuje cichych powiadomień do usług nasłuchu.
            // Bez dźwięku i wibracji — znika po sekundzie.
            NotificationChannel(SELF_TEST_CHANNEL, context.getString(R.string.home_selftest), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.ch_selftest_desc)
                setSound(null, null)
                enableVibration(false)
            },
        )
        val sender = Person.Builder().setName("InPost (test)").build()
        val notification = NotificationCompat.Builder(context, SELF_TEST_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle("InPost (test)")
            .setContentText(SelfTestBus.TEST_SMS)
            .setStyle(NotificationCompat.MessagingStyle(sender).addMessage(SelfTestBus.TEST_SMS, System.currentTimeMillis(), sender))
            .setTimeoutAfter(15_000)
            .setAutoCancel(true)
            .addExtras(android.os.Bundle().apply { putBoolean(SelfTestBus.EXTRA_SELF_TEST, true) })
            .build()
        @SuppressLint("MissingPermission")
        NotificationManagerCompat.from(context).notify(SelfTestBus.NOTIFICATION_TAG, SELF_TEST_ID, notification)
    }

    fun cancelSelfTest(context: Context) = NotificationManagerCompat.from(context).cancel(SelfTestBus.NOTIFICATION_TAG, SELF_TEST_ID)

    const val TEST_LINK = "http://inpost-doplata.top/paczka?id=48213"
    private const val SELF_TEST_CHANNEL = "self_test_v2"
    private const val OLD_SELF_TEST_CHANNEL = "self_test"
    private const val SELF_TEST_ID = 4242
}
