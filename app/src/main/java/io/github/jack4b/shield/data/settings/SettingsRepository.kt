package io.github.jack4b.shield.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.jack4b.shield.data.services.ExternalService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, DARK, LIGHT }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val linkShieldEnabled: Boolean = true,
    /** Serwisy, na których zapytania użytkownik wyraził zgodę. */
    val serviceConsent: Set<ExternalService> = emptySet(),
)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Ustawienia nie-tajne. Klucze API → [io.github.jack4b.shield.data.secrets.ApiKeyStore]. */
class SettingsRepository(context: Context) {

    private val store = context.applicationContext.settingsDataStore

    val settings: Flow<AppSettings> = store.data.map { p ->
        AppSettings(
            themeMode = p[THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
            dynamicColor = p[DYNAMIC_COLOR] ?: false,
            linkShieldEnabled = p[LINK_SHIELD] ?: true,
            serviceConsent = p[SERVICE_CONSENT].orEmpty().mapNotNull { ExternalService.fromId(it) }.toSet(),
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = store.edit { it[THEME_MODE] = mode.name }

    suspend fun setDynamicColor(enabled: Boolean) = store.edit { it[DYNAMIC_COLOR] = enabled }

    suspend fun setLinkShieldEnabled(enabled: Boolean) = store.edit { it[LINK_SHIELD] = enabled }

    suspend fun setServiceConsent(service: ExternalService, granted: Boolean) = store.edit { p ->
        val current = p[SERVICE_CONSENT].orEmpty()
        p[SERVICE_CONSENT] = if (granted) current + service.id else current - service.id
    }

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val LINK_SHIELD = booleanPreferencesKey("link_shield_enabled")
        val SERVICE_CONSENT = stringSetPreferencesKey("service_consent")
    }
}
