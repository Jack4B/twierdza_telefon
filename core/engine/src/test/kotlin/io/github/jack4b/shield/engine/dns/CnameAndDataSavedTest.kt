package io.github.jack4b.shield.engine.dns

import io.github.jack4b.shield.engine.call.CallPolicy
import io.github.jack4b.shield.engine.call.CallScreeningEngine
import io.github.jack4b.shield.engine.call.Decision
import io.github.jack4b.shield.engine.call.DecisionReason
import io.github.jack4b.shield.engine.call.IncomingCall
import io.github.jack4b.shield.engine.call.PrefixPack
import io.github.jack4b.shield.engine.link.FindingCode
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import io.github.jack4b.shield.engine.message.MessageSignal
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CnameAndDataSavedTest {

    private fun encodeName(name: String): ByteArray {
        val out = ByteArrayOutputStream()
        name.split('.').filter { it.isNotEmpty() }.forEach { label ->
            out.write(label.length)
            out.write(label.toByteArray(Charsets.US_ASCII))
        }
        out.write(0)
        return out.toByteArray()
    }

    /** Buduje poprawną odpowiedź DNS z rekordem CNAME (z kompresją wskaźnika) i rekordem A. */
    private fun cnameResponse(qname: String, cnameTarget: String, compressedSuffixOffset: Int? = null): ByteArray {
        val out = ByteArrayOutputStream()
        // Header: ID=0x1234, QR=1|RD=1|RA=1 (0x8180), QDCOUNT=1, ANCOUNT=2, NS=0, AR=0
        out.write(byteArrayOf(0x12, 0x34, 0x81.toByte(), 0x80.toByte(), 0, 1, 0, 2, 0, 0, 0, 0))
        // Question
        out.write(encodeName(qname))
        out.write(byteArrayOf(0, 1, 0, 1)) // TYPE A, CLASS IN
        // Answer 1: pointer to offset 12 (qname), TYPE CNAME (5), CLASS IN (1), TTL 60
        out.write(byteArrayOf(0xC0.toByte(), 12, 0, 5, 0, 1, 0, 0, 0, 60))
        val rdata = if (compressedSuffixOffset != null) {
            val parts = cnameTarget.split('.')
            val head = ByteArrayOutputStream()
            head.write(parts.first().length)
            head.write(parts.first().toByteArray(Charsets.US_ASCII))
            head.write(0xC0 or (compressedSuffixOffset ushr 8))
            head.write(compressedSuffixOffset and 0xFF)
            head.toByteArray()
        } else {
            encodeName(cnameTarget)
        }
        out.write(byteArrayOf((rdata.size ushr 8).toByte(), rdata.size.toByte()))
        out.write(rdata)
        // Answer 2: pointer to 12, TYPE A (1), CLASS IN (1), TTL 60, RDLEN 4, 1.2.3.4
        out.write(byteArrayOf(0xC0.toByte(), 12, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 1, 2, 3, 4))
        return out.toByteArray()
    }

    @Test
    fun `wyciaga cel CNAME z odpowiedzi DNS`() {
        val resp = cnameResponse("metrics.strona.pl", "xyz.eulerian.net")
        assertEquals(listOf("xyz.eulerian.net"), DnsResponse.extractCnames(resp))
    }

    @Test
    fun `wyciaga skompresowany cel CNAME ze wskaznikiem RFC 1035`() {
        // offset 12 = "metrics.strona.pl": "metrics" ma 1+7=8 bajtów, więc offset 20 to "strona.pl"
        val resp = cnameResponse("metrics.strona.pl", "tracker.strona.pl", compressedSuffixOffset = 20)
        assertEquals(listOf("tracker.strona.pl"), DnsResponse.extractCnames(resp))
    }

    @Test
    fun `petla wskaznikow CNAME nie zawiesza parsera`() {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x12, 0x34, 0x81.toByte(), 0x80.toByte(), 0, 1, 0, 1, 0, 0, 0, 0))
        out.write(encodeName("a.pl"))
        out.write(byteArrayOf(0, 1, 0, 1))
        val rdataOffset = out.size() + 12
        out.write(byteArrayOf(0xC0.toByte(), 12, 0, 5, 0, 1, 0, 0, 0, 60, 0, 2))
        // Wskaźnik na samego siebie (pętla nieskończona)
        out.write(byteArrayOf((0xC0 or (rdataOffset ushr 8)).toByte(), (rdataOffset and 0xFF).toByte()))
        assertEquals(emptyList(), DnsResponse.extractCnames(out.toByteArray()))
    }

    @Test
    fun `flaga userAllowed odroznia regule uzytkownika od zwyklego zezwolenia`() {
        val f = DnsFilter(
            blocked = DomainSet.of("ads.example.com"),
            userAllowed = DomainSet.of("ok.ads.example.com"),
        )
        assertTrue(f.decide("ok.ads.example.com").userAllowed)
        assertFalse(f.decide("example.org").userAllowed)
    }

    @Test
    fun `szacowanie oszczedzonego transferu i formatowanie`() {
        assertTrue(DataSaved.estimateBytes("vast.video-ads.net") > DataSaved.estimateBytes("doubleclick.net"))
        assertTrue(DataSaved.estimateBytes("doubleclick.net") > DataSaved.estimateBytes("analytics.example.com"))
        val bytes = DataSaved.estimateBytesForDomains(mapOf("doubleclick.net" to 10, "analytics.google.com" to 10), totalBlocked = 30)
        assertEquals(10 * 72L * 1024 + 10 * 24L * 1024 + 10 * DataSaved.DEFAULT_BYTES_PER_BLOCK, bytes)
        assertEquals("0 KB", DataSaved.formatBytes(0, Locale.US))
        assertEquals("512 KB", DataSaved.formatBytes(512L * 1024, Locale.US))
        assertEquals("14.5 MB", DataSaved.formatBytes((14.5 * 1024 * 1024).toLong(), Locale.US))
        assertEquals("1.50 GB", DataSaved.formatBytes((1.5 * 1024 * 1024 * 1024).toLong(), Locale.US))
        assertEquals("2 min", DataSaved.formatDuration(125_000L, polish = true))
        assertEquals("1 godz. 5 min", DataSaved.formatDuration(3_900_000L, polish = true))
        assertEquals("1h 5m", DataSaved.formatDuration(3_900_000L, polish = false))
    }

    @Test
    fun `zestaw prefiksow PL_PREMIUM wycisza 70x`() {
        val engine = CallScreeningEngine()
        val policy = CallPolicy(prefixPacks = setOf(PrefixPack.PL_PREMIUM))
        val d = engine.evaluate(IncomingCall("+48704123456"), emptyList(), policy)
        assertEquals(Decision.SILENCE, d.decision)
        assertEquals(DecisionReason.PREFIX_PACK, d.reason)
        assertEquals("+4870", d.rule?.value)
    }

    @Test
    fun `nowe marki i oszustwa w LinkAnalyzer i MessageAnalyzer`() {
        val links = LinkAnalyzer()
        val fakeZus = links.analyze("https://zus-zwrot.top/odbierz")!!
        assertEquals(Verdict.DANGEROUS, fakeZus.verdict)
        assertTrue(fakeZus.findings.any { it.code == FindingCode.BRAND_IMPERSONATION })
        assertEquals(Verdict.SAFE, links.analyze("https://www.zus.pl/pue")!!.verdict)

        val msgs = MessageAnalyzer(links)
        val olxScam = msgs.analyze("+48501234567", "OLX: Kupujący opłacił przesyłkę, odbierz środki tutaj: https://olx-odbior.top/123")
        assertEquals(Verdict.DANGEROUS, olxScam.verdict)
        assertTrue(olxScam.findings.any { it.signal == MessageSignal.PAYMENT_REQUEST })

        val voteScam = msgs.analyze("+48509876543", "Cześć, pilnie zagłosuj na moją córkę w konkursie! https://konkurs-glos.xyz/a")
        assertTrue(voteScam.isFlagged)
        assertTrue(voteScam.findings.any { it.signal == MessageSignal.PRIZE })
    }
}
