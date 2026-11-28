package io.github.jack4b.shield.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.feature.calls.startOfToday
import io.github.jack4b.shield.feature.links.LinkShieldToggle
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ModuleStatus { ACTIVE, OFF, NEEDS_SETUP, COMING_SOON }

data class HomeUiState(
    val linkShieldEnabled: Boolean = true,
    val callShieldEnabled: Boolean = true,
    /** Uzupełniane przez ekran (stan roli systemowej odświeżany przy powrocie). */
    val callRoleHeld: Boolean = false,
    val blockedToday: Int = 0,
) {
    val linkShield: ModuleStatus get() = if (linkShieldEnabled) ModuleStatus.ACTIVE else ModuleStatus.OFF
    val callShield: ModuleStatus
        get() = when {
            !callRoleHeld -> ModuleStatus.NEEDS_SETUP
            callShieldEnabled -> ModuleStatus.ACTIVE
            else -> ModuleStatus.OFF
        }
    val messageShield: ModuleStatus get() = ModuleStatus.COMING_SOON

    private val modules get() = listOf(linkShield, callShield, messageShield)
    val activeCount: Int get() = modules.count { it == ModuleStatus.ACTIVE }
    val availableCount: Int get() = modules.count { it != ModuleStatus.COMING_SOON }
}

class HomeViewModel(
    private val settings: SettingsRepository,
    calls: CallShieldRepository,
    private val linkShieldToggle: LinkShieldToggle,
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = combine(settings.settings, calls.blockedSince(startOfToday())) { s, today ->
        HomeUiState(linkShieldEnabled = s.linkShieldEnabled, callShieldEnabled = s.callPolicy.enabled, blockedToday = today)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun setLinkShieldEnabled(enabled: Boolean) {
        viewModelScope.launch { linkShieldToggle.setEnabled(enabled) }
    }

    fun setCallShieldEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.updateCallPolicy { it.copy(enabled = enabled) } }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                HomeViewModel(c.settingsRepository, c.callShieldRepository, c.linkShieldToggle)
            }
        }
    }
}
