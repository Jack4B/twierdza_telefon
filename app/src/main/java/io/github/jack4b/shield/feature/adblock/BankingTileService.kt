package io.github.jack4b.shield.feature.adblock

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Kafelek Szybkich Ustawień Androida: Tryb Bankowy (5 min).
 * Jedno dotknięcie z górnego paska bezpiecznie zamyka tunel VPN na 5 minut z automatycznym powrotem
 * (albo natychmiast wznawia ochronę, jeśli Tryb Bankowy jest już aktywny).
 */
class BankingTileService : TileService() {

    override fun onStartListening() {
        render()
    }

    override fun onClick() {
        val c = applicationContext.appContainer
        val vpn = c.adblockRuntime.state.value
        if (vpn.isBankingMode()) {
            ShieldVpnService.resumeBankingMode(applicationContext)
        } else {
            ShieldVpnService.startBankingMode(applicationContext, 5)
        }
        render()
    }

    private fun render() {
        val tile = qsTile ?: return
        val vpn = applicationContext.appContainer.adblockRuntime.state.value
        val active = vpn.isBankingMode()
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_banking_label)
        tile.subtitle = if (active) {
            val until = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(vpn.bankingModeUntil))
            getString(R.string.tile_banking_sub_on, until)
        } else {
            getString(R.string.tile_banking_sub_off)
        }
        tile.updateTile()
    }
}
