package io.github.jack4b.shield.desktop

import io.github.jack4b.shield.engine.link.ParsedUrl
import io.github.jack4b.shield.engine.link.UrlCleaner
import io.github.jack4b.shield.engine.web.WebFilter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.Deflater
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

/** Lista reguł filtrowania stron (pełne listy ABP/uBO — także kosmetyczne, których bloker DNS nie używa). */
data class WebList(val id: String, val name: String, val url: String, val defaultOn: Boolean, val note: String)

data class WebState(
    val running: Boolean = false,
    val error: String? = null,
    val port: Int = 0,
    val networkRules: Int = 0,
    val cosmeticRules: Int = 0,
    val scriptletRules: Int = 0,
    val blockedToday: Long = 0,
    val pagesToday: Long = 0,
    val paramsCleanedToday: Long = 0,
)

/**
 * Filtrowanie HTTPS dla Windows (jak AdGuard): lokalny serwer pośredniczący 127.0.0.1:[port]. Windows (plik PAC w
 * ustawieniach proxy) kieruje do niego **tylko filtrowane strony** — dla nich Tarcza zestawia TLS z przeglądarką
 * certyfikatem lokalnego urzędu ([LocalCa], ograniczonym do tych domen) i osobny, w pełni weryfikowany TLS do serwera,
 * blokuje żądania pasujące do reguł i dołącza do stron arkusz CSS ukrywający reklamy. Cały pozostały ruch (banki,
 * poczta…) idzie bezpośrednio, a gdy Tarcza nie działa, przeglądarka łączy się sama (PAC: `PROXY …; DIRECT`).
 */
class WebShield(
    private val store: Store,
    private val blocker: Blocker,
    private val dir: File = File(Store.defaultFile().parentFile, "web"),
    /** Zaufane urzędy dla połączeń z prawdziwymi serwerami (w testach — testowy urząd). */
    private val upstreamTls: () -> SSLContext = { SSLContext.getDefault() },
    /** Adres serwera (w testach — lokalny serwer udający stronę). */
    private val resolve: (String, Int) -> InetSocketAddress = { h, p -> InetSocketAddress(h, p) },
) {
    private data class CachedAsset(
        val hash: String,
        val gzipBytes: ByteArray?,
        val plainBytes: ByteArray?,
        val isEmpty: Boolean,
    )

    val ca = LocalCa(File(dir, "ca"))
    private val _state = MutableStateFlow(WebState())
    val state: StateFlow<WebState> = _state

    @Volatile private var filter: WebFilter = WebFilter.Builder(maxGenericSelectors = MAX_DESKTOP_GENERIC_CSS).build()
    private val cssCache: MutableMap<String, CachedAsset> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedAsset>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAsset>?): Boolean = size > MAX_ASSET_CACHE
        },
    )
    private val subCssCache: MutableMap<String, CachedAsset> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedAsset>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAsset>?): Boolean = size > MAX_ASSET_CACHE
        },
    )
    private val jsCache: MutableMap<String, CachedAsset> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedAsset>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAsset>?): Boolean = size > MAX_ASSET_CACHE
        },
    )
    private val antiJsCache: MutableMap<String, CachedAsset> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedAsset>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAsset>?): Boolean = size > MAX_ASSET_CACHE
        },
    )
    private var server: ServerSocket? = null
    // Chrome w HTTP/1.1 utrzymuje do 6 gniazd keep-alive na domenę na kartę; przy wielu kartach limit 128 powodował
    // zrywanie połączeń (AbortPolicy) i lawinę ponowień CONNECT/TLS. Pula 512 z lżejszym stosem 512 KB i szybkim
    // zwalnianiem bezczynnych połączeń (12 s) eliminuje dławienie Chrome bez rozrostu RAM.
    private val pool = ThreadPoolExecutor(
        0,
        512,
        10L,
        TimeUnit.SECONDS,
        SynchronousQueue(),
        { r -> Thread(null, r, "tarcza-web", 512L * 1024L).apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy(),
    )
    private val blocked = AtomicLong()
    private val pages = AtomicLong()
    private val paramsCleaned = AtomicLong()
    @Volatile private var day = java.time.LocalDate.now()
    @Volatile private var lastUiEmitMs = 0L
    private val uiEmitPending = AtomicBoolean(false)

    // ---------------------------------------------------------------- ustawienia (sekcja „web” dokumentu Tarczy)

    fun enabled() = store.bool("web", "enabled") ?: false
    fun setEnabled(v: Boolean) = store.setBool("web", "enabled", v)
    fun clearUrlsEnabled() = store.bool("web", "clear_urls") ?: true
    fun setClearUrlsEnabled(v: Boolean) = store.setBool("web", "clear_urls", v)
    fun sites(): Set<String> = store.ss("web", "sites") ?: DEFAULT_SITES
    fun setSites(v: Set<String>) = store.setSs("web", "sites", v.filterNot(::isProtectedBankingDomain).toSet())
    fun bypassSites(): Set<String> = store.ss("web", "bypass_sites") ?: emptySet()
    fun setBypassSites(v: Set<String>) = store.setSs("web", "bypass_sites", v.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet())
    fun userRules(): Set<String> = store.ss("web", "user_rules") ?: emptySet()
    fun setUserRules(v: Set<String>) {
        store.setSs("web", "user_rules", v.map { it.trim().take(512) }.filter { it.isNotEmpty() && !it.startsWith('!') }.toSet())
        rebuild()
    }
    fun lists(): Set<String> {
        val saved = store.ss("web", "lists")
            ?: return CATALOG.filter { it.defaultOn }.map { it.id }.toSet()
        // Jednorazowa migracja dla użytkowników aktualizujących z <3.4.0: dopisujemy listy anty-adblockowe i irytujące.
        if (store.bool("web", "anti_adblock_lists_v2") != true) {
            val upgraded = saved + ANTI_ADBLOCK_DEFAULT_IDS
            store.setSs("web", "lists", upgraded)
            store.setBool("web", "anti_adblock_lists_v1", true)
            store.setBool("web", "anti_adblock_lists_v2", true)
            return upgraded
        }
        return saved
    }
    fun setList(id: String, on: Boolean) {
        val current = lists()
        store.setBool("web", "anti_adblock_lists_v1", true)
        store.setBool("web", "anti_adblock_lists_v2", true)
        store.setSs("web", "lists", if (on) current + id else current - id)
    }
    fun listFile(l: WebList) = blocker.listFile(l.id)

    /** Pobiera listę bez wymogu całych domen (listy dla przeglądarek mają głównie reguły kosmetyczne). */
    fun download(l: WebList): Result<Int> = runCatching {
        val c = URI(l.url).toURL().openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 90_000
        c.setRequestProperty("User-Agent", "Tarcza (FOSS, Windows)")
        require(c.responseCode in 200..299) { "HTTP ${c.responseCode}" }
        val text = c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
        val n = text.lineSequence().count { it.isNotBlank() && !it.startsWith("!") }
        require(n > 0) { "Pusta lista" }
        val f = listFile(l).apply { parentFile.mkdirs() }
        File(f.parentFile, f.name + ".part").apply { writeText(text) }.let { tmp -> f.delete(); tmp.renameTo(f) }
        n
    }

    /** Pobiera brakujące włączone listy i buduje filtr. */
    fun refresh(all: Boolean = false): List<String> {
        val on = lists()
        val errors = CATALOG.filter { it.id in on && (all || !listFile(it).exists()) }
            .mapNotNull { l -> download(l).exceptionOrNull()?.let { "${l.name}: ${it.message}" } }
        rebuild()
        return errors
    }

    fun rebuild() {
        // Budżet ogólnych selektorów (1 200): 100% reguł domenowych, :style(), Extended CSS i skryptletów działa bez limitu,
        // ale przeglądarka (Chrome/Edge) nie musi parsować dziesiątek tysięcy globalnych reguł EasyList na każdej karcie!
        val b = WebFilter.Builder(maxGenericSelectors = MAX_DESKTOP_GENERIC_CSS)
        UNIVERSAL_COSMETIC_RULES.forEach(b::addLine)
        userRules().forEach(b::addLine)
        val activeIds = lists()
        val ordered = LIST_PRIORITY.mapNotNull { id -> CATALOG.firstOrNull { it.id == id && it.id in activeIds } } +
            CATALOG.filter { it.id in activeIds && it.id !in LIST_PRIORITY }
        ordered.forEach { l ->
            listFile(l).takeIf { it.exists() && it.length() <= 16L * 1024 * 1024 }?.let { f ->
                runCatching { f.bufferedReader().useLines { lines -> lines.forEach(b::addLine) } }
            }
        }
        filter = b.build()
        synchronized(cssCache) { cssCache.clear() }
        synchronized(subCssCache) { subCssCache.clear() }
        synchronized(jsCache) { jsCache.clear() }
        synchronized(antiJsCache) { antiJsCache.clear() }
        _state.value = _state.value.copy(
            networkRules = filter.networkRules,
            cosmeticRules = filter.cosmeticRules,
            scriptletRules = filter.scriptletRules + filter.htmlScriptRules,
        )
    }

    fun isFiltered(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        if (isProtectedBankingDomain(h)) return false
        // Poczta, logowanie i konta (poczta.wp.pl, konto.onet.pl, mail.google.com…) — nigdy nie odszyfrowujemy.
        if (io.github.jack4b.shield.engine.web.SensitiveHosts.isAccountOrMail(h)) return false
        if (bypassSites().any { h == it || h.endsWith(".$it") }) return false
        return sites().any { h == it || h.endsWith(".$it") } && ca.covers(h)
    }

    // ---------------------------------------------------------------- serwer

    @Synchronized
    fun start(): Boolean {
        if (server != null) return true
        if (filter.networkRules + filter.cosmeticRules == 0) rebuild()
        val s = PORTS.firstNotNullOfOrNull { p ->
            runCatching { ServerSocket().apply { reuseAddress = false; bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), p), 200) } }.getOrNull()
        }
        if (s == null) {
            _state.value = _state.value.copy(running = false, error = "Porty ${PORTS.first()}–${PORTS.last()} są zajęte")
            return false
        }
        server = s
        Thread({ accept(s) }, "tarcza-web-accept").apply { isDaemon = true }.start()
        _state.value = _state.value.copy(running = true, error = null, port = s.localPort)
        return true
    }

    @Synchronized
    fun stop() {
        runCatching { server?.close() }
        server = null
        synchronized(cssCache) { cssCache.clear() }
        synchronized(subCssCache) { subCssCache.clear() }
        synchronized(jsCache) { jsCache.clear() }
        synchronized(antiJsCache) { antiJsCache.clear() }
        _state.value = _state.value.copy(running = false)
    }

    /** Adres PAC z wersją listy stron — przeglądarki pamiętają plik PAC, nowa lista = nowy adres. */
    val pacUrl: String get() = "http://127.0.0.1:${_state.value.port}/proxy.pac?v=${sites().sorted().joinToString(",").hashCode().toUInt().toString(16)}"

    /** Plik PAC: do Tarczy tylko filtrowane strony, reszta bezpośrednio; gdy Tarcza nie odpowiada — bezpośrednio. */
    fun pac(): String {
        val conds = sites().sorted().joinToString(" ||\n    ") { "h == \"$it\" || dnsDomainIs(h, \".$it\")" }
        return """
            |function FindProxyForURL(url, host) {
            |  var h = host.toLowerCase();
            |  if (${conds.ifEmpty { "false" }})
            |    return "PROXY 127.0.0.1:${_state.value.port}; DIRECT";
            |  return "DIRECT";
            |}
            |""".trimMargin()
    }

    private fun accept(s: ServerSocket) {
        while (!s.isClosed) {
            val c = runCatching { s.accept() }.getOrNull() ?: break
            val submitted = runCatching {
                pool.execute { runCatching { handle(c) }; runCatching { c.close() } }
            }.isSuccess
            if (!submitted) runCatching { c.close() }
        }
    }

    /** Czy połączenie przyszło z „Programu bez filtra” (port po stronie programu) — ustawia [AppModel]. */
    @Volatile var freeClient: ((clientPort: Int) -> Boolean)? = null

    private fun handle(client: Socket) {
        client.soTimeout = CLIENT_KEEPALIVE_TIMEOUT_MS
        client.tcpNoDelay = true
        val input = BufferedInputStream(client.getInputStream())
        val out = client.getOutputStream()
        val req = Http.readHead(input) ?: return
        when {
            req.method == "CONNECT" -> {
                val host = req.target.substringBeforeLast(':').trim('[', ']').lowercase()
                val port = req.target.substringAfterLast(':').toIntOrNull() ?: 443
                val free = freeClient?.invoke(client.port) == true
                if (!free && blocker.isBlockedHost(host)) {
                    Http.writeSimple(out, 403, "Forbidden", "")
                    return
                }
                out.write("HTTP/1.1 200 Connection established\r\n\r\n".toByteArray())
                out.flush()
                if (!free && isFiltered(host) && port == 443) mitm(client, input, host, port) else tunnel(client, input, host, port)
            }
            req.target.startsWith("/") -> local(req, out)
            else -> plainProxy(req, input, out, free = freeClient?.invoke(client.port) == true)
        }
    }

    /** Żądania do samej Tarczy: plik PAC i test działania. */
    private fun local(req: Http.Head, out: OutputStream) {
        when (req.target.substringBefore('?')) {
            "/proxy.pac" -> Http.writeSimple(out, 200, "OK", pac(), "application/x-ns-proxy-autoconfig")
            "/ping" -> Http.writeSimple(out, 200, "OK", "tarcza")
            else -> Http.writeSimple(out, 404, "Not Found", "")
        }
    }

    /** Ruch bez odszyfrowania — przekazywany bajt w bajt z bezpiecznymi limitami czasu. */
    private fun tunnel(client: Socket, clientIn: InputStream, host: String, port: Int) {
        Socket().use { up ->
            up.tcpNoDelay = true
            up.keepAlive = true
            up.connect(InetSocketAddress(host, port), 15_000)
            up.soTimeout = TUNNEL_IDLE_TIMEOUT_MS
            client.soTimeout = TUNNEL_IDLE_TIMEOUT_MS
            pipeBoth(client, clientIn, client.getOutputStream(), up, up.getInputStream(), up.getOutputStream())
        }
    }

    private fun pipeBoth(
        aSock: Socket,
        aIn: InputStream,
        aOut: OutputStream,
        bSock: Socket,
        bIn: InputStream,
        bOut: OutputStream,
    ) {
        val done = java.util.concurrent.CountDownLatch(1)
        val pump = Runnable {
            try {
                runCatching { aIn.copyTo(bOut); bOut.flush() }
            } finally {
                runCatching { bSock.shutdownOutput() }
                done.countDown()
            }
        }
        val submitted = runCatching { pool.execute(pump) }.isSuccess
        if (!submitted) Thread(null, pump, "tarcza-web-pipe", 256L * 1024L).apply { isDaemon = true; start() }
        runCatching { bIn.copyTo(aOut); aOut.flush() }
        runCatching { aSock.shutdownOutput() }
        runCatching { aSock.close() }
        runCatching { bSock.close() }
        runCatching { done.await(1_000, TimeUnit.MILLISECONDS) }
    }

    /** Filtrowana strona: TLS z przeglądarką (lokalny certyfikat) ↔ TLS z serwerem (pełna weryfikacja). */
    private fun mitm(client: Socket, clientIn: InputStream, host: String, port: Int) {
        val ctx = ca.serverContext(host)
        // Bajty już wczytane do bufora (gdyby przeglądarka wysłała ClientHello od razu) trafiają do warstwy TLS.
        val n = clientIn.available()
        val consumed = if (n > 0) ByteArray(n).also { clientIn.readNBytes(it, 0, n) }.inputStream() else null
        val tls = ctx.socketFactory.createSocket(client, consumed, true) as SSLSocket
        tls.useClientMode = false
        tls.sslParameters = tls.sslParameters.apply { applicationProtocols = arrayOf("http/1.1") }
        tls.startHandshake()
        val bIn = BufferedInputStream(tls.inputStream)
        val bOut = tls.outputStream
        var upstream: SSLSocket? = null
        var upIn: BufferedInputStream? = null
        var upOut: OutputStream? = null
        try {
            while (true) {
                // Bezczynne gniazda keep-alive Chrome zamykamy po 12 s, żeby zwolnić wątki przy wielu kartach.
                tls.soTimeout = CLIENT_KEEPALIVE_TIMEOUT_MS
                val req = Http.readHead(bIn) ?: break
                tls.soTimeout = UPSTREAM_IO_TIMEOUT_MS
                val path = req.target
                if (path.startsWith("/__tarcza__/")) {
                    val acceptsGzip = req.header("accept-encoding")?.contains("gzip", ignoreCase = true) == true
                    serveOwn(host, path, acceptsGzip, bOut)
                    Http.skipBody(bIn, req, isRequest = true)
                    if (req.header("connection")?.equals("close", true) == true) break
                    continue
                }
                val pageHost = req.header("referer")?.let { runCatching { URI(it).host }.getOrNull() }
                    ?: req.header("origin")?.let { runCatching { URI(it).host }.getOrNull() } ?: host
                val type = WebFilter.typeFromFetchDest(req.header("sec-fetch-dest"), req.header("upgrade"))
                var targetPath = path
                val runClearUrls = clearUrlsEnabled()
                if ('?' in targetPath && (runClearUrls || filter.removeParamRules > 0) && (req.method == "GET" || req.method == "HEAD") && !isAuthPath(targetPath)) {
                    cleanRequestPath(host, targetPath, pageHost, runClearUrls = runClearUrls)?.let { (newPath, removedCount) ->
                        targetPath = newPath
                        req.target = targetPath
                        count(paramsCleaned, removedCount.toLong())
                    }
                }
                val url = "https://$host$targetPath"
                val allowedByUser = blocker.isUserAllowed(host) || blocker.isUserAllowed(pageHost)
                val m = if (type == WebFilter.Type.DOCUMENT || allowedByUser) null else filter.match(WebFilter.Request(url, type, pageHost))
                if (m != null) {
                    count(blocked)
                    blocker.recordWeb(host + targetPath.take(80), m.rule)
                    Http.skipBody(bIn, req, isRequest = true)
                    writeBlockedResponse(type, m.redirect, bOut)
                    if (req.header("connection")?.equals("close", true) == true) break
                    continue
                }
                val clientAcceptsGzip = req.header("accept-encoding")?.contains("gzip", ignoreCase = true) == true
                val wantsHtml = type == WebFilter.Type.DOCUMENT ||
                    type == WebFilter.Type.SUBDOCUMENT ||
                    (type == WebFilter.Type.OTHER && req.header("accept")?.let { it.contains("text/html", true) || it.contains("application/xhtml+xml", true) } == true)
                if (wantsHtml) {
                    // Tylko dla HTML prosimy o gzip/deflate (bez brotli/zstd), żeby móc wstrzyknąć CSS/JS;
                    // zasoby statyczne (JS/CSS/obrazy/JSON) zachowują natywną kompresję Brotli/zstd z Chrome!
                    req.set("accept-encoding", "gzip, deflate")
                    if (type == WebFilter.Type.DOCUMENT) {
                        // Usuwamy warunkowe nagłówki tylko dla głównego dokumentu, żeby 304 nie serwowało starego HTML bez CSS.
                        req.remove("if-none-match")
                        req.remove("if-modified-since")
                    }
                }
                req.remove("proxy-connection")

                // RFC 9112 §9.6: upIn/upOut trzymamy POZA pętlą keep-alive (nigdy nie gubimy zbuforowanych bajtów!),
                // a dla bezpiecznych GET/HEAD powtarzamy raz połączenie, gdy serwer zamknął bezczynny socket.
                val canRetryReused = (req.method == "GET" || req.method == "HEAD") && !Http.hasBody(req, isRequest = true, method = req.method)
                var resp: Http.Head? = null
                var activeUp: SSLSocket? = null
                var activeIn: BufferedInputStream? = null
                for (attempt in 0..1) {
                    val reused = upstream?.takeIf { !it.isClosed } != null
                    val up = upstream?.takeIf { !it.isClosed } ?: connectUpstream(host, port).also {
                        upstream = it
                        upIn = BufferedInputStream(it.inputStream)
                        upOut = it.outputStream
                    }
                    val uIn = upIn!!
                    val uOut = upOut!!
                    val head = try {
                        uOut.write(req.bytes())
                        Http.copyBody(bIn, uOut, req, isRequest = true)
                        uOut.flush()
                        Http.readResponseHead(uIn)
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

                // Usuwamy Alt-Svc (h3=":443"), żeby Chrome nie uciekł na HTTP/3 QUIC z pominięciem filtra.
                resp.remove("alt-svc")

                // Czyszczenie parametrów śledzących także w nagłówku przekierowania 3xx Location.
                if (resp.status in 300..399 && runClearUrls) {
                    val loc = resp.header("location")
                    if (loc != null && '?' in loc) {
                        cleanRedirectLocation(host, loc, pageHost)?.let { (newLoc, removedCount) ->
                            resp.set("Location", newLoc)
                            count(paramsCleaned, removedCount.toLong())
                        }
                    }
                }

                if (resp.status == 101) {
                    tls.soTimeout = TUNNEL_IDLE_TIMEOUT_MS
                    up.soTimeout = TUNNEL_IDLE_TIMEOUT_MS
                    bOut.write(resp.bytes())
                    bOut.flush()
                    pipeBoth(tls, bIn, bOut, up, uIn, uOut)
                    return
                }
                val declaredLen = resp.header("content-length")?.trim()?.toLongOrNull()
                val ctLower = resp.header("content-type")?.lowercase().orEmpty()
                val html = resp.status == 200 &&
                    req.method != "HEAD" &&
                    wantsHtml &&
                    (declaredLen == null || declaredLen <= MAX_HTML_BYTES) &&
                    ("text/html" in ctLower || "application/xhtml+xml" in ctLower)
                if (html) {
                    val raw = Http.readBody(uIn, resp, req.method) ?: break
                    val decoded = decode(raw, resp.header("content-encoding"))
                    if (decoded != null) {
                        val phish = io.github.jack4b.shield.engine.web.HtmlPhishingGuard.inspect(host, decoded)
                        if (phish != null) {
                            count(blocked)
                            blocker.recordWeb(host, "Phishing HTML (${phish.brand})")
                            Http.writeSimple(bOut, 403, "Forbidden", phishingPage(host, phish.reason), "text/html; charset=utf-8", keepAlive = true)
                            continue
                        }
                        count(pages)
                        val body = if (!allowedByUser) {
                            val filteredHtml = if (type == WebFilter.Type.DOCUMENT) filter.filterHtml(host, decoded) else decoded
                            val htmlFiltered = filteredHtml !== decoded
                            // Ramki iframe (SUBDOCUMENT) dostają wyłącznie lekkie reguły domenowe (/s.css), bez tysięcy ogólnych
                            // selektorów — Chrome nie musi budować wielkiego StyleEngine w każdej z 10–15 ramek na karcie!
                            val isSubdoc = type == WebFilter.Type.SUBDOCUMENT
                            val css = if (isSubdoc) subCss(host) else css(host)
                            val cssPath = if (isSubdoc) "/__tarcza__/s.css" else "/__tarcza__/c.css"
                            val cspHeader = resp.header("content-security-policy")
                            // Skrypty Tarczy (Anty-Adblock + Extended CSS) tylko w głównym dokumencie (nie w każdej ramce iframe).
                            val allowJs = type == WebFilter.Type.DOCUMENT && !WebFilter.isScriptBlockedByCsp(cspHeader)
                            val anti = if (allowJs) antiAdblockJs(host) else null
                            val js = if (allowJs) extendedJs(host) else null
                            val cssHref = if (css.isEmpty) null else "$cssPath?v=${css.hash}"
                            val antiHref = if (anti == null || anti.isEmpty) null else "/__tarcza__/a.js?v=${anti.hash}"
                            val jsHref = if (js == null || js.isEmpty) null else "/__tarcza__/e.js?v=${js.hash}"
                            val injectedScript = antiHref != null || jsHref != null
                            if (cssHref != null || injectedScript || htmlFiltered) {
                                if (cssHref != null || injectedScript) {
                                    resp.mapHeader("content-security-policy") {
                                        WebFilter.allowSelfAssetsInCsp(it, allowStyle = cssHref != null, allowScript = injectedScript)
                                    }
                                }
                                resp.remove("etag")
                                resp.remove("last-modified")
                            }
                            if (cssHref == null && !injectedScript) {
                                filteredHtml
                            } else {
                                val nonce = if (injectedScript) WebFilter.extractScriptNonce(cspHeader) else null
                                WebFilter.injectAssets(
                                    filteredHtml,
                                    cssHref = cssHref,
                                    jsHref = jsHref,
                                    scriptNonce = nonce,
                                    antiAdblockJsHref = antiHref,
                                )
                            }
                        } else {
                            decoded
                        }
                        resp.remove("content-encoding"); resp.remove("transfer-encoding"); resp.remove("content-length")
                        val outBody = if (clientAcceptsGzip && body.size >= GZIP_MIN_BYTES) {
                            resp.set("Content-Encoding", "gzip")
                            gzipFast(body)
                        } else {
                            body
                        }
                        resp.set("content-length", outBody.size.toString())
                        bOut.write(resp.bytes())
                        bOut.write(outBody)
                    } else {
                        resp.remove("transfer-encoding"); resp.set("content-length", raw.size.toString())
                        bOut.write(resp.bytes())
                        bOut.write(raw)
                    }
                    bOut.flush()
                } else {
                    bOut.write(resp.bytes())
                    Http.copyBody(uIn, bOut, resp, isRequest = false, method = req.method)
                    bOut.flush()
                    // Treść bez długości i bez „chunked” kończy się zamknięciem — przeglądarka też musi to zobaczyć.
                    if (Http.closeDelimited(resp, req.method)) break
                }
                if (resp.header("connection")?.equals("close", true) == true) {
                    runCatching { up.close() }
                    upstream = null
                    upIn = null
                    upOut = null
                }
                if (req.header("connection")?.equals("close", true) == true) break
            }
        } catch (e: javax.net.ssl.SSLHandshakeException) {
            // Certyfikat serwera nieprawidłowy — nigdy nie przepuszczamy po cichu.
            runCatching { Http.writeSimple(bOut, 502, "Bad Gateway", errorPage(host, e.message), "text/html; charset=utf-8") }
        } finally {
            runCatching { upstream?.close() }
            runCatching { tls.close() }
        }
    }

    private fun connectUpstream(host: String, port: Int): SSLSocket {
        val s = upstreamTls().socketFactory.createSocket() as SSLSocket
        s.tcpNoDelay = true
        s.keepAlive = true
        s.sslParameters = s.sslParameters.apply {
            endpointIdentificationAlgorithm = "HTTPS"
            serverNames = listOf(SNIHostName(host))
            applicationProtocols = arrayOf("http/1.1")
        }
        s.connect(resolve(host, port), 15_000)
        s.soTimeout = UPSTREAM_IO_TIMEOUT_MS
        s.startHandshake()
        return s
    }

    /** Zwykły HTTP przez proxy (rzadko — filtrowane strony to HTTPS): przekazanie bez zmian. */
    private fun plainProxy(req: Http.Head, input: InputStream, out: OutputStream, free: Boolean) {
        val u = runCatching { URI(req.target) }.getOrNull() ?: return Http.writeSimple(out, 400, "Bad Request", "")
        val host = u.host ?: return Http.writeSimple(out, 400, "Bad Request", "")
        if (!free && blocker.isBlockedHost(host)) return Http.writeSimple(out, 403, "Forbidden", "")
        Socket().use { up ->
            up.connect(InetSocketAddress(host, if (u.port > 0) u.port else 80), 15_000)
            req.target = (u.rawPath ?: "/").ifEmpty { "/" } + (u.rawQuery?.let { "?$it" } ?: "")
            req.remove("proxy-connection")
            req.set("connection", "close")
            up.getOutputStream().write(req.bytes())
            Http.copyBody(input, up.getOutputStream(), req, isRequest = true)
            up.getOutputStream().flush()
            up.getInputStream().copyTo(out)
        }
    }

    private fun writeBlockedResponse(type: WebFilter.Type, redirect: String?, out: OutputStream) {
        val surrogate = io.github.jack4b.shield.engine.web.RedirectSurrogates.resolve(redirect)
        if (surrogate != null) {
            Http.writeBytes(
                out, 200, "OK", surrogate.bytes, surrogate.contentType, keepAlive = true, cache = true,
            )
            return
        }
        when (type) {
            WebFilter.Type.SUBDOCUMENT -> Http.writeBytes(
                out, 200, "OK", EMPTY_IFRAME_HTML, "text/html; charset=utf-8", keepAlive = true, cache = true,
            )
            WebFilter.Type.IMAGE -> Http.writeBytes(
                out, 200, "OK", TRANSPARENT_GIF_1X1, "image/gif", keepAlive = true, cache = true,
            )
            WebFilter.Type.STYLESHEET -> Http.writeSimple(
                out, 200, "OK", "/* tarcza */", "text/css; charset=utf-8", keepAlive = true, cache = true,
            )
            WebFilter.Type.PING -> Http.writeBytes(
                out, 204, "No Content", ByteArray(0), "text/plain", keepAlive = true, cache = true,
            )
            else -> Http.writeSimple(out, 403, "Forbidden", "", keepAlive = true, cache = true)
        }
    }

    private fun serveOwn(host: String, path: String, acceptsGzip: Boolean, out: OutputStream) {
        when {
            path.startsWith("/__tarcza__/c.css") ->
                serveCachedAsset(css(host), "text/css; charset=utf-8", acceptsGzip, out)
            path.startsWith("/__tarcza__/s.css") ->
                serveCachedAsset(subCss(host), "text/css; charset=utf-8", acceptsGzip, out)
            path.startsWith("/__tarcza__/a.js") ->
                serveCachedAsset(antiAdblockJs(host), "application/javascript; charset=utf-8", acceptsGzip, out)
            path.startsWith("/__tarcza__/e.js") ->
                serveCachedAsset(extendedJs(host), "application/javascript; charset=utf-8", acceptsGzip, out)
            else ->
                Http.writeSimple(out, 200, "OK", "tarcza", keepAlive = true)
        }
    }

    private fun serveCachedAsset(cached: CachedAsset, contentType: String, acceptsGzip: Boolean, out: OutputStream) {
        if (cached.isEmpty) {
            Http.writeBytes(out, 200, "OK", ByteArray(0), contentType, keepAlive = true, cache = true)
        } else if (acceptsGzip && cached.gzipBytes != null) {
            Http.writeBytes(
                out, 200, "OK", cached.gzipBytes, contentType, keepAlive = true, cache = true, contentEncoding = "gzip",
            )
        } else {
            val plain = cached.plainBytes ?: GZIPInputStream(cached.gzipBytes!!.inputStream()).use { it.readBytes() }
            Http.writeBytes(out, 200, "OK", plain, contentType, keepAlive = true, cache = true)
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
            CachedAsset("0", null, null, true)
        } else {
            val utf8 = text.toByteArray(Charsets.UTF_8)
            val hash = MessageDigest.getInstance("SHA-1").digest(utf8).take(6).joinToString("") { "%02x".format(it) }
            if (utf8.size >= GZIP_MIN_BYTES) {
                CachedAsset(hash, gzipFast(utf8), null, false)
            } else {
                CachedAsset(hash, null, utf8, false)
            }
        }
        synchronized(cache) {
            cache[host] = created
        }
        return created
    }

    private fun gzipFast(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size / 4 + 64)
        object : GZIPOutputStream(out) {
            init { def.setLevel(Deflater.BEST_SPEED) }
        }.use { it.write(data) }
        return out.toByteArray()
    }

    private fun decode(raw: ByteArray, enc: String?): ByteArray? = runCatching {
        when (enc?.lowercase()?.trim()) {
            null, "", "identity" -> raw
            "gzip", "x-gzip" -> GZIPInputStream(raw.inputStream()).use { it.readBytes() }
            "deflate" -> runCatching { InflaterInputStream(raw.inputStream()).use { it.readBytes() } }
                .getOrElse { InflaterInputStream(raw.inputStream(), Inflater(true)).use { it.readBytes() } }
            else -> null
        }
    }.getOrNull()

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

    private fun count(c: AtomicLong, delta: Long = 1L) {
        val today = java.time.LocalDate.now()
        if (today != day) { day = today; blocked.set(0); pages.set(0); paramsCleaned.set(0) }
        c.addAndGet(delta)
        val throttle = blocker.uiThrottleMs
        if (throttle <= 0L) {
            _state.value = _state.value.copy(
                blockedToday = blocked.get(),
                pagesToday = pages.get(),
                paramsCleanedToday = paramsCleaned.get(),
            )
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastUiEmitMs >= throttle) {
            lastUiEmitMs = now
            uiEmitPending.set(false)
            _state.value = _state.value.copy(
                blockedToday = blocked.get(),
                pagesToday = pages.get(),
                paramsCleanedToday = paramsCleaned.get(),
            )
        } else if (uiEmitPending.compareAndSet(false, true)) {
            blocker.scheduleUi(throttle) {
                uiEmitPending.set(false)
                lastUiEmitMs = System.currentTimeMillis()
                _state.value = _state.value.copy(
                    blockedToday = blocked.get(),
                    pagesToday = pages.get(),
                    paramsCleanedToday = paramsCleaned.get(),
                )
            }
        }
    }

    private fun errorPage(host: String, reason: String?) = """<!doctype html><meta charset="utf-8"><title>Tarcza</title>
        <body style="font-family:sans-serif;background:#0A0F1A;color:#EBF0F7;padding:40px">
        <h2 style="color:#FB7185">Tarcza zatrzymała połączenie z $host</h2>
        <p>Certyfikat serwera jest nieprawidłowy albo ktoś podszywa się pod tę stronę. Tarcza nie przepuszcza takich połączeń.</p>
        <p style="color:#7E8DA6;font-family:monospace">${reason.orEmpty().replace("<", "&lt;").take(300)}</p></body>"""

    private fun phishingPage(host: String, reason: String) = """<!doctype html><meta charset="utf-8"><title>Tarcza — Ostrzeżenie przed phishingiem</title>
        <body style="font-family:sans-serif;background:#0A0F1A;color:#EBF0F7;padding:40px;max-width:720px;margin:auto">
        <h2 style="color:#FB7185">🛡️ Tarcza zablokowała podejrzaną stronę ($host)</h2>
        <p>Wykryto formularz próbujący wyłudzić kod BLIK lub dane logowania do banku na niezweryfikowanej domenie.</p>
        <p style="color:#FBBF24;font-family:monospace">${reason.replace("<", "&lt;").take(300)}</p>
        <p style="color:#7E8DA6">Nie podawaj na tej stronie haseł, kodów BLIK ani danych karty.</p></body>"""

    /** Test działania: połączenie przez serwer Tarczy z prawdziwym uzgadnianiem TLS z jej certyfikatem (bez sieci). */
    fun selfTest(host: String = sites().firstOrNull() ?: "wp.pl"): Result<String> = runCatching {
        val port = _state.value.port.takeIf { _state.value.running } ?: error("Serwer filtrowania nie działa")
        val caCert = ca.cert ?: error("Brak certyfikatu")
        val trust = java.security.KeyStore.getInstance("PKCS12").apply { load(null, null); setCertificateEntry("ca", caCert) }
        val tmf = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm()).apply { init(trust) }
        val ctx = SSLContext.getInstance("TLS").apply { init(null, tmf.trustManagers, null) }
        Socket().use { s ->
            s.connect(InetSocketAddress("127.0.0.1", port), 3_000)
            s.soTimeout = 5_000
            s.getOutputStream().write("CONNECT $host:443 HTTP/1.1\r\nHost: $host:443\r\n\r\n".toByteArray())
            val inp = BufferedInputStream(s.getInputStream())
            val head = Http.readResponseHead(inp) ?: error("Brak odpowiedzi")
            require(head.status == 200) { "CONNECT: ${head.status}" }
            val tls = ctx.socketFactory.createSocket(s, "127.0.0.1", port, true) as SSLSocket
            tls.sslParameters = tls.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS"; serverNames = listOf(SNIHostName(host)) }
            tls.startHandshake()
            tls.outputStream.write("GET /__tarcza__/ping HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n".toByteArray())
            val r = Http.readResponseHead(BufferedInputStream(tls.inputStream)) ?: error("Brak odpowiedzi TLS")
            require(r.status == 200) { "HTTP ${r.status}" }
            "Połączenie z $host przez Tarczę: certyfikat zaakceptowany, filtr odpowiada"
        }
    }

    companion object {
        val PORTS = (8899 downTo 8890).toList()
        private const val MAX_DESKTOP_GENERIC_CSS = 1_200
        private const val MAX_ASSET_CACHE = 32
        private const val CLIENT_KEEPALIVE_TIMEOUT_MS = 12_000
        private const val UPSTREAM_IO_TIMEOUT_MS = 30_000
        private const val TUNNEL_IDLE_TIMEOUT_MS = 120_000
        private const val UI_EMIT_THROTTLE_MS = 350L
        private const val MAX_HTML_BYTES = 10L * 1024 * 1024
        private const val GZIP_MIN_BYTES = 1_024
        private val LIST_PRIORITY = listOf(
            "majkiit_abp", "majkiit_ublock", "pl_anti_adblock", "ublock_quick_fixes",
            "ublock_filters", "pl_cookies", "pl_annoy", "pl_social", "easylist", "easyprivacy",
        )
        private val ANTI_ADBLOCK_DEFAULT_IDS = setOf(
            "majkiit_ublock", "pl_anti_adblock", "ublock_quick_fixes", "ublock_filters", "pl_annoy",
        )
        private val UNIVERSAL_COSMETIC_RULES = listOf(
            "##iframe[src*=\"doubleclick.net\"]",
            "##iframe[src*=\"googlesyndication.com\"]",
            "##iframe[id^=\"google_ads_iframe\"]",
            "##[id^=\"div-gpt-ad\"]",
            "##.taboola-container",
            "##[id^=\"taboola-\"]",
            "##.OUTBRAIN",
            "##[data-widget-id^=\"AR_\"]",
            "##.fc-ab-root",
            "##.fc-monetization-dialog-container",
            "##.fc-dialog-overlay",
            "##.cookie-banner",
            "##.cookie-notice",
            "###onetrust-consent-sdk",
            "###didomi-host",
            "###cmpbox",
            "###qc-cmp2-container",
            "wykop.pl##.pub-slot-wrapper",
            "wykop.pl##.pub-slot",
        )
        private val EMPTY_IFRAME_HTML: ByteArray =
            "<!doctype html><meta charset=utf-8><meta name=\"tarcza-blocked\" content=\"1\"><style>html,body{margin:0;padding:0;display:none}</style>".toByteArray(Charsets.UTF_8)
        private val TRANSPARENT_GIF_1X1: ByteArray = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00, 0x80.toByte(), 0x00, 0x00,
            0x00, 0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x21, 0xF9.toByte(), 0x04,
            0x01, 0x00, 0x00, 0x00, 0x00, 0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
            0x02, 0x01, 0x44, 0x00, 0x3B,
        )

        /** Strony z dużą liczbą reklam podawanych z własnych domen (DNS ich nie zatrzyma). */
        val DEFAULT_SITES = setOf(
            "wp.pl", "wpimg.pl", "o2.pl", "money.pl", "pudelek.pl", "abczdrowie.pl", "dobreprogramy.pl", "fotoblogia.pl",
            "komorkomania.pl", "gadzetomania.pl", "autokult.pl", "parenting.pl", "kafeteria.pl", "benchmark.pl",
            "onet.pl", "interia.pl", "gazeta.pl", "plotek.pl", "sport.pl", "tvn24.pl", "fakt.pl", "se.pl", "natemat.pl",
            "wykop.pl", "donald.pl",
        )

        /** Szybkie zestawy stron (1-tap w Ochrona → Filtrowanie stron). */
        val SITE_PRESETS: List<Pair<String, Set<String>>> = listOf(
            "Polskie portale" to setOf("wp.pl", "wpimg.pl", "o2.pl", "onet.pl", "interia.pl", "gazeta.pl", "tvn24.pl", "wykop.pl", "donald.pl"),
            "Wiadomości i sport" to setOf("sport.pl", "przegladsportowy.onet.pl", "meczyki.pl", "fakt.pl", "se.pl", "natemat.pl", "rmf24.pl", "donald.pl"),
            "Tech i moto" to setOf("dobreprogramy.pl", "benchmark.pl", "komorkomania.pl", "spidersweb.pl", "purepc.pl", "autokult.pl", "moto.pl", "wykop.pl"),
        )

        /** Domeny bankowe, rządowe i eID (PL/UK/DE/DK/BE/EU), których Tarcza nigdy nie odszyfrowuje w proxy HTTPS. */
        val PROTECTED_BANKING_DOMAINS: Set<String> = setOf(
            // PL: rząd, eID, zdrowie
            "gov.pl", "pacjent.gov.pl", "mobywatel.gov.pl", "epuap.gov.pl", "podatki.gov.pl", "zus.pl", "nfz.gov.pl", "etoll.gov.pl", "login.gov.pl", "kir.pl",
            // PL: banki
            "pkobp.pl", "ipko.pl", "pekao.com.pl", "pekao24.pl", "mbank.pl", "ing.pl", "ingbank.pl", "mojeing.pl",
            "santander.pl", "bankmillennium.pl", "aliorbank.pl", "bnpparibas.pl", "velobank.pl", "credit-agricole.pl",
            "nestbank.pl", "citibank.pl", "bosbank.pl", "pocztowy.pl", "toyotabank.pl", "sgb.pl", "bankbps.pl", "blik.com",
            // UK
            "gov.uk", "barclays.co.uk", "barclays.com", "barclaycard.co.uk", "lloydsbank.co.uk", "lloydsbank.com",
            "halifax.co.uk", "bankofscotland.co.uk", "hsbc.co.uk", "hsbc.com", "firstdirect.com",
            "natwest.com", "rbs.co.uk", "santander.co.uk", "nationwide.co.uk", "tsb.co.uk",
            "metrobankonline.co.uk", "virginmoney.com", "co-operativebank.co.uk", "starlingbank.com", "monzo.com", "chase.co.uk",
            // DE / DK / BE / EU / Global
            "sparkasse.de", "deutsche-bank.de", "postbank.de", "commerzbank.de", "ing.de", "dkb.de", "n26.com", "vr.de",
            "mitid.dk", "e-boks.dk", "borger.dk", "danskebank.dk", "nordea.dk", "jyskebank.dk", "mobilepay.dk",
            "itsme-id.com", "itsme.be", "kbc.be", "belfius.be", "bnpparibasfortis.be", "ing.be", "argenta.be", "payconiq.be",
            "revolut.com", "wise.com", "paypal.com", "klarna.com",
        )

        fun isProtectedBankingDomain(host: String): Boolean {
            val h = host.lowercase().trimEnd('.')
            return io.github.jack4b.shield.engine.web.LocalCa.isSensitiveDomain(h) ||
                PROTECTED_BANKING_DOMAINS.any { h == it || h.endsWith(".$it") }
        }

        private const val GH = "https://raw.githubusercontent.com"
        val CATALOG = listOf(
            WebList("majkiit_abp", "Polskie Filtry", "$GH/MajkiIT/polish-ads-filter/master/polish-adblock-filters/adblock.txt", true, "reklamy na polskich stronach, także wp.pl"),
            WebList("majkiit_ublock", "Polskie Filtry — uBlock / Anty-Adblock", "$GH/MajkiIT/polish-ads-filter/master/polish-adblock-filters/adblock_ublock.txt", true, "skryptlety i Extended CSS (Wykop, Donald, WP, Onet, Interia)"),
            WebList("pl_anti_adblock", "Polskie Filtry Anty-Adblock", "$GH/olegwukr/polish-privacy-filters/master/anti-adblock-suplement.txt", true, "ukrywanie blokera przed komunikatami na polskich stronach"),
            WebList("ublock_quick_fixes", "uBlock Quick Fixes (Anty-Adblock)", "$GH/uBlockOrigin/uAssets/master/filters/quick-fixes.txt", true, "codzienne poprawki anty-adblock (Google Funding Choices, Admiral…)"),
            WebList("ublock_filters", "uBlock Filters (Anty-Adblock)", "$GH/uBlockOrigin/uAssets/master/filters/filters.txt", true, "główna baza skryptletów i surogatów \$redirect="),
            WebList("easylist", "EasyList", "$GH/easylist/easylist/gh-pages/easylist.txt", true, "reklamy — lista światowa"),
            WebList("easyprivacy", "EasyPrivacy", "$GH/easylist/easylist/gh-pages/easyprivacy.txt", true, "trackery i statystyki"),
            WebList("pl_cookies", "Polskie Filtry RODO-Ciasteczkowe", "$GH/MajkiIT/polish-ads-filter/master/cookies_filters/adblock_cookies.txt", true, "okienka zgody na ciasteczka"),
            WebList("pl_annoy", "Polskie Filtry Irytujące", "$GH/FiltersHeroes/PolishAnnoyanceFilters/master/PPB.txt", true, "puste ramki, wyskakujące okna, newslettery, „czytaj też”"),
            WebList("pl_social", "Polskie Filtry Społecznościowe", "$GH/MajkiIT/polish-ads-filter/master/adblock_social_filters/adblock_social_list.txt", false, "przyciski i wtyczki serwisów społecznościowych"),
        )
    }
}

/** Minimalny HTTP/1.1 do serwera pośredniczącego: nagłówki, długość treści, kodowanie „chunked”. */
object Http {
    class Head(var first: String, val headers: MutableList<Pair<String, String>>) {
        val method get() = first.substringBefore(' ')
        var target: String
            get() = first.split(' ').getOrElse(1) { "" }
            set(v) { val p = first.split(' ').toMutableList(); if (p.size > 1) p[1] = v; first = p.joinToString(" ") }
        val status get() = first.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
        fun header(name: String) = headers.firstOrNull { it.first.equals(name, true) }?.second
        fun remove(name: String) { headers.removeAll { it.first.equals(name, true) } }
        fun set(name: String, value: String) { remove(name); headers += name to value }
        fun mapHeader(name: String, transform: (String) -> String) {
            for (i in headers.indices) {
                if (headers[i].first.equals(name, true)) {
                    headers[i] = headers[i].first to transform(headers[i].second)
                }
            }
        }
        fun bytes(): ByteArray = buildString {
            append(first).append("\r\n")
            headers.forEach { (k, v) -> append(k).append(": ").append(v).append("\r\n") }
            append("\r\n")
        }.toByteArray(Charsets.ISO_8859_1)
    }

    private fun readLine(i: InputStream): String? {
        val b = ByteArrayOutputStream()
        while (true) {
            val c = i.read()
            if (c < 0) return if (b.size() == 0) null else b.toString(Charsets.ISO_8859_1)
            if (c == '\n'.code) return b.toString(Charsets.ISO_8859_1).trimEnd('\r')
            b.write(c)
            if (b.size() > 65_536) error("Za długi wiersz")
        }
    }

    fun readHead(i: InputStream): Head? {
        var first = readLine(i) ?: return null
        while (first.isEmpty()) first = readLine(i) ?: return null
        val headers = mutableListOf<Pair<String, String>>()
        while (true) {
            val l = readLine(i) ?: break
            if (l.isEmpty()) break
            val c = l.indexOf(':')
            if (c > 0) headers += l.substring(0, c).trim() to l.substring(c + 1).trim()
            if (headers.size > 200) error("Za dużo nagłówków")
        }
        return Head(first, headers)
    }

    fun readResponseHead(i: InputStream): Head? {
        while (true) {
            val h = readHead(i) ?: return null
            // 100 Continue — pomijamy i czekamy na właściwą odpowiedź.
            if (h.status == 100) continue
            return h
        }
    }

    fun hasBody(h: Head, isRequest: Boolean, method: String?): Boolean = when {
        isRequest -> h.header("content-length")?.toLongOrNull()?.let { it > 0 } == true || h.header("transfer-encoding")?.contains("chunked", true) == true
        method == "HEAD" || h.status in 100..199 || h.status == 204 || h.status == 304 -> false
        else -> true
    }

    /** Przekazuje treść komunikatu bez zmian (także „chunked” — bajt w bajt). */
    fun copyBody(i: InputStream, o: OutputStream, h: Head, isRequest: Boolean, method: String? = null) {
        if (!hasBody(h, isRequest, method)) return
        when {
            h.header("transfer-encoding")?.contains("chunked", true) == true -> chunked(i, o, null)
            h.header("content-length") != null -> copyN(i, o, h.header("content-length")!!.toLong())
            !isRequest -> i.copyTo(o) // do zamknięcia połączenia
        }
    }

    fun closeDelimited(h: Head, method: String?) = hasBody(h, false, method) &&
        h.header("content-length") == null && h.header("transfer-encoding")?.contains("chunked", true) != true

    fun skipBody(i: InputStream, h: Head, isRequest: Boolean) = copyBody(i, OutputStream.nullOutputStream(), h, isRequest)

    /** Cała treść (rozkodowane „chunked”), maks. 16 MB; null = za duża / błąd. */
    fun readBody(i: InputStream, h: Head, method: String?): ByteArray? = runCatching {
        val b = ByteArrayOutputStream()
        if (!hasBody(h, false, method)) return@runCatching b.toByteArray()
        when {
            h.header("transfer-encoding")?.contains("chunked", true) == true -> chunked(i, OutputStream.nullOutputStream(), b)
            h.header("content-length") != null -> copyN(i, b, h.header("content-length")!!.toLong())
            else -> i.copyTo(b)
        }
        require(b.size() <= 16 * 1024 * 1024)
        b.toByteArray()
    }.getOrNull()

    private fun copyN(i: InputStream, o: OutputStream, n: Long) {
        var left = n
        val buf = ByteArray(32 * 1024)
        while (left > 0) {
            val r = i.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (r < 0) break
            o.write(buf, 0, r)
            left -= r
        }
    }

    /** „chunked”: [raw] dostaje bajty bez zmian, [decoded] — samą treść. */
    private fun chunked(i: InputStream, raw: OutputStream, decoded: OutputStream?) {
        while (true) {
            val line = readLine(i) ?: return
            raw.write((line + "\r\n").toByteArray(Charsets.ISO_8859_1))
            val size = line.substringBefore(';').trim().toLongOrNull(16) ?: return
            if (size == 0L) {
                while (true) {
                    val t = readLine(i) ?: return
                    raw.write((t + "\r\n").toByteArray(Charsets.ISO_8859_1))
                    if (t.isEmpty()) return
                }
            }
            copyN(i, if (decoded != null) TeeOut(raw, decoded) else raw, size)
            val crlf = readLine(i) ?: return
            raw.write((crlf + "\r\n").toByteArray(Charsets.ISO_8859_1))
        }
    }

    private class TeeOut(val a: OutputStream, val b: OutputStream) : OutputStream() {
        override fun write(x: Int) { a.write(x); b.write(x) }
        override fun write(x: ByteArray, off: Int, len: Int) { a.write(x, off, len); b.write(x, off, len) }
    }

    fun writeSimple(o: OutputStream, code: Int, reason: String, body: String, type: String = "text/plain; charset=utf-8", keepAlive: Boolean = false, cache: Boolean = false) {
        writeBytes(o, code, reason, body.toByteArray(Charsets.UTF_8), type, keepAlive, cache)
    }

    fun writeBytes(
        o: OutputStream,
        code: Int,
        reason: String,
        body: ByteArray,
        type: String = "text/plain; charset=utf-8",
        keepAlive: Boolean = false,
        cache: Boolean = false,
        contentEncoding: String? = null,
    ) {
        val h = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            if (code != 204) {
                append("Content-Type: $type\r\nContent-Length: ${body.size}\r\n")
                if (contentEncoding != null) append("Content-Encoding: $contentEncoding\r\nVary: Accept-Encoding\r\n")
            }
            append(if (cache) "Cache-Control: max-age=3600\r\n" else "Cache-Control: no-store\r\n")
            append(if (keepAlive) "Connection: keep-alive\r\n" else "Connection: close\r\n")
            append("\r\n")
        }
        o.write(h.toByteArray(Charsets.ISO_8859_1))
        if (code != 204 && body.isNotEmpty()) o.write(body)
        o.flush()
    }
}
