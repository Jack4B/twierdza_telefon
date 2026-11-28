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
import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HistoryItem(
    val call: ScreenedCall,
    /** Numer jest już na liście zaufanych. */
    val trusted: Boolean,
    /** Numer jest jawnie zablokowany (reguła "numer"). */
    val blockedExplicitly: Boolean,
)

data class HistoryUiState(val loaded: Boolean = false, val items: List<HistoryItem> = emptyList())

sealed interface HistoryEvent {
    data class Unblocked(val number: String, val result: UnblockResult) : HistoryEvent
    data class Blocked(val number: String, val rule: CallRule?) : HistoryEvent
    data class Deleted(val call: ScreenedCall) : HistoryEvent
}

class HistoryViewModel(private val repository: CallShieldRepository) : ViewModel() {

    val uiState: StateFlow<HistoryUiState> = combine(repository.history, repository.rules) { history, rules ->
        val trusted = rules.filter { it.list == RuleList.ALLOW && it.kind == RuleKind.NUMBER }.map { it.value }.toSet()
        val blocked = rules.filter { it.list == RuleList.BLOCK && it.kind == RuleKind.NUMBER }.map { it.value }.toSet()
        HistoryUiState(
            loaded = true,
            items = history.map { HistoryItem(it, it.number in trusted, it.number in blocked) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    private val _events = Channel<HistoryEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    fun unblock(item: HistoryItem) {
        val number = item.call.number ?: return
        viewModelScope.launch { _events.send(HistoryEvent.Unblocked(number, repository.unblock(number))) }
    }

    fun undoUnblock(result: UnblockResult) {
        viewModelScope.launch { repository.undoUnblock(result) }
    }

    fun block(item: HistoryItem) {
        val number = item.call.number ?: return
        viewModelScope.launch { _events.send(HistoryEvent.Blocked(number, repository.blockNumber(number))) }
    }

    fun undoBlock(rule: CallRule) {
        viewModelScope.launch { repository.deleteRule(rule) }
    }

    fun delete(item: HistoryItem) {
        viewModelScope.launch {
            repository.deleteHistory(item.call)
            _events.send(HistoryEvent.Deleted(item.call))
        }
    }

    fun restore(call: ScreenedCall) {
        viewModelScope.launch { repository.restoreHistory(call) }
    }

    fun clearAll() {
        viewModelScope.launch { repository.clearHistory() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                HistoryViewModel((this[APPLICATION_KEY] as ShieldApp).container.callShieldRepository)
            }
        }
    }
}
