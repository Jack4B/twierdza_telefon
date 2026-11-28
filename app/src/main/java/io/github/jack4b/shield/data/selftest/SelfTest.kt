package io.github.jack4b.shield.data.selftest

import io.github.jack4b.shield.engine.message.MessageReport
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Wynik testu na żywo Message Shield.
 * @param report ocena treści, `null` gdy treść była pusta/ukryta przez system
 * @param live `true` = przyszło zdarzeniem jak prawdziwy SMS; `false` = znalezione dopiero na liście aktywnych powiadomień
 */
data class SelfTestMessage(val report: MessageReport?, val live: Boolean)

/** Dostęp do działającej usługi powiadomień — tylko dla testu działania. */
interface SelfTestProbe {
    /** Szuka testowego powiadomienia wśród aktywnych (gdy zdarzenie nie dotarło). */
    fun findSelfTest(): SelfTestMessage?

    /** Wymusza prawdziwe ponowne połączenie (odłącz + podłącz). */
    fun reconnect()
}

/**
 * Kanał testów działania. Usługa powiadomień zgłasza tu, że żyje i że odebrała
 * testowe powiadomienie Tarczy — ekran „Test działania” sprawdza w ten sposób cały łańcuch
 * (system → usługa → analiza), a nie tylko to, czy zgoda jest włączona.
 */
class SelfTestBus {
    private val _listenerConnected = MutableStateFlow(false)
    val listenerConnected: StateFlow<Boolean> = _listenerConnected.asStateFlow()

    private val _messageResults = MutableSharedFlow<SelfTestMessage>(extraBufferCapacity = 4)
    val messageResults: SharedFlow<SelfTestMessage> = _messageResults.asSharedFlow()

    @Volatile
    var probe: SelfTestProbe? = null
        private set

    fun setListenerConnected(connected: Boolean, probe: SelfTestProbe?) {
        this.probe = if (connected) probe else null
        _listenerConnected.value = connected
    }

    fun reportMessage(message: SelfTestMessage) {
        _messageResults.tryEmit(message)
    }

    companion object {
        const val EXTRA_SELF_TEST = "io.github.jack4b.shield.SELF_TEST"

        /** Tag powiadomienia — przetrwa nawet, gdy system ukryje treść i dodatki (Android 15+). */
        const val NOTIFICATION_TAG = "tarcza_self_test"
        const val TEST_SMS = "Twoja paczka InPost czeka. Dopłać 1,99 zł w ciągu 24h: http://inpost-doplata.top/test"
    }
}
