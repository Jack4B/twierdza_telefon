package io.github.jack4b.shield.engine.web

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Files
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.DeflaterOutputStream
import java.util.zip.GZIPOutputStream
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Pełny zestaw testów integracyjnych End-to-End dla [LocalHttpsProxy] (prawdziwy TLS po obu stronach,
 * bez dostępu do internetu):
 * - gzip + chunked + UTF-8 + wstrzyknięcie CSS + blokada reklam 1st-party + keep-alive,
 * - ClearURLs w locie (wycinanie fbclid / utm_* przed wysłaniem do serwera),
 * - Anty-Phishing HTML (blokada fałszywego formularza BLIK),
 * - Rygorystyczna weryfikacja certyfikatu serwera (502 przy złym certyfikacie, NIGDY ciche obejście),
 * - Ochrona tokenem authToken przed nieautoryzowanymi lokalnymi połączeniami,
 * - Automatyczny wyłącznik awaryjny (Circuit Breaker) dla aplikacji z Certificate Pinning,
 * - Edge-case'y HTTP/1.1: HEAD, 204, 304, POST z body, deflate, binaria, WebSocket 101,
 * - Test obciążeniowy: 20 równoległych połączeń TLS z wieloma żądaniami keep-alive.
 */
class LocalHttpsProxyTest {
    private val dir: File = Files.createTempDirectory("tarcza-https-proxy").toFile()
    private val upstreamCa = LocalCa(File(dir, "upstream-ca")).apply {
        generate(emptySet(), CaMode.BROAD)
    }
    private val seenTargets = Collections.synchronizedList(mutableListOf<String>())
    private val seenPostBodies = Collections.synchronizedList(mutableListOf<String>())
    private val seenEncodings = Collections.synchronizedList(mutableListOf<String>())

    private val upstreamWp: SSLServerSocket =
        upstreamCa.serverContext("www.wp.pl").serverSocketFactory.createServerSocket(0) as SSLServerSocket
    private val upstreamPhish: SSLServerSocket =
        upstreamCa.serverContext("inpost-odbior24.example.org").serverSocketFactory.createServerSocket(0) as SSLServerSocket

    private val proxies = mutableListOf<LocalHttpsProxy>()

    init {
        startFakeServer(upstreamWp, phishing = false)
        startFakeServer(upstreamPhish, phishing = true)
    }

    private fun startFakeServer(server: SSLServerSocket, phishing: Boolean) {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val c = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    runCatching { serveFake(c, phishing) }
                    runCatching { c.close() }
                }
            }
        }
    }

    private fun serveFake(c: Socket, phishing: Boolean) {
        val i = BufferedInputStream(c.getInputStream())
        val o = c.getOutputStream()
        while (true) {
            val req = HttpCodec.readHead(i) ?: return
            seenTargets += req.target
            seenEncodings += req.header("accept-encoding").orEmpty()
            val reqBody = if (req.method == "POST") {
                val len = req.header("content-length")?.toIntOrNull() ?: 0
                ByteArray(len).also { buf ->
                    var off = 0
                    while (off < len) {
                        val r = i.read(buf, off, len - off)
                        if (r < 0) break
                        off += r
                    }
                }.toString(Charsets.UTF_8).also { seenPostBodies += it }
            } else {
                ""
            }

            if (phishing) {
                val html = """<!doctype html><html><head><title>InPost Paczkomat</title></head><body>
                    <form method="post"><label>Wpisz 6-cyfrowy kod BLIK:</label>
                    <input type="tel" name="blik_code" maxlength="6"></form></body></html>"""
                HttpCodec.writeSimple(o, 200, "OK", html, "text/html; charset=utf-8", keepAlive = true)
                continue
            }

            when {
                req.method == "HEAD" -> {
                    o.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: 9999\r\nConnection: keep-alive\r\n\r\n".toByteArray())
                }
                req.target.startsWith("/artykul") -> {
                    val html = "<!doctype html><html><head><title>Artykuł — zażółć</title></head><body><div class=\"wp-ad\">REKLAMA</div><p>OK:${req.target}</p></body></html>"
                    val gz = ByteArrayOutputStream().also { b -> GZIPOutputStream(b).use { it.write(html.toByteArray()) } }.toByteArray()
                    o.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Encoding: gzip\r\nTransfer-Encoding: chunked\r\n\r\n".toByteArray())
                    val half = gz.size / 2
                    listOf(gz.copyOfRange(0, half), gz.copyOfRange(half, gz.size)).forEach { part ->
                        o.write("${Integer.toHexString(part.size)}\r\n".toByteArray())
                        o.write(part)
                        o.write("\r\n".toByteArray())
                    }
                    o.write("0\r\n\r\n".toByteArray())
                }
                req.target == "/deflate" -> {
                    val html = "<html><head></head><body><p>Deflate OK</p></body></html>"
                    val df = ByteArrayOutputStream().also { b -> DeflaterOutputStream(b).use { it.write(html.toByteArray()) } }.toByteArray()
                    o.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Encoding: deflate\r\nContent-Length: ${df.size}\r\n\r\n".toByteArray())
                    o.write(df)
                }
                req.target == "/no-content" -> {
                    o.write("HTTP/1.1 204 No Content\r\nConnection: keep-alive\r\n\r\n".toByteArray())
                }
                req.target == "/not-modified" -> {
                    o.write("HTTP/1.1 304 Not Modified\r\nConnection: keep-alive\r\n\r\n".toByteArray())
                }
                req.target == "/echo-post" -> {
                    HttpCodec.writeSimple(o, 200, "OK", "ECHO:$reqBody", "text/plain; charset=utf-8", keepAlive = true)
                }
                req.target == "/binary.bin" -> {
                    val payload = ByteArray(4096) { (it * 31).toByte() }
                    o.write("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: ${payload.size}\r\n\r\n".toByteArray())
                    o.write(payload)
                }
                req.target == "/ws" -> {
                    o.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n\r\n".toByteArray())
                    o.flush()
                    val buf = ByteArray(1024)
                    val r = i.read(buf)
                    if (r > 0) {
                        o.write("WS-ECHO:".toByteArray() + buf.copyOf(r))
                        o.flush()
                    }
                    return
                }
                req.target == "/csp-strict" -> {
                    val html = "<html><head></head><body><div class=\"wp-ad\">AD</div></body></html>".toByteArray()
                    o.write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                            "Content-Security-Policy: default-src https://v.wpimg.pl; style-src https://v.wpimg.pl; script-src 'none'\r\n" +
                            "Content-Length: ${html.size}\r\n\r\n").toByteArray(),
                    )
                    o.write(html)
                }
                req.target.startsWith("/alt-svc-and-etag") -> {
                    val hasCond = req.header("if-none-match") != null || req.header("if-modified-since") != null
                    val html = "<html><head></head><body>COND=$hasCond;TARGET=${req.target}</body></html>".toByteArray()
                    o.write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                            "Alt-Svc: h3=\":443\"; ma=86400\r\n" +
                            "ETag: \"v123\"\r\n" +
                            "Last-Modified: Mon, 07 Dec 2026 00:00:00 GMT\r\n" +
                            "Content-Length: ${html.size}\r\n\r\n").toByteArray(),
                    )
                    o.write(html)
                }
                req.target == "/redirect-track" -> {
                    o.write(
                        ("HTTP/1.1 302 Found\r\n" +
                            "Alt-Svc: h3=\":443\"\r\n" +
                            "Location: https://www.onet.pl/artykul?id=99&srcc=fakt&fbclid=XYZ\r\n" +
                            "Content-Length: 0\r\n\r\n").toByteArray(),
                    )
                }
                req.target == "/anti-adblock" -> {
                    val html = ("<!doctype html><html><head><title>Art</title></head><body>" +
                        "<script>function showAdblockWall(){alert('wykryto');}</script>" +
                        "<script>window.ok=1;</script><p>Tresc</p></body></html>").toByteArray()
                    o.write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                            "Content-Length: ${html.size}\r\n\r\n").toByteArray(),
                    )
                    o.write(html)
                }
                req.target == "/app.js" -> {
                    HttpCodec.writeSimple(o, 200, "OK", "console.log(1)", "application/javascript", keepAlive = true)
                }
                else -> {
                    HttpCodec.writeSimple(o, 200, "OK", "REKLAMA-PRZESZLA", "application/javascript", keepAlive = true)
                }
            }
            o.flush()
        }
    }

    private fun trustContext(cert: X509Certificate): SSLContext {
        val ks = KeyStore.getInstance("PKCS12").apply { load(null, null); setCertificateEntry("ca", cert) }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }
        return SSLContext.getInstance("TLS").apply { init(null, tmf.trustManagers, null) }
    }

    private fun startProxy(
        mode: CaMode = CaMode.PORTALS,
        trustUpstream: Boolean = true,
        sites: Set<String> = setOf("wp.pl"),
    ): Pair<LocalCa, LocalHttpsProxy> {
        val ca = LocalCa(File(dir, "ca-${proxies.size}")).apply { generate(sites, mode) }
        val filter = WebFilter.Builder()
            .addList("wp.pl##.wp-ad\n||www.wp.pl/ads/\n##.cookie-banner\n")
            .build()
        val proxy = LocalHttpsProxy(
            ca = ca,
            initialFilter = filter,
            protectSocket = { true },
            upstreamTls = { if (trustUpstream) trustContext(upstreamCa.cert!!) else SSLContext.getDefault() },
            resolveUpstream = { host, _, _ ->
                val targetPort = if (host.contains("inpost")) upstreamPhish.localPort else upstreamWp.localPort
                InetSocketAddress("127.0.0.1", targetPort)
            },
        )
        assertTrue(proxy.start() > 0)
        proxies += proxy
        return ca to proxy
    }

    private fun openTlsClient(ca: LocalCa, proxy: LocalHttpsProxy, host: String, pkg: String = "com.android.chrome"): Pair<SSLSocket, BufferedInputStream> {
        val raw = Socket()
        raw.connect(InetSocketAddress("127.0.0.1", proxy.port), 3_000)
        raw.soTimeout = 10_000
        raw.getOutputStream().write(LocalHttpsProxy.buildPreamble(proxy.authToken, host, "127.0.0.1", 443, pkg))
        raw.getOutputStream().flush()
        val tls = trustContext(ca.cert!!).socketFactory.createSocket(raw, host, 443, true) as SSLSocket
        tls.sslParameters = tls.sslParameters.apply {
            endpointIdentificationAlgorithm = "HTTPS"
            serverNames = listOf(SNIHostName(host))
        }
        tls.startHandshake()
        return tls to BufferedInputStream(tls.inputStream)
    }

    private fun sendGet(
        tls: SSLSocket,
        inp: BufferedInputStream,
        host: String,
        path: String,
        dest: String,
        extra: String = "",
    ): Pair<HttpCodec.Head, ByteArray> {
        tls.outputStream.write(
            "GET $path HTTP/1.1\r\nHost: $host\r\nSec-Fetch-Dest: $dest\r\nAccept-Encoding: gzip, deflate, br, zstd\r\n$extra\r\n".toByteArray(),
        )
        tls.outputStream.flush()
        val head = assertNotNull(HttpCodec.readResponseHead(inp))
        val body = assertNotNull(HttpCodec.readBody(inp, head, "GET"))
        return head to body
    }

    @AfterTest
    fun tearDown() {
        proxies.forEach { it.stop() }
        runCatching { upstreamWp.close() }
        runCatching { upstreamPhish.close() }
        dir.deleteRecursively()
    }

    @Test
    fun `pelny przeplyw HTTPS - gzip chunked, kosmetyka CSS, ClearURLs, blokada reklamy 1st-party, keep-alive i selfTest`() {
        val (ca, proxy) = startProxy()
        val (tls, inp) = openTlsClient(ca, proxy, "www.wp.pl")

        // 1. HTML (gzip + chunked) z parametrami śledzącymi ClearURLs (fbclid, utm_source)
        val (h, body) = sendGet(tls, inp, "www.wp.pl", "/artykul?id=7&fbclid=TRACK999&utm_source=fb", "document")
        val html = body.toString(Charsets.UTF_8)
        assertEquals(200, h.status)
        assertTrue("<head><link rel=\"stylesheet\" href=\"/__tarcza__/c.css?v=" in html, html)
        assertTrue("zażółć" in html, "UTF-8 musi zostać nienaruszone po dekompresji gzip")
        assertTrue("OK:/artykul?id=7" in html, "ClearURLs powinno wyciąć fbclid i utm_source przed wysłaniem na serwer: $html")
        assertFalse("fbclid" in html)
        assertFalse("utm_source" in html)
        assertEquals(null, h.header("content-encoding"))
        assertEquals(body.size.toString(), h.header("content-length"))
        assertEquals(2L, proxy.cleanedParams.get())

        // 2. Pobranie arkusza kosmetycznego /__tarcza__/c.css (sendGet wysyła Accept-Encoding: gzip)
        val cssHref = html.substringAfter("href=\"").substringBefore('"')
        val (cssHead, cssBody) = sendGet(tls, inp, "www.wp.pl", cssHref, "style")
        assertEquals(200, cssHead.status)
        val cssBytes = HttpCodec.decodeBody(cssBody, cssHead.header("content-encoding")) ?: cssBody
        val cssText = cssBytes.toString(Charsets.UTF_8)
        assertTrue(".wp-ad{display:none!important}" in cssText, cssText)
        assertTrue(".cookie-banner{display:none!important}" in cssText, cssText)

        // 3. Blokada reklamy first-party na tej samej domenie (DNS tego nie potrafi!)
        val (adHead, adBody) = sendGet(tls, inp, "www.wp.pl", "/ads/banner.js", "script", "Referer: https://www.wp.pl/\r\n")
        assertEquals(403, adHead.status)
        assertFalse("REKLAMA-PRZESZLA" in adBody.toString(Charsets.UTF_8))
        assertEquals(1L, proxy.blockedRequests.get())

        // 4. Zwykły zasób na tym samym połączeniu keep-alive działa bez problemu
        val (jsHead, jsBody) = sendGet(tls, inp, "www.wp.pl", "/app.js", "script", "Referer: https://www.wp.pl/\r\n")
        assertEquals(200, jsHead.status)
        assertEquals("console.log(1)", jsBody.toString(Charsets.UTF_8))
        tls.close()

        // 5. Offline self-test
        assertTrue(proxy.selfTest("www.wp.pl").isSuccess)
    }

    @Test
    fun `anty-phishing HTML blokuje falszywy formularz BLIK na nieznanej domenie`() {
        val (ca, proxy) = startProxy(mode = CaMode.BROAD, sites = emptySet())
        val (tls, inp) = openTlsClient(ca, proxy, "inpost-odbior24.example.org")

        val (h, body) = sendGet(tls, inp, "inpost-odbior24.example.org", "/", "document")
        assertEquals(403, h.status)
        val text = body.toString(Charsets.UTF_8)
        assertTrue("Tarcza zablokowała podejrzaną stronę" in text, text)
        assertFalse("blik_code" in text)
        assertEquals(1L, proxy.phishingBlocked.get())
        tls.close()
    }

    @Test
    fun `nieprawidlowy certyfikat serwera zwraca 502 i nigdy nie przepuszcza ruchu po cichu`() {
        val (ca, proxy) = startProxy(trustUpstream = false)
        val (tls, inp) = openTlsClient(ca, proxy, "www.wp.pl")

        val (h, body) = sendGet(tls, inp, "www.wp.pl", "/artykul", "document")
        assertEquals(502, h.status)
        val text = body.toString(Charsets.UTF_8)
        assertTrue("Tarcza zatrzymała niebezpieczne połączenie" in text)
        assertFalse("Artykuł" in text)
        tls.close()
    }

    @Test
    fun `nieautoryzowane polaczenie bez poprawnego authToken zostaje natychmiast zamkniete`() {
        val (_, proxy) = startProxy()
        Socket("127.0.0.1", proxy.port).use { s ->
            s.soTimeout = 3_000
            s.getOutputStream().write("TARCZA1 zly_token www.wp.pl 127.0.0.1 443 evil.app\n".toByteArray())
            s.getOutputStream().flush()
            assertEquals(-1, s.getInputStream().read(), "Proxy musi natychmiast zamknąć połączenie ze złym tokenem")
        }
    }

    /**
     * Klient bez zaufania do lokalnego CA łączy się tak długo, aż zadziała obejście (maks. 6 rund), jak przeglądarka ponawiająca połączenia.
     * Na JVM ok. 20% odrzuceń widać po stronie serwera jako „Broken pipe” zamiast alertu: klient zamyka gniazdo,
     * zanim serwer skończy wysyłać swoją część handshake'u.
     */
    private fun rejectUntil(proxy: LocalHttpsProxy, pkg: String, hosts: List<String>, done: () -> Boolean) {
        repeat(6) {
            for (host in hosts) {
                Socket("127.0.0.1", proxy.port).use { raw ->
                    raw.soTimeout = 5_000
                    raw.getOutputStream().write(LocalHttpsProxy.buildPreamble(proxy.authToken, host, "127.0.0.1", 443, pkg))
                    raw.getOutputStream().flush()
                    val ssl = SSLContext.getDefault().socketFactory.createSocket(raw, host, 443, true) as SSLSocket
                    assertTrue(runCatching { ssl.startHandshake() }.isFailure, "Klient bez zaufania do lokalnego CA musi odrzucić handshake")
                }
            }
            // Wątek proxy zapisuje wynik chwilę po zamknięciu gniazda
            val deadline = System.currentTimeMillis() + 500
            while (!done() && System.currentTimeMillis() < deadline) Thread.sleep(10)
            if (done()) return
        }
    }

    @Test
    fun `wyłącznik awaryjny (Circuit Breaker) wykrywa odrzucenie certyfikatu przez aplikacje z Certificate Pinning`() {
        val (_, proxy) = startProxy()
        // Symulujemy aplikację, która nie ufa naszemu lokalnemu CA (używa domyślnego TrustManagera systemu!)
        rejectUntil(proxy, "com.pinned.app", listOf("www.wp.pl")) { proxy.isAutoBypassed("com.pinned.app", "www.wp.pl") }
        assertTrue(proxy.isAutoBypassed("com.pinned.app", "www.wp.pl"), "Host musi trafić do auto-bypass po błędzie TLS")
        assertTrue("www.wp.pl" in proxy.autoBypassedHosts())
    }

    @Test
    fun `edge case'y HTTP - HEAD, 204, 304, POST z cialem, deflate, binaria i WebSocket 101`() {
        val (ca, proxy) = startProxy()
        val (tls, inp) = openTlsClient(ca, proxy, "www.wp.pl")

        // HEAD nie wiesza się czekając na Content-Length: 9999
        tls.outputStream.write("HEAD /artykul HTTP/1.1\r\nHost: www.wp.pl\r\n\r\n".toByteArray())
        tls.outputStream.flush()
        val headResp = assertNotNull(HttpCodec.readResponseHead(inp))
        assertEquals(200, headResp.status)
        assertEquals("9999", headResp.header("content-length"))

        // 204 No Content & 304 Not Modified
        val (h204, b204) = sendGet(tls, inp, "www.wp.pl", "/no-content", "empty")
        assertEquals(204, h204.status)
        assertEquals(0, b204.size)

        val (h304, b304) = sendGet(tls, inp, "www.wp.pl", "/not-modified", "script")
        assertEquals(304, h304.status)
        assertEquals(0, b304.size)

        // POST z ciałem
        val payload = "klucz=wartosc&bez_zmian=1"
        tls.outputStream.write(
            "POST /echo-post HTTP/1.1\r\nHost: www.wp.pl\r\nContent-Type: application/x-www-form-urlencoded\r\nContent-Length: ${payload.length}\r\n\r\n$payload".toByteArray(),
        )
        tls.outputStream.flush()
        val postHead = assertNotNull(HttpCodec.readResponseHead(inp))
        val postBody = assertNotNull(HttpCodec.readBody(inp, postHead, "POST")).toString(Charsets.UTF_8)
        assertEquals("ECHO:$payload", postBody)

        // HTML skompresowany deflate
        val (defHead, defBody) = sendGet(tls, inp, "www.wp.pl", "/deflate", "document")
        assertEquals(200, defHead.status)
        assertTrue("Deflate OK" in defBody.toString(Charsets.UTF_8))
        assertTrue("/__tarcza__/c.css" in defBody.toString(Charsets.UTF_8))

        // Plik binarny — nietknięty bajt w bajt
        val (binHead, binBody) = sendGet(tls, inp, "www.wp.pl", "/binary.bin", "other")
        assertEquals(200, binHead.status)
        assertContentEquals(ByteArray(4096) { (it * 31).toByte() }, binBody)
        tls.close()

        // WebSocket 101 Switching Protocols — pełny dwukierunkowy tunel
        val (wsTls, wsIn) = openTlsClient(ca, proxy, "www.wp.pl")
        wsTls.outputStream.write("GET /ws HTTP/1.1\r\nHost: www.wp.pl\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n\r\n".toByteArray())
        wsTls.outputStream.flush()
        val wsHead = assertNotNull(HttpCodec.readResponseHead(wsIn))
        assertEquals(101, wsHead.status)
        wsTls.outputStream.write("PING-123".toByteArray())
        wsTls.outputStream.flush()
        val echoBuf = ByteArray(64)
        val read = wsIn.read(echoBuf)
        assertEquals("WS-ECHO:PING-123", String(echoBuf, 0, read))
        wsTls.close()
    }

    @Test
    fun `test obciazeniowy - 20 rownoleglych klientow TLS bez ERR_CONNECTION_RESET i zawieszen`() {
        val (ca, proxy) = startProxy()
        val threads = 20
        val exec = Executors.newFixedThreadPool(threads)
        val latch = CountDownLatch(threads)
        val okCount = AtomicInteger(0)
        val failures = Collections.synchronizedList(mutableListOf<Throwable>())

        repeat(threads) { idx ->
            exec.execute {
                try {
                    val (tls, inp) = openTlsClient(ca, proxy, "www.wp.pl")
                    tls.use {
                        repeat(3) { reqIdx ->
                            val (h, body) = sendGet(tls, inp, "www.wp.pl", "/artykul?t=$idx&r=$reqIdx&utm_medium=test", "document")
                            assertEquals(200, h.status)
                            assertTrue("/__tarcza__/c.css" in body.toString(Charsets.UTF_8))
                            val (jsH, jsB) = sendGet(tls, inp, "www.wp.pl", "/app.js", "script")
                            assertEquals(200, jsH.status)
                            assertEquals("console.log(1)", jsB.toString(Charsets.UTF_8))
                        }
                    }
                    okCount.incrementAndGet()
                } catch (t: Throwable) {
                    failures += t
                } finally {
                    latch.countDown()
                }
            }
        }
        assertTrue(latch.await(20, TimeUnit.SECONDS), "Test obciążeniowy przekroczył timeout!")
        exec.shutdownNow()
        assertTrue(failures.isEmpty(), "Błędy współbieżności: ${failures.map { it.message }}")
        assertEquals(threads, okCount.get())
    }

    @Test
    fun `gniazdo upstream jest zbindowane przed protectSocket jak wymaga Android VpnService`() {
        val ca = LocalCa(File(dir, "ca-bind")).apply { generate(setOf("wp.pl"), CaMode.PORTALS) }
        val boundStates = Collections.synchronizedList(mutableListOf<Boolean>())
        val proxy = LocalHttpsProxy(
            ca = ca,
            protectSocket = { sock ->
                boundStates += sock.isBound
                sock.isBound // Symulacja Androida: protect(new Socket()) bez bind() zwraca false!
            },
            upstreamTls = { trustContext(upstreamCa.cert!!) },
            resolveUpstream = { _, _, _ -> InetSocketAddress("127.0.0.1", upstreamWp.localPort) },
        )
        assertTrue(proxy.start() > 0)
        proxies += proxy

        val (tls, inp) = openTlsClient(ca, proxy, "www.wp.pl")
        val (h, body) = sendGet(tls, inp, "www.wp.pl", "/app.js", "script")
        assertEquals(200, h.status)
        assertEquals("console.log(1)", body.toString(Charsets.UTF_8))
        tls.close()

        assertTrue(boundStates.isNotEmpty(), "protectSocket musi zostać wywołane")
        assertTrue(boundStates.all { it }, "Każde gniazdo przekazywane do protectSocket() MUSI być zbindowane (mieć fd na Androidzie)")
        assertTrue(proxy.selfTest("www.wp.pl").isSuccess, "selfTest również musi przechodzić ze ścisłym protectSocket(isBound)")
    }

    @Test
    fun `klient oferujacy ALPN h2 i http1_1 jak Chrome i IronFox negocjuje http1_1`() {
        val (ca, proxy) = startProxy()
        Socket("127.0.0.1", proxy.port).use { raw ->
            raw.soTimeout = 10_000
            raw.getOutputStream().write(LocalHttpsProxy.buildPreamble(proxy.authToken, "www.wp.pl", "127.0.0.1", 443, "org.ironfoxoss.ironfox"))
            raw.getOutputStream().flush()
            val tls = trustContext(ca.cert!!).socketFactory.createSocket(raw, "www.wp.pl", 443, true) as SSLSocket
            tls.sslParameters = tls.sslParameters.apply {
                endpointIdentificationAlgorithm = "HTTPS"
                serverNames = listOf(SNIHostName("www.wp.pl"))
                applicationProtocols = arrayOf("h2", "http/1.1")
            }
            tls.startHandshake()
            assertEquals("http/1.1", tls.applicationProtocol, "Serwer musi wynegocjować http/1.1 przy ofercie [h2, http/1.1]")
            val inp = BufferedInputStream(tls.inputStream)
            val (h, body) = sendGet(tls, inp, "www.wp.pl", "/artykul", "document")
            assertEquals(200, h.status)
            assertTrue("/__tarcza__/c.css" in body.toString(Charsets.UTF_8))
        }
    }

    @Test
    fun `blad diagnostyczny z connectUpstream jest raportowany do onDiagnosticError zamiast znikac po cichu`() {
        val ca = LocalCa(File(dir, "ca-diag")).apply { generate(setOf("wp.pl"), CaMode.PORTALS) }
        val errors = Collections.synchronizedList(mutableListOf<Triple<String, String, String>>())
        val proxy = LocalHttpsProxy(
            ca = ca,
            protectSocket = { false },
            upstreamTls = { trustContext(upstreamCa.cert!!) },
            resolveUpstream = { _, _, _ -> InetSocketAddress("127.0.0.1", upstreamWp.localPort) },
            onDiagnosticError = { stage, host, detail -> errors += Triple(stage, host, detail) },
        )
        assertTrue(proxy.start() > 0)
        proxies += proxy

        val (tls, inp) = openTlsClient(ca, proxy, "www.wp.pl")
        tls.outputStream.write("GET /app.js HTTP/1.1\r\nHost: www.wp.pl\r\n\r\n".toByteArray())
        tls.outputStream.flush()
        runCatching { HttpCodec.readResponseHead(inp) }
        tls.close()

        val deadline = System.currentTimeMillis() + 2_000
        while (errors.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertTrue(errors.any { it.first == "upstream_connect" && it.second == "www.wp.pl" && "protectSocket" in it.third }, "Błędy: $errors")
    }

    @Test
    fun `wstrzykniecie arkusza CSS aktualizuje Content-Security-Policy o self w style-src bez oslabiania script-src`() {
        val (ca, proxy) = startProxy()
        val (tls, inp) = openTlsClient(ca, proxy, "www.wp.pl")
        val (h, body) = sendGet(tls, inp, "www.wp.pl", "/csp-strict", "document")
        assertEquals(200, h.status)
        assertTrue("/__tarcza__/c.css" in body.toString(Charsets.UTF_8))
        val csp = assertNotNull(h.header("content-security-policy"))
        assertTrue("style-src 'self' https://v.wpimg.pl" in csp, csp)
        assertTrue("script-src 'none'" in csp, csp)
        tls.close()
    }

    @Test
    fun `arkusz kosmetyczny c_css jest serwowany z kompresja gzip dla przegladarek i bez gzip dla prostych klientow`() {
        val (ca, proxy) = startProxy()
        val (tls, inp) = openTlsClient(ca, proxy, "www.wp.pl")
        tls.outputStream.write(
            "GET /__tarcza__/c.css?v=1 HTTP/1.1\r\nHost: www.wp.pl\r\nAccept-Encoding: gzip, deflate, br\r\n\r\n".toByteArray(),
        )
        tls.outputStream.flush()
        val head = assertNotNull(HttpCodec.readResponseHead(inp))
        assertEquals(200, head.status)
        assertEquals("gzip", head.header("content-encoding"))
        val raw = assertNotNull(HttpCodec.readBody(inp, head, "GET"))
        val decoded = assertNotNull(HttpCodec.decodeBody(raw, "gzip")).toString(Charsets.UTF_8)
        assertTrue(".wp-ad{display:none!important}" in decoded, decoded)
        assertTrue(".cookie-banner{display:none!important}" in decoded, decoded)

        // Klient bez Accept-Encoding: gzip otrzymuje czysty text/css
        tls.outputStream.write("GET /__tarcza__/c.css?v=1 HTTP/1.1\r\nHost: www.wp.pl\r\n\r\n".toByteArray())
        tls.outputStream.flush()
        val plainHead = assertNotNull(HttpCodec.readResponseHead(inp))
        assertEquals(200, plainHead.status)
        assertEquals(null, plainHead.header("content-encoding"))
        val plainBody = assertNotNull(HttpCodec.readBody(inp, plainHead, "GET")).toString(Charsets.UTF_8)
        assertTrue(".wp-ad{display:none!important}" in plainBody, plainBody)
        tls.close()
    }

    @Test
    fun `ponad 12 jednoczesnych polaczen keep-alive nie powoduje kolejkowania ani ERR_TIMED_OUT`() {
        val (ca, proxy) = startProxy()
        val idleKeepAlives = mutableListOf<SSLSocket>()
        try {
            // 12 połączeń otwiera keep-alive i pozostaje bezczynnych (jak przeglądarka Brave/Chrome na onet.pl/wp.pl)
            repeat(12) {
                val (tls, inp) = openTlsClient(ca, proxy, "www.wp.pl")
                val (h, _) = sendGet(tls, inp, "www.wp.pl", "/app.js", "script")
                assertEquals(200, h.status)
                idleKeepAlives += tls
            }
            // Połączenia #13..#16 MUSZĄ przejść natychmiast (< 3 s), a nie wisieć w kolejce za 8 wątkami!
            val t0 = System.nanoTime()
            repeat(4) {
                val (tls, inp) = openTlsClient(ca, proxy, "www.wp.pl")
                val (h, body) = sendGet(tls, inp, "www.wp.pl", "/artykul", "document")
                assertEquals(200, h.status)
                assertTrue("/__tarcza__/c.css" in body.toString(Charsets.UTF_8))
                tls.close()
            }
            val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
            assertTrue(elapsedMs < 3_000, "Połączenia #13–#16 czekały za długo (${elapsedMs} ms) — regresja puli wątków!")
        } finally {
            idleKeepAlives.forEach { runCatching { it.close() } }
        }
    }

    @Test
    fun `wstrzykuje lokalny skrypt Extended CSS e_js oraz zwraca czyste zaslepki dla zablokowanych ramek iframe i obrazow`() {
        val wf = WebFilter.Builder().addList(
            """
            ||wp.pl/ads/
            wp.pl##.wp-ad
            wp.pl##span:has-text(/^REKLAMA$/i):upward(2)
            """.trimIndent(),
        ).build()
        val (ca, proxy) = startProxy()
        proxy.updateFilter(wf)
        val (tls, inp) = openTlsClient(ca, proxy, "www.wp.pl")

        // 1. HTML zawiera zarówno arkusz CSS, jak i lekki skrypt Extended CSS / Element Collapser `/__tarcza__/e.js`
        val (h, body) = sendGet(tls, inp, "www.wp.pl", "/artykul", "document")
        assertEquals(200, h.status)
        val html = (HttpCodec.decodeBody(body, h.header("content-encoding")) ?: body).toString(Charsets.UTF_8)
        assertTrue("/__tarcza__/c.css?v=" in html, html)
        assertTrue("<script defer src=\"/__tarcza__/e.js?v=" in html, html)

        // 2. Skrypt `/__tarcza__/e.js` jest serwowany z gzip i zawiera regułę proceduralną + Element Collapser
        val jsHref = html.substringAfter("defer src=\"").substringBefore('"')
        val (jsHead, jsBody) = sendGet(tls, inp, "www.wp.pl", jsHref, "script")
        assertEquals(200, jsHead.status)
        assertEquals("gzip", jsHead.header("content-encoding"))
        val jsText = assertNotNull(HttpCodec.decodeBody(jsBody, "gzip")).toString(Charsets.UTF_8)
        assertTrue("REKLAMA" in jsText, jsText)
        assertTrue("collapseEmptyParents" in jsText, jsText)

        // 3. Zablokowana ramka iframe dostaje czysty pusty HTML (zero szarego okna błędu 403)
        val (ifHead, ifBody) = sendGet(tls, inp, "www.wp.pl", "/ads/frame.html", "iframe")
        assertEquals(200, ifHead.status)
        assertTrue(ifHead.header("content-type")?.contains("text/html") == true)
        assertTrue("display:none" in ifBody.toString(Charsets.UTF_8))

        // 4. Zablokowany obrazek reklamowy dostaje przezroczysty GIF 1x1 (zero ikony uszkodzonego obrazka)
        val (imgHead, imgBody) = sendGet(tls, inp, "www.wp.pl", "/ads/banner.png", "image")
        assertEquals(200, imgHead.status)
        assertEquals("image/gif", imgHead.header("content-type"))
        assertEquals("GIF89a", imgBody.copyOfRange(0, 6).toString(Charsets.US_ASCII))
        tls.close()
    }

    @Test
    fun `wyłącznik awaryjny automatycznie omija cala przegladarke po odrzuceniu CA na dwoch roznych domenach`() {
        val ca = LocalCa(File(dir, "ca-app-cb")).apply { generate(setOf("wp.pl", "onet.pl", "interia.pl"), CaMode.PORTALS) }
        val proxy = LocalHttpsProxy(ca = ca)
        assertTrue(proxy.start() > 0)
        proxies += proxy

        // Przeglądarka bez zaufania do lokalnego CA próbuje 2 różnych domen (wp.pl i onet.pl)
        rejectUntil(proxy, "org.no.userca.browser", listOf("www.wp.pl", "www.onet.pl")) { proxy.isAutoBypassed("org.no.userca.browser", "www.interia.pl") }
        // 3. nieodwiedzana wcześniej domena (interia.pl) w tej samej przeglądarce jest JUŻ automatycznie omijana!
        assertTrue(proxy.isAutoBypassed("org.no.userca.browser", "www.interia.pl"))
        assertEquals(setOf("org.no.userca.browser"), proxy.autoBypassedApps())
        // Inna przeglądarka (Chrome) nadal jest filtrowana normalnie!
        assertFalse(proxy.isAutoBypassed("com.android.chrome", "www.interia.pl"))
    }

    @Test
    fun `zerwane polaczenia na dwoch domenach nie wylaczaja filtrowania w przegladarce`() {
        val ca = LocalCa(File(dir, "ca-app-rst")).apply { generate(setOf("wp.pl", "onet.pl", "interia.pl"), CaMode.PORTALS) }
        val errors = Collections.synchronizedList(mutableListOf<String>())
        val proxy = LocalHttpsProxy(ca = ca, onDiagnosticError = { stage, _, _ -> errors += stage })
        assertTrue(proxy.start() > 0)
        proxies += proxy

        // Zmiana sieci / anulowane wczytywanie: gniazdo znika w trakcie handshake'u (RST przez SO_LINGER 0)
        for (host in listOf("www.wp.pl", "www.onet.pl")) {
            Socket("127.0.0.1", proxy.port).use { raw ->
                raw.setSoLinger(true, 0)
                raw.getOutputStream().write(LocalHttpsProxy.buildPreamble(proxy.authToken, host, "127.0.0.1", 443, "com.android.chrome"))
                raw.getOutputStream().write(byteArrayOf(0x16, 0x03, 0x01))
                raw.getOutputStream().flush()
                Thread.sleep(100)
            }
        }
        val deadline = System.currentTimeMillis() + 2_000
        while (errors.count { it == "client_tls" } < 2 && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertEquals(2, errors.count { it == "client_tls" })
        Thread.sleep(50)
        assertFalse(proxy.isAutoBypassed("com.android.chrome", "www.wp.pl"))
        assertFalse(proxy.isAutoBypassed("com.android.chrome", "www.interia.pl"))
        assertEquals(emptySet(), proxy.autoBypassedApps())
    }

    @Test
    fun `usuwa Alt-Svc, naglowki 304 HTML, czysci parametry removeparam i przekierowania 302 oraz oznacza zablokowane iframe`() {
        val wf = WebFilter.Builder().addList(
            """
            ||wp.pl/ads/
            wp.pl##.wp-ad
            ||wp.pl^${'$'}removeparam=ref_track
            ||onet.pl^${'$'}removeparam=srcc
            """.trimIndent(),
        ).build()
        val (ca, proxy) = startProxy()
        proxy.updateFilter(wf)
        val (tls, inp) = openTlsClient(ca, proxy, "www.wp.pl", pkg = "org.ironfoxoss.ironfox")

        // 1. HTML: If-None-Match / If-Modified-Since wycięte, Alt-Svc / ETag / Last-Modified usunięte, $removeparam działa
        val (h, body) = sendGet(
            tls,
            inp,
            "www.wp.pl",
            "/alt-svc-and-etag?id=5&ref_track=abc",
            "document",
            "If-None-Match: \"v123\"\r\nIf-Modified-Since: Mon, 07 Dec 2026 00:00:00 GMT\r\n",
        )
        assertEquals(200, h.status)
        assertEquals(null, h.header("alt-svc"), "Alt-Svc musi zostać usunięty, by przeglądarka nie uciekła na QUIC")
        assertEquals(null, h.header("etag"), "ETag musi zostać usunięty dla zmodyfikowanego HTML")
        assertEquals(null, h.header("last-modified"), "Last-Modified musi zostać usunięty dla zmodyfikowanego HTML")
        val html = (HttpCodec.decodeBody(body, h.header("content-encoding")) ?: body).toString(Charsets.UTF_8)
        assertTrue("COND=false" in html, "Proxy musi usunąć If-None-Match/If-Modified-Since dla HTML: $html")
        assertTrue("TARGET=/alt-svc-and-etag?id=5" in html, "\$removeparam powinien usunąć ref_track: $html")
        assertTrue("/__tarcza__/c.css?v=" in html, html)

        // 2. 302 Redirect: Alt-Svc usunięty, a nagłówek Location oczyszczony z fbclid (ClearURLs) i srcc ($removeparam)!
        val (rHead, _) = sendGet(tls, inp, "www.wp.pl", "/redirect-track", "document")
        assertEquals(302, rHead.status)
        assertEquals(null, rHead.header("alt-svc"))
        assertEquals("https://www.onet.pl/artykul?id=99", rHead.header("location"))
        assertEquals(3L, proxy.cleanedParams.get())

        // 3. Zablokowany iframe zawiera deterministyczny znacznik meta tarcza-blocked dla Element Collapsera
        val (ifHead, ifBody) = sendGet(tls, inp, "www.wp.pl", "/ads/banner.html", "iframe")
        assertEquals(200, ifHead.status)
        assertTrue("meta name=\"tarcza-blocked\"" in ifBody.toString(Charsets.UTF_8))

        // 4. Dozwolony iframe (SUBDOCUMENT) dostaje lekki arkusz domenowy s.css (bez ogólnych selektorów c.css i bez e.js) i zachowuje nagłówki cache 304
        val (subHead, subBody) = sendGet(
            tls,
            inp,
            "www.wp.pl",
            "/alt-svc-and-etag?frame=1",
            "iframe",
            "If-None-Match: \"v123\"\r\n",
        )
        assertEquals(200, subHead.status)
        val subHtml = (HttpCodec.decodeBody(subBody, subHead.header("content-encoding")) ?: subBody).toString(Charsets.UTF_8)
        assertTrue("/__tarcza__/s.css?v=" in subHtml, subHtml)
        assertFalse("/__tarcza__/c.css" in subHtml, "Subdocument iframe nie powinien ładować pełnego c.css z ogólnymi selektorami")
        assertFalse("/__tarcza__/e.js" in subHtml, "Subdocument iframe nie powinien uruchamiać własnego MutationObservera e.js")
        assertTrue("COND=true" in subHtml, "Nagłówek If-None-Match dla ramki iframe powinien zostać zachowany: $subHtml")
        tls.close()
    }

    @Test
    fun `anty-adblock wstrzykuje synchroniczny a js, wycina wrogie inline skrypty i podstawia surogaty redirect`() {
        val filter = WebFilter.Builder()
            .addList(
                """
                www.wp.pl##.wp-ad
                www.wp.pl##+js(set, window.canRunAds, true)
                www.wp.pl#%#//scriptlet('prevent-bab')
                www.wp.pl##^script:has-text(showAdblockWall)
                ||www.wp.pl/ads/adsbygoogle.js${'$'}script,redirect=googlesyndication_adsbygoogle.js
                """.trimIndent(),
            )
            .build()

        val (ca, proxy) = startProxy()
        proxy.updateFilter(filter)
        val (tls, inp) = openTlsClient(ca, proxy, "www.wp.pl")

        // 1. HTML dostaje synchroniczny <script src="/__tarcza__/a.js?v=..."> (BEZ defer) i wycięty inline skrypt anty-adblock!
        val (head, rawBody) = sendGet(tls, inp, "www.wp.pl", "/anti-adblock", "document")
        assertEquals(200, head.status)
        val html = (HttpCodec.decodeBody(rawBody, head.header("content-encoding")) ?: rawBody).toString(Charsets.UTF_8)
        assertTrue("<script src=\"/__tarcza__/a.js?v=" in html, html)
        assertFalse("showAdblockWall" in html, "Inline skrypt anty-adblockowy powinien zostać wycięty w proxy: $html")
        assertTrue("window.ok=1;" in html, "Zwykły skrypt strony musi pozostać nienaruszony: $html")

        // 2. Pobranie /__tarcza__/a.js zawiera Stealth Anti-Bait Shim oraz skompilowane skryptlety
        val aHref = html.substringAfter("src=\"/__tarcza__/a.js").substringBefore('"').let { "/__tarcza__/a.js$it" }
        val (aHead, aRaw) = sendGet(tls, inp, "www.wp.pl", aHref, "script")
        assertEquals(200, aHead.status)
        val aJs = (HttpCodec.decodeBody(aRaw, aHead.header("content-encoding")) ?: aRaw).toString(Charsets.UTF_8)
        assertTrue("BAIT_RE" in aJs, aJs)
        assertTrue("set-constant" in aJs, aJs)
        assertTrue("prevent-bab" in aJs, aJs)

        // 3. Żądanie pasujące do `$redirect=googlesyndication_adsbygoogle.js` zwraca 200 OK z atrapą zamiast 403!
        val (surHead, surBody) = sendGet(tls, inp, "www.wp.pl", "/ads/adsbygoogle.js", "script")
        assertEquals(200, surHead.status)
        assertTrue(surHead.header("content-type")?.contains("javascript") == true)
        assertTrue("adsbygoogle" in surBody.toString(Charsets.UTF_8))

        tls.close()
    }
}
