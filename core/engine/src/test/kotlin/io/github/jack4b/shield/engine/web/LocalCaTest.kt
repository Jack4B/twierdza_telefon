package io.github.jack4b.shield.engine.web

import java.io.File
import java.nio.file.Files
import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Rygorystyczne testy kryptograficzne 2-poziomowego lokalnego CA ([LocalCa]):
 * - klucz Root CA nigdy nie jest zapisywany na dysku,
 * - krytyczne X.509 Name Constraints odrzucają banki, eID i adresy IP podczas prawdziwego handshake'u TLS,
 * - zarówno w trybie PORTALS (domyślnym), jak i w trybie BROAD.
 */
class LocalCaTest {
    private val dir: File = Files.createTempDirectory("tarcza-localca-test").toFile()

    @AfterTest
    fun cleanup() {
        dir.deleteRecursively()
    }

    private fun trustContext(root: X509Certificate): SSLContext {
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setCertificateEntry("ca", root)
        }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }
        return SSLContext.getInstance("TLS").apply { init(null, tmf.trustManagers, null) }
    }

    private fun handshakeAccepted(ca: LocalCa, host: String): Boolean {
        val serverCtx = ca.serverContext(host)
        val server = serverCtx.serverSocketFactory.createServerSocket(0)
        val t = thread(isDaemon = true) {
            runCatching {
                (server.accept() as SSLSocket).use { s ->
                    s.soTimeout = 5_000
                    s.startHandshake()
                }
            }
        }
        val accepted = runCatching {
            val client = trustContext(ca.cert!!).socketFactory.createSocket("127.0.0.1", server.localPort) as SSLSocket
            client.use { c ->
                c.soTimeout = 5_000
                c.sslParameters = c.sslParameters.apply {
                    endpointIdentificationAlgorithm = "HTTPS"
                    serverNames = listOf(SNIHostName(host))
                }
                c.startHandshake()
            }
        }.isSuccess
        runCatching { server.close() }
        t.join(1_000)
        return accepted
    }

    @Test
    fun `tryb PORTALS akceptuje portale i kryptograficznie odrzuca banki oraz inne domeny`() {
        val ca = LocalCa(File(dir, "portals"))
        ca.generate(setOf("wp.pl", "onet.pl"), CaMode.PORTALS)
        assertTrue(ca.isReady)
        assertEquals(CaMode.PORTALS, ca.mode())

        // Klucz główny (Root) NIGDY nie może leżeć na dysku
        val files = File(dir, "portals").listFiles()?.map { it.name }?.toSet().orEmpty()
        assertFalse(files.any { "root" in it.lowercase() && it.endsWith(".key") }, "Klucz Root CA nie może trafiać na dysk: $files")
        assertTrue("tarcza-ca.cer" in files)
        assertTrue("tarcza-ca-intermediate.key" in files)

        // Prawdziwy handshake TLS: portale z listy przechodzą
        assertTrue(handshakeAccepted(ca, "www.wp.pl"), "www.wp.pl musi zostać zaakceptowane")
        assertTrue(handshakeAccepted(ca, "wiadomosci.onet.pl"), "subdomena onet.pl musi zostać zaakceptowana")

        // Prawdziwy handshake TLS: bank i domena spoza listy MUSZĄ zostać odrzucone kryptograficznie przez Name Constraints!
        assertFalse(handshakeAccepted(ca, "www.mbank.pl"), "mbank.pl MUSI zostać odrzucony przez Name Constraints")
        assertFalse(handshakeAccepted(ca, "ipko.pl"), "ipko.pl MUSI zostać odrzucony przez Name Constraints")
        assertFalse(handshakeAccepted(ca, "example.com"), "domena spoza listy MUSI zostać odrzucona w trybie PORTALS")

        // Poczta i konta portali: ani w kodzie, ani kryptograficznie (Name Constraints excludedSubtrees).
        assertFalse(ca.covers("poczta.wp.pl"), "poczta pod filtrowanym portalem nie może być odszyfrowywana")
        assertFalse(ca.covers("konto.onet.pl"))
        assertFalse(ca.covers("profil.wp.pl"))
        assertTrue(ca.covers("www.wp.pl"))
        assertFalse(handshakeAccepted(ca, "poczta.wp.pl"), "poczta.wp.pl MUSI zostać odrzucona przez Name Constraints")
        assertFalse(handshakeAccepted(ca, "login.onet.pl"), "login.onet.pl MUSI zostać odrzucony przez Name Constraints")

        // Odciski SHA-256 i ponowne wczytanie z dysku
        val shaShort = assertNotNull(ca.sha256Short())
        val shaFull = assertNotNull(ca.sha256Full())
        assertEquals(64, shaFull.length)
        assertTrue(shaShort.count { it == ':' } == 7)

        val reloaded = LocalCa(File(dir, "portals"))
        assertTrue(reloaded.isReady)
        assertEquals(shaFull, reloaded.sha256Full())
        assertEquals(CaMode.PORTALS, reloaded.mode())
        assertFalse(reloaded.needsNew(setOf("wp.pl", "onet.pl"), CaMode.PORTALS))
        assertTrue(reloaded.needsNew(setOf("wp.pl", "onet.pl", "interia.pl"), CaMode.PORTALS))
        assertTrue(reloaded.needsNew(setOf("wp.pl", "onet.pl"), CaMode.BROAD))
    }

    @Test
    fun `tryb BROAD akceptuje zwykle strony ale kryptograficznie odrzuca banki, BLIK i gov_pl`() {
        val ca = LocalCa(File(dir, "broad"))
        ca.generate(emptySet(), CaMode.BROAD)
        assertTrue(ca.isReady)
        assertEquals(CaMode.BROAD, ca.mode())

        assertTrue(handshakeAccepted(ca, "example.org"), "zwykła strona musi działać w trybie BROAD")
        assertTrue(handshakeAccepted(ca, "czyjtonumer.info.pl"), "polska strona spoza listy musi działać w trybie BROAD")

        // Twarde Name Constraints excludedSubtrees MUSZĄ odrzucić banki, bramki płatnicze i gov.pl!
        assertFalse(handshakeAccepted(ca, "www.mbank.pl"), "mbank.pl MUSI być odrzucony nawet w trybie BROAD")
        assertFalse(handshakeAccepted(ca, "online.ipko.pl"), "subdomena ipko.pl MUSI być odrzucona")
        assertFalse(handshakeAccepted(ca, "obywatel.gov.pl"), "gov.pl MUSI być odrzucone")
        assertFalse(handshakeAccepted(ca, "pay.przelewy24.pl"), "przelewy24.pl MUSI być odrzucone")
        assertFalse(handshakeAccepted(ca, "api.blik.com"), "blik.com MUSI być odrzucone")

        // covers() dodatkowo wyklucza IP, localhost i banki w warstwie kodu
        assertFalse(ca.covers("192.168.1.1"))
        assertFalse(ca.covers("localhost"))
        assertFalse(ca.covers("router.local"))
        assertFalse(ca.covers("www.mbank.pl"))
        assertFalse(ca.covers("login.gov.pl"))
        assertTrue(ca.covers("example.org"))
        // Poczta i logowanie dużych dostawców — w kodzie i w certyfikacie.
        assertFalse(ca.covers("mail.google.com"))
        assertFalse(ca.covers("outlook.live.com"))
        assertFalse(ca.covers("login.microsoftonline.com"))
        assertFalse(ca.covers("poczta.interia.pl"))
        assertFalse(handshakeAccepted(ca, "mail.google.com"), "mail.google.com MUSI być odrzucony w trybie BROAD")
        assertFalse(handshakeAccepted(ca, "poczta.onet.pl"), "poczta.onet.pl MUSI być odrzucona w trybie BROAD")
    }

    @Test
    fun `serwer TLS wysyla zgodny z RFC 8446 lancuch 2 certyfikatow (leaf + intermediate) i poprawne ASN1 NameConstraints`() {
        val ca = LocalCa(File(dir, "chain"))
        ca.generate(setOf("wp.pl"), CaMode.PORTALS)
        val serverCtx = ca.serverContext("www.wp.pl")
        val server = serverCtx.serverSocketFactory.createServerSocket(0)
        val t = thread(isDaemon = true) {
            runCatching { (server.accept() as SSLSocket).use { it.startHandshake() } }
        }
        val peerChain = (trustContext(ca.cert!!).socketFactory.createSocket("127.0.0.1", server.localPort) as SSLSocket).use { c ->
            c.soTimeout = 5_000
            c.sslParameters = c.sslParameters.apply {
                endpointIdentificationAlgorithm = "HTTPS"
                serverNames = listOf(SNIHostName("www.wp.pl"))
            }
            c.startHandshake()
            c.session.peerCertificates
        }
        runCatching { server.close() }
        t.join(1_000)

        assertEquals(2, peerChain.size, "Serwer powinien wysyłać [leaf, intermediate] bez nadmiarowego Root CA")
        val inter = peerChain[1] as X509Certificate
        val ncExtValue = assertNotNull(inter.getExtensionValue(org.bouncycastle.asn1.x509.Extension.nameConstraints.id))
        val innerOctets = (org.bouncycastle.asn1.ASN1Primitive.fromByteArray(ncExtValue) as org.bouncycastle.asn1.ASN1OctetString).octets
        val nc = org.bouncycastle.asn1.x509.NameConstraints.getInstance(org.bouncycastle.asn1.ASN1Primitive.fromByteArray(innerOctets))
        assertEquals(1, nc.permittedSubtrees.size)
        val (ips, names) = nc.excludedSubtrees.partition { it.base.tagNo == org.bouncycastle.asn1.x509.GeneralName.iPAddress }
        assertEquals(2, ips.size)
        val ipLengths = ips.map { (it.base.name as org.bouncycastle.asn1.ASN1OctetString).octets.size }.toSet()
        assertEquals(setOf(8, 32), ipLengths, "Wykluczenia IP muszą mieć dokładnie 8 bajtów (IPv4/0) i 32 bajty (IPv6/0)")
        // Pozostałe wykluczenia to nazwy DNS poczty i kont filtrowanych stron (poczta.<strona>, konto.<strona>…).
        val dns = names.map {
            assertEquals(org.bouncycastle.asn1.x509.GeneralName.dNSName, it.base.tagNo)
            it.base.name.toString()
        }.toSet()
        assertTrue(dns.any { it.startsWith("poczta.") }, "brak wykluczenia poczty: $dns")
    }
}

class SensitiveHostsTest {
    @Test
    fun `poczta i logowanie rozpoznane, zwykle strony nie`() {
        listOf("poczta.wp.pl", "poczta.o2.pl", "konto.onet.pl", "profil.wp.pl", "login.interia.pl", "1login.wp.pl",
            "mail.google.com", "outlook.live.com", "login.live.com", "accounts.example.com", "m.poczta.onet.pl")
            .forEach { assertTrue(SensitiveHosts.isAccountOrMail(it), it) }
        listOf("www.wp.pl", "wiadomosci.onet.pl", "sport.interia.pl", "www.gazeta.pl", "v.wpimg.pl", "kontakt.wp.pl", "profilaktyka.pl")
            .forEach { assertFalse(SensitiveHosts.isAccountOrMail(it), it) }
        val ex = SensitiveHosts.constraintExclusions(listOf("wp.pl"))
        assertTrue("poczta.wp.pl" in ex && "mail.google.com" in ex)
    }
}
