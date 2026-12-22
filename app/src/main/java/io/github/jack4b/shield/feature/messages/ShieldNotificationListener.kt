package io.github.jack4b.shield.feature.messages

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.selftest.SelfTestBus
import io.github.jack4b.shield.data.selftest.SelfTestMessage
import io.github.jack4b.shield.data.selftest.SelfTestProbe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Message Shield. Czyta powiadomienia z aplikacji SMS i komunikatorów, analizuje treść
 * NA TELEFONIE i ostrzega o oszustwach. Nie blokuje, nie usuwa, nie wysyła niczego dalej.
 * Bezpieczne wiadomości nie są nigdzie zapisywane.
 */
class ShieldNotificationListener : NotificationListenerService(), SelfTestProbe {

    override fun onListenerConnected() {
        Log.i(TAG, "Usługa połączona")
        applicationContext.appContainer.selfTest.setListenerConnected(true, this)
        applicationContext.appContainer.appWatcher.register(this)
        applicationContext.appContainer.folderWatcher.startLive(applicationContext.appContainer.applicationScope)
    }

    override fun onListenerDisconnected() {
        Log.i(TAG, "Usługa odłączona")
        applicationContext.appContainer.selfTest.setListenerConnected(false, null)
        applicationContext.appContainer.appWatcher.unregister(this)
        applicationContext.appContainer.folderWatcher.stopLive()
    }

    private fun isSelfTest(sbn: StatusBarNotification): Boolean =
        sbn.packageName == packageName &&
            (sbn.tag == SelfTestBus.NOTIFICATION_TAG || sbn.notification?.extras?.getBoolean(SelfTestBus.EXTRA_SELF_TEST) == true)

    private fun analyzeSelfTest(sbn: StatusBarNotification, live: Boolean): SelfTestMessage {
        val message = sbn.notification?.let(::extract)
        val report = message?.let { applicationContext.appContainer.messageAnalyzer.analyze(it.sender, it.text) }
        runCatching { cancelNotification(sbn.key) }
        return SelfTestMessage(report, live)
    }

    override fun findSelfTest(): SelfTestMessage? = runCatching {
        activeNotifications.orEmpty().firstOrNull(::isSelfTest)?.let { analyzeSelfTest(it, live = false) }
    }.onFailure { Log.w(TAG, "Odczyt aktywnych powiadomień nieudany", it) }.getOrNull()

    override fun reconnect() {
        runCatching { requestUnbind() }
        val component = android.content.ComponentName(applicationContext, ShieldNotificationListener::class.java)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runCatching { requestRebind(component) } }, 800)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (sbn.isOngoing) return

        val container = applicationContext.appContainer

        // Test działania: powiadomienie samej Tarczy ze znacznikiem — analizujemy, zgłaszamy, sprzątamy.
        // Nie trafia do Historii ani nie wywołuje ostrzeżenia.
        if (isSelfTest(sbn)) {
            container.applicationScope.launch {
                val result = runCatching { analyzeSelfTest(sbn, live = true) }
                    .onFailure { Log.w(TAG, "Test działania: analiza nieudana", it) }
                    .getOrElse { SelfTestMessage(null, live = true) }
                container.selfTest.reportMessage(result)
            }
            return
        }
        container.applicationScope.launch {
            try {
                val settings = container.settingsRepository.settings.first()
                if (!settings.messageShieldEnabled) return@launch
                if (!MessageApps.isMonitored(this@ShieldNotificationListener, sbn.packageName, settings.messageScope)) return@launch

                val message = extract(notification) ?: return@launch
                if (!Dedup.firstTime("${sbn.packageName}|${message.sender}|${message.text}")) return@launch

                val rules = container.messageShieldRepository.ruleSet()
                val report = container.messageAnalyzer.analyze(message.sender, message.text, rules.keywords, rules.trustedSenders)
                if (!report.isFlagged) return@launch

                val label = MessageApps.label(this@ShieldNotificationListener, sbn.packageName)
                val id = container.messageShieldRepository.record(sbn.packageName, label, report, settings.storeMessageText)
                container.messageNotifier.warn(id, report, label, familyPassword = container.familyStore.family.first().hasPassword)
            } catch (e: Exception) {
                Log.w(TAG, "Analiza powiadomienia nieudana", e)
            }
        }
    }

    private data class Extracted(val sender: String?, val text: String)

    /** Ostatnia wiadomość z MessagingStyle (komunikatory) albo tytuł + treść (zwykłe powiadomienie SMS). */
    private fun extract(notification: Notification): Extracted? {
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        val last = style?.messages?.lastOrNull()
        if (last != null) {
            val text = last.text?.toString()?.takeIf { it.isNotBlank() } ?: return null
            val sender = last.person?.name?.toString() ?: style.conversationTitle?.toString()
            return Extracted(sender, text)
        }
        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString()?.takeIf { it.isNotBlank() } ?: return null
        return Extracted(title, text)
    }

    /** Komunikatory wielokrotnie odświeżają to samo powiadomienie — analizujemy każdą treść raz. */
    private object Dedup {
        private const val SIZE = 64
        private val seen = object : LinkedHashMap<Int, Unit>(SIZE, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Unit>?) = size > SIZE
        }

        @Synchronized
        fun firstTime(key: String): Boolean = seen.put(key.hashCode(), Unit) == null
    }

    private companion object {
        const val TAG = "MessageShield"
    }
}
