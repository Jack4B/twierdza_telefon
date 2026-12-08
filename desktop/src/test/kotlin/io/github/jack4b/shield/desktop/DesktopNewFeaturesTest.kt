package io.github.jack4b.shield.desktop

import io.github.jack4b.shield.engine.dns.DnsQuery
import io.github.jack4b.shield.engine.dns.DnsResponse
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopNewFeaturesTest {

    private fun dnsQuery(name: String, id: Int = 0x1234, type: Int = DnsQuery.TYPE_A): ByteArray {
        val labels = encodeName(name)
        return byteArrayOf(
            (id ushr 8).toByte(), id.toByte(),
            0x01, 0x00, // RD=1
            0, 1, 0, 0, 0, 0, 0, 0,
        ) + labels + byteArrayOf(0, type.toByte(), 0, 1)
    }

    private fun encodeName(name: String): ByteArray {
        val out = mutableListOf<Byte>()
        name.trimEnd('.').split('.').forEach { label ->
            out += label.length.toByte()
            label.toByteArray().forEach { out += it }
        }
        out += 0
        return out.toByteArray()
    }

    private fun dnsCnameResponse(query: ByteArray, cnameTarget: String): ByteArray {
        val question = query.copyOfRange(12, query.size)
        val rdata = encodeName(cnameTarget)
        return byteArrayOf(
            query[0], query[1],
            0x81.toByte(), 0x80.toByte(), // QR=1, RD=1, RA=1, NOERROR
            0, 1, 0, 1, 0, 0, 0, 0,
        ) + question + byteArrayOf(
            0xC0.toByte(), 0x0C, // pointer to question name
            0, DnsQuery.TYPE_CNAME.toByte(),
            0, 1, // IN
            0, 0, 0, 60, // TTL
            (rdata.size ushr 8).toByte(), rdata.size.toByte(),
        ) + rdata
    }

    private fun dnsAResponse(query: ByteArray, a: Int, b: Int, c: Int, d: Int): ByteArray {
        val question = query.copyOfRange(12, query.size)
        return byteArrayOf(
            query[0], query[1],
            0x81.toByte(), 0x80.toByte(),
            0, 1, 0, 1, 0, 0, 0, 0,
        ) + question + byteArrayOf(
            0xC0.toByte(), 0x0C,
            0, DnsQuery.TYPE_A.toByte(),
            0, 1,
            0, 0, 0, 60,
            0, 4,
            a.toByte(), b.toByte(), c.toByte(), d.toByte(),
        )
    }

    @Test
    fun `CNAME cloaking blocks hidden tracker behind first-party subdomain`() {
        val dir = Files.createTempDirectory("tarcza-cname").toFile()
        val store = Store(File(dir, "tarcza.json"))
        store.setSs("adblock", "lists", setOf("majkiit_ads"))
        val blocker = Blocker(store, File(dir, "lists"), port = 0) { req, _ ->
            dnsCnameResponse(req, "metrics.tracker.example.com")
        }
        blocker.listFile("majkiit_ads").apply { parentFile.mkdirs() }.writeText("||tracker.example.com^\n")
        blocker.rebuild()

        val resp = blocker.answer(dnsQuery("stats.gazeta.pl"))!!
        assertEquals("0.0.0.0", Blocker.firstA(resp))
        assertEquals(1, blocker.cnameHits.get())
        assertEquals(BlockKind.AD, blocker.state.value.log.first().kind)
        assertTrue(blocker.state.value.log.first().reason.contains("CNAME cloaking"))
    }

    @Test
    fun `DNS Rebinding blocks private LAN IPs for public domains but allows local hosts`() {
        val dir = Files.createTempDirectory("tarcza-rebind").toFile()
        val store = Store(File(dir, "tarcza.json"))
        val blocker = Blocker(store, File(dir, "lists"), port = 0) { req, host ->
            if (host == "rebind.evil.test") dnsAResponse(req, 192, 168, 1, 1)
            else dnsAResponse(req, 192, 168, 1, 10)
        }
        blocker.rebuild()

        val blocked = blocker.answer(dnsQuery("rebind.evil.test"))!!
        assertEquals(3, blocked[3].toInt() and 0x0F, "DNS Rebinding powinien zwracać NXDOMAIN")
        assertEquals(1, blocker.rebindingHits.get())
        assertEquals(BlockKind.THREAT, blocker.state.value.log.first().kind)

        val local = blocker.answer(dnsQuery("router.local"))!!
        assertEquals(0, local[3].toInt() and 0x0F, "Domena .local może zwracać prywatny adres LAN")
        assertEquals(1, blocker.rebindingHits.get())
    }

    @Test
    fun `DNS cache serves repeat lookups without hitting upstream`() {
        val dir = Files.createTempDirectory("tarcza-cache").toFile()
        val store = Store(File(dir, "tarcza.json"))
        val calls = AtomicInteger()
        val blocker = Blocker(store, File(dir, "lists"), port = 0) { req, _ ->
            calls.incrementAndGet()
            dnsAResponse(req, 93, 184, 216, 34)
        }
        blocker.rebuild()

        val r1 = blocker.answer(dnsQuery("example.com", id = 0x1111))!!
        val r2 = blocker.answer(dnsQuery("example.com", id = 0x2222))!!
        assertEquals(1, calls.get(), "Drugie zapytanie powinno trafić w cache")
        assertEquals(0x11, r1[0].toInt() and 0xFF)
        assertEquals(0x22, r2[0].toInt() and 0xFF, "Cache powinien przepisywać ID transakcji")
        assertEquals(1, DnsResponse.extractAddresses(r2).size)
    }

    @Test
    fun `WebShield permanently protects banking, mObywatel, mojeIKP and eID domains`() {
        val dir = Files.createTempDirectory("tarcza-webbank").toFile()
        val store = Store(File(dir, "tarcza.json"))
        val blocker = Blocker(store, File(dir, "lists"), port = 0)
        val web = WebShield(store, blocker, File(dir, "web"))

        assertTrue(WebShield.isProtectedBankingDomain("pacjent.gov.pl"))
        assertTrue(WebShield.isProtectedBankingDomain("mobywatel.gov.pl"))
        assertTrue(WebShield.isProtectedBankingDomain("online.mbank.pl"))
        assertTrue(WebShield.isProtectedBankingDomain("barclays.co.uk"))
        assertTrue(WebShield.isProtectedBankingDomain("mitid.dk"))
        assertTrue(WebShield.isProtectedBankingDomain("itsme.be"))
        assertFalse(WebShield.isProtectedBankingDomain("wp.pl"))

        web.setSites(setOf("wp.pl", "mbank.pl", "pacjent.gov.pl", "barclays.co.uk"))
        assertEquals(setOf("wp.pl"), web.sites())
    }

    @Test
    fun `QuickInput routes phone numbers to CheckRequest Phone`() {
        assertTrue(QuickInput.route("+48 732 201 234") is CheckRequest.Phone)
        assertTrue(QuickInput.route("500600700") is CheckRequest.Phone)
        assertTrue(QuickInput.route("https://example.com") is CheckRequest.Link)
        assertTrue(QuickInput.route("Dopłać 1,99 zł do paczki InPost") is CheckRequest.Message)
    }

    @Test
    fun `DesktopUpdater compares semver and extracts SHA-256`() {
        assertTrue(DesktopUpdater.isNewer("1.6.0", "1.4.1"))
        assertTrue(DesktopUpdater.isNewer("windows-v1.6.0", "1.5.9"))
        assertFalse(DesktopUpdater.isNewer("1.4.1", "1.4.1"))
        assertFalse(DesktopUpdater.isNewer("1.4.0", "1.6.0"))

        val sha = "a".repeat(64)
        assertEquals(sha, DesktopUpdater.parseSha256("$sha  tarcza-windows-1.6.0.msi\n"))
    }

    @Test
    fun `PasswordStrength and HIBP range parser work accurately`() {
        val weak = DesktopOnlineChecks.evaluatePasswordStrength("123456")
        assertTrue(weak.score <= 1)
        val strong = DesktopOnlineChecks.evaluatePasswordStrength("Tarcza!2026#BezpieczneHaslo99")
        assertTrue(strong.score >= 3)

        val suffix = "1E4C9B93F3F0682250B6CF8331B7EE68FD8"
        val body = "00000000000000000000000000000000000:0\n$suffix:42137\nFFFF:2\n"
        assertEquals(42137L, DesktopOnlineChecks.parseHibpRange(body, suffix))
        assertEquals(0L, DesktopOnlineChecks.parseHibpRange(body, "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"))
    }
}
