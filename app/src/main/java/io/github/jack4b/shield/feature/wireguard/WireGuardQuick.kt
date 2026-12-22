package io.github.jack4b.shield.feature.wireguard

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.service.quicksettings.Tile
import androidx.annotation.StringRes
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.VpnState
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.data.adblock.WgLink
import io.github.jack4b.shield.data.wireguard.WireGuardSettings
import io.github.jack4b.shield.feature.adblock.ShieldVpnService
import io.github.jack4b.shield.feature.adblock.VpnResumeActivity
import kotlinx.coroutines.launch

/** Stan WireGuarda na Starcie i kafelku systemowym. */
enum class WgQuick {
    /** Nie ma żadnego wybranego serwera. */
    NO_SERVER,
    OFF,

    /** Serwer włączony, ale bloker (to samo połączenie VPN) nie działa: ruch idzie zwykłym łączem. */
    STOPPED,
    CONNECTING,
    ON,
    DOWN;

    /** Ruch idzie przez serwer albo czeka na niego, więc dotknięcie wyłącza. W pozostałych stanach łączy. */
    val running: Boolean get() = this == CONNECTING || this == ON || this == DOWN

    companion object {
        fun of(settings: WireGuardSettings, vpn: VpnState): WgQuick {
            val link = vpn.wireGuard?.link
            return when {
                settings.active == null -> NO_SERVER
                !settings.enabled -> OFF
                vpn.status == VpnStatus.STARTING -> CONNECTING
                vpn.status != VpnStatus.ON -> STOPPED
                // Bloker działa, a tunel z serwerem właśnie się zestawia.
                link == null || link == WgLink.CONNECTING -> CONNECTING
                link == WgLink.CONNECTED -> ON
                else -> DOWN
            }
        }
    }
}

/** Co pokazuje kafelek w panelu szybkich ustawień; [name] = pokaż nazwę serwera zamiast [text]. */
internal data class WgTile(val state: Int, @StringRes val text: Int, val name: String? = null) {
    companion object {
        fun of(settings: WireGuardSettings, quick: WgQuick) = when (quick) {
            WgQuick.NO_SERVER -> WgTile(Tile.STATE_INACTIVE, if (settings.servers.isEmpty()) R.string.wg_tile_add else R.string.wg_pick)
            WgQuick.OFF, WgQuick.STOPPED -> WgTile(Tile.STATE_INACTIVE, R.string.wg_tile_off)
            WgQuick.CONNECTING -> WgTile(Tile.STATE_ACTIVE, R.string.wg_tile_connecting)
            WgQuick.ON -> WgTile(Tile.STATE_ACTIVE, R.string.wg_title, settings.active?.name)
            WgQuick.DOWN -> WgTile(Tile.STATE_ACTIVE, R.string.wg_tile_down)
        }
    }
}

/** Włączanie i wyłączanie jednym dotknięciem — to samo dla Startu, kafelka i wyszukiwarki ustawień. */
object WireGuardControl {

    /**
     * Łączy z serwerem [serverId] (null = wybranym). WireGuard i bloker to jedno połączenie VPN, więc włącza też bloker
     * i kończy Tryb Bankowy. [open] pokazuje systemową zgodę na VPN, jeśli jest potrzebna.
     */
    fun connect(context: Context, serverId: String? = null, open: (Intent) -> Unit = { context.startActivity(it) }) {
        val app = context.applicationContext
        val c = app.appContainer
        val vpn = c.adblockRuntime.state.value
        val running = !vpn.isBankingMode() && (vpn.status == VpnStatus.ON || vpn.status == VpnStatus.STARTING)
        val consent = !running && VpnService.prepare(context) != null
        c.applicationScope.launch {
            // Najpierw zapis: tunel ma od razu wstać z serwerem, a nie na chwilę bez niego.
            c.wireGuardStore.connect(serverId)
            if (!running && !consent) runCatching { ShieldVpnService.start(app) }
        }
        if (consent) runCatching { open(VpnResumeActivity.intent(context)) }
    }

    /** Wyłącza sam WireGuard; bloker działa dalej. */
    fun disconnect(context: Context) {
        val c = context.applicationContext.appContainer
        c.applicationScope.launch { c.wireGuardStore.setEnabled(false) }
    }
}
