package io.github.jack4b.shield.data.selftest

import io.github.jack4b.shield.engine.message.MessageReport
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Kanał testów działania. Usługa powiadomień zgłasza tu, że żyje i że odebrała
 * testowe powiadomienie Tarczy — ekran „Test działania” sprawdza w ten sposób cały łańcuch
 * (system → usługa → analiza), a nie tylko to, czy zgoda jest włączona.
 */
class SelfTestBus {
    private val _listenerConnected = MutableStateFlow(false)
    val listenerConnected: StateFlow<Boolean> = _listenerConnected.asStateFlow()

    private val _messageResults = MutableSharedFlow<MessageReport>(extraBufferCapacity = 4)
    val messageResults: SharedFlow<MessageReport> = _messageResults.asSharedFlow()

    fun setListenerConnected(connected: Boolean) {
        _listenerConnected.value = connected
    }

    fun reportMessage(report: MessageReport) {
        _messageResults.tryEmit(report)
    }

    companion object {
        /** Znacznik w extras powiadomienia testowego (tylko powiadomienia samej Tarczy). */
        const val EXTRA_SELF_TEST = "io.github.jack4b.shield.SELF_TEST"

        /** Treść testowego „SMS-a” — klasyczne oszustwo na dopłatę do paczki (link fikcyjny, domena .invalid). */
        const val TEST_SMS = "Twoja paczka InPost czeka. Dopłać 1,99 zł w ciągu 24h: http://inpost-doplata.top/test"
    }
}
