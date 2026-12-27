package io.github.jack4b.shield.feature.setup

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.backup.TransferStore
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.engine.call.CallPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class TransferStepsTest {
    private val ctx = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `lista pyta tylko o to, co bylo wlaczone na starym telefonie`() {
        val off = AppSettings(callPolicy = CallPolicy(enabled = false), messageShieldEnabled = false)
        assertEquals(
            listOf(TransferStep.NOTIFICATIONS, TransferStep.BATTERY),
            TransferSteps.of(off, AdblockSettings(httpsFiltering = true), emptyList(), PhoneState()).map { it.step },
        )
        val on = TransferSteps.of(AppSettings(), AdblockSettings(enabled = true), emptyList(), PhoneState(callRole = true, maker = PhoneMaker.XIAOMI))
        assertEquals(
            listOf(TransferStep.NOTIFICATIONS, TransferStep.CALLS, TransferStep.MESSAGES, TransferStep.BLOCKER, TransferStep.BATTERY, TransferStep.AUTOSTART),
            on.map { it.step },
        )
        assertEquals(5, TransferSteps.left(on))
    }

    @Test
    fun `autostartu nie da sie sprawdzic, wiec po otwarciu nie jest ani gotowy, ani brakujacy`() {
        val item = TransferSteps.of(AppSettings(), AdblockSettings(), emptyList(), PhoneState(autostartOpened = true, maker = PhoneMaker.OPLUS)).last()
        assertEquals(TransferItem(TransferStep.AUTOSTART, null), item)
    }

    @Test
    fun `producent telefonu i ekran autostartu z zapasem`() {
        assertEquals(PhoneMaker.XIAOMI, PhoneMaker.of("Xiaomi", "Redmi"))
        assertEquals(PhoneMaker.XIAOMI, PhoneMaker.of("Xiaomi", "Xiaomi"))
        assertEquals(PhoneMaker.OPLUS, PhoneMaker.of("realme", "realme"))
        assertEquals(PhoneMaker.OTHER, PhoneMaker.of("Google", "google"))
        PhoneMaker.entries.forEach { m ->
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, BackgroundGuide.autostartIntents(ctx, m).last().action)
        }
        assertEquals("com.miui.securitycenter", BackgroundGuide.autostartIntents(ctx, PhoneMaker.XIAOMI).first().component?.packageName)
    }

    @Test
    fun `przypomnienie zostaje po zamknieciu aplikacji, az do Gotowe`() {
        TransferStore(ctx).apply { begin(); markOpened("AUTOSTART") }
        val again = TransferStore(ctx)
        assertTrue(again.state.value.open)
        assertEquals(setOf("AUTOSTART"), again.state.value.openedSettings)
        again.finish()
        assertFalse(TransferStore(ctx).state.value.open)
    }
}
