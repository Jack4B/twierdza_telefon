package io.github.jack4b.shield.feature.setup

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.backup.TransferStore
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.data.shizuku.SelfSetting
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

    private fun keep(vararg items: Pair<SelfSetting, Boolean?>) = KeepState(items.map { KeepItem(it.first, it.second) })

    @Test
    fun `lista pyta tylko o to, co bylo wlaczone na starym telefonie`() {
        val off = AppSettings(callPolicy = CallPolicy(enabled = false), messageShieldEnabled = false)
        assertEquals(
            listOf(TransferStep.NOTIFICATIONS, TransferStep.BACKGROUND),
            TransferSteps.of(off, AdblockSettings(httpsFiltering = true), emptyList(), PhoneState()).map { it.step },
        )
        val on = TransferSteps.of(AppSettings(), AdblockSettings(enabled = true), emptyList(), PhoneState(callRole = true, keep = keep(SelfSetting.BATTERY to false)))
        assertEquals(listOf(TransferStep.NOTIFICATIONS, TransferStep.MESSAGES, TransferStep.BLOCKER, TransferStep.BACKGROUND), TransferSteps.missing(on))
    }

    @Test
    fun `klucze i certyfikat sa nieobowiazkowe, wiec nie licza sie do brakow`() {
        val items = TransferSteps.of(
            AppSettings(callPolicy = CallPolicy(enabled = false), messageShieldEnabled = false),
            AdblockSettings(enabled = true, fullFirewall = true, httpsFiltering = true),
            listOf(ExternalService.URLHAUS),
            PhoneState(notifications = true, blockerRunning = true),
        )
        assertEquals(listOf(TransferStep.HTTPS, TransferStep.KEYS), items.filter { it.done == false }.map { it.step })
        assertTrue(TransferSteps.missing(items).isEmpty())
    }

    @Test
    fun `ustawienie, ktorego nie da sie odczytac, po otwarciu nie jest ani gotowe, ani brakujace`() {
        fun background(k: KeepState, opened: Set<String> = emptySet()) =
            TransferSteps.of(AppSettings(), AdblockSettings(), emptyList(), PhoneState(keep = k, opened = opened)).first { it.step == TransferStep.BACKGROUND }.done
        val unknown = keep(SelfSetting.BATTERY to true, SelfSetting.AUTOSTART to null)
        assertEquals(false, background(unknown))
        assertEquals(null, background(unknown, setOf("AUTOSTART")))
        assertEquals(false, background(keep(SelfSetting.BATTERY to false, SelfSetting.AUTOSTART to null), setOf("AUTOSTART")))
        assertEquals(true, background(keep(SelfSetting.BATTERY to true)))
    }

    @Test
    fun `Shizuku dostaje tylko brakujace rzeczy, bez zgody na VPN`() {
        val k = keep(SelfSetting.BATTERY to true, SelfSetting.AUTOSTART to null, SelfSetting.UNUSED to false)
        val items = TransferSteps.of(AppSettings(callGuard = true), AdblockSettings(enabled = true), emptyList(), PhoneState(notifications = true, callRole = true, keep = k))
        assertEquals(listOf(SelfSetting.MESSAGES, SelfSetting.USAGE, SelfSetting.AUTOSTART, SelfSetting.UNUSED), TransferSteps.byShizuku(items, k))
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
