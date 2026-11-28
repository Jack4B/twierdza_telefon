package io.github.jack4b.shield.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.adblock.AdblockStatsStore
import io.github.jack4b.shield.data.adblock.AppStat
import io.github.jack4b.shield.data.adblock.AppStatsCollector
import io.github.jack4b.shield.data.adblock.ContentCategory
import io.github.jack4b.shield.data.adblock.DayReport
import io.github.jack4b.shield.data.adblock.FamilySettings
import io.github.jack4b.shield.data.adblock.Pin
import io.github.jack4b.shield.data.adblock.ScheduleRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class AdblockExtrasTest {

    private val monday9 = LocalDateTime.of(2026, 11, 30, 9, 30) // poniedziałek

    @Test
    fun `harmonogram w dni robocze`() {
        val work = ScheduleRule("a", "Praca", setOf(ContentCategory.SOCIAL), emptySet(), ScheduleRule.WEEKDAYS, 9 * 60, 17 * 60)
        assertTrue(work.isActive(monday9))
        assertFalse(work.isActive(monday9.withHour(17)))
        assertFalse(work.isActive(monday9.plusDays(5))) // sobota
        assertFalse(work.copy(enabled = false).isActive(monday9))
        assertEquals(work, ScheduleRule.decode(work.encode()))
    }

    @Test
    fun `harmonogram przez polnoc`() {
        // Tylko piątek 22:00–6:00 → działa w piątek wieczorem i w sobotę rano, nie w piątek rano.
        val night = ScheduleRule("n", "Noc", emptySet(), setOf("tiktok.com"), 1 shl 4, 22 * 60, 6 * 60)
        val friday = LocalDateTime.of(2026, 12, 4, 23, 0)
        assertTrue(night.isActive(friday))
        assertTrue(night.isActive(friday.plusHours(5))) // sobota 4:00
        assertFalse(night.isActive(friday.withHour(5))) // piątek 5:00 — poprzedni dzień (czwartek) nie zaznaczony
    }

    @Test
    fun `ciche godziny odcinaja aplikacje`() {
        val quiet = ScheduleRule("q", "Ciche godziny", emptySet(), emptySet(), ScheduleRule.ALL_DAYS, 22 * 60, 7 * 60, allApps = true)
        assertTrue(quiet.cutsInternet)
        assertTrue(quiet.cuts("com.tiktok", system = false))
        assertFalse(quiet.cuts("com.android.phone", system = true)) // systemowe działają
        val chosen = quiet.copy(allApps = false, apps = setOf("com.tiktok"))
        assertTrue(chosen.cuts("com.tiktok", system = false))
        assertFalse(chosen.cuts("pl.mbank", system = false))
        assertEquals(quiet, ScheduleRule.decode(quiet.encode()))
        assertEquals(chosen, ScheduleRule.decode(chosen.encode()))
        // Stary zapis (sprzed 0.19, 8 pól) dalej się wczytuje.
        val old = ScheduleRule.decode("a|Praca|SOCIAL||31|540|1020|true")!!
        assertFalse(old.cutsInternet)
    }

    @Test
    fun `pin tylko jako skrot`() {
        val stored = Pin.hash("1234")
        assertFalse("1234" in stored)
        assertTrue(Pin.verify("1234", stored))
        assertFalse(Pin.verify("4321", stored))
        assertTrue(FamilySettings(enabled = true, pin = stored).locked)
        assertFalse(FamilySettings(enabled = false, pin = stored).locked)
    }

    @Test
    fun `statystyki aplikacji zapis i odczyt`() {
        val store = AdblockStatsStore(ApplicationProvider.getApplicationContext())
        store.clear()
        val collector = AppStatsCollector()
        repeat(3) { collector.record("pl.onet", "Onet", "gemius.pl") }
        collector.record("pl.onet", "Onet", "doubleclick.net")
        val snap = collector.snapshot()
        assertEquals(4, snap["pl.onet"]!!.blocked)
        val today = LocalDate.now()
        store.save(DayReport(today, 100, 4, snap))
        val loaded = store.load(today)!!
        assertEquals(AppStat("Onet", 4, mapOf("gemius.pl" to 3, "doubleclick.net" to 1)), loaded.apps["pl.onet"])
        assertEquals(7, store.week().size)
        assertEquals(4, store.week().last().blocked)
    }
}
