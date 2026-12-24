package io.github.jack4b.shield.desktop

import io.github.jack4b.shield.engine.dns.DnsLink
import io.github.jack4b.shield.engine.dns.DnsQuery
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import io.github.jack4b.shield.engine.message.MessageSignal
import io.github.jack4b.shield.engine.security.HelplineRegion
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Windows 3.5.0: uczciwy stan szyfrowanego DNS, tunele VPN, „Coś nie działa?”, przewodnik po oszustwie. */
class Desktop350Test {
    private val dir: File = Files.createTempDirectory("tarcza").toFile()
    private val store = Store(File(dir, "tarcza.json"))
    private var dohUp = true
    private var dohCalls = 0
    private var udpCalls = 0

    private fun reply(q: ByteArray) = DnsQuery.parse(q)!!.addressResponse(byteArrayOf(93, 1, 2, 3), null)
    private val blocker = Blocker(store, File(dir, "lists"), port = 0).apply {
        dohCall = { _, q -> dohCalls++; if (dohUp) reply(q) else null }
        udpCall = { q -> udpCalls++; reply(q) }
    }

    private fun ask(name: String) = blocker.answer(Blocker.buildQuery(name, DnsQuery.TYPE_A))
    private val link get() = blocker.state.value.dnsLink

    @Test
    fun `awaria szyfrowanego DNS jest widoczna, a kolejne zapytania nie czekaja na serwer`() {
        ask("a.pl")
        assertEquals(DnsLink.AS_CONFIGURED, link)
        dohUp = false
        assertEquals("93.1.2.3", Blocker.firstA(ask("b.pl")!!))
        assertEquals(DnsLink.PLAIN_FALLBACK, link)
        val before = dohCalls
        ask("c.pl")
        assertEquals(before, dohCalls, "przez 30 s nie pytamy zepsutego serwera")
        dohUp = true
        blocker.networkChanged()
        ask("d.pl")
        assertEquals(DnsLink.AS_CONFIGURED, link)
    }

    @Test
    fun `ponowne uruchomienie tego samego dnia wczytuje statystyki`() {
        blocker.setUserRule("zla.pl", true)
        ask("zla.pl")
        blocker.stop()
        val again = Blocker(store, File(dir, "lists"), port = 0)
        assertEquals(1, again.state.value.todayBlocked)
        assertEquals(DnsLink.AS_CONFIGURED, again.state.value.dnsLink)
    }

    @Test
    fun `tylko szyfrowany DNS nigdy nie pyta bez szyfrowania`() {
        blocker.setStrictDns(true)
        dohUp = false
        val r = ask("a.pl")!!
        assertEquals(2, r[3].toInt() and 0x0F, "SERVFAIL od razu")
        assertEquals(DnsLink.ENCRYPTED_DOWN, link)
        assertNull(blocker.upstreamTest())
        assertEquals(0, udpCalls)
        assertEquals(true, store.bool("adblock", "strict_encrypted_dns"), "klucz jak w telefonie")
    }

    @Test
    fun `nazwa serwera DoH ma staly adres, wlasny serwer jest rozwiazywany raz przez UDP`() {
        blocker.setStrictDns(true)
        assertEquals("9.9.9.9", Blocker.firstA(ask("dns.quad9.net")!!))
        blocker.setUpstream(Upstream.CLOUDFLARE)
        assertEquals("1.1.1.1", Blocker.firstA(ask("cloudflare-dns.com")!!))
        assertEquals(0, udpCalls)
        blocker.setUpstream(Upstream.CUSTOM, "https://dns.example.org/dns-query")
        ask("dns.example.org")
        assertEquals(1, udpCalls)
        assertEquals(0, dohCalls)
    }

    @Test
    fun `tunel WireGuard z wlasnym DNS`() {
        assertTrue(WinDns.isTunnel("WireGuard Tunnel"))
        assertTrue(WinDns.isTunnel("ProtonVPN Tunnel"))
        assertFalse(WinDns.isTunnel("Realtek PCIe GbE Family Controller"))
        assertFalse(WinDns.isTunnel("Microsoft Teredo Tunneling Adapter"))
        assertFalse(WinDns.isTunnel("Hyper-V Virtual Ethernet Adapter"))

        val own = AdapterDns("dom", "IPv4", listOf("10.8.0.1"), "WireGuard Tunnel")
        assertTrue(own.tunnelBypasses)
        assertEquals("DNS = 127.0.0.1, 10.8.0.1", WinDns.tunnelDnsLine(listOf(own)))
        val fixed = own.copy(servers = listOf("127.0.0.1", "10.8.0.1"))
        assertFalse(fixed.tunnelBypasses, "Tarcza pierwsza na liście = filtr działa")
        assertEquals("DNS = 127.0.0.1, 10.8.0.1", WinDns.tunnelDnsLine(listOf(fixed)))
        val v6 = AdapterDns("dom", "IPv6", listOf("fd00::1"), "WireGuard Tunnel")
        assertEquals("DNS = 127.53.0.1, ::1, 10.8.0.1, fd00::1", WinDns.tunnelDnsLine(listOf(own, v6), "127.53.0.1"))
        assertFalse(own.copy(servers = emptyList()).tunnelBypasses, "tunel bez DNS korzysta z Tarczy")
        assertFalse(own.copy(description = "Intel Wi-Fi").tunnelBypasses)
    }

    @Test
    fun `siec sprawdzana tylko po zmianie albo przy nierozwiazanym problemie`() {
        val a = NetWatch.Snapshot(setOf("eth0"), tunnel = false)
        val vpn = NetWatch.Snapshot(setOf("eth0", "wg"), tunnel = true)
        assertTrue(NetWatch.needsCheck(null, a, false, 0))
        assertFalse(NetWatch.needsCheck(a, a, false, 999_999))
        assertTrue(NetWatch.needsCheck(a, vpn, false, 0))
        assertFalse(NetWatch.needsCheck(vpn, vpn, true, 15_000))
        assertTrue(NetWatch.needsCheck(vpn, vpn, true, 60_000))
        assertFalse(NetWatch.needsCheck(vpn, vpn, false, 999_999))
    }

    private fun fixes(p: Problem, s: TroubleState) = Troubleshooter.diagnose(p, s).map { it.fix }

    @Test
    fun `cos nie dziala - przyczyny przed radami`() {
        val on = TroubleState(protectionOn = true)
        assertEquals(Fix.ENABLE, fixes(Problem.ADS, on.copy(protectionOn = false)).first())
        assertEquals(Fix.RESUME, fixes(Problem.ADS, on.copy(pausedUntil = "12:00")).first())
        assertTrue(Fix.DOWNLOAD in fixes(Problem.ADS, on.copy(domains = 1)))
        assertTrue(Fix.VPN_DNS in fixes(Problem.ADS, on.copy(tunnel = "dom" to "DNS = 127.0.0.1")))
        assertEquals(listOf(Fix.START_SERVER, Fix.DISABLE), fixes(Problem.NO_INTERNET, on.copy(running = false)))
        assertEquals(Fix.STRICT_OFF, fixes(Problem.NO_INTERNET, on.copy(dnsLink = DnsLink.ENCRYPTED_DOWN)).first())
        assertEquals(listOf<Fix?>(null), fixes(Problem.NO_INTERNET, on.copy(protectionOn = false)))
        assertEquals(listOf(Fix.PAUSE, Fix.OPEN_WEB), fixes(Problem.SITE, on.copy(webOn = true)))
        assertEquals(listOf<Fix?>(null), fixes(Problem.CERT, on), "bez filtra stron ostrzeżenie nie jest od Tarczy")
        assertEquals(Fix.WEB, fixes(Problem.CERT, on.copy(webOn = true, certOk = false)).first())
        for (p in Problem.entries) for (s in listOf(on, on.copy(protectionOn = false))) assertTrue(Troubleshooter.diagnose(p, s).isNotEmpty(), "$p")
    }

    @Test
    fun `ostatnie blokady - bez powtorzen, elementow stron i starych wpisow`() {
        val now = LocalDateTime.of(LocalDate.of(2026, 12, 24), java.time.LocalTime.of(0, 5))
        fun e(host: String, ago: Long, kind: BlockKind = BlockKind.AD) = now.minusMinutes(ago).let { LogEntry(ago, it.toLocalDate(), it.toLocalTime(), host, kind, "") }
        val log = listOf(e("a.pl", 1), e("b.pl", 2, BlockKind.WEB), e("a.pl", 3), e("ok.pl", 3, BlockKind.NONE), e("c.pl", 8), e("d.pl", 11))
        assertEquals(listOf("a.pl", "c.pl"), Troubleshooter.recentBlocks(log, now).map { it.host }, "także przez północ")
    }

    @Test
    fun `przewodnik ma kroki dla kazdej sytuacji i kraju`() {
        for (c in ScamCase.entries) for (r in listOf(HelplineRegion.PL, HelplineRegion.UK)) {
            val steps = ScamGuide.steps(c, r)
            assertTrue(steps.size >= 4, "$c $r")
            assertTrue(steps.none { "telefon" in it.title.lowercase() }, "kroki dotyczą komputera: $c")
            assertTrue(steps.none { "Tryb Paniki" in it.text || "Audyt" in it.text }, "$c")
        }
        assertEquals("159", ScamGuide.steps(ScamCase.MONEY, HelplineRegion.UK).first().phone)
        assertEquals(GuideAction.HELPLINES, ScamGuide.steps(ScamCase.MONEY, HelplineRegion.PL).first().action)
        assertTrue(ScamGuide.steps(ScamCase.REMOTE, HelplineRegion.PL, listOf("AnyDesk")).any { "AnyDesk" in it.text })
        assertEquals(HelplineRegion.UK, ScamGuide.region(store, Locale.UK))
        store.setStr("settings", "help_region", "PL")
        assertEquals(HelplineRegion.PL, ScamGuide.region(store, Locale.UK))
    }

    @Test
    fun `falszywy SMS firmy z obcym linkiem ma opis kazdego sygnalu`() {
        val r = MessageAnalyzer(AppModel(store, blocker, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), WebShield(store, blocker, File(dir, "web"))).linkAnalyzer())
            .analyze("InPost", "InPost: paczka wstrzymana, dopłać 1,99 zł: https://paczka-doplata24.com/pl")
        assertTrue(r.verdict != Verdict.SAFE, "${r.verdict} ${r.findings}")
        assertTrue(r.findings.any { it.signal == MessageSignal.FOREIGN_LINK })
        for (s in MessageSignal.entries) { assertNotNull(Texts.signal[s.name], s.name); assertNotNull(Texts.signalText[s.name], s.name) }
    }

    @Test
    fun `rozwijanie skrotu pyta tylko serwisy skracajace`() = runBlocking {
        val asked = mutableListOf<String>()
        val hops = mapOf("https://bit.ly/abc" to "https://tinyurl.com/xyz", "https://tinyurl.com/xyz" to "https://zla-strona.top/pl")
        val out = Online.unshorten("https://bit.ly/abc") { asked += it; hops[it] }
        assertEquals("https://zla-strona.top/pl", out.getOrThrow())
        assertEquals(hops.keys.toList(), asked)
        assertTrue(Online.unshorten("https://bit.ly/abc") { null }.isFailure)
    }

    /** Tylko na Windows (job wydania): skrypty zmiany DNS wykonują się bez błędów; `-WhatIf` niczego nie zmienia. */
    @Test
    fun `skrypty kart sieciowych dzialaja na Windows`() {
        if (!WinDns.isWindows) return
        val cards = WinDns.adapters()
        println("karty: $cards")
        assertTrue(cards.isNotEmpty() && cards.all { it.description.isNotBlank() }, "$cards")
        assertTrue(NetWatch.snapshot().cards.isNotEmpty())
        for (script in listOf(WinDns.enableScript("127.0.0.1", "::1"), WinDns.disableScript())) {
            val dry = script.replace("Set-DnsClientServerAddress ", "Set-DnsClientServerAddress -WhatIf ")
            val (code, out) = WinDns.ps("\$Error.Clear(); $dry; 'BLEDY=' + \$Error.Count + ' ' + ((\$Error | ForEach-Object { [string]\$_ + ' @ ' + \$_.InvocationInfo.Line.Substring([Math]::Max(0, \$_.InvocationInfo.OffsetInLine - 1)) }) -join ' ;; ')", 60)
            println(out)
            assertEquals(0, code, out)
            assertTrue("BLEDY=0" in out, out)
        }
        assertEquals(cards.map { it.servers }, WinDns.adapters().map { it.servers }, "-WhatIf nic nie zmienia")
    }
}
