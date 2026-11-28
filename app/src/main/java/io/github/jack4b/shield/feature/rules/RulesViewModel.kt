package io.github.jack4b.shield.feature.rules

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.messages.MessageRule
import io.github.jack4b.shield.data.messages.MessageRuleType
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Czego dotyczy nowa reguła (wybór w formularzu). */
enum class RuleTarget { NUMBER, PREFIX, KEYWORD }

data class RulesUiState(
    val loaded: Boolean = false,
    val blocked: List<CallRule> = emptyList(),
    val allowed: List<CallRule> = emptyList(),
    val keywords: List<MessageRule> = emptyList(),
    val trustedSenders: List<MessageRule> = emptyList(),
) {
    val isEmpty: Boolean get() = blocked.isEmpty() && allowed.isEmpty() && keywords.isEmpty() && trustedSenders.isEmpty()
}

sealed interface RulesEvent {
    data class Added(val description: String) : RulesEvent
    data object Duplicate : RulesEvent
    data class Deleted(val rule: CallRule) : RulesEvent
    data class DeletedMessageRule(val rule: MessageRule) : RulesEvent
}

class RulesViewModel(
    private val calls: CallShieldRepository,
    private val messages: MessageShieldRepository,
    private val countryCode: () -> String,
) : ViewModel() {

    val uiState: StateFlow<RulesUiState> = combine(calls.rules, messages.rules) { callRules, messageRules ->
        RulesUiState(
            loaded = true,
            blocked = callRules.filter { it.list == RuleList.BLOCK },
            allowed = callRules.filter { it.list == RuleList.ALLOW },
            keywords = messageRules.filter { it.type == MessageRuleType.KEYWORD },
            trustedSenders = messageRules.filter { it.type == MessageRuleType.TRUSTED_SENDER },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RulesUiState())

    private val _events = Channel<RulesEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** Podgląd na żywo: jak zostanie zapisany wpis. `null` = niepoprawny. */
    fun normalize(target: RuleTarget, input: String): String? {
        if (target == RuleTarget.KEYWORD) return input.trim().takeIf { it.length >= MIN_KEYWORD_LENGTH }
        val value = when (target) {
            RuleTarget.NUMBER -> PhoneNumbers.normalize(input, countryCode())
            else -> PhoneNumbers.normalizePrefix(input, countryCode())
        } ?: return null
        return value.takeIf { v -> v.count { it.isDigit() } >= MIN_DIGITS }
    }

    fun add(list: RuleList, target: RuleTarget, input: String) {
        val value = normalize(target, input) ?: return
        viewModelScope.launch {
            val description = when (target) {
                RuleTarget.KEYWORD -> messages.addRule(MessageRuleType.KEYWORD, value)?.let { "słowo „${it.value}”" }
                else -> {
                    val kind = if (target == RuleTarget.NUMBER) RuleKind.NUMBER else RuleKind.PREFIX
                    calls.addRule(list, kind, value)?.let { RuleFormat.describe(it) }
                }
            }
            _events.send(if (description != null) RulesEvent.Added(description) else RulesEvent.Duplicate)
        }
    }

    fun delete(rule: CallRule) {
        viewModelScope.launch {
            calls.deleteRule(rule)
            _events.send(RulesEvent.Deleted(rule))
        }
    }

    fun restore(rule: CallRule) {
        viewModelScope.launch { calls.restoreRule(rule) }
    }

    fun delete(rule: MessageRule) {
        viewModelScope.launch {
            messages.deleteRule(rule)
            _events.send(RulesEvent.DeletedMessageRule(rule))
        }
    }

    fun restore(rule: MessageRule) {
        viewModelScope.launch { messages.restoreRule(rule) }
    }

    companion object {
        /** Prefiks "+4" albo numer "11" to raczej pomyłka niż intencja. */
        const val MIN_DIGITS = 3
        /** Krótsze słowa ("za", "do") dawałyby same fałszywe alarmy. */
        const val MIN_KEYWORD_LENGTH = 3

        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                RulesViewModel(c.callShieldRepository, c.messageShieldRepository, c.countryCodeProvider::current)
            }
        }
    }
}
