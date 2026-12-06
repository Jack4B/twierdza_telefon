package io.github.jack4b.shield.engine.dns

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IpTcpPacketTest {

    @Test
    fun `buduje i parsuje pakiet IPv4 TCP SYN oraz generuje SYN-ACK i RST`() {
        val src = byteArrayOf(10, 88, 0, 1)
        val dst = byteArrayOf(93.toByte(), 184.toByte(), 216.toByte(), 34)
        val raw = IpTcpPacket.build(
            ipv6 = false,
            src = src,
            dst = dst,
            srcPort = 54321,
            dstPort = 443,
            seq = 1000L,
            ack = 0L,
            flags = IpTcpPacket.FLAG_SYN,
            window = 65535,
        )
        val parsed = IpTcpPacket.parse(raw)
        assertNotNull(parsed)
        parsed!!
        assertFalse(parsed.ipv6)
        assertArrayEquals(src, parsed.source)
        assertArrayEquals(dst, parsed.destination)
        assertEquals(54321, parsed.sourcePort)
        assertEquals(443, parsed.destinationPort)
        assertEquals(1000L, parsed.seq)
        assertTrue(parsed.isSyn)
        assertFalse(parsed.isAck)

        val synAck = IpTcpPacket.parse(parsed.synAckReply(serverSeq = 5000L))!!
        assertTrue(synAck.isSyn)
        assertTrue(synAck.isAck)
        assertEquals(5000L, synAck.seq)
        assertEquals(1001L, synAck.ack)
        assertEquals(443, synAck.sourcePort)
        assertEquals(54321, synAck.destinationPort)

        val rst = IpTcpPacket.parse(parsed.rstReply())!!
        assertTrue(rst.isRst)
        assertTrue(rst.isAck)
        assertEquals(1001L, rst.ack)
    }

    @Test
    fun `buduje i parsuje pakiet IPv6 TCP z ladunkiem`() {
        val src = ByteArray(16).also { it[0] = 0xfd.toByte(); it[15] = 1 }
        val dst = ByteArray(16).also { it[0] = 0x26; it[15] = 2 }
        val data = "GET / HTTP/1.1\r\nHost: example.com\r\n\r\n".toByteArray()
        val raw = IpTcpPacket.build(
            ipv6 = true,
            src = src,
            dst = dst,
            srcPort = 40000,
            dstPort = 80,
            seq = 123456L,
            ack = 789L,
            flags = IpTcpPacket.FLAG_PSH or IpTcpPacket.FLAG_ACK,
            payload = data,
        )
        val parsed = IpTcpPacket.parse(raw)!!
        assertTrue(parsed.ipv6)
        assertTrue(parsed.isPsh)
        assertTrue(parsed.isAck)
        assertEquals(123456L, parsed.seq)
        assertEquals(789L, parsed.ack)
        assertArrayEquals(data, parsed.payload)
    }

    @Test
    fun `odrzuca pakiet UDP i zbyt krotkie buforowanie`() {
        val udp = IpUdpPacket.build(false, byteArrayOf(10, 0, 0, 1), byteArrayOf(1, 1, 1, 1), 1234, 53, byteArrayOf(1, 2, 3))
        assertNull(IpTcpPacket.parse(udp))
        assertNull(IpTcpPacket.parse(ByteArray(10)))
    }
}
