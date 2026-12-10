package io.github.jack4b.shield.desktop

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Files
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.Collections
import java.util.zip.GZIPOutputStream
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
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
 * Filtrowanie HTTPS od początku do końca, z prawdziwym TLS po obu stronach i bez internetu:
 * przeglądarka (ufa tylko certyfikatowi Tarczy) → Tarcza → „serwer wp.pl” (certyfikat od testowego urzędu).
 */
class WebShieldTest {
    private val dir: File = Files.createTempDirectory("tarcza-web").toFile()
    private val upstreamCa = LocalCa(File(dir, "upstream-ca")).apply { generate(setOf("wp.pl")) }
    private val seenEncodings = Collections.synchronizedList(mutableListOf<String>())
    private val upstream: SSLServerSocket = (upstreamCa.serverContext("www.wp.pl").serverSocketFactory.createServerSocket(0) as SSLServerSocket)
    private val shields = mutableListOf<WebShield>()

    init {
        thread(isDaemon = true) {
            while (!upstream.isClosed) {
                val c = runCatching { upstream.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { serveFake(c) }; runCatching { c.close() } }
            }
        }
    }

    /** Udaje wp.pl: strona gzip + chunked, skrypt, „reklama”. */
    private fun serveFake(c: Socket) {
        val i = BufferedInputStream(c.getInputStream())
        val o = c.getOutputStream()
        while (true) {
            val req = Http.readHead(i) ?: return
            seenEncodings += req.header("accept-encoding").orEmpty()
            when (req.target) {
                "/" -> {
                    val html = "<!doctype html><html><head><title>Wirtualna Polska — zażółć</title></head><body><div class=\"wp-ad\">REKLAMA</div><p>Treść</p></body></html>"
                    val gz = ByteArrayOutputStream().also { b -> GZIPOutputStream(b).use { it.write(html.toByteArray()) } }.toByteArray()
                    o.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Encoding: gzip\r\nTransfer-Encoding: chunked\r\n\r\n".toByteArray())
                    val half = gz.size / 2
                    listOf(gz.copyOfRange(0, half), gz.copyOfRange(half, gz.size)).forEach { part ->
                        o.write("${Integer.toHexString(part.size)}\r\n".toByteArray()); o.write(part); o.write("\r\n".toByteArray())
                    }
                    o.write("0\r\n\r\n".toByteArray())
                }
                "/app.js" -> o.write("HTTP/1.1 200 OK\r\nContent-Type: application/javascript\r\nContent-Length: 14\r\n\r\nconsole.log(1)".toByteArray())
                else -> o.write("HTTP/1.1 200 OK\r\nContent-Length: 14\r\n\r\nREKLAMA-WYSZLA".toByteArray())
            }
            o.flush()
        }
    }

    private fun trusting(cert: X509Certificate): SSLContext {
        val ks = KeyStore.getInstance("PKCS12").apply { load(null, null); setCertificateEntry("ca", cert) }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }
        return SSLContext.getInstance("TLS").apply { init(null, tmf.trustManagers, null) }
    }

    private fun shield(trustUpstream: Boolean): WebShield {
        val d = File(dir, "shield-${shields.size}")
        val store = Store(File(d, "tarcza.json"))
        val blocker = Blocker(store, File(d, "lists"), port = 0)
        val w = WebShield(
            store, blocker, File(d, "web"),
            upstreamTls = { if (trustUpstream) trusting(upstreamCa.cert!!) else SSLContext.getDefault() },
            resolve = { _, _ -> InetSocketAddress("127.0.0.1", upstream.localPort) },
        )
        w.setSites(setOf("wp.pl"))
        store.setSs("web", "lists", setOf("majkiit_abp"))
        blocker.listFile("majkiit_abp").apply { parentFile.mkdirs() }.writeText("wp.pl##.wp-ad\n||www.wp.pl/ads/\n##.inne-reklamy\n")
        w.rebuild()
        w.ca.generate(w.sites())
        assertTrue(w.start(), w.state.value.error ?: "")
        shields += w
        return w
    }

    /** Połączenie „przeglądarki” przez Tarczę: CONNECT + TLS z zaufaniem tylko do certyfikatu Tarczy. */
    private fun browser(w: WebShield, host: String = "www.wp.pl"): SSLSocket {
        val s = Socket()
        s.connect(InetSocketAddress("127.0.0.1", w.state.value.port), 3_000)
        s.soTimeout = 10_000
        s.getOutputStream().write("CONNECT $host:443 HTTP/1.1\r\nHost: $host:443\r\n\r\n".toByteArray())
        val head = Http.readResponseHead(BufferedInputStream(s.getInputStream()))
        assertEquals(200, head?.status)
        val tls = trusting(w.ca.cert!!).socketFactory.createSocket(s, host, 443, true) as SSLSocket
        tls.sslParameters = tls.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS"; serverNames = listOf(SNIHostName(host)) }
        tls.startHandshake()
        return tls
    }

    private fun get(tls: SSLSocket, path: String, dest: String, extra: String = ""): Pair<Http.Head, ByteArray> {
        tls.outputStream.write("GET $path HTTP/1.1\r\nHost: www.wp.pl\r\nSec-Fetch-Dest: $dest\r\nAccept-Encoding: gzip, deflate, br, zstd\r\n$extra\r\n".toByteArray())
        tls.outputStream.flush()
        val inp = inputs.getOrPut(tls) { BufferedInputStream(tls.inputStream) }
        val h = assertNotNull(Http.readResponseHead(inp))
        return h to assertNotNull(Http.readBody(inp, h, "GET"))
    }

    private val inputs = HashMap<SSLSocket, BufferedInputStream>()

    @AfterTest
    fun close() {
        shields.forEach { it.stop() }
        runCatching { upstream.close() }
    }

    @Test
    fun `strona oczyszczona, arkusz, blokada reklamy, zwykly plik`() {
        val w = shield(trustUpstream = true)
        val tls = browser(w)
        val (h, body) = get(tls, "/", "document")
        val html = body.toString(Charsets.UTF_8)
        assertEquals(200, h.status)
        assertTrue("<head><link rel=\"stylesheet\" href=\"/__tarcza__/c.css?v=" in html, html)
        assertTrue("zażółć" in html, "rozpakowany gzip, UTF-8 nienaruszony")
        assertEquals(null, h.header("content-encoding"))
        assertEquals(body.size.toString(), h.header("content-length"))
        assertTrue(seenEncodings.all { it == "gzip, deflate" }, "bez brotli/zstd do serwera: $seenEncodings")

        val (cssH, css) = get(tls, html.substringAfter("href=\"").substringBefore('"'), "style")
        val cssBytes = if (cssH.header("content-encoding") == "gzip") java.util.zip.GZIPInputStream(css.inputStream()).use { it.readBytes() } else css
        val cssText = cssBytes.toString(Charsets.UTF_8)
        assertTrue(".wp-ad{display:none!important}" in cssText, cssText)
        assertTrue(".inne-reklamy{" in cssText, cssText)

        val (ad, adBody) = get(tls, "/ads/x.js", "script", "Referer: https://www.wp.pl/\r\n")
        assertEquals(403, ad.status, "reklama zablokowana")
        assertFalse(adBody.toString(Charsets.UTF_8).contains("REKLAMA"))
        assertEquals(1, w.state.value.blockedToday)

        val (js, jsBody) = get(tls, "/app.js", "script", "Referer: https://www.wp.pl/\r\n")
        assertEquals(200, js.status)
        assertEquals("console.log(1)", jsBody.toString(Charsets.UTF_8), "zwykły plik bez zmian, to samo połączenie (keep-alive)")
        tls.close()

        assertTrue(w.selfTest().isSuccess, w.selfTest().exceptionOrNull()?.message ?: "")
    }

    @Test
    fun `nieprawidlowy certyfikat serwera - strona bledu, nigdy przepuszczenie`() {
        val w = shield(trustUpstream = false)
        val tls = browser(w)
        tls.outputStream.write("GET / HTTP/1.1\r\nHost: www.wp.pl\r\nSec-Fetch-Dest: document\r\n\r\n".toByteArray())
        val inp = BufferedInputStream(tls.inputStream)
        val h = assertNotNull(Http.readResponseHead(inp))
        assertEquals(502, h.status)
        val body = assertNotNull(Http.readBody(inp, h, "GET")).toString(Charsets.UTF_8)
        assertTrue("Tarcza zatrzymała połączenie" in body)
        assertFalse("Treść" in body)
    }

    @Test
    fun `certyfikat Tarczy nie obejmuje stron spoza listy, PAC kieruje tylko liste`() {
        val w = shield(trustUpstream = true)
        // Ograniczenie nazw: Java (jak Windows/przeglądarki) odrzuci certyfikat dla domeny spoza listy.
        val bank = w.ca.serverContext("www.mbank.pl")
        val server = bank.serverSocketFactory.createServerSocket(0)
        thread(isDaemon = true) { runCatching { (server.accept() as SSLSocket).startHandshake() } }
        val client = trusting(w.ca.cert!!).socketFactory.createSocket("127.0.0.1", server.localPort) as SSLSocket
        client.sslParameters = client.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS"; serverNames = listOf(SNIHostName("www.mbank.pl")) }
        val rejected = runCatching { client.startHandshake() }.isFailure
        server.close()
        assertTrue(rejected, "certyfikat dla mbank.pl podpisany urzędem Tarczy musi być odrzucony (Name Constraints)")

        val s = Socket("127.0.0.1", w.state.value.port)
        s.getOutputStream().write("GET /proxy.pac HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".toByteArray())
        val inp = BufferedInputStream(s.getInputStream())
        val h = assertNotNull(Http.readResponseHead(inp))
        val pac = assertNotNull(Http.readBody(inp, h, "GET")).toString(Charsets.UTF_8)
        assertTrue("dnsDomainIs(h, \".wp.pl\")" in pac)
        assertTrue("PROXY 127.0.0.1:${w.state.value.port}; DIRECT" in pac, "gdy Tarcza nie działa — bezpośrednio")
        assertTrue(pac.trimEnd().endsWith("return \"DIRECT\";\n}") || "return \"DIRECT\";" in pac)
        assertFalse("mbank" in pac)
    }

    @Test
    fun `keep-alive wielokrotne zadania bez utraty bajtow, brotli dla zasobow statycznych, czyste zaslepki i limit CSS`() {
        val w = shield(trustUpstream = true)
        val tls = browser(w)
        seenEncodings.clear()

        // 10 kolejnych żądań na jednym połączeniu keep-alive (weryfikuje brak nowego BufferedInputStream w pętli!)
        repeat(10) {
            val (jsH, jsB) = get(tls, "/app.js", "script", "Referer: https://www.wp.pl/\r\n")
            assertEquals(200, jsH.status)
            assertEquals("console.log(1)", jsB.toString(Charsets.UTF_8))
        }
        // Zasoby statyczne zachowują br/zstd z przeglądarki (tylko HTML wymaga gzip/deflate)
        assertTrue(seenEncodings.any { "br" in it }, "Zasoby statyczne powinny zachować Accept-Encoding z brotli: $seenEncodings")

        // Zablokowane iframe i obrazek dostają czyste zaślepki 200 OK zamiast 403
        val (ifH, ifB) = get(tls, "/ads/frame.html", "iframe", "Referer: https://www.wp.pl/\r\n")
        assertEquals(200, ifH.status)
        assertTrue("tarcza-blocked" in ifB.toString(Charsets.UTF_8))
        val (imgH, imgB) = get(tls, "/ads/banner.png", "image", "Referer: https://www.wp.pl/\r\n")
        assertEquals(200, imgH.status)
        assertEquals("image/gif", imgH.header("content-type"))
        assertEquals("GIF89a", imgB.copyOfRange(0, 6).toString(Charsets.US_ASCII))
        // Zablokowany PING zwraca 204 No Content z cache (zero błędów/pętli w Chrome), a zablokowany skrypt 403 z cache
        val (pingH, pingB) = get(tls, "/ads/ping", "empty", "Referer: https://www.wp.pl/\r\n")
        assertEquals(403, pingH.status)
        assertTrue(pingH.header("cache-control")?.contains("max-age=") == true)
        assertEquals(0, pingB.size)

        // Ramka iframe (SUBDOCUMENT) dostaje wyłącznie lekkie reguły domenowe (/__tarcza__/s.css), BEZ ogólnych selektorów i bez e.js!
        val (subH, subB) = get(tls, "/", "iframe", "Referer: https://www.wp.pl/\r\n")
        assertEquals(200, subH.status)
        val subHtml = subB.toString(Charsets.UTF_8)
        assertTrue("/__tarcza__/s.css?v=" in subHtml, subHtml)
        assertFalse("/__tarcza__/c.css" in subHtml, "Iframe nie może ładować pełnego c.css z ogólnymi selektorami")
        assertFalse("/__tarcza__/e.js" in subHtml, "Iframe nie może ładować Extended CSS JS")
        val subCssHref = subHtml.substringAfter("href=\"").substringBefore('"')
        val (_, subCssBytes) = get(tls, subCssHref, "style")
        val subCssText = subCssBytes.toString(Charsets.UTF_8)
        assertTrue(".wp-ad{display:none!important}" in subCssText, subCssText)
        assertFalse(".inne-reklamy" in subCssText, "s.css dla iframe musi pomijać ogólne selektory CSS")
        tls.close()

        // Limit ogólnych selektorów CSS (1 200) chroni Chrome przed dziesiątkami tys. reguł EasyList, zachowując 100% domenowych
        val hugeList = buildString {
            for (i in 1..6_000) append("##.huge-generic-").append(i).append('\n')
            append("wp.pl##.wp-specific-keep\n")
        }
        val d = File(dir, "shield-cap")
        val store = Store(File(d, "tarcza.json"))
        val blocker = Blocker(store, File(d, "lists"), port = 0)
        val wCap = WebShield(store, blocker, File(d, "web"))
        store.setSs("web", "lists", setOf("majkiit_abp"))
        blocker.listFile("majkiit_abp").apply { parentFile.mkdirs() }.writeText(hugeList)
        wCap.rebuild()
        assertTrue(wCap.state.value.cosmeticRules <= 1_205, "Ogólne selektory powinny być ograniczone budżetem 1200 (+ domenowe), było: ${wCap.state.value.cosmeticRules}")
    }

    @Test
    fun `anty-adblock na Windows wstrzykuje a js, podstawia surogat redirect i omija iframe`() {
        val d = File(dir, "shield-anti")
        val store = Store(File(d, "tarcza.json"))
        val blocker = Blocker(store, File(d, "lists"), port = 0)
        store.setSs("web", "lists", setOf("majkiit_abp"))
        store.setBool("web", "anti_adblock_lists_v1", true)
        store.setBool("web", "anti_adblock_lists_v2", true)
        blocker.listFile("majkiit_abp").apply { parentFile.mkdirs() }.writeText(
            """
            wp.pl##.wp-ad
            wp.pl##+js(set, window.canRunAds, true)
            wp.pl#%#//scriptlet('prevent-bab')
            ||www.wp.pl/ads/bait.js${'$'}script,redirect=noopjs
            """.trimIndent(),
        )
        val w = WebShield(
            store,
            blocker,
            File(d, "web"),
            upstreamTls = { trusting(upstreamCa.cert!!) },
            resolve = { _, _ -> InetSocketAddress("127.0.0.1", upstream.localPort) },
        )
        w.setSites(setOf("wp.pl"))
        w.ca.generate(w.sites())
        w.rebuild()
        assertTrue(w.start(), w.state.value.error ?: "")
        shields += w
        val tls = browser(w)
        // 1. Główny dokument ma synchroniczny /__tarcza__/a.js (bez defer), a ramka iframe nie ma a.js
        val (docH, docB) = get(tls, "/", "document")
        assertEquals(200, docH.status)
        val docBytes = if (docH.header("content-encoding") == "gzip") java.util.zip.GZIPInputStream(docB.inputStream()).use { it.readBytes() } else docB
        val docHtml = docBytes.toString(Charsets.UTF_8)
        assertTrue("<script src=\"/__tarcza__/a.js?v=" in docHtml, docHtml)
        val aHref = docHtml.substringAfter("src=\"/__tarcza__/a.js").substringBefore('"').let { "/__tarcza__/a.js$it" }
        val (aH, aB) = get(tls, aHref, "script")
        assertEquals(200, aH.status)
        val aBytes = if (aH.header("content-encoding") == "gzip") java.util.zip.GZIPInputStream(aB.inputStream()).use { it.readBytes() } else aB
        val aJs = aBytes.toString(Charsets.UTF_8)
        assertTrue("set-constant" in aJs && "prevent-bab" in aJs && "BAIT_RE" in aJs, aJs)

        val (subH, subB) = get(tls, "/", "iframe", "Referer: https://www.wp.pl/\r\n")
        assertEquals(200, subH.status)
        val subBytes = if (subH.header("content-encoding") == "gzip") java.util.zip.GZIPInputStream(subB.inputStream()).use { it.readBytes() } else subB
        assertFalse("/__tarcza__/a.js" in subBytes.toString(Charsets.UTF_8), "Iframe nie może ładować a.js")

        // 2. $redirect=noopjs zwraca 200 OK z JS zamiast 403
        val (surH, surB) = get(tls, "/ads/bait.js", "script", "Referer: https://www.wp.pl/\r\n")
        assertEquals(200, surH.status)
        assertTrue(surH.header("content-type")?.contains("javascript") == true)
        assertTrue("=>" in surB.toString(Charsets.UTF_8))
        tls.close()
    }

    @Test
    fun `Windows 3 4 0 - ClearURLs w locie, 1-tap bypassSites bez nowego CA, userRules i wbudowane reguly Wykop`() {
        val d = File(dir, "shield-340")
        val store = Store(File(d, "tarcza.json"))
        val blocker = Blocker(store, File(d, "lists"), port = 0)
        store.setSs("web", "lists", emptySet())
        store.setBool("web", "anti_adblock_lists_v1", true)
        store.setBool("web", "anti_adblock_lists_v2", true)
        val w = WebShield(
            store,
            blocker,
            File(d, "web"),
            upstreamTls = { trusting(upstreamCa.cert!!) },
            resolve = { _, _ -> InetSocketAddress("127.0.0.1", upstream.localPort) },
        )
        w.setSites(setOf("wp.pl", "wykop.pl"))
        w.ca.generate(w.sites())
        w.setUserRules(setOf("wp.pl##.moje-ukrycie"))
        assertTrue(w.start(), w.state.value.error ?: "")
        shields += w

        // 1. 1-tap bypassSites wyłącza filtrowanie subdomeny/domeny bez generowania nowego CA
        assertTrue(w.isFiltered("www.wp.pl"))
        w.setBypassSites(setOf("login.wp.pl"))
        assertFalse(w.isFiltered("login.wp.pl"))
        assertTrue(w.isFiltered("www.wp.pl"))

        // 2. ClearURLs w locie na żądaniu GET usuwa fbclid / utm_source (zostaje czyste "/") i zwiększa licznik paramsCleanedToday
        val tls = browser(w)
        val (h, b) = get(tls, "/?fbclid=TRACK123&utm_source=fb", "document")
        assertEquals(200, h.status)
        val bodyBytes = if (h.header("content-encoding") == "gzip") java.util.zip.GZIPInputStream(b.inputStream()).use { it.readBytes() } else b
        val html = bodyBytes.toString(Charsets.UTF_8)
        assertTrue("zażółć" in html, "Po wycięciu parametrów śledzących ścieżka powinna trafić na '/': $html")
        assertTrue(w.state.value.paramsCleanedToday >= 2L, "ClearURLs powinien zliczyć wycięte parametry")

        // 3. Własna reguła userRules jest wstrzykiwana w /__tarcza__/c.css
        val cssHref = html.substringAfter("href=\"").substringBefore('"')
        val (cssH, cssB) = get(tls, cssHref, "style")
        val cssBytes = if (cssH.header("content-encoding") == "gzip") java.util.zip.GZIPInputStream(cssB.inputStream()).use { it.readBytes() } else cssB
        val cssText = cssBytes.toString(Charsets.UTF_8)
        assertTrue(".moje-ukrycie{display:none!important}" in cssText, cssText)
        tls.close()

        // 4. pl_annoy jest domyślnie włączone w katalogu
        assertTrue(WebShield.CATALOG.first { it.id == "pl_annoy" }.defaultOn)
    }
}
