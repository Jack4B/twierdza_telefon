package io.github.jack4b.shield.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.calls.ScreenedCall
import io.github.jack4b.shield.data.calls.UnblockResult
import io.github.jack4b.shield.data.messages.MessageRule
import io.github.jack4b.shield.data.messages.MessageRuleType
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.data.messages.ScreenedMessage
import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Wpis historii — połączenie albo wiadomość. */
sealed interface HistoryEntry {
    val key: String
    val timestamp: Long
}

data class HistoryItem(
    val call: ScreenedCall,
    /** Numer jest już na liście zaufanych. */
    val trusted: Boolean,
    /** Numer jest jawnie zablokowany (reguła "numer"). */
    val blockedExplicitly: Boolean,
) : HistoryEntry {
    override val key: String get() = "c${call.id}"
    override val timestamp: Long get() = call.timestamp
}

data class MessageItem(val message: ScreenedMessage, val senderTrusted: Boolean) : HistoryEntry {
    override val key: String get() = "m${message.id}"
    override val timestamp: Long get() = message.timestamp
}

enum class HistoryFilter { ALL, CALLS, MESSAGES }

data class HistoryUiState(
    val loaded: Boolean = false,
    val filter: HistoryFilter = HistoryFilter.ALL,
    val entries: List<HistoryEntry> = emptyList(),
    val callCount: Int = 0,
    val messageCount: Int = 0,
)

sealed interface HistoryEvent {
    data class Unblocked(val number: String, val result: UnblockResult) : HistoryEvent
    data class Blocked(val number: String, val rule: CallRule?) : HistoryEvent
    data class CallDeleted(val call: ScreenedCall) : HistoryEvent
    data class SenderTrusted(val sender: String, val rule: MessageRule?) : HistoryEvent
    data class MessageDeleted(val message: ScreenedMessage) : HistoryEvent
}

class HistoryViewModel(
    private val calls: CallShieldRepository,
    private val messages: MessageShieldRepository,
) : ViewModel() {

    private val filter = MutableStateFlow(HistoryFilter.ALL)

    val uiState: StateFlow<HistoryUiState> = combine(
        calls.history,
        calls.rules,
        messages.history,
        messages.rules,
        filter,
    ) { callHistory, callRules, messageHistory, messageRules, filter ->
        val trusted = callRules.filter { it.list == RuleList.ALLOW && it.kind == RuleKind.NUMBER }.map { it.value }.toSet()
        val blocked = callRules.filter { it.list == RuleList.BLOCK && it.kind == RuleKind.NUMBER }.map { it.value }.toSet()
        val trustedSenders = messageRules.filter { it.type == MessageRuleType.TRUSTED_SENDER }
            .map { MessageAnalyzer.normalizeSender(it.value) }.toSet()

        val callItems = callHistory.map { HistoryItem(it, it.number in trusted, it.number in blocked) }
        val messageItems = messageHistory.map { m ->
            MessageItem(m, m.sender != null && MessageAnalyzer.normalizeSender(m.sender) in trustedSenders)
        }
        val entries = when (filter) {
            HistoryFilter.ALL -> (callItems + messageItems).sortedByDescending { it.timestamp }
            HistoryFilter.CALLS -> callItems
            HistoryFilter.MESSAGES -> messageItems
        }
        HistoryUiState(true, filter, entries, callItems.size, messageItems.size)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    private val _events = Channel<HistoryEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    fun setFilter(value: HistoryFilter) {
        filter.value = value
    }

    fun unblock(item: HistoryItem) {
        val number = item.call.number ?: return
        viewModelScope.launch { _events.send(HistoryEvent.Unblocked(number, calls.unblock(number))) }
    }

    fun undoUnblock(result: UnblockResult) = launch { calls.undoUnblock(result) }

    fun block(item: HistoryItem) {
        val number = item.call.number ?: return
        viewModelScope.launch { _events.send(HistoryEvent.Blocked(number, calls.blockNumber(number))) }
    }

    fun undoBlock(rule: CallRule) = launch { calls.deleteRule(rule) }

    fun delete(item: HistoryItem) {
        viewModelScope.launch {
            calls.deleteHistory(item.call)
            _events.send(HistoryEvent.CallDeleted(item.call))
        }
    }

    fun restore(call: ScreenedCall) = launch { calls.restoreHistory(call) }

    /** "To nie oszustwo" — nadawca do zaufanych (fałszywy alarm). */
    fun trustSender(item: MessageItem) {
        val sender = item.message.sender ?: return
        viewModelScope.launch {
            _events.send(HistoryEvent.SenderTrusted(sender, messages.addRule(MessageRuleType.TRUSTED_SENDER, sender)))
        }
    }

    fun undoTrust(rule: MessageRule) = launch { messages.deleteRule(rule) }

    fun delete(item: MessageItem) {
        viewModelScope.launch {
            messages.delete(item.message)
            _events.send(HistoryEvent.MessageDeleted(item.message))
        }
    }

    fun restore(message: ScreenedMessage) = launch { messages.restore(message) }

    fun clearAll() = launch {
        when (uiState.value.filter) {
            HistoryFilter.ALL -> {
                calls.clearHistory()
                messages.clearHistory()
            }
            HistoryFilter.CALLS -> calls.clearHistory()
            HistoryFilter.MESSAGES -> messages.clearHistory()
        }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                HistoryViewModel(c.callShieldRepository, c.messageShieldRepository)
            }
        }
    }
}
