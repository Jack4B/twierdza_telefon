package io.github.jack4b.shield.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.feature.links.LinkShieldToggle
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ModuleStatus { ACTIVE, OFF, COMING_SOON }

data class HomeUiState(
    val linkShield: ModuleStatus = ModuleStatus.ACTIVE,
    val callShield: ModuleStatus = ModuleStatus.COMING_SOON,
    val messageShield: ModuleStatus = ModuleStatus.COMING_SOON,
) {
    private val modules get() = listOf(linkShield, callShield, messageShield)
    val activeCount: Int get() = modules.count { it == ModuleStatus.ACTIVE }
    val availableCount: Int get() = modules.count { it != ModuleStatus.COMING_SOON }
}

class HomeViewModel(
    settings: SettingsRepository,
    private val linkShieldToggle: LinkShieldToggle,
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = settings.settings
        .map { HomeUiState(linkShield = if (it.linkShieldEnabled) ModuleStatus.ACTIVE else ModuleStatus.OFF) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun setLinkShieldEnabled(enabled: Boolean) {
        viewModelScope.launch { linkShieldToggle.setEnabled(enabled) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                HomeViewModel(c.settingsRepository, c.linkShieldToggle)
            }
        }
    }
}
