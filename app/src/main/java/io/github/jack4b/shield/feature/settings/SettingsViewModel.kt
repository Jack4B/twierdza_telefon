package io.github.jack4b.shield.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.data.settings.ThemeMode
import io.github.jack4b.shield.feature.links.LinkShieldToggle
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val savedKeys: Set<ExternalService> = emptySet(),
    /** Liczba wpisów pobranych feedów (brak klucza = nie pobrano). */
    val feedEntries: Map<ExternalService, Int> = emptyMap(),
)

class SettingsViewModel(
    private val repository: SettingsRepository,
    apiKeyStore: ApiKeyStore,
    private val linkShieldToggle: LinkShieldToggle,
    feeds: FeedRepository,
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> =
        combine(repository.settings, apiKeyStore.savedKeys, feeds.status) { settings, keys, status ->
            SettingsUiState(settings, keys, status.values.associate { it.source.service to it.entryCount })
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun setThemeMode(mode: ThemeMode) = launch { repository.setThemeMode(mode) }
    fun setThemePalette(palette: io.github.jack4b.shield.data.settings.ThemePalette) = launch { repository.setThemePalette(palette) }
    fun setDynamicColor(enabled: Boolean) = launch { repository.setDynamicColor(enabled) }
    fun setCustomAccentColor(argb: Int) = launch { repository.setCustomAccentColor(argb) }
    fun setAmoledBlack(enabled: Boolean) = launch { repository.setAmoledBlack(enabled) }
    fun setHeroTitleColor(argb: Int) = launch { repository.setHeroTitleColor(argb) }
    fun setHeroBarColor(argb: Int) = launch { repository.setHeroBarColor(argb) }
    fun setHeroRingColor(argb: Int) = launch { repository.setHeroRingColor(argb) }
    fun resetHeroColors() = launch { repository.resetHeroColors() }
    fun setHideRecents(enabled: Boolean) = launch { repository.setHideRecents(enabled) }
    fun setAppLockEnabled(enabled: Boolean) = launch { repository.setAppLockEnabled(enabled) }
    fun setUiMode(mode: io.github.jack4b.shield.data.settings.UiExperienceMode) = launch { repository.setUiMode(mode) }
    fun setLinkShieldEnabled(enabled: Boolean) = launch { linkShieldToggle.setEnabled(enabled) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                SettingsViewModel(c.settingsRepository, c.apiKeyStore, c.linkShieldToggle, c.feedRepository)
            }
        }
    }
}
