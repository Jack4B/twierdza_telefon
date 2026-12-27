package io.github.jack4b.shield.feature

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.AppStat
import io.github.jack4b.shield.data.adblock.DayReport
import io.github.jack4b.shield.engine.dns.DnsLink
import io.github.jack4b.shield.data.adblock.NetworkProtections
import io.github.jack4b.shield.data.adblock.ProtectionLevel
import io.github.jack4b.shield.data.adblock.VpnState
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.engine.security.HelplineRegion
import io.github.jack4b.shield.feature.adblock.AdblockUiState
import io.github.jack4b.shield.feature.adblock.hitsFor
import io.github.jack4b.shield.feature.network.appsForDomain
import io.github.jack4b.shield.feature.network.trendVsAverage
import io.github.jack4b.shield.feature.security.GuideAction
import io.github.jack4b.shield.feature.security.ScamCase
import io.github.jack4b.shield.feature.security.ScamGuide
import io.github.jack4b.shield.feature.settings.PageCleaning
import io.github.jack4b.shield.feature.settings.ResolvedEntry
import io.github.jack4b.shield.feature.settings.SettingToggle
import io.github.jack4b.shield.feature.settings.SettingsSearch
import io.github.jack4b.shield.feature.settings.pageCleaning
import io.github.jack4b.shield.feature.settings.toggleValues
import io.github.jack4b.shield.feature.troubleshoot.Finding
import io.github.jack4b.shield.feature.troubleshoot.Problem
import io.github.jack4b.shield.feature.troubleshoot.TroubleFix
import io.github.jack4b.shield.feature.troubleshoot.Troubleshooter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Logika ekranów z 4.0: poziomy ochrony, „Coś nie działa?”, wyszukiwarka ustawień, przegląd Sieci, przewodnik po oszustwie. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, qualifiers = "pl-rPL")
class Shield400Test {

    // --- Poziom ochrony sieci ---

    @Test
    fun `poziom Zalecany to dokladnie ustawienia domyslne`() {
        assertEquals(ProtectionLevel.RECOMMENDED, ProtectionLevel.of(AdblockSettings()))
    }

    @Test
    fun `reczna zmiana daje wlasny zestaw a czyszczenie stron zostawia zapore`() {
        assertNull(ProtectionLevel.of(AdblockSettings(anomalyGuard = false)))
        assertTrue(ProtectionLevel.BASIC.applied(httpsFiltering = true).fullFirewall)
        assertEquals(ProtectionLevel.RECOMMENDED, ProtectionLevel.of(AdblockSettings(httpsFiltering = true, fullFirewall = true)))
    }

    @Test
    fun `zejscie na nizszy poziom jest zlagodzeniem a wejscie na wyzszy nie`() {
        val now = NetworkProtections.of(AdblockSettings())
        assertTrue(now.isLoosenedBy(ProtectionLevel.BASIC.protections))
        assertFalse(now.isLoosenedBy(ProtectionLevel.MAXIMUM.protections))
    }

    // --- Coś nie działa? ---

    private fun state(on: Boolean = true, s: AdblockSettings = AdblockSettings(enabled = true), vpn: VpnState = VpnState()) =
        AdblockUiState(settings = s, vpn = vpn.copy(status = if (on) VpnStatus.ON else VpnStatus.OFF))

    private fun fixes(p: Problem, st: AdblockUiState) = Troubleshooter.diagnose(p, st).map { it.fix }

    @Test
    fun `kazdy objaw ma co najmniej jedno ustalenie i pewne przyczyny sa pierwsze`() {
        listOf(state(), state(on = false), state(s = AdblockSettings(enabled = true, httpsFiltering = true, fullFirewall = true, excludeBankingApps = false))).forEach { st ->
            Problem.entries.forEach { p ->
                val f = Troubleshooter.diagnose(p, st)
                // „Aplikacja lub strona” przy działającym blokerze pokazuje zamiast porad listę ostatnich blokad.
                assertTrue("$p", f.isNotEmpty() || p == Problem.APP)
                assertEquals(f.map { it.kind }.sorted(), f.map { it.kind })
            }
        }
    }

    @Test
    fun `wylaczony bloker nie jest wina Tarczy a przy reklamach proponuje wlaczenie`() {
        assertEquals(Finding.Kind.INFO, Troubleshooter.diagnose(Problem.NO_INTERNET, state(on = false)).first().kind)
        assertEquals(TroubleFix.ENABLE, fixes(Problem.ADS, state(on = false)).first())
    }

    @Test
    fun `tryb paniki, awaria DNS i banki przez filtr sa wskazane jako przyczyny`() {
        assertEquals(TroubleFix.PANIC_OFF, fixes(Problem.BANK, state(s = AdblockSettings(enabled = true, lockdownMode = true))).first())
        assertEquals(TroubleFix.OPEN_DNS, fixes(Problem.NO_INTERNET, state(vpn = VpnState(dnsLink = DnsLink.ENCRYPTED_DOWN))).first())
        assertEquals(TroubleFix.BANKS_BYPASS, fixes(Problem.BANK, state(s = AdblockSettings(enabled = true, excludeBankingApps = false))).first())
    }

    // --- Wyszukiwarka ustawień ---

    private fun entries(): List<ResolvedEntry> {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        return SettingsSearch.entries.map { e -> ResolvedEntry(e, res.getString(e.title), e.path.joinToString(" › ") { res.getString(it) }, res.getString(e.keywords)) }
    }

    private fun top(query: String, n: Int = 4) = SettingsSearch.search(query, entries()).take(n).map { it.entry.title }

    @Test
    fun `milczacy serwer WireGuard jest pierwsza przyczyna braku internetu`() {
        val wg = io.github.jack4b.shield.data.adblock.WgStatus("Dom", io.github.jack4b.shield.data.adblock.WgLink.NO_ANSWER)
        val base = state(on = true)
        val down = base.copy(vpn = base.vpn.copy(wireGuard = wg), settings = base.settings.copy(httpsFiltering = true, fullFirewall = true))
        assertEquals(TroubleFix.WIREGUARD_OFF, fixes(Problem.NO_INTERNET, down).first())
        assertEquals(TroubleFix.WIREGUARD_OFF, fixes(Problem.APP, down).first())
        // Czyszczenie stron stoi przez WireGuarda, a nie przez zły certyfikat.
        assertTrue(TroubleFix.OPEN_WIREGUARD in fixes(Problem.ADS, down))
        assertFalse(TroubleFix.CHECK_HTTPS in fixes(Problem.ADS, down))
        assertEquals(io.github.jack4b.shield.feature.settings.PageCleaning.PAUSED, io.github.jack4b.shield.feature.settings.pageCleaning(true, true, down.vpn))
        // Tunel tylko do domowej sieci: milczący serwer nie zatrzymuje reszty internetu.
        val home = down.copy(vpn = base.vpn.copy(wireGuard = wg.copy(everything = false, dns = false)))
        assertFalse(TroubleFix.WIREGUARD_OFF in fixes(Problem.NO_INTERNET, home))
        val ok = down.copy(vpn = base.vpn.copy(wireGuard = wg.copy(link = io.github.jack4b.shield.data.adblock.WgLink.CONNECTED)))
        assertFalse(TroubleFix.WIREGUARD_OFF in fixes(Problem.NO_INTERNET, ok))
    }

    @Test
    fun `potoczne pytania trafiaja we wlasciwe miejsce`() {
        assertTrue(R.string.module_adblock in top("reklamy"))
        assertTrue(R.string.module_adblock in top("reklama"))
        assertEquals(R.string.srch_t_battery, top("bateria").first())
        assertEquals(R.string.srch_t_bank_problem, top("bank nie działa").first())
        assertEquals(R.string.blk_dns, top("dns").first())
        assertTrue(R.string.set_backup in top("kopia"))
        assertTrue(R.string.sg_title in top("oszustwo"))
        assertTrue(R.string.net_b_family in top("dziecko"))
        assertTrue(R.string.srch_t_no_net in top("nie ma internetu"))
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun `wyszukiwarka dziala tez po angielsku`() {
        assertTrue(R.string.module_adblock in top("ads"))
        assertEquals(R.string.srch_t_battery, top("battery").first())
        assertTrue(R.string.sg_title in top("scam"))
    }

    @Test
    fun `znaki diakrytyczne nie maja znaczenia a bzdury nic nie daja`() {
        assertEquals(top("śledzenie"), top("sledzenie"))
        assertTrue(top("śledzenie").isNotEmpty())
        assertTrue(top("qwertyzxcv").isEmpty())
        assertTrue(top("   ").isEmpty())
    }

    @Test
    fun `kazda pozycja znajduje sie po wlasnej nazwie`() {
        val all = entries()
        all.forEach { e -> assertTrue(e.title, SettingsSearch.search(e.title, all).any { it.entry === e.entry }) }
    }

    @Test
    fun `podswietlenie wskazuje fragment nazwy`() {
        assertEquals(listOf(0 until 6), SettingsSearch.highlights("Śledzenie w sieci", "sledze"))
        assertTrue(SettingsSearch.highlights("Serwer DNS", "xyz").isEmpty())
    }

    @Test
    fun `przelacznik zapory znika gdy wymaga jej czyszczenie stron`() {
        assertFalse(SettingToggle.FULL_FIREWALL in toggleValues(AppSettings(), AdblockSettings(httpsFiltering = true, fullFirewall = true), true))
        assertTrue(SettingToggle.FULL_FIREWALL in toggleValues(AppSettings(), AdblockSettings(), true))
    }

    @Test
    fun `przelacznik WireGuarda dopiero po dodaniu serwera`() {
        fun wg(q: io.github.jack4b.shield.feature.wireguard.WgQuick) = toggleValues(AppSettings(), AdblockSettings(), true, q)[SettingToggle.WIREGUARD]
        assertEquals(null, wg(io.github.jack4b.shield.feature.wireguard.WgQuick.NO_SERVER))
        assertEquals(false, wg(io.github.jack4b.shield.feature.wireguard.WgQuick.OFF))
        assertEquals(true, wg(io.github.jack4b.shield.feature.wireguard.WgQuick.CONNECTING))
    }

    @Test
    fun `stan czyszczenia stron na kafelku`() {
        val on = VpnState(status = VpnStatus.ON, httpsActive = true)
        assertEquals(PageCleaning.NEEDS_SETUP, pageCleaning(enabled = false, certInstalled = false, vpn = on))
        assertEquals(PageCleaning.OFF, pageCleaning(enabled = false, certInstalled = true, vpn = on))
        assertEquals(PageCleaning.ON, pageCleaning(enabled = true, certInstalled = true, vpn = on))
        assertEquals(PageCleaning.BROKEN, pageCleaning(enabled = true, certInstalled = false, vpn = on))
        assertEquals(PageCleaning.BROKEN, pageCleaning(enabled = true, certInstalled = true, vpn = on.copy(httpsActive = false)))
    }

    // --- Sieć → Przegląd i Moje domeny ---

    private fun day(back: Long, blocked: Int, total: Int = 1_000) = DayReport(LocalDate.now().minusDays(back), total, blocked, emptyMap(), emptyMap())

    @Test
    fun `porownanie ze srednia pomija dni bez ruchu`() {
        assertEquals(50, trendVsAverage(150, listOf(day(3, 0, total = 0), day(2, 100), day(1, 100), day(0, 150))))
        assertEquals(-50, trendVsAverage(50, listOf(day(1, 100), day(0, 50))))
        assertNull(trendVsAverage(50, listOf(day(0, 50))))
        assertNull(trendVsAverage(50, listOf(day(1, 0), day(0, 50))))
    }

    @Test
    fun `aplikacje przy domenie wedlug liczby trafien`() {
        val d = day(0, 10).copy(apps = mapOf("a" to AppStat("Onet", 5, mapOf("gemius.pl" to 2)), "b" to AppStat("WP", 9, mapOf("gemius.pl" to 7)), "c" to AppStat("X", 1, mapOf("x.com" to 1))))
        assertEquals(listOf("WP", "Onet"), appsForDomain(d, "gemius.pl"))
        assertTrue(appsForDomain(null, "gemius.pl").isEmpty())
    }

    @Test
    fun `trafienia reguly obejmuja subdomeny ale nie podobne nazwy`() {
        assertEquals(5, hitsFor("tiktok.com", mapOf("tiktok.com" to 2, "log.tiktok.com" to 3, "nottiktok.com" to 9)))
    }

    // --- Przewodnik po oszustwie ---

    @Test
    fun `kazdy przypadek zaczyna sie od tego co nie moze czekac`() {
        fun first(c: ScamCase, r: HelplineRegion) = ScamGuide.steps(c, r).first().action
        assertEquals(GuideAction.BANK_HELPLINES, first(ScamCase.MONEY, HelplineRegion.PL))
        assertEquals(GuideAction.CALL_159, first(ScamCase.MONEY, HelplineRegion.UK))
        assertEquals(GuideAction.CALL_CARDS_PL, first(ScamCase.CARD, HelplineRegion.PL))
        assertEquals(GuideAction.PANIC, first(ScamCase.APP, HelplineRegion.PL))
        assertEquals(GuideAction.BLOCK_PESEL, first(ScamCase.ID, HelplineRegion.PL))
    }

    @Test
    fun `polskie uslugi nie pojawiaja sie w wersji brytyjskiej i odwrotnie`() {
        val pl = setOf(GuideAction.BLOCK_PESEL, GuideAction.CANCEL_ID, GuideAction.CALL_CARDS_PL)
        val uk = setOf(GuideAction.CALL_159, GuideAction.REPORT_FRAUD_UK)
        ScamCase.entries.forEach { c ->
            assertTrue("$c", ScamGuide.steps(c, HelplineRegion.UK).none { it.action in pl })
            assertTrue("$c", ScamGuide.steps(c, HelplineRegion.PL).none { it.action in uk })
        }
    }

    @Test
    fun `kraj sieci wygrywa z jezykiem telefonu`() {
        assertEquals(HelplineRegion.UK, ScamGuide.defaultRegion("gb", "pl"))
        assertEquals(HelplineRegion.PL, ScamGuide.defaultRegion("PL", "en"))
        assertEquals(HelplineRegion.PL, ScamGuide.defaultRegion("de", "pl"))
        assertEquals(HelplineRegion.UK, ScamGuide.defaultRegion(null, "en"))
    }

    @Test
    fun `kazda pozycja wyszukiwarki ma wlasny tytul`() {
        val twice = SettingsSearch.entries.groupBy { it.title }.filterValues { it.size > 1 }.values.map { l -> l.map { it.route } }
        assertEquals(emptyList<List<Any>>(), twice)
    }
}
