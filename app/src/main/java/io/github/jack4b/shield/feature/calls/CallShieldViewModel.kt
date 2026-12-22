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

import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.services.ExternalService

data class CallShieldUiState(
    val policy: CallPolicy = CallPolicy(),
    val notifications: Boolean = true,
    val callerId: Boolean = true,
    val antiVishingAlert: Boolean = true,
    val callGuard: Boolean = false,
    val ruleCount: Int = 0,
    val blockedToday: Int = 0,
    val serviceConsent: Set<ExternalService> = emptySet(),
    val hasPhoneBlockKey: Boolean = false,
)

class CallShieldViewModel(
    private val settings: SettingsRepository,
    repository: CallShieldRepository,
    apiKeyStore: ApiKeyStore,
) : ViewModel() {

    val uiState: StateFlow<CallShieldUiState> = combine(
        settings.settings,
        repository.rules,
        repository.blockedSince(startOfToday()),
        apiKeyStore.savedKeys,
    ) { s, rules, today, keys ->
        CallShieldUiState(
            policy = s.callPolicy,
            notifications = s.callNotifications,
            callerId = s.callerId,
            antiVishingAlert = s.antiVishingAlert,
            callGuard = s.callGuard,
            ruleCount = rules.size,
            blockedToday = today,
            serviceConsent = s.serviceConsent,
            hasPhoneBlockKey = ExternalService.PHONEBLOCK in keys,
        )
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
    fun setNeighborPools(enabled: Boolean) = update { it.copy(blockNeighborPools = enabled) }
    fun setLiveLookup(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateCallPolicy { it.copy(liveLookup = enabled) }
            if (enabled) {
                // Jeśli nie wybrano jeszcze żadnego źródła połączeń, włącz domyślne darmowe polskie bazy.
                val current = uiState.value.serviceConsent
                if (current.none { it.checksCalls }) {
                    settings.setServiceConsent(ExternalService.ODEBRAC_TELEFON, true)
                    settings.setServiceConsent(ExternalService.NIEZNANY_NUMER, true)
                }
            }
        }
    }
    fun setLiveLookupBlock(enabled: Boolean) = update { it.copy(liveLookupBlock = enabled) }
    fun setAutoReportSpam(enabled: Boolean) = update { it.copy(autoReportSpam = enabled) }
    fun setCallSource(service: ExternalService, enabled: Boolean) {
        viewModelScope.launch { settings.setServiceConsent(service, enabled) }
    }

    fun setCallerId(enabled: Boolean) {
        viewModelScope.launch { settings.setCallerId(enabled) }
    }

    fun setAntiVishingAlert(enabled: Boolean) {
        viewModelScope.launch { settings.setAntiVishingAlert(enabled) }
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
                CallShieldViewModel(c.settingsRepository, c.callShieldRepository, c.apiKeyStore)
            }
        }
    }
}

fun startOfToday(): Long = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
