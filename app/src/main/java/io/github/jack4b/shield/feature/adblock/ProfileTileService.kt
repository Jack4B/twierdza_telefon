package io.github.jack4b.shield.feature.adblock

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.engine.backup.ProtectionProfile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Kafelek Quick Settings: przełączanie 1-tap profili Tarczy (Codzienny / Maksymalna prywatność / Podróż). */
class ProfileTileService : TileService() {

    override fun onStartListening() {
        val c = applicationContext.appContainer
        c.applicationScope.launch {
            val profile = runCatching { c.settingsRepository.settings.first().activeProfile }
                .getOrDefault(ProtectionProfile.DAILY)
            render(profile)
        }
    }

    override fun onClick() {
        val c = applicationContext.appContainer
        c.applicationScope.launch {
            val next = runCatching { c.profileManager.cycleProfile() }
                .getOrDefault(ProtectionProfile.DAILY)
            render(next)
        }
    }

    private fun render(profile: ProtectionProfile) {
        qsTile?.apply {
            state = if (profile == ProtectionProfile.DAILY) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            subtitle = getString(profileLabelRes(profile))
            updateTile()
        }
    }

    companion object {
        fun profileLabelRes(profile: ProtectionProfile): Int = when (profile) {
            ProtectionProfile.DAILY -> R.string.prof_daily
            ProtectionProfile.MAX_PRIVACY -> R.string.prof_max_privacy
            ProtectionProfile.TRAVEL -> R.string.prof_travel
        }
    }
}
