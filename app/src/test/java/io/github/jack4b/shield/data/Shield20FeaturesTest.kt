package io.github.jack4b.shield.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.FilterCatalog
import io.github.jack4b.shield.engine.backup.ProtectionProfile
import io.github.jack4b.shield.engine.backup.QrConfigCodec
import io.github.jack4b.shield.engine.backup.QrConfigPayload
import io.github.jack4b.shield.feature.adblock.AppMode
import io.github.jack4b.shield.feature.network.modeOf
import io.github.jack4b.shield.feature.qr.QrBitmapGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, qualifiers = "pl-rPL")
class Shield20FeaturesTest {

    @Test
    fun `katalog list zawiera aktualna liste swiezych domen phishingowych HaGeZi NRD`() {
        val nrd = FilterCatalog.byId("hagezi_nrd")
        assertNotNull(nrd)
        assertEquals("https://raw.githubusercontent.com/hagezi/nrd/main/domains/dga7.txt", nrd!!.url)
        val sample = "# Title: NRD\n0-9l-xvi8r-8we.click\n||bad-phish.xyz^\n"
        assertEquals(
            io.github.jack4b.shield.engine.dns.FilterListParser.parse(sample),
            io.github.jack4b.shield.engine.dns.FilterListParser.parseLines(sample.lineSequence()),
        )
    }

    @Test
    fun `zapora Wi-Fi vs Dane komorkowe poprawnie wyznacza tryb aplikacji i wykluczenia`() {
        val pkg = "com.example.heavyvideo"
        val now = 1_000_000L
        val settings = AdblockSettings(
            cellularBlockedApps = setOf(pkg),
            dnsRebindingGuard = true,
            publicWifiGuard = true,
            blockNewApps = true,
        )
        assertEquals(AppMode.WIFI_ONLY, modeOf(settings, pkg))
        assertTrue(pkg in settings.effectiveCellularBlockedApps(now))

        // Tymczasowe odblokowanie na 15 min zdejmuje blokadę danych komórkowych
        val temp = settings.copy(tempExcluded = mapOf(pkg to now + 60_000L))
        assertFalse(pkg in temp.effectiveCellularBlockedApps(now))
    }

    @Test
    fun `aplikacja bankowa z trybem Tylko Wi-Fi nie omija automatycznie tunelu VPN`() {
        val bank = "pl.pkobp.iko"
        val settings = AdblockSettings(
            excludeBankingApps = true,
            cellularBlockedApps = setOf(bank),
        )
        assertEquals(AppMode.WIFI_ONLY, modeOf(settings, bank))
        assertFalse(settings.isAutoExcludedBanking(bank))
        assertFalse(bank in settings.effectiveExcluded(installedBanking = setOf(bank)))
    }

    @Test
    fun `generator kodu QR tworzy bitmape z konfiguracji Tarczy`() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        assertNotNull(ctx)
        val encoded = QrConfigCodec.encode(
            QrConfigPayload(
                profile = ProtectionProfile.TRAVEL,
                lists = listOf("majkiit_ads", "hagezi_nrd"),
                callBlockedNumbers = listOf("+48221002030"),
            ),
        )
        val bmp = QrBitmapGenerator.render(encoded, sizePx = 256)
        assertNotNull(bmp)
        assertEquals(256, bmp!!.width)
        assertEquals(256, bmp.height)
    }

    @Test
    fun `transport DNS poprawnie wyznacza DoH, DoT i UDP`() {
        val doh = AdblockSettings(upstream = io.github.jack4b.shield.data.adblock.DnsUpstream.QUAD9, dnsTransport = io.github.jack4b.shield.data.adblock.DnsTransport.DOH)
        assertEquals("https://dns.quad9.net/dns-query", doh.dohUrl)
        assertEquals(null, doh.dotHost)
        assertTrue(doh.isDnsEncryptedEffective)

        val dot = doh.copy(dnsTransport = io.github.jack4b.shield.data.adblock.DnsTransport.DOT)
        assertEquals(null, dot.dohUrl)
        assertEquals("dns.quad9.net", dot.dotHost)
        assertTrue(dot.isDnsEncryptedEffective)

        val udp = doh.copy(dnsTransport = io.github.jack4b.shield.data.adblock.DnsTransport.UDP)
        assertEquals(null, udp.dohUrl)
        assertEquals(null, udp.dotHost)
        assertFalse(udp.isDnsEncryptedEffective)
    }

    @Test
    fun `tryb bankowy TSB UK i stan VpnState dzialaja poprawnie`() {
        val tsb = "uk.co.tsb.newmobilebank"
        val settings = AdblockSettings(excludeBankingApps = true)
        assertTrue(settings.isAutoExcludedBanking(tsb))
        assertTrue(tsb in settings.effectiveExcluded(installedBanking = setOf(tsb)))

        val now = 2_000_000L
        val vpn = io.github.jack4b.shield.data.adblock.VpnState(bankingModeUntil = now + 300_000L)
        assertTrue(vpn.isBankingMode(now))
        assertFalse(vpn.isBankingMode(now + 300_001L))
    }
}
