package io.github.jack4b.shield.feature.wireguard

import android.app.Application
import android.service.quicksettings.Tile
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.mutableStateOf
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.adblock.VpnState
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.data.adblock.WgLink
import io.github.jack4b.shield.data.adblock.WgStatus
import io.github.jack4b.shield.data.settings.ThemeMode
import io.github.jack4b.shield.data.wireguard.WgServer
import io.github.jack4b.shield.data.wireguard.WireGuardSettings
import io.github.jack4b.shield.feature.home.WgHome
import io.github.jack4b.shield.feature.home.WireGuardRow
import io.github.jack4b.shield.ui.theme.ShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, qualifiers = "pl-rPL-w411dp-h800dp")
class WireGuardQuickTest {
    @get:Rule val compose = createComposeRule()

    private val servers = listOf(WgServer("a", "Mullvad", "a:1", true), WgServer("b", "Dom", "b:1", false))
    private val on = WireGuardSettings(enabled = true, activeId = "a", servers = servers)
    private fun vpn(status: VpnStatus, link: WgLink? = null) = VpnState(status = status, wireGuard = link?.let { WgStatus("Mullvad", it) })

    @Test
    fun `stan mowi co naprawde dzieje sie z ruchem`() {
        assertEquals(WgQuick.NO_SERVER, WgQuick.of(WireGuardSettings(), vpn(VpnStatus.ON)))
        assertEquals(WgQuick.NO_SERVER, WgQuick.of(on.copy(activeId = null), vpn(VpnStatus.ON)))
        assertEquals(WgQuick.OFF, WgQuick.of(on.copy(enabled = false), vpn(VpnStatus.ON)))
        // Włączony w ustawieniach, ale bez blokera ruch idzie zwykłym łączem: dotknięcie ma łączyć, a nie wyłączać.
        listOf(VpnStatus.OFF, VpnStatus.STANDBY, VpnStatus.ERROR).forEach {
            assertEquals(WgQuick.STOPPED, WgQuick.of(on, vpn(it)))
        }
        assertFalse(WgQuick.STOPPED.running)
        assertEquals(WgQuick.CONNECTING, WgQuick.of(on, vpn(VpnStatus.STARTING)))
        assertEquals(WgQuick.CONNECTING, WgQuick.of(on, vpn(VpnStatus.ON)))
        assertEquals(WgQuick.ON, WgQuick.of(on, vpn(VpnStatus.ON, WgLink.CONNECTED)))
        listOf(WgLink.NO_ANSWER, WgLink.NO_ADDRESS, WgLink.KEY_LOST).forEach {
            assertEquals(WgQuick.DOWN, WgQuick.of(on, vpn(VpnStatus.ON, it)))
        }
        assertTrue(WgQuick.DOWN.running)
    }

    @Test
    fun `kafelek pokazuje serwer tylko gdy polaczony`() {
        assertEquals(WgTile(Tile.STATE_ACTIVE, R.string.wg_title, "Mullvad"), WgTile.of(on, WgQuick.ON))
        assertEquals(WgTile(Tile.STATE_ACTIVE, R.string.wg_tile_down), WgTile.of(on, WgQuick.DOWN))
        assertEquals(WgTile(Tile.STATE_INACTIVE, R.string.wg_tile_off), WgTile.of(on, WgQuick.STOPPED))
        assertEquals(WgTile(Tile.STATE_INACTIVE, R.string.wg_tile_add), WgTile.of(WireGuardSettings(), WgQuick.NO_SERVER))
        assertEquals(WgTile(Tile.STATE_INACTIVE, R.string.wg_pick), WgTile.of(on.copy(activeId = null), WgQuick.NO_SERVER))
    }

    @Test
    fun `start - przelacznik i wybor serwera z listy`() {
        val wg = mutableStateOf(WgHome(on.copy(enabled = false), WgQuick.OFF))
        val toggles = mutableListOf<Boolean>()
        val picked = mutableListOf<String>()
        var opened = 0
        compose.setContent { ShieldTheme(ThemeMode.DARK) { WireGuardRow(wg.value, { toggles += it }, { picked += it }, { opened++ }) } }

        compose.onNode(isToggleable()).assertIsOff().performClick()
        assertEquals(listOf(true), toggles)
        compose.onNodeWithText("Mullvad").performClick()
        compose.onNodeWithText("Dom").performClick()
        assertEquals(listOf("b"), picked)
        assertEquals(0, opened)

        wg.value = WgHome(on.copy(servers = servers.take(1)), WgQuick.ON)
        compose.waitForIdle()
        compose.onNode(isToggleable()).assertIsOn().performClick()
        assertEquals(listOf(true, false), toggles)
        // Jeden serwer: nie ma z czego wybierać, więc od razu ekran WireGuard.
        compose.onNodeWithText("Mullvad").performClick()
        assertEquals(1, opened)
    }
}
