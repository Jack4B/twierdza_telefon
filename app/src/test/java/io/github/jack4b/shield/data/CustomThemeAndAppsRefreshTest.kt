package io.github.jack4b.shield.data

import android.app.Application
import androidx.compose.ui.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.backup.BackupManager
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.data.settings.DEFAULT_CUSTOM_ACCENT
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.data.settings.ThemePalette
import io.github.jack4b.shield.feature.network.activeAppPackages
import io.github.jack4b.shield.ui.theme.CUSTOM_ACCENT_PRESETS
import io.github.jack4b.shield.ui.theme.customSchemeFromSeed
import io.github.jack4b.shield.ui.theme.formatHexColor
import io.github.jack4b.shield.ui.theme.hsvToArgb
import io.github.jack4b.shield.ui.theme.parseHexColor
import io.github.jack4b.shield.ui.theme.rgbToHsv
import io.github.jack4b.shield.ui.theme.withAmoledBlack
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class CustomThemeAndAppsRefreshTest {
    @Test
    fun `odinstalowane aplikacje z historii 7 dni znikaja gdy katalog jest zaladowany`() {
        val installed = setOf("pl.onet", "pl.allegro")
        val week = setOf("pl.onet", "com.uninstalled.game", "?", "uid:1000")

        val active = activeAppPackages(installed, week)
        assertTrue("pl.onet" in active)
        assertTrue("pl.allegro" in active)
        assertFalse("odinstalowany pakiet nie wraca z historii", "com.uninstalled.game" in active)
        assertTrue("zbiorczy wpis nieznanej aplikacji zostaje", "?" in active)
        assertTrue("zbiorczy wpis uid zostaje", "uid:1000" in active)

        // Przed pierwszym wczytaniem katalogu używamy listy z tygodnia jako tymczasowej.
        assertEquals(week, activeAppPackages(null, week))
    }

    @Test
    fun `parser HEX i generator palety custom oraz AMOLED dzialaja poprawnie`() {
        assertEquals(0xFFEC4899.toInt(), parseHexColor("#EC4899"))
        assertEquals(0xFF06B6D4.toInt(), parseHexColor("06b6d4"))
        assertNull(parseHexColor("#FFF"))
        assertNull(parseHexColor("#GGGGGG"))
        assertEquals("#EC4899", formatHexColor(0xFFEC4899.toInt()))

        val (h, s, v) = rgbToHsv(0xFF06B6D4.toInt())
        val roundTrip = hsvToArgb(h, s, v)
        assertEquals(0xFF, (roundTrip ushr 24) and 0xFF)
        assertTrue(CUSTOM_ACCENT_PRESETS.size >= 12)

        val dark = customSchemeFromSeed(0xFF06B6D4.toInt(), dark = true)
        val light = customSchemeFromSeed(0xFF06B6D4.toInt(), dark = false)
        assertNotEquals(dark.primary, dark.onPrimary)
        assertNotEquals(light.primary, light.onPrimary)

        val amoled = dark.withAmoledBlack()
        assertEquals(Color(0xFF000000), amoled.background)
        assertEquals(Color(0xFF000000), amoled.surface)
        assertEquals(dark.primary, amoled.primary)
    }

    @Test
    fun `wlasny kolor motywu i czern AMOLED sa zapisywane i trafiaja do kopii zapasowej`() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        val settings = SettingsRepository(ctx)
        val backup = BackupManager(
            settings,
            AdblockRepository(ctx, db.feeds()) { emptySet() },
            CallShieldRepository(db.callRules(), db.screenedCalls()),
            MessageShieldRepository(db.screenedMessages(), db.messageRules()),
            "test",
        )
        try {
            settings.setThemePalette(ThemePalette.CUSTOM)
            settings.setCustomAccentColor(0xFF06B6D4.toInt())
            settings.setAmoledBlack(true)

            val saved = settings.settings.first()
            assertEquals(ThemePalette.CUSTOM, saved.themePalette)
            assertEquals(0xFF06B6D4.toInt(), saved.customAccentColor)
            assertTrue(saved.amoledBlack)

            val exported = backup.export()
            settings.setThemePalette(ThemePalette.SAPPHIRE)
            settings.setCustomAccentColor(DEFAULT_CUSTOM_ACCENT)
            settings.setAmoledBlack(false)

            backup.restore(backup.preview(exported))
            val restored = settings.settings.first()
            assertEquals(ThemePalette.CUSTOM, restored.themePalette)
            assertEquals(0xFF06B6D4.toInt(), restored.customAccentColor)
            assertTrue(restored.amoledBlack)
        } finally {
            settings.setThemePalette(ThemePalette.SAPPHIRE)
            settings.setCustomAccentColor(DEFAULT_CUSTOM_ACCENT)
            settings.setAmoledBlack(false)
            db.close()
        }
    }
}
