package io.github.jack4b.shield.engine.web

import io.github.jack4b.shield.engine.web.TlsBypassGuard.Failure.DROPPED
import io.github.jack4b.shield.engine.web.TlsBypassGuard.Failure.REJECTED
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TlsBypassGuardTest {
    private var now = 1_000_000L
    private val guard = TlsBypassGuard { now }
    private val chrome = "com.android.chrome"

    @Test
    fun `dwa zerwane polaczenia na roznych stronach nie wylaczaja filtra w przegladarce`() {
        assertFalse(guard.onFailure(chrome, "www.wp.pl", DROPPED))
        assertFalse(guard.onFailure(chrome, "www.onet.pl", DROPPED))
        assertFalse(guard.isBypassed(chrome, "www.wp.pl"))
        assertFalse(guard.isBypassed(chrome, "www.interia.pl"))
        assertEquals(emptySet(), guard.apps())
    }

    @Test
    fun `powtorzone zerwanie omija tylko ten host i na krotko`() {
        guard.onFailure(chrome, "www.wp.pl", DROPPED)
        now += 5_000
        assertTrue(guard.onFailure(chrome, "WWW.WP.PL.", DROPPED))
        assertTrue(guard.isBypassed(chrome, "www.wp.pl"))
        assertFalse(guard.isBypassed(chrome, "www.onet.pl"))
        now += TlsBypassGuard.DROPPED_TTL_MS + 1
        assertFalse(guard.isBypassed(chrome, "www.wp.pl"))
        assertEquals(emptySet(), guard.hosts())
    }

    @Test
    fun `zerwania rozlozone w czasie i udane zadanie pomiedzy nie licza sie jako powtorzenie`() {
        guard.onFailure(chrome, "www.wp.pl", DROPPED)
        now += TlsBypassGuard.STRIKE_WINDOW_MS + 1
        assertFalse(guard.onFailure(chrome, "www.wp.pl", DROPPED))
        guard.onSuccess(chrome, "www.wp.pl")
        assertFalse(guard.onFailure(chrome, "www.wp.pl", DROPPED))
        assertFalse(guard.isBypassed(chrome, "www.wp.pl"))
    }

    @Test
    fun `seria zerwan omija cala aplikacje tylko gdy nigdy nie zaufala certyfikatowi`() {
        val hosts = listOf("a.pl", "b.pl", "c.pl", "d.pl")
        hosts.forEach { guard.onFailure("app.nieufna", it, DROPPED) }
        assertEquals(setOf("app.nieufna"), guard.apps())

        guard.onSuccess(chrome, "www.wp.pl")
        hosts.forEach { guard.onFailure(chrome, it, DROPPED) } // np. przejście z Wi-Fi na 5G
        assertFalse(guard.isBypassed(chrome, "www.wp.pl"))
    }

    @Test
    fun `odrzucony certyfikat omija host od razu, a po dwoch hostach cala aplikacje`() {
        assertTrue(guard.onFailure("org.firefox", "www.wp.pl", REJECTED))
        assertTrue(guard.isBypassed("org.firefox", "www.wp.pl"))
        assertFalse(guard.isBypassed("org.firefox", "www.onet.pl"))
        assertTrue(guard.onFailure("org.firefox", "www.onet.pl", REJECTED))
        assertTrue(guard.isBypassed("org.firefox", "www.interia.pl"))
        assertFalse(guard.isBypassed(chrome, "www.interia.pl"))
        now += TlsBypassGuard.REJECTED_TTL_MS + 1
        assertFalse(guard.isBypassed("org.firefox", "www.interia.pl"))
    }

    @Test
    fun `udane zadanie miedzy odrzuceniami chroni przed wylaczeniem calej przegladarki`() {
        guard.onFailure(chrome, "przypiety.pl", REJECTED)
        guard.onSuccess(chrome, "www.wp.pl")
        guard.onFailure(chrome, "inny-przypiety.pl", REJECTED)
        assertEquals(emptySet(), guard.apps())
        assertEquals(setOf("przypiety.pl", "inny-przypiety.pl"), guard.hosts())
        guard.clear()
        assertEquals(emptySet(), guard.hosts())
    }

    @Test
    fun `rozpoznaje alerty certyfikatu i zwykle zerwania`() {
        assertEquals(REJECTED, TlsBypassGuard.classify("SSLHandshakeException: Received fatal alert: certificate_unknown"))
        assertEquals(REJECTED, TlsBypassGuard.classify("SSLHandshakeException: Read error: ssl=0x7: Failure in SSL library error:10000418:SSL routines:OPENSSL_internal:TLSV1_ALERT_UNKNOWN_CA"))
        assertEquals(REJECTED, TlsBypassGuard.classify("SSLProtocolException: error:10000412:SSL routines:OPENSSL_internal:SSLV3_ALERT_BAD_CERTIFICATE"))
        assertEquals(DROPPED, TlsBypassGuard.classify("SocketException: Connection reset"))
        assertEquals(DROPPED, TlsBypassGuard.classify("SocketException: Broken pipe"))
        assertEquals(DROPPED, TlsBypassGuard.classify("SSLHandshakeException: Remote host terminated the handshake"))
        assertEquals(DROPPED, TlsBypassGuard.classify("SSLHandshakeException: connection closed"))
    }
}
