package io.github.jack4b.shield.feature.rules

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RulesUiState(
    val loaded: Boolean = false,
    val blocked: List<CallRule> = emptyList(),
    val allowed: List<CallRule> = emptyList(),
) {
    val isEmpty: Boolean get() = blocked.isEmpty() && allowed.isEmpty()
}

sealed interface RulesEvent {
    data class Added(val rule: CallRule) : RulesEvent
    data object Duplicate : RulesEvent
    data class Deleted(val rule: CallRule) : RulesEvent
}

class RulesViewModel(
    private val repository: CallShieldRepository,
    private val countryCode: () -> String,
) : ViewModel() {

    val uiState: StateFlow<RulesUiState> = repository.rules
        .map { rules ->
            RulesUiState(
                loaded = true,
                blocked = rules.filter { it.list == RuleList.BLOCK },
                allowed = rules.filter { it.list == RuleList.ALLOW },
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RulesUiState())

    private val _events = Channel<RulesEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** Podgląd na żywo: jak zostanie zapisany wpis (np. "600 123 456" → "+48600123456"). `null` = niepoprawny. */
    fun normalize(kind: RuleKind, input: String): String? {
        val value = when (kind) {
            RuleKind.NUMBER -> PhoneNumbers.normalize(input, countryCode())
            RuleKind.PREFIX -> PhoneNumbers.normalizePrefix(input, countryCode())
        } ?: return null
        val digits = value.count { it.isDigit() }
        return value.takeIf { digits >= MIN_DIGITS }
    }

    fun add(list: RuleList, kind: RuleKind, input: String) {
        val value = normalize(kind, input) ?: return
        viewModelScope.launch {
            val added = repository.addRule(list, kind, value)
            _events.send(if (added != null) RulesEvent.Added(added) else RulesEvent.Duplicate)
        }
    }

    fun delete(rule: CallRule) {
        viewModelScope.launch {
            repository.deleteRule(rule)
            _events.send(RulesEvent.Deleted(rule))
        }
    }

    fun restore(rule: CallRule) {
        viewModelScope.launch { repository.restoreRule(rule) }
    }

    companion object {
        /** Prefiks "+4" albo numer "11" to raczej pomyłka niż intencja. */
        const val MIN_DIGITS = 3

        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                RulesViewModel(c.callShieldRepository, c.countryCodeProvider::current)
            }
        }
    }
}
