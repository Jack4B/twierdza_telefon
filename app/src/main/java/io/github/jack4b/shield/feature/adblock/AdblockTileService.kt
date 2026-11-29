package io.github.jack4b.shield.feature.adblock

import io.github.jack4b.shield.R
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.VpnStatus
import kotlinx.coroutines.launch

/** Kafelek w Szybkich ustawieniach: włącz/wyłącz bloker reklam jednym dotknięciem. */
class AdblockTileService : TileService() {

    override fun onStartListening() {
        val on = applicationContext.appContainer.adblockRuntime.state.value.status == VpnStatus.ON
        qsTile?.apply {
            state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) subtitle = getString(if (on) R.string.state_enabled else R.string.status_off)
            updateTile()
        }
    }

    override fun onClick() {
        val c = applicationContext.appContainer
        if (c.adblockRuntime.state.value.status == VpnStatus.ON) {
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
            // Pierwsze włączenie wymaga systemowej zgody na VPN — w aplikacji.
            val intent = Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_ADBLOCK, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
                startActivityAndCollapse(intent)
            }
        }
    }
}
