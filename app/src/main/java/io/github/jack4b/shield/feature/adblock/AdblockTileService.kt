package io.github.jack4b.shield.feature.adblock

import android.os.Build
import io.github.jack4b.shield.R
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.VpnStatus
import kotlinx.coroutines.launch

/** Kafelek w Szybkich ustawieniach: włącz/wyłącz bloker reklam jednym dotknięciem. */
class AdblockTileService : TileService() {

    override fun onStartListening() {
        val status = applicationContext.appContainer.adblockRuntime.state.value.status
        val on = status == VpnStatus.ON
        val standby = status == VpnStatus.STANDBY
        qsTile?.apply {
            state = if (on || standby) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            subtitle = getString(
                when {
                    on -> R.string.state_enabled
                    standby -> R.string.vpn_standby_short
                    else -> R.string.status_off
                },
            )
            updateTile()
        }
    }

    override fun onClick() {
        val c = applicationContext.appContainer
        val status = c.adblockRuntime.state.value.status
        if (status == VpnStatus.ON || status == VpnStatus.STANDBY) {
            c.applicationScope.launch {
                // Tryb rodzinny z PIN-em: wyłączenie tylko w aplikacji, po podaniu PIN-u.
                if (c.adblockRepository.current().family.locked) return@launch
                c.adblockRepository.setEnabled(false)
                c.adblockRuntime.requestStop()
            }
        } else if (VpnService.prepare(this) == null) {
            c.applicationScope.launch { c.adblockRepository.setEnabled(true) }
            ShieldVpnService.start(this)
            qsTile?.apply { state = Tile.STATE_ACTIVE; updateTile() }
        } else {
            // Szybkie 1-tap okno zgody na VPN — bez konieczności wchodzenia do ekranu Sieć.
            val intent = VpnResumeActivity.intent(this)
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
                startActivityAndCollapse(intent)
            }
        }
    }
}
