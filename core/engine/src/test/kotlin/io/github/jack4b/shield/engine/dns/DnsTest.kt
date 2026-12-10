package io.github.jack4b.shield.engine.dns

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DnsTest {

    /** Zapytanie DNS o [name] typu [type] (RD=1). */
    private fun query(name: String, type: Int, id: Int = 0x1234): ByteArray {
        val labels = name.split('.').flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() }
        return byteArrayOf((id ushr 8).toByte(), id.toByte(), 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0) +
            labels.toByteArray() + byteArrayOf(0, (type ushr 8).toByte(), type.toByte(), 0, 1)
    }

    @Test
    fun `parsowanie zapytania i odpowiedz blokujaca A`() {
        val q = assertNotNull(DnsQuery.parse(query("Ads.Example.PL", DnsQuery.TYPE_A)))
        assertEquals("ads.example.pl", q.name)
        assertEquals(DnsQuery.TYPE_A, q.type)
        val r = q.blockedResponse()
        assertEquals(0x12, r[0].toInt()); assertEquals(0x34, r[1].toInt())
        assertTrue(r[2].toInt() and 0x80 != 0, "QR")
        assertEquals(1, IpUdpPacket.u16(r, 6), "jedna odpowiedź")
        assertContentEquals(ByteArray(4), r.copyOfRange(r.size - 4, r.size), "0.0.0.0")
    }

    @Test
    fun `AAAA, inne typy i NXDOMAIN`() {
        val aaaa = DnsQuery.parse(query("x.pl", DnsQuery.TYPE_AAAA))!!.blockedResponse()
        assertContentEquals(ByteArray(16), aaaa.copyOfRange(aaaa.size - 16, aaaa.size))
        val https = DnsQuery.parse(query("x.pl", 65))!!.blockedResponse()
        assertEquals(0, IpUdpPacket.u16(https, 6), "NODATA")
        val nx = DnsQuery.parse(query("x.pl", 1))!!.blockedResponse(nxdomain = true)
        assertEquals(3, nx[3].toInt() and 0x0F)
    }

    @Test
    fun `odpowiedzi i smieci nie sa zapytaniami`() {
        val resp = query("x.pl", 1).also { it[2] = 0x81.toByte() }
        assertNull(DnsQuery.parse(resp))
        assertNull(DnsQuery.parse(ByteArray(5)))
    }

    @Test
    fun `pakiet ipv4 udp tam i z powrotem`() {
        val dns = query("example.com", 1)
        val src = byteArrayOf(10, 111, 222.toByte(), 2)
        val dst = byteArrayOf(10, 111, 222.toByte(), 1)
        val pkt = IpUdpPacket.build(false, src, dst, 40000, 53, dns)
        val parsed = assertNotNull(IpUdpPacket.parse(pkt))
        assertEquals(53, parsed.destinationPort)
        assertContentEquals(dns, parsed.payload)
        val back = IpUdpPacket.parse(parsed.reply(byteArrayOf(1, 2, 3)))!!
        assertContentEquals(dst, back.source)
        assertEquals(40000, back.destinationPort)
        // Suma kontrolna nagłówka IPv4 poprawna: suma całego nagłówka = 0xFFFF.
        var sum = 0
        for (i in 0 until 20 step 2) sum += IpUdpPacket.u16(pkt, i)
        while (sum ushr 16 != 0) sum = (sum and 0xFFFF) + (sum ushr 16)
        assertEquals(0xFFFF, sum)
    }

    @Test
    fun `pakiet ipv6 udp z suma kontrolna`() {
        val src = ByteArray(16).also { it[0] = 0xfd.toByte(); it[15] = 2 }
        val dst = ByteArray(16).also { it[0] = 0xfd.toByte(); it[15] = 1 }
        val pkt = IpUdpPacket.build(true, src, dst, 5353, 53, query("a.pl", 28))
        val p = assertNotNull(IpUdpPacket.parse(pkt))
        assertTrue(p.ipv6)
        assertEquals("a.pl", DnsQuery.parse(p.payload)!!.name)
        assertFalse(IpUdpPacket.u16(pkt, 46) == 0, "w IPv6 suma UDP obowiązkowa")
    }

    @Test
    fun `dopasowanie sufiksow i kolejnosc regul`() {
        val set = DomainSet.of("doubleclick.net", "reklamy.pl")
        assertTrue(set.matches("ad.doubleclick.net"))
        assertTrue(set.matches("REKLAMY.pl."))
        assertFalse(set.matches("net"))
        assertFalse(set.matches("niereklamy.pl"))
        val f = DnsFilter(
            blocked = set,
            allowed = DomainSet.of("ok.reklamy.pl"),
            userBlocked = DomainSet.of("tiktok.com"),
            userAllowed = DomainSet.of("pkt.doubleclick.net"),
        )
        assertEquals(DnsVerdict.BLOCK, f.decide("x.doubleclick.net").verdict)
        assertEquals(DnsVerdict.ALLOW, f.decide("pkt.doubleclick.net").verdict)
        assertEquals(DnsVerdict.ALLOW, f.decide("ok.reklamy.pl").verdict)
        assertEquals(DnsVerdict.BLOCK, f.decide("www.tiktok.com").verdict)
        assertEquals(DnsVerdict.ALLOW, f.decide("onet.pl").verdict)
    }

    @Test
    fun `parser list hosts, adguard i kosmetyczne`() {
        val r = FilterListParser.parse(
            """
            ! Title: test
            [Adblock Plus 2.0]
            0.0.0.0 ads.example.com
            0.0.0.0 komentarz.example.com # z komentarzem
            127.0.0.1 localhost
            tracker.pl
            *.wild.com
            ||banery.pl^
            ||mocne.pl^${'$'}important
            ||zly.pl^${'$'}all
            ||tylko-3p.pl^${'$'}third-party
            ||okienko.pl^${'$'}popup
            @@||dobry.ads.example.com^
            ||tylko-tu.pl^${'$'}domain=onet.pl
            ||ze-sciezka.pl/reklama.js
            onet.pl##.ad-box
            /reklama[0-9]+/
            """.trimIndent(),
        )
        assertEquals(listOf("ads.example.com", "komentarz.example.com", "tracker.pl", "wild.com", "banery.pl", "mocne.pl", "zly.pl"), r.blocked)
        assertEquals(listOf("dobry.ads.example.com"), r.allowed)
        assertEquals(7, r.skipped)
        assertEquals(1, r.cosmetic)
        assertEquals(5, r.pathRules)
    }

    @Test
    fun `format dnsmasq`() {
        val r = FilterListParser.parse(
            """
            # Title: KAD - Dnsmasq Edition
            address=/4life.com/
            address=/a.pl/b.pl/0.0.0.0
            local=/lokalna.pl/
            server=/pusty.pl/
            server=/przekierowany.pl/1.1.1.1
            address=/inny-adres.pl/192.168.1.10
            """.trimIndent(),
        )
        assertEquals(listOf("4life.com", "a.pl", "b.pl", "lokalna.pl", "pusty.pl"), r.blocked)
        assertEquals(2, r.skipped)
    }

    @Test
    fun `lista dla wtyczki przegladarki nie ma domen`() {
        // Fragment w stylu Polskich Filtrów Społecznościowych: same reguły kosmetyczne i dla pojedynczych plików.
        val r = FilterListParser.parse(
            """
            [Adblock Plus 4.38.1]
            ! Title: Polskie Filtry Społecznościowe
            pl###facebook-popup
            triathlonprzechlewo.pl#.grve-social
            ||brytol.com/wp-content/plugins/auto-fb-popup/assets/remodal.min.js
            /wp-content/plugins/dc-facebook-like-box-popup-increase-facebook-fans
            /compress/popupFacebook.js${'$'}domain=motywujemy24.pl
            @@/footer-social-${'$'}image,domain=dm.pl
            */fb.svg${'$'}domain=atrexpress.com.pl
            """.trimIndent(),
        )
        assertEquals(emptyList<String>(), r.blocked)
        assertEquals(2, r.cosmetic)
        assertEquals(4, r.pathRules)
    }

    @Test
    fun `bezpieczne wyszukiwanie`() {
        assertEquals("forcesafesearch.google.com", SafeSearch.target("www.google.pl")?.name)
        assertEquals("forcesafesearch.google.com", SafeSearch.target("google.com")?.name)
        assertEquals("forcesafesearch.google.com", SafeSearch.target("www.google.co.uk")?.name)
        assertEquals("restrict.youtube.com", SafeSearch.target("m.youtube.com")?.name)
        assertEquals("strict.bing.com", SafeSearch.target("www.bing.com")?.name)
        assertNull(SafeSearch.target("mail.google.com"))
        assertNull(SafeSearch.target("google.pl.evil.com"))
        val q = DnsQuery.parse(query("www.google.pl", DnsQuery.TYPE_A))!!
        val r = q.addressResponse(SafeSearch.target(q.name)!!.v4, null)
        assertEquals(1, IpUdpPacket.u16(r, 6))
        assertContentEquals(byteArrayOf(216.toByte(), 239.toByte(), 38, 120), r.copyOfRange(r.size - 4, r.size))
    }

    /** Prawdziwa lista: `ADBLOCK_SAMPLE=/ścieżka ./gradlew :core:engine:test --tests '*RealAdblockListTest*'`. */
    @Test
    fun `prawdziwa lista reklam`() {
        val path = System.getenv("ADBLOCK_SAMPLE")?.takeIf { it.isNotBlank() } ?: return
        path.split(':').forEach { p ->
            val t0 = System.nanoTime()
            val r = FilterListParser.parse(java.io.File(p).readText())
            val set = DomainSet.Builder().addAll(r.blocked).build()
            val ms = (System.nanoTime() - t0) / 1_000_000
            val t1 = System.nanoTime()
            repeat(100_000) { set.matches("sub$it.przyklad-strony.pl") }
            println("REAL_ADBLOCK ${java.io.File(p).name}: blocked=${r.blocked.size} allowed=${r.allowed.size} skipped=${r.skipped} cosmetic=${r.cosmetic} path=${r.pathRules} set=${set.size} parse+build=${ms}ms lookup=${(System.nanoTime() - t1) / 100_000}ns")
            for (safe in listOf("google.com", "allegro.pl", "onet.pl", "wp.pl", "mbank.pl", "pkobp.pl", "gov.pl", "olx.pl", "youtube.com")) {
                assertFalse(set.matches(safe), "Nie wolno blokować: $safe")
            }
        }
    }
}
