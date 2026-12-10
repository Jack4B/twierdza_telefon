package io.github.jack4b.shield.feature.links

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import io.github.jack4b.shield.data.settings.SettingsRepository

/**
 * Włącza/wyłącza Link Shield poza aplikacją: wyłączony komponent znika z
 * "Otwórz za pomocą", "Udostępnij" i menu zaznaczenia tekstu.
 */
class LinkShieldToggle(context: Context, private val settings: SettingsRepository) {
    private val appContext = context.applicationContext

    suspend fun setEnabled(enabled: Boolean) {
        settings.setLinkShieldEnabled(enabled)
        val state = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        appContext.packageManager.setComponentEnabledSetting(
            ComponentName(appContext, LinkInterceptActivity::class.java),
            state,
            PackageManager.DONT_KILL_APP,
        )
        appContext.packageManager.setComponentEnabledSetting(
            ComponentName(appContext, ShieldCustomTabsService::class.java),
            state,
            PackageManager.DONT_KILL_APP,
        )
    }
}
