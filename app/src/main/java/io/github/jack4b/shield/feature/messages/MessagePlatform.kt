package io.github.jack4b.shield.feature.messages

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import androidx.core.app.NotificationManagerCompat
import io.github.jack4b.shield.data.settings.MessageScope

/** Dostęp do powiadomień — jedyny sposób na screening SMS bez bycia domyślną aplikacją SMS. */
object NotificationAccess {

    fun isGranted(context: Context): Boolean =
        context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    /** Otwiera ustawienia od razu na przełączniku Tarczy (Android 11+), inaczej listę aplikacji. */
    fun settingsIntent(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(context, ShieldNotificationListener::class.java).flattenToString(),
            )
        } else {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }

    /** Fallback, gdy producent nie obsługuje ekranu szczegółów. */
    fun listIntent(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    /** "Informacje o aplikacji" — tu na Androidzie 13+ odblokowuje się "ustawienia z ograniczeniami". */
    fun appInfoIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))
}

/** Które aplikacje sprawdzamy. */
object MessageApps {

    private val SMS = setOf(
        "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms",
        "com.android.messaging", "com.oneplus.mms", "com.motorola.messaging", "com.sonyericsson.conversations",
        "org.fossify.messages", "com.simplemobiletools.smsmessenger", "com.moez.QKSMS", "org.smssecure.smssecure",
    )

    /** SMS i komunikatory, w których najczęściej trafiają się oszustwa. */
    val MESSAGING = SMS + setOf(
        "org.thoughtcrime.securesms", "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger",
        "org.telegram.messenger.web", "org.thunderdog.challegram", "com.facebook.orca", "com.viber.voip",
        "ch.threema.app", "im.vector.app", "com.instagram.android", "com.discord", "com.skype.raider",
    )

    fun isMonitored(context: Context, packageName: String, scope: MessageScope): Boolean {
        if (packageName == context.packageName || packageName == "android" || packageName == "com.android.systemui") return false
        return when (scope) {
            MessageScope.ALL -> true
            MessageScope.MESSAGING -> packageName in MESSAGING || packageName == defaultSmsPackage(context)
        }
    }

    /** Wiadomość z aplikacji SMS — tylko takie przyjmują numery 8080 i 7726. */
    fun isSms(context: Context, packageName: String): Boolean = packageName in SMS || packageName == defaultSmsPackage(context)

    fun defaultSmsPackage(context: Context): String? = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()

    fun label(context: Context, packageName: String): String? = runCatching {
        val pm = context.packageManager
        @Suppress("DEPRECATION") // wariant z ApplicationInfoFlags dopiero od API 33
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrNull()
}
