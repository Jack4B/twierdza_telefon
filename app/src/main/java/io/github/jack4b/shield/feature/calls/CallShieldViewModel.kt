package io.github.jack4b.shield.feature.calls

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.call.BlockAction
import io.github.jack4b.shield.engine.call.PrefixPack
import io.github.jack4b.shield.engine.call.CallPolicy
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

data class CallShieldUiState(
    val policy: CallPolicy = CallPolicy(),
    val notifications: Boolean = true,
    val callerId: Boolean = true,
    val ruleCount: Int = 0,
    val blockedToday: Int = 0,
)

class CallShieldViewModel(
    private val settings: SettingsRepository,
    repository: CallShieldRepository,
) : ViewModel() {

    val uiState: StateFlow<CallShieldUiState> = combine(
        settings.settings,
        repository.rules,
        repository.blockedSince(startOfToday()),
    ) { s, rules, today ->
        CallShieldUiState(s.callPolicy, s.callNotifications, s.callerId, rules.size, today)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CallShieldUiState())

    fun setEnabled(enabled: Boolean) = update { it.copy(enabled = enabled) }
    fun setBlockAction(action: BlockAction) = update { it.copy(blockAction = action) }
    fun setAllowContacts(enabled: Boolean) = update { it.copy(allowContacts = enabled) }
    fun setAllowRepeated(enabled: Boolean) = update { it.copy(allowRepeated = enabled) }
    fun setBlockHidden(enabled: Boolean) = update { it.copy(blockHidden = enabled) }
    fun setSilenceUnverified(enabled: Boolean) = update { it.copy(silenceFailedVerification = enabled) }
    fun setPack(pack: PrefixPack, enabled: Boolean) = update { it.copy(prefixPacks = if (enabled) it.prefixPacks + pack else it.prefixPacks - pack) }
    fun setPackAction(action: BlockAction) = update { it.copy(packAction = action) }
    fun setSilenceForeign(enabled: Boolean) = update { it.copy(silenceForeign = enabled) }
    fun setContactsOnly(enabled: Boolean) = update { it.copy(contactsOnly = enabled, allowContacts = it.allowContacts || enabled) }
    fun setCallerId(enabled: Boolean) {
        viewModelScope.launch { settings.setCallerId(enabled) }
    }

    fun setNotifications(enabled: Boolean) {
        viewModelScope.launch { settings.setCallNotifications(enabled) }
    }

    private fun update(transform: (CallPolicy) -> CallPolicy) {
        viewModelScope.launch { settings.updateCallPolicy(transform) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                CallShieldViewModel(c.settingsRepository, c.callShieldRepository)
            }
        }
    }
}

fun startOfToday(): Long = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
