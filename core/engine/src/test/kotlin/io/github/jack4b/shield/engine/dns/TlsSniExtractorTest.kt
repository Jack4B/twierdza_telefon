package io.github.jack4b.shield.engine.dns

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class TlsSniExtractorTest {

    private fun buildClientHello(sni: String?): ByteArray {
        val body = ByteArrayOutputStream()
        // Legacy version TLS 1.2
        body.write(byteArrayOf(0x03, 0x03))
        // Random (32 bytes)
        body.write(ByteArray(32))
        // Session ID len = 0
        body.write(0)
        // Cipher suites (2 bytes len + 1 suite)
        body.write(byteArrayOf(0x00, 0x02, 0x13, 0x01))
        // Compression methods (1 byte len + null)
        body.write(byteArrayOf(0x01, 0x00))

        val exts = ByteArrayOutputStream()
        // Dummy extension 0x000b (ec_point_formats) before SNI
        exts.write(byteArrayOf(0x00, 0x0b, 0x00, 0x02, 0x01, 0x00))
        if (sni != null) {
            val hostBytes = sni.toByteArray(Charsets.US_ASCII)
            val entryLen = 1 + 2 + hostBytes.size
            val extDataLen = 2 + entryLen
            exts.write(byteArrayOf(0x00, 0x00)) // SNI type
            exts.write(byteArrayOf((extDataLen ushr 8).toByte(), extDataLen.toByte()))
            exts.write(byteArrayOf((entryLen ushr 8).toByte(), entryLen.toByte()))
            exts.write(0x00) // host_name
            exts.write(byteArrayOf((hostBytes.size ushr 8).toByte(), hostBytes.size.toByte()))
            exts.write(hostBytes)
        }
        val extBytes = exts.toByteArray()
        body.write(byteArrayOf((extBytes.size ushr 8).toByte(), extBytes.size.toByte()))
        body.write(extBytes)

        val hsBody = body.toByteArray()
        val hs = ByteArrayOutputStream()
        hs.write(0x01) // ClientHello
        hs.write(byteArrayOf((hsBody.size ushr 16).toByte(), (hsBody.size ushr 8).toByte(), hsBody.size.toByte()))
        hs.write(hsBody)

        val hsBytes = hs.toByteArray()
        val rec = ByteArrayOutputStream()
        rec.write(byteArrayOf(0x16, 0x03, 0x01, (hsBytes.size ushr 8).toByte(), hsBytes.size.toByte()))
        rec.write(hsBytes)
        return rec.toByteArray()
    }

    @Test
    fun `wyciaga domene SNI z pakietu TLS ClientHello`() {
        val hello = buildClientHello("Ads.DoubleClick.Net.")
        assertEquals("ads.doubleclick.net", TlsSniExtractor.extractSni(hello))
    }

    @Test
    fun `zwraca null gdy brak SNI lub pakiet uciety`() {
        assertNull(TlsSniExtractor.extractSni(buildClientHello(null)))
        val truncated = buildClientHello("tracker.example.com").copyOf(30)
        assertNull(TlsSniExtractor.extractSni(truncated))
        assertNull(TlsSniExtractor.extractSni("GET / HTTP/1.1\r\n".toByteArray()))
    }

    @Test
    fun `wyciaga naglowek Host z zadan HTTP i rozpoznaje QUIC oraz DoH IP`() {
        val req = "GET /banner.js HTTP/1.1\r\nHost: Ads.Onet.Pl:80\r\nUser-Agent: Test\r\n\r\n".toByteArray()
        assertEquals("ads.onet.pl", TlsSniExtractor.extractHttpHost(req))
        assertTrue(TlsSniExtractor.isQuicPacket(443, 1200))
        assertFalse(TlsSniExtractor.isQuicPacket(53, 1200))
        assertTrue(TlsSniExtractor.isKnownPublicDohIp(byteArrayOf(1, 1, 1, 1)))
        assertTrue(TlsSniExtractor.isKnownPublicDohIp(byteArrayOf(8, 8, 8, 8)))
        assertFalse(TlsSniExtractor.isKnownPublicDohIp(byteArrayOf(93.toByte(), 184.toByte(), 216.toByte(), 34)))
    }
}
