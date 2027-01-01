package io.github.jack4b.shield.engine.dns

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsRebindingGuardTest {

    private fun buildQuery(domain: String, type: Int = DnsQuery.TYPE_A): DnsQuery {
        val labels = domain.split('.')
        val body = mutableListOf<Byte>()
        // Header (12 bytes)
        body += listOf(0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00).map { it.toByte() }
        for (l in labels) {
            body += l.length.toByte()
            l.forEach { body += it.code.toByte() }
        }
        body += 0.toByte()
        body += (type ushr 8).toByte()
        body += (type and 0xFF).toByte()
        body += 0.toByte()
        body += 1.toByte()
        return DnsQuery.parse(body.toByteArray())!!
    }

    @Test
    fun `blokuje publiczna domene rozwiazujaca sie na prywatne IP`() {
        val q = buildQuery("evil-rebind.example.com", DnsQuery.TYPE_A)
        val answer192 = q.addressResponse(byteArrayOf(192.toByte(), 168.toByte(), 1, 1), null)
        assertEquals("192.168.1.1", DnsRebindingGuard.findReboundAddress(q.name, answer192))

        val answer10 = q.addressResponse(byteArrayOf(10, 0, 0, 1), null)
        assertEquals("10.0.0.1", DnsRebindingGuard.findReboundAddress(q.name, answer10))

        val answer127 = q.addressResponse(byteArrayOf(127, 0, 0, 1), null)
        assertEquals("127.0.0.1", DnsRebindingGuard.findReboundAddress(q.name, answer127))

        val answer172 = q.addressResponse(byteArrayOf(172.toByte(), 16, 5, 10), null)
        assertEquals("172.16.5.10", DnsRebindingGuard.findReboundAddress(q.name, answer172))
    }

    @Test
    fun `przepuszcza publiczne IP, sinkhole 0_0_0_0 oraz domeny lokalne`() {
        val q = buildQuery("bank.example.com", DnsQuery.TYPE_A)
        val publicAnswer = q.addressResponse(byteArrayOf(93.toByte(), 184.toByte(), 216.toByte(), 34), null)
        assertNull(DnsRebindingGuard.findReboundAddress(q.name, publicAnswer))

        val sinkholeAnswer = q.blockedResponse(nxdomain = false)
        assertNull(DnsRebindingGuard.findReboundAddress(q.name, sinkholeAnswer))

        val localQuery = buildQuery("router.local", DnsQuery.TYPE_A)
        val localAnswer = localQuery.addressResponse(byteArrayOf(192.toByte(), 168.toByte(), 1, 1), null)
        assertNull(DnsRebindingGuard.findReboundAddress(localQuery.name, localAnswer))
        assertFalse(DnsRebindingGuard.isPublicDomain("nas.home.arpa"))
        assertFalse(DnsRebindingGuard.isPublicDomain("fritz.box"))
        assertTrue(DnsRebindingGuard.isPublicDomain("rebind.attacker.xyz"))
    }

    @Test
    fun `blokuje IPv6 loopback, ULA i IPv4-mapped private`() {
        val q6 = buildQuery("v6-rebind.example.org", DnsQuery.TYPE_AAAA)
        val loopback6 = ByteArray(16).apply { this[15] = 1 }
        assertEquals("::1", DnsRebindingGuard.findReboundAddress(q6.name, q6.addressResponse(null, loopback6)))

        val mapped192 = ByteArray(16).apply {
            this[10] = 0xFF.toByte(); this[11] = 0xFF.toByte()
            this[12] = 192.toByte(); this[13] = 168.toByte(); this[14] = 0; this[15] = 1
        }
        assertTrue(DnsRebindingGuard.isPrivateOrLoopback(mapped192))

        val sinkhole6 = ByteArray(16)
        assertFalse(DnsRebindingGuard.isPrivateOrLoopback(sinkhole6))
    }

    /** Windows uznaje sieć IPv6 za działającą dopiero wtedy, gdy ta nazwa wskaże na adres prywatny. */
    @Test
    fun `test polaczenia Windows nie jest atakiem`() {
        assertFalse(DnsRebindingGuard.isPublicDomain("dns.msftncsi.com"))
        assertTrue(DnsRebindingGuard.isPublicDomain("www.msftncsi.com"))
        assertTrue(DnsRebindingGuard.isPublicDomain("x.dns.msftncsi.com"))
    }
}
