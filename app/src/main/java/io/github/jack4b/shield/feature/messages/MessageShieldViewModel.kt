package io.github.jack4b.shield.feature.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.data.settings.MessageScope
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import io.github.jack4b.shield.engine.message.MessageReport
import io.github.jack4b.shield.feature.calls.startOfToday
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MessageShieldUiState(
    val enabled: Boolean = true,
    val scope: MessageScope = MessageScope.MESSAGING,
    val storeText: Boolean = true,
    val flaggedToday: Int = 0,
    val ruleCount: Int = 0,
    val testInput: String = "",
    /** Wynik testera (`null` = jeszcze nie sprawdzano). */
    val testReport: MessageReport? = null,
)

class MessageShieldViewModel(
    private val settings: SettingsRepository,
    private val repository: MessageShieldRepository,
    private val analyzer: MessageAnalyzer,
) : ViewModel() {

    private val testInput = MutableStateFlow("")
    private val testReport = MutableStateFlow<MessageReport?>(null)

    val uiState: StateFlow<MessageShieldUiState> = combine(
        settings.settings,
        repository.flaggedSince(startOfToday()),
        repository.rules,
        testInput,
        testReport,
    ) { s, today, rules, input, report ->
        MessageShieldUiState(s.messageShieldEnabled, s.messageScope, s.storeMessageText, today, rules.size, input, report)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MessageShieldUiState())

    fun setEnabled(enabled: Boolean) = launch { settings.setMessageShieldEnabled(enabled) }
    fun setScope(scope: MessageScope) = launch { settings.setMessageScope(scope) }
    fun setStoreText(enabled: Boolean) = launch { settings.setStoreMessageText(enabled) }

    fun onTestInput(text: String) {
        testInput.value = text
        if (text.isBlank()) testReport.value = null
    }

    /** Tester działa tak samo jak usługa (te same reguły), ale niczego nie zapisuje. */
    fun runTest() {
        val text = testInput.value
        if (text.isBlank()) return
        launch {
            val rules = repository.ruleSet()
            // Analiza pyta lokalną bazę feedów — nigdy z wątku głównego.
            testReport.value = withContext(Dispatchers.Default) { analyzer.analyze(null, text, rules.keywords, rules.trustedSenders) }
        }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                MessageShieldViewModel(c.settingsRepository, c.messageShieldRepository, c.messageAnalyzer)
            }
        }
    }
}
