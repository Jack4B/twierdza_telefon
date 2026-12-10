package io.github.jack4b.shield.engine.web

import io.github.jack4b.shield.engine.link.ParsedUrl
import io.github.jack4b.shield.engine.link.UrlCleaner
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory

/**
 * Lokalny serwer filtrowania HTTPS na loopbacku `127.0.0.1:<port>` (Tarcza 3.0.0 — 100% czysty Kotlin/JVM).
 *
 * Przepływ z [PacketFirewall]:
 * 1. Zapora wykrywa `TLS ClientHello` na porcie 443 dla przeglądarki i dozwolonego hosta (nigdy banki / eID).
 * 2. Otwiera lokalne gniazdo do `127.0.0.1:<port>`, wysyła 1-liniowy nagłówek z jednorazowym tokenem sesji:
 *    `TARCZA1 <authToken> <host> <dstIp> <dstPort> <pkg>\n`
 *    a zaraz po nim surowy `ClientHello`.
 * 3. [LocalHttpsProxy] czyta tę linię bezpośrednio bajt-po-bajcie (zero buforowania przed TLS → 100% zgodności
 *    z Android Conscrypt!), zestawia TLS z przeglądarką certyfikatem z [LocalCa] i osobny, rygorystycznie
 *    weryfikowany TLS z prawdziwym serwerem (chroniony przez [protectSocket]).
 * 4. Filtruje reklamy first-party ([WebFilter]), wstrzykuje arkusz CSS kosmetyczny (`/__tarcza__/c.css`),
 *    czyści parametry śledzące w locie ([UrlCleaner] / ClearURLs) i blokuje pułapki HTML ([HtmlPhishingGuard]).
 * 5. **Wyłącznik awaryjny (Circuit Breaker):** jeśli dowolny klient odrzuci certyfikat (np. Certificate Pinning),
 *    host trafia automatycznie do [autoBypassed] i kolejne połączenia idą czystym Passthrough!
 */
class LocalHttpsProxy(
    private val ca: LocalCa,
    initialFilter: WebFilter = WebFilter.Builder().build(),
    private val protectSocket: (Socket) -> Boolean = { true },
    private val upstreamTls: () -> SSLContext = { SSLContext.getDefault() },
    private val resolveUpstream: (host: String, ip: String, port: Int) -> InetSocketAddress = { _, ip, port ->
        InetSocketAddress(ip, port)
    },
    private val isClearUrlsEnabled: () -> Boolean = { true },
    private val isPhishingGuardEnabled: () -> Boolean = { true },
    private val isCosmeticEnabled: () -> Boolean = { true },
    private val isDomainAllowed: (host: String, pageHost: String, pkg: String?) -> Boolean = { _, _, _ -> false },
    private val onRequestBlocked: (host: String, path: String, rule: String, pkg: String?) -> Unit = { _, _, _, _ -> },
    private val onPageCleaned: (host: String, pkg: String?) -> Unit = { _, _ -> },
    private val onParamsCleaned: (host: String, count: Int, pkg: String?) -> Unit = { _, _, _ -> },
    private val onPhishingBlocked: (host: String, finding: HtmlPhishingGuard.Finding, pkg: String?) -> Unit = { _, _, _ -> },
    private val onAutoBypassAdded: (host: String, pkg: String?) -> Unit = { _, _ -> },
    private val onDiagnosticError: (stage: String, host: String, detail: String) -> Unit = { _, _, _ -> },
) {
    /** Jednorazowy 128-bitowy token sesji chroniący port loopback przed innymi aplikacjami na urządzeniu. */
    val authToken: String = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    private data class CachedAsset(val hash: String, val gzipBytes: ByteArray, val isEmpty: Boolean)

    @Volatile private var filter: WebFilter = initialFilter
    private val cssCache: MutableMap<String, CachedAsset> = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedAsset>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAsset>?): Boolean = size > 16
        },
    )
    private val subCssCache: MutableMap<String, CachedAsset> = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedAsset>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAsset>?): Boolean = size > 16
        },
    )
    private val jsCache: MutableMap<String, CachedAsset> = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedAsset>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAsset>?): Boolean = size > 16
        },
    )
    private val antiJsCache: MutableMap<String, CachedAsset> = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedAsset>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAsset>?): Boolean = size > 16
        },
    )
    private val autoBypassed = ConcurrentHashMap<String, Long>() // "pkg|host" -> timestamp
    private val autoBypassedApps = ConcurrentHashMap<String, Long>() // "pkg" -> timestamp (gdy przeglądarka odrzuca CA na >=2 hostach)
    private val unknownCaHostsByPkg = ConcurrentHashMap<String, MutableSet<String>>()
    private val running = AtomicBoolean(false)
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var pool: java.util.concurrent.ThreadPoolExecutor = newWorkerPool()

    private fun newWorkerPool(): java.util.concurrent.ThreadPoolExecutor =
        java.util.concurrent.ThreadPoolExecutor(
            0,
            256,
            12L,
            java.util.concurrent.TimeUnit.SECONDS,
            java.util.concurrent.SynchronousQueue(),
            { r -> Thread(r, "tarcza-https-worker").apply { isDaemon = true } },
            java.util.concurrent.ThreadPoolExecutor.AbortPolicy(),
        )

    val blockedRequests = AtomicLong(0)
    val cleanedPages = AtomicLong(0)
    val cleanedParams = AtomicLong(0)
    val phishingBlocked = AtomicLong(0)

    val port: Int get() = serverSocket?.localPort ?: 0
    val isRunning: Boolean get() = running.get() && serverSocket?.isClosed == false

    fun updateFilter(newFilter: WebFilter) {
        filter = newFilter
        synchronized(cssCache) { cssCache.clear() }
        synchronized(subCssCache) { subCssCache.clear() }
        synchronized(jsCache) { jsCache.clear() }
        synchronized(antiJsCache) { antiJsCache.clear() }
    }

    /** Czy dany `(pkg, host)` lub cała aplikacja `pkg` zostały automatycznie wykluczone po błędzie TLS / odrzuceniu CA. */
    fun isAutoBypassed(pkg: String?, host: String): Boolean {
        val now = System.currentTimeMillis()
        if (!pkg.isNullOrBlank()) {
            val appTs = autoBypassedApps[pkg]
            if (appTs != null) {
                if (now - appTs <= AUTO_BYPASS_TTL_MS) return true
                autoBypassedApps.remove(pkg, appTs)
            }
        }
        val h = host.trim().lowercase().trimEnd('.')
        val key = "${pkg.orEmpty()}|$h"
        val ts = autoBypassed[key] ?: return false
        if (now - ts > AUTO_BYPASS_TTL_MS) {
            autoBypassed.remove(key, ts)
            return false
        }
        return true
    }

    fun autoBypassedHosts(): Set<String> =
        autoBypassed.keys.map { it.substringAfter('|') }.toSet() + autoBypassedApps.keys

    fun clearAutoBypass() {
        autoBypassed.clear()
        autoBypassedApps.clear()
        unknownCaHostsByPkg.clear()
    }

    @Synchronized
    fun start(): Int {
        if (isRunning) return port
        if (pool.isShutdown) pool = newWorkerPool()
        val s = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 128)
        }
        serverSocket = s
        running.set(true)
        Thread({ acceptLoop(s) }, "tarcza-https-accept").apply {
            isDaemon = true
            start()
        }
        return s.localPort
    }

    @Synchronized
    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        synchronized(cssCache) { cssCache.clear() }
        synchronized(subCssCache) { subCssCache.clear() }
        synchronized(jsCache) { jsCache.clear() }
        runCatching { pool.shutdownNow() }
    }

    private fun acceptLoop(s: ServerSocket) {
        while (running.get() && !s.isClosed) {
            val client = runCatching { s.accept() }.getOrNull() ?: break
            val submitted = runCatching {
                pool.execute {
                    runCatching { handleClient(client) }
                        .onFailure { e ->
                            // Normalne wygaśnięcie bezczynnego keep-alive albo zamknięcie karty przez przeglądarkę nie jest błędem!
                            if (e !is java.net.SocketTimeoutException &&
                                e !is java.io.EOFException &&
                                e !is java.net.SocketException
                            ) {
                                onDiagnosticError("worker", "-", "${e.javaClass.simpleName}: ${e.message.orEmpty()}")
                            }
                        }
                    runCatching { client.close() }
                }
            }.isSuccess
            if (!submitted) runCatching { client.close() }
        }
    }

    private data class Preamble(
        val host: String,
        val ip: String,
        val port: Int,
        val pkg: String?,
    )

    /**
     * Czyta 1-liniowy nagłówek `TARCZA1 <token> <host> <ip> <port> <pkg>\n` bezpośrednio z surowego strumienia
     * bez buforowania — dzięki temu żaden bajt `ClientHello` nie zostaje w buforze przed [SSLContext.getSocketFactory].
     */
    private fun readPreamble(rawIn: InputStream): Preamble? {
        val buf = ByteArrayOutputStream(128)
        while (true) {
            val b = rawIn.read()
            if (b < 0) return null
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
            if (buf.size() > 512) return null
        }
        val parts = buf.toString(Charsets.US_ASCII).split(' ')
        if (parts.size < 5 || parts[0] != "TARCZA1") return null
        if (!constantTimeEquals(parts[1], authToken)) return null
        val host = parts[2].trim().lowercase().trimEnd('.')
        val ip = parts[3].trim()
        val port = parts[4].toIntOrNull() ?: return null
        val pkg = parts.getOrNull(5)?.takeIf { it.isNotBlank() && it != "-" }
        if (host.isEmpty() || ip.isEmpty() || port !in 1..65535) return null
        return Preamble(host, ip, port, pkg)
    }

    private fun handleClient(client: Socket) {
        client.soTimeout = 10_000
        client.tcpNoDelay = true
        val pre = readPreamble(client.getInputStream()) ?: return
        client.soTimeout = 20_000

        // Zestawienie TLS z przeglądarką (certyfikat z lokalnego CA).
        val tls: SSLSocket = try {
            val ctx = ca.serverContext(pre.host)
            // null jako peerHost: w trybie serwera Android Conscrypt nie traktuje gniazda jak połączenia klienckiego.
            val s = ctx.socketFactory.createSocket(client, null, client.port, true) as SSLSocket
            s.useClientMode = false
            runCatching {
                s.sslParameters = s.sslParameters.apply {
                    applicationProtocols = arrayOf("http/1.1")
                }
            }
            runCatching {
                s.setHandshakeApplicationProtocolSelector { _, clientProtocols ->
                    if ("http/1.1" in clientProtocols) "http/1.1" else ""
                }
            }
            s.startHandshake()
            s
        } catch (e: SSLException) {
            val hostTag = if (pre.pkg != null) "${pre.host} (${pre.pkg})" else pre.host
            val detail = "${e.javaClass.simpleName}: ${e.message.orEmpty()}"
            onDiagnosticError("client_tls", hostTag, detail)
            // Klient odrzucił nasz certyfikat (np. Certificate Pinning / przeglądarka bez user CA) → automatyczne obejście!
            recordAutoBypass(pre.pkg, pre.host, isCaRejection = isUnknownCaMessage(detail))
            return
        } catch (e: IOException) {
            val hostTag = if (pre.pkg != null) "${pre.host} (${pre.pkg})" else pre.host
            val detail = "${e.javaClass.simpleName}: ${e.message.orEmpty()}"
            onDiagnosticError("client_tls", hostTag, detail)
            if (e is java.net.SocketException || e is java.io.EOFException) {
                recordAutoBypass(pre.pkg, pre.host, isCaRejection = true)
            }
            return
        } catch (e: Exception) {
            val hostTag = if (pre.pkg != null) "${pre.host} (${pre.pkg})" else pre.host
            onDiagnosticError("client_tls", hostTag, "${e.javaClass.simpleName}: ${e.message.orEmpty()}")
            return
        }

        val bIn = BufferedInputStream(tls.inputStream)
        val bOut = tls.outputStream
        var upstream: SSLSocket? = null
        var upIn: BufferedInputStream? = null
        var upOut: OutputStream? = null

        var handledAnyRequest = false
        try {
            while (running.get()) {
                val req = try {
                    HttpCodec.readHead(bIn)
                } catch (e: SSLException) {
                    if (!handledAnyRequest) {
                        val hostTag = if (pre.pkg != null) "${pre.host} (${pre.pkg})" else pre.host
                        val detail = "${e.javaClass.simpleName}: ${e.message.orEmpty()}"
                        onDiagnosticError("client_tls", hostTag, detail)
                        recordAutoBypass(pre.pkg, pre.host, isCaRejection = isUnknownCaMessage(detail))
                    }
                    break
                } catch (e: java.net.SocketException) {
                    if (!handledAnyRequest) {
                        val hostTag = if (pre.pkg != null) "${pre.host} (${pre.pkg})" else pre.host
                        onDiagnosticError("client_tls", hostTag, "${e.javaClass.simpleName}: ${e.message.orEmpty()}")
                        recordAutoBypass(pre.pkg, pre.host, isCaRejection = true)
                    }
                    break
                } catch (_: java.net.SocketTimeoutException) {
                    break
                } ?: break
                handledAnyRequest = true
                var path = req.target.ifEmpty { "/" }

                // 1. Wewnętrzne zasoby Tarczy (arkusz CSS, skrypt Extended CSS / Element Collapser, self-test ping)
                if (path.startsWith("/__tarcza__/")) {
                    val acceptsGzip = req.header("accept-encoding")?.contains("gzip", ignoreCase = true) == true
                    serveOwn(pre.host, path, acceptsGzip, bOut)
                    HttpCodec.skipBody(bIn, req, isRequest = true)
                    if (req.header("connection")?.equals("close", true) == true) break
                    continue
                }

                val pageHost = req.header("referer")?.let { runCatching { URI(it).host }.getOrNull() }
                    ?: req.header("origin")?.let { runCatching { URI(it).host }.getOrNull() }
                    ?: pre.host
                val type = WebFilter.typeFromFetchDest(req.header("sec-fetch-dest"), req.header("upgrade"))

                // 2. ClearURLs (dla dokumentów/nawigacji) + $removeparam w locie (z pominięciem zasobów statycznych ?v=123 i ścieżek OAuth)
                if (isClearUrlsEnabled() && '?' in path && (req.method == "GET" || req.method == "HEAD") && !isAuthPath(path)) {
                    val runClearUrls = type == WebFilter.Type.DOCUMENT || type == WebFilter.Type.SUBDOCUMENT || type == WebFilter.Type.OTHER
                    val cleaned = if (runClearUrls || filter.removeParamRules > 0) {
                        cleanRequestPath(pre.host, path, pageHost, runClearUrls = runClearUrls)
                    } else {
                        null
                    }
                    if (cleaned != null) {
                        path = cleaned.first
                        req.target = path
                        cleanedParams.addAndGet(cleaned.second.toLong())
                        onParamsCleaned(pre.host, cleaned.second, pre.pkg)
                    }
                }

                // 3. Reguły sieciowe WebFilter (blokada reklam first-party po URL, nigdy głównego dokumentu ani dozwolonych domen)
                val fullUrl = "https://${pre.host}$path"
                val allowedByUser = isDomainAllowed(pre.host, pageHost, pre.pkg)
                val match = if (type == WebFilter.Type.DOCUMENT || allowedByUser) null else filter.match(WebFilter.Request(fullUrl, type, pageHost))
                if (match != null) {
                    blockedRequests.incrementAndGet()
                    onRequestBlocked(pre.host, path, match.rule, pre.pkg)
                    HttpCodec.skipBody(bIn, req, isRequest = true)
                    writeBlockedResponse(type, match.redirect, bOut)
                    if (req.header("connection")?.equals("close", true) == true) break
                    continue
                }

                // 4. Dla dokumentów HTML i ramek iframe żądamy gzip/deflate (bez br/zstd), żeby móc wstrzyknąć CSS i sprawdzić phishing.
                val clientAcceptsGzip = req.header("accept-encoding")?.contains("gzip", ignoreCase = true) == true
                val wantsHtml = type == WebFilter.Type.DOCUMENT ||
                    type == WebFilter.Type.SUBDOCUMENT ||
                    (type == WebFilter.Type.OTHER && req.header("accept")?.let { it.contains("text/html", true) || it.contains("application/xhtml+xml", true) } == true)
                if (wantsHtml) {
                    req.set("accept-encoding", "gzip, deflate")
                    if (type == WebFilter.Type.DOCUMENT && isCosmeticEnabled()) {
                        // Usuwamy nagłówki warunkowe tylko dla głównego dokumentu HTML — zapobiega odpowiedziom 304
                        // z pominięciem wstrzyknięcia CSS/Extended CSS przy ponownym wejściu na portal,
                        // ale zachowuje cache 304 dla ramek iframe i zapytań pomocniczych.
                        req.remove("if-none-match")
                        req.remove("if-modified-since")
                    }
                }
                req.remove("proxy-connection")

                // 5. Połączenie z prawdziwym serwerem (z pełną weryfikacją certyfikatu TLS i protectSocket!).
                // RFC 9112 §9.6: jeśli serwer zamknął bezczynne połączenie keep-alive, powtarzamy raz GET/HEAD na nowym gnieździe.
                val canRetryReused = (req.method == "GET" || req.method == "HEAD") && !HttpCodec.hasBody(req, isRequest = true, method = req.method)
                var resp: HttpCodec.Head? = null
                var activeUp: SSLSocket? = null
                var activeIn: BufferedInputStream? = null
                for (attempt in 0..1) {
                    val reused = upstream?.takeIf { !it.isClosed } != null
                    val up = upstream?.takeIf { !it.isClosed } ?: connectUpstream(pre.host, pre.ip, pre.port).also {
                        upstream = it
                        upIn = BufferedInputStream(it.inputStream)
                        upOut = it.outputStream
                    }
                    val uIn = upIn!!
                    val uOut = upOut!!
                    val head = try {
                        uOut.write(req.bytes())
                        HttpCodec.copyBody(bIn, uOut, req, isRequest = true)
                        uOut.flush()
                        HttpCodec.readResponseHead(uIn)
                    } catch (e: IOException) {
                        if (reused && canRetryReused && attempt == 0) {
                            runCatching { up.close() }
                            upstream = null
                            upIn = null
                            upOut = null
                            continue
                        }
                        throw e
                    }
                    if (head == null && reused && canRetryReused && attempt == 0) {
                        runCatching { up.close() }
                        upstream = null
                        upIn = null
                        upOut = null
                        continue
                    }
                    resp = head
                    activeUp = up
                    activeIn = uIn
                    break
                }
                if (resp == null || activeUp == null || activeIn == null) break
                val up = activeUp
                val uIn = activeIn
                val uOut = upOut!!

                // Usuwamy Alt-Svc (h3=":443"), żeby przeglądarka nie przeskoczyła na HTTP/3 QUIC omijając lokalny filtr HTTPS.
                resp.remove("alt-svc")

                // Czyszczenie parametrów śledzących także w nagłówku przekierowania 3xx Location (np. linki między portalami).
                if (resp.status in 300..399 && isClearUrlsEnabled()) {
                    val loc = resp.header("location")
                    if (loc != null && '?' in loc) {
                        val cleanedLoc = cleanRedirectLocation(pre.host, loc, pageHost)
                        if (cleanedLoc != null) {
                            resp.set("Location", cleanedLoc.first)
                            cleanedParams.addAndGet(cleanedLoc.second.toLong())
                            onParamsCleaned(pre.host, cleanedLoc.second, pre.pkg)
                        }
                    }
                }

                // 6. WebSocket (101 Switching Protocols) — przezroczysty tunel w obie strony
                if (resp.status == 101) {
                    bOut.write(resp.bytes())
                    bOut.flush()
                    pipeBoth(bIn, bOut, uIn, uOut)
                    return
                }

                val declaredHtmlLen = resp.header("content-length")?.trim()?.toLongOrNull()
                val ctLower = resp.header("content-type")?.lowercase().orEmpty()
                val isHtmlDoc = resp.status == 200 &&
                    req.method != "HEAD" &&
                    wantsHtml &&
                    (declaredHtmlLen == null || declaredHtmlLen <= HttpCodec.MAX_HTML_BODY_BYTES) &&
                    ("text/html" in ctLower || "application/xhtml+xml" in ctLower)

                if (isHtmlDoc) {
                    val raw = HttpCodec.readBody(uIn, resp, req.method) ?: break
                    val decoded = HttpCodec.decodeBody(raw, resp.header("content-encoding"))
                    if (decoded != null) {
                        // 7. Anty-Phishing HTML (fałszywe formularze BLIK / logowania banków)
                        val phishing = if (isPhishingGuardEnabled()) HtmlPhishingGuard.inspect(pre.host, decoded) else null
                        if (phishing != null) {
                            phishingBlocked.incrementAndGet()
                            onPhishingBlocked(pre.host, phishing, pre.pkg)
                            HttpCodec.writeSimple(
                                bOut,
                                403,
                                "Forbidden",
                                phishingPage(pre.host, phishing),
                                "text/html; charset=utf-8",
                                keepAlive = false,
                            )
                            break
                        }

                        // 8. Filtrowanie HTML (`##^` / `$$`) + Kosmetyka CSS + synchroniczny Anty-Adblock (`/a.js`) + Extended CSS (`/e.js`)
                        var injectedCss = false
                        var injectedJs = false
                        var htmlFiltered = false
                        val body = if (isCosmeticEnabled() && !allowedByUser) {
                            val filteredHtml = if (type == WebFilter.Type.DOCUMENT) filter.filterHtml(pre.host, decoded) else decoded
                            htmlFiltered = filteredHtml !== decoded
                            val isSubdoc = type == WebFilter.Type.SUBDOCUMENT
                            val cssAsset = if (isSubdoc) subCss(pre.host) else css(pre.host)
                            val cssPath = if (isSubdoc) "/__tarcza__/s.css" else "/__tarcza__/c.css"
                            val cspHeader = resp.header("content-security-policy")
                            // Skrypty Tarczy wstrzykujemy wyłącznie do głównego dokumentu (nie do każdej ramki iframe).
                            val allowJs = type == WebFilter.Type.DOCUMENT && !WebFilter.isScriptBlockedByCsp(cspHeader)
                            val antiAsset = if (allowJs) antiAdblockJs(pre.host) else null
                            val jsAsset = if (allowJs) extendedJs(pre.host) else null
                            val cssHref = if (!cssAsset.isEmpty) "$cssPath?v=${cssAsset.hash}".also { injectedCss = true } else null
                            val antiHref = if (antiAsset != null && !antiAsset.isEmpty) "/__tarcza__/a.js?v=${antiAsset.hash}".also { injectedJs = true } else null
                            val jsHref = if (jsAsset != null && !jsAsset.isEmpty) "/__tarcza__/e.js?v=${jsAsset.hash}".also { injectedJs = true } else null
                            if (cssHref == null && antiHref == null && jsHref == null) {
                                filteredHtml
                            } else {
                                val scriptNonce = if (injectedJs) WebFilter.extractScriptNonce(cspHeader) else null
                                WebFilter.injectAssets(
                                    filteredHtml,
                                    cssHref = cssHref,
                                    jsHref = jsHref,
                                    scriptNonce = scriptNonce,
                                    antiAdblockJsHref = antiHref,
                                )
                            }
                        } else {
                            decoded
                        }
                        if (injectedCss || injectedJs || htmlFiltered) {
                            // Upewnij się, że żaden nagłówek Content-Security-Policy portalu nie zablokuje same-origin zasobów Tarczy.
                            if (injectedCss || injectedJs) {
                                resp.mapHeader("content-security-policy") {
                                    WebFilter.allowSelfAssetsInCsp(it, allowStyle = injectedCss, allowScript = injectedJs)
                                }
                            }
                            resp.remove("etag")
                            resp.remove("last-modified")
                            cleanedPages.incrementAndGet()
                            onPageCleaned(pre.host, pre.pkg)
                        }
                        resp.remove("content-encoding")
                        resp.remove("transfer-encoding")
                        resp.remove("content-length")
                        val outBody = if (clientAcceptsGzip && body.size >= 1_024) {
                            resp.set("Content-Encoding", "gzip")
                            gzipFast(body)
                        } else {
                            body
                        }
                        resp.set("content-length", outBody.size.toString())
                        bOut.write(resp.bytes())
                        bOut.write(outBody)
                    } else {
                        resp.remove("transfer-encoding")
                        resp.set("content-length", raw.size.toString())
                        bOut.write(resp.bytes())
                        bOut.write(raw)
                    }
                    bOut.flush()
                } else {
                    // Zasoby nie-HTML (JS, CSS, obrazy, JSON, 204, 304, HEAD, wideo): strumieniowo bez buforowania!
                    bOut.write(resp.bytes())
                    HttpCodec.copyBody(uIn, bOut, resp, isRequest = false, method = req.method)
                    bOut.flush()
                    if (HttpCodec.closeDelimited(resp, req.method)) break
                }

                if (resp.header("connection")?.equals("close", true) == true) {
                    runCatching { up.close() }
                    upstream = null
                    upIn = null
                    upOut = null
                }
                if (req.header("connection")?.equals("close", true) == true) break
            }
        } catch (e: SSLHandshakeException) {
            onDiagnosticError("upstream_tls", pre.host, "${e.javaClass.simpleName}: ${e.message.orEmpty()}")
            // Certyfikat prawdziwego serwera jest NIEPRAWIDŁOWY — NIGDY nie przepuszczamy po cichu!
            runCatching {
                HttpCodec.writeSimple(bOut, 502, "Bad Gateway", tlsErrorPage(pre.host, e.message), "text/html; charset=utf-8")
            }
        } finally {
            runCatching { upstream?.close() }
            runCatching { tls.close() }
        }
    }

    private fun gzipFast(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size / 4 + 64)
        object : java.util.zip.GZIPOutputStream(out) {
            init { def.setLevel(java.util.zip.Deflater.BEST_SPEED) }
        }.use { it.write(data) }
        return out.toByteArray()
    }

    private fun connectUpstream(host: String, ip: String, port: Int): SSLSocket {
        val remote = resolveUpstream(host, ip, port)
        val raw = Socket()
        try {
            raw.tcpNoDelay = true
            // KRYTYCZNE NA ANDROIDZIE: surowy `Socket()` nie ma jeszcze deskryptora pliku OS (fd = -1),
            // przez co `VpnService.protect(raw)` ZAWSZE zwracało false! Dopiero `bind()` tworzy prawdziwy fd.
            val bindAddr = when (remote.address) {
                is Inet6Address -> InetSocketAddress(InetAddress.getByName("::"), 0)
                is Inet4Address -> InetSocketAddress(InetAddress.getByName("0.0.0.0"), 0)
                else -> InetSocketAddress(0)
            }
            raw.bind(bindAddr)
            if (!protectSocket(raw)) {
                throw IOException("VPN protectSocket() returned false")
            }
            raw.connect(remote, 10_000)
            raw.soTimeout = 25_000
            val ssl = upstreamTls().socketFactory.createSocket(raw, host, port, true) as SSLSocket
            ssl.sslParameters = ssl.sslParameters.apply {
                endpointIdentificationAlgorithm = "HTTPS"
                serverNames = listOf(SNIHostName(host))
                applicationProtocols = arrayOf("http/1.1")
            }
            ssl.startHandshake()
            return ssl
        } catch (e: Exception) {
            if (e !is SSLHandshakeException) {
                onDiagnosticError("upstream_connect", host, "${e.javaClass.simpleName}: ${e.message.orEmpty()}")
            }
            runCatching { raw.close() }
            throw e
        }
    }

    private fun isUnknownCaMessage(detail: String): Boolean {
        val d = detail.lowercase()
        return "unknown_ca" in d ||
            "certificate_unknown" in d ||
            "bad_certificate" in d ||
            "unrecognized_name" in d ||
            "handshake_failure" in d ||
            "terminated the handshake" in d ||
            "connection reset" in d ||
            "broken pipe" in d ||
            "eof" in d
    }

    private fun recordAutoBypass(pkg: String?, host: String, isCaRejection: Boolean = false) {
        val h = host.trim().lowercase().trimEnd('.')
        val now = System.currentTimeMillis()
        if (autoBypassed.size >= 512) {
            autoBypassed.entries.removeIf { now - it.value > AUTO_BYPASS_TTL_MS }
            if (autoBypassed.size >= 1024) autoBypassed.clear()
        }
        val key = "${pkg.orEmpty()}|$h"
        var added = autoBypassed.putIfAbsent(key, now) == null
        // Jeśli przeglądarka (np. Firefox bez user-CA) odrzuca nasz certyfikat CA na 2 różnych domenach,
        // automatycznie wykluczamy CAŁĄ przeglądarkę na 6 h, żeby nie psuć kolejnych otwieranych stron!
        if (isCaRejection && !pkg.isNullOrBlank()) {
            if (unknownCaHostsByPkg.size >= 256 && !unknownCaHostsByPkg.containsKey(pkg)) {
                unknownCaHostsByPkg.clear()
            }
            val hosts = unknownCaHostsByPkg.computeIfAbsent(pkg) { ConcurrentHashMap.newKeySet() }
            if (hosts.size < 32) hosts += h
            if (hosts.size >= 2 && autoBypassedApps.putIfAbsent(pkg, now) == null) {
                added = true
            }
        }
        if (added) {
            onAutoBypassAdded(host, pkg)
        }
    }

    private fun writeBlockedResponse(type: WebFilter.Type, redirect: String?, out: OutputStream) {
        val surrogate = RedirectSurrogates.resolve(redirect)
        if (surrogate != null) {
            HttpCodec.writeBytes(
                out, 200, "OK", surrogate.bytes, surrogate.contentType, keepAlive = true, cache = true,
            )
            return
        }
        when (type) {
            WebFilter.Type.SUBDOCUMENT -> HttpCodec.writeBytes(
                out, 200, "OK", EMPTY_IFRAME_HTML, "text/html; charset=utf-8", keepAlive = true, cache = true,
            )
            WebFilter.Type.IMAGE -> HttpCodec.writeBytes(
                out, 200, "OK", TRANSPARENT_GIF_1X1, "image/gif", keepAlive = true, cache = true,
            )
            WebFilter.Type.STYLESHEET -> HttpCodec.writeSimple(
                out, 200, "OK", "/* tarcza */", "text/css; charset=utf-8", keepAlive = true, cache = true,
            )
            WebFilter.Type.PING -> HttpCodec.writeBytes(
                out, 204, "No Content", ByteArray(0), "text/plain", keepAlive = true, cache = true,
            )
            else -> HttpCodec.writeSimple(out, 403, "Forbidden", "", keepAlive = true, cache = true)
        }
    }

    private fun serveOwn(host: String, path: String, acceptsGzip: Boolean, out: OutputStream) {
        when {
            path.startsWith("/__tarcza__/c.css") -> serveCachedAsset(css(host), "text/css; charset=utf-8", acceptsGzip, out)
            path.startsWith("/__tarcza__/s.css") -> serveCachedAsset(subCss(host), "text/css; charset=utf-8", acceptsGzip, out)
            path.startsWith("/__tarcza__/a.js") -> serveCachedAsset(antiAdblockJs(host), "application/javascript; charset=utf-8", acceptsGzip, out)
            path.startsWith("/__tarcza__/e.js") -> serveCachedAsset(extendedJs(host), "application/javascript; charset=utf-8", acceptsGzip, out)
            else -> HttpCodec.writeSimple(out, 200, "OK", "tarcza", keepAlive = true)
        }
    }

    private fun serveCachedAsset(cached: CachedAsset, contentType: String, acceptsGzip: Boolean, out: OutputStream) {
        if (cached.isEmpty) {
            HttpCodec.writeBytes(out, 200, "OK", ByteArray(0), contentType, keepAlive = true, cache = true)
        } else if (acceptsGzip) {
            HttpCodec.writeBytes(
                out, 200, "OK", cached.gzipBytes, contentType, keepAlive = true, cache = true, contentEncoding = "gzip",
            )
        } else {
            val plain = java.util.zip.GZIPInputStream(cached.gzipBytes.inputStream()).use { it.readBytes() }
            HttpCodec.writeBytes(out, 200, "OK", plain, contentType, keepAlive = true, cache = true)
        }
    }

    private fun css(host: String): CachedAsset = cachedAsset(cssCache, host) { filter.cosmeticCss(host, includeGeneric = true) }

    private fun subCss(host: String): CachedAsset = cachedAsset(subCssCache, host) { filter.cosmeticCss(host, includeGeneric = false) }

    private fun antiAdblockJs(host: String): CachedAsset = cachedAsset(antiJsCache, host) { filter.antiAdblockScript(host, includeStealthShim = true) }

    private fun extendedJs(host: String): CachedAsset = cachedAsset(jsCache, host) { filter.extendedScript(host) }

    private fun cachedAsset(cache: MutableMap<String, CachedAsset>, host: String, produce: () -> String): CachedAsset {
        synchronized(cache) {
            cache[host]?.let { return it }
        }
        val text = produce()
        val created = if (text.isEmpty()) {
            CachedAsset("0", ByteArray(0), true)
        } else {
            val utf8 = text.toByteArray(Charsets.UTF_8)
            val hash = MessageDigest.getInstance("SHA-1").digest(utf8).take(6).joinToString("") { "%02x".format(it) }
            CachedAsset(hash, gzipFast(utf8), false)
        }
        synchronized(cache) {
            cache[host] = created
        }
        return created
    }

    private fun cleanRequestPath(host: String, path: String, pageHost: String?, runClearUrls: Boolean = true): Pair<String, Int>? {
        var curPath = path
        var totalRemoved = 0
        if (runClearUrls) {
            ParsedUrl.parse("https://$host$curPath")?.let { parsed ->
                val cleaned = UrlCleaner.cleanQuery(parsed)
                if (cleaned.removed.isNotEmpty()) {
                    val base = curPath.substringBefore('?')
                    curPath = if (cleaned.query.isNullOrEmpty()) base else "$base?${cleaned.query}"
                    totalRemoved += cleaned.removed.size
                }
            }
        }
        if ('?' in curPath && filter.removeParamRules > 0) {
            filter.removeParams("https://$host$curPath", pageHost)?.let { (newUrl, count) ->
                val prefix = "https://$host"
                if (newUrl.startsWith(prefix)) {
                    curPath = newUrl.substring(prefix.length).ifEmpty { "/" }
                    totalRemoved += count
                }
            }
        }
        return if (totalRemoved > 0) curPath to totalRemoved else null
    }

    private fun cleanRedirectLocation(host: String, location: String, pageHost: String?): Pair<String, Int>? {
        val loc = location.trim()
        if (loc.isEmpty()) return null
        val isAbsolute = loc.startsWith("https://", ignoreCase = true) || loc.startsWith("http://", ignoreCase = true)
        if (!isAbsolute && !loc.startsWith("/")) return null
        val pathPart = if (isAbsolute) {
            val afterScheme = loc.indexOf("://") + 3
            val slash = loc.indexOf('/', afterScheme)
            if (slash < 0) "/" else loc.substring(slash)
        } else {
            loc
        }
        if (isAuthPath(pathPart)) return null
        var curUrl = if (isAbsolute) loc else "https://$host$loc"
        var totalRemoved = 0
        ParsedUrl.parse(curUrl)?.let { parsed ->
            val cleaned = UrlCleaner.cleanQuery(parsed)
            if (cleaned.removed.isNotEmpty()) {
                val base = curUrl.substringBefore('?')
                val frag = curUrl.substringAfter('#', "").let { if (it.isEmpty()) "" else "#$it" }
                curUrl = if (cleaned.query.isNullOrEmpty()) "$base$frag" else "$base?${cleaned.query}$frag"
                totalRemoved += cleaned.removed.size
            }
        }
        if ('?' in curUrl && filter.removeParamRules > 0) {
            filter.removeParams(curUrl, pageHost)?.let { (newUrl, count) ->
                curUrl = newUrl
                totalRemoved += count
            }
        }
        if (totalRemoved == 0) return null
        val resultLoc = if (isAbsolute) curUrl else curUrl.removePrefix("https://$host").ifEmpty { "/" }
        return resultLoc to totalRemoved
    }

    private fun isAuthPath(path: String): Boolean {
        val p = path.substringBefore('?').lowercase()
        return "/oauth" in p || "/auth" in p || "/login" in p || "/signin" in p || "/callback" in p || "/sso" in p
    }

    private fun pipeBoth(aIn: InputStream, aOut: OutputStream, bIn: InputStream, bOut: OutputStream) {
        val done = java.util.concurrent.CountDownLatch(1)
        val pump = Runnable {
            try {
                runCatching { aIn.copyTo(bOut); bOut.flush() }
            } finally {
                runCatching { bOut.close() }
                done.countDown()
            }
        }
        val submitted = runCatching { pool.execute(pump) }.isSuccess
        if (!submitted) Thread(pump, "tarcza-ws-pipe").apply { isDaemon = true; start() }
        runCatching { bIn.copyTo(aOut); aOut.flush() }
        runCatching { aOut.close() }
        runCatching { done.await(1_500, java.util.concurrent.TimeUnit.MILLISECONDS) }
    }

    private fun tlsErrorPage(host: String, reason: String?): String = """<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Tarcza — Błąd TLS</title>
<body style="font-family:sans-serif;background:#080B12;color:#E8EDF2;padding:28px;line-height:1.5">
<h2 style="color:#FF6B6B">Tarcza zatrzymała niebezpieczne połączenie z ${escapeHtml(host)}</h2>
<p>Certyfikat serwera jest nieprawidłowy, wygasły lub ktoś podszywa się pod tę stronę. Tarcza nigdy nie przepuszcza takich połączeń.</p>
<p style="color:#8B97A6;font-family:monospace;font-size:13px">${escapeHtml(reason.orEmpty().take(300))}</p></body>"""

    private fun phishingPage(host: String, finding: HtmlPhishingGuard.Finding): String = """<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Tarcza — Wykryto phishing</title>
<body style="font-family:sans-serif;background:#080B12;color:#E8EDF2;padding:28px;line-height:1.5">
<h2 style="color:#FF6B6B">Tarcza zablokowała podejrzaną stronę (${escapeHtml(finding.brand)})</h2>
<p>${escapeHtml(finding.reason)}.</p>
<p>Strona <strong>${escapeHtml(host)}</strong> próbowała wyświetlić podejrzany formularz wyłudzający dane lub kod BLIK. Zamknij tę kartę dla bezpieczeństwa.</p></body>"""

    private fun escapeHtml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /**
     * Offline self-test: sprawdza ochronę gniazda VPN (`bind` + [protectSocket]), nawiązuje prawdziwe
     * połączenie TLS na `127.0.0.1:<port>` z tokenem sesji, weryfikuje certyfikat wystawiony przez [LocalCa]
     * i odbiera odpowiedź `/__tarcza__/ping`.
     */
    fun selfTest(host: String = ca.sites().firstOrNull() ?: "wp.pl"): Result<String> = runCatching {
        val p = port.takeIf { isRunning && it > 0 } ?: error("Lokalny filtr HTTPS nie jest uruchomiony")
        val caCert = ca.cert ?: error("Brak lokalnego certyfikatu CA")
        // Weryfikacja, że gniazdo po `bind()` daje się chronić przed pętlą VPN.
        Socket().use { probe ->
            probe.bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), 0))
            check(protectSocket(probe)) { "protectSocket() odrzucił zbindowane gniazdo" }
        }
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null); setCertificateEntry("ca", caCert) }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }
        val ctx = SSLContext.getInstance("TLS").apply { init(null, tmf.trustManagers, null) }
        Socket().use { s ->
            s.connect(InetSocketAddress("127.0.0.1", p), 3_000)
            s.soTimeout = 5_000
            s.getOutputStream().write("TARCZA1 $authToken $host 127.0.0.1 443 self.test\n".toByteArray(Charsets.US_ASCII))
            s.getOutputStream().flush()
            val tls = ctx.socketFactory.createSocket(s, host, 443, true) as SSLSocket
            tls.sslParameters = tls.sslParameters.apply {
                endpointIdentificationAlgorithm = "HTTPS"
                serverNames = listOf(SNIHostName(host))
            }
            tls.startHandshake()
            tls.outputStream.write("GET /__tarcza__/ping HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
            tls.outputStream.flush()
            val inp = BufferedInputStream(tls.inputStream)
            val head = HttpCodec.readResponseHead(inp) ?: error("Brak odpowiedzi HTTP przez TLS")
            require(head.status == 200) { "HTTP ${head.status}" }
            val body = HttpCodec.readBody(inp, head, "GET")?.toString(Charsets.UTF_8)
            require(body == "tarcza") { "Nieoczekiwana odpowiedź: $body" }
            "TLS OK dla $host (certyfikat zaakceptowany, gniazda chronione, filtr aktywny)"
        }
    }

    companion object {
        private const val AUTO_BYPASS_TTL_MS = 6L * 3600 * 1000L
        private val EMPTY_IFRAME_HTML: ByteArray =
            "<!doctype html><meta charset=utf-8><meta name=\"tarcza-blocked\" content=\"1\"><style>html,body{margin:0;padding:0;display:none}</style>".toByteArray(Charsets.UTF_8)
        // Minimalny 43-bajtowy przezroczysty GIF 1x1 (eliminuje ikony uszkodzonych obrazków po zablokowaniu banera).
        private val TRANSPARENT_GIF_1X1: ByteArray = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00, 0x80.toByte(), 0x00, 0x00,
            0x00, 0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x21, 0xF9.toByte(), 0x04,
            0x01, 0x00, 0x00, 0x00, 0x00, 0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
            0x02, 0x01, 0x44, 0x00, 0x3B,
        )

        fun buildPreamble(authToken: String, host: String, dstIp: String, dstPort: Int, pkg: String?): ByteArray =
            "TARCZA1 $authToken $host $dstIp $dstPort ${pkg ?: "-"}\n".toByteArray(Charsets.US_ASCII)

        private fun constantTimeEquals(a: String, b: String): Boolean {
            if (a.length != b.length) return false
            var diff = 0
            for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
            return diff == 0
        }
    }
}
