package io.github.jack4b.shield.desktop

import io.github.jack4b.shield.engine.dns.DnsFilter
import io.github.jack4b.shield.engine.dns.DnsLink
import io.github.jack4b.shield.engine.dns.DnsQuery
import io.github.jack4b.shield.engine.dns.DnsResponse
import io.github.jack4b.shield.engine.dns.DnsTransportSelector
import io.github.jack4b.shield.engine.dns.DnsVerdict
import io.github.jack4b.shield.engine.dns.DomainSet
import io.github.jack4b.shield.engine.dns.FilterListParser
import io.github.jack4b.shield.engine.dns.ListSubscription
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Lista filtrów — identyfikatory jak w telefonie (`FilterCatalog`), więc kopia zapasowa przenosi wybór list. */
data class ListDef(val id: String, val name: String, val url: String, val group: String, val defaultOn: Boolean = false, val custom: Boolean = false)

object Catalog {
    private const val GH = "https://raw.githubusercontent.com"
    val builtin = listOf(
        ListDef("majkiit_ads", "Polskie Filtry — reklamy", "$GH/MajkiIT/polish-ads-filter/master/polish-pihole-filters/adservers.txt", "Polskie", true),
        ListDef("majkiit_scam", "Polskie Filtry — oszustwa", "$GH/MajkiIT/polish-ads-filter/master/polish-pihole-filters/hostfile.txt", "Polskie", true),
        ListDef("majkiit_abp", "Polskie Filtry — reguły domenowe", "$GH/MajkiIT/polish-ads-filter/master/polish-adblock-filters/adblock.txt", "Polskie", true),
        ListDef("kad_przekrety", "KAD — Przekręty", "$GH/FiltersHeroes/KAD/master/sections/przekrety.txt", "Polskie", true),
        ListDef("kadhosts", "KADhosts (pełna lista KAD)", "$GH/FiltersHeroes/KADhosts/master/KADhosts.txt", "Polskie"),
        ListDef("hagezi_light", "HaGeZi Light", "$GH/hagezi/dns-blocklists/main/wildcard/light-onlydomains.txt", "Reklamy", true),
        ListDef("hagezi_popup", "HaGeZi PopupAds (wyskakujące okna)", "$GH/hagezi/dns-blocklists/main/wildcard/popupads-onlydomains.txt", "Reklamy", true),
        ListDef("hagezi_multi", "HaGeZi Multi Normal", "$GH/hagezi/dns-blocklists/main/wildcard/multi-onlydomains.txt", "Reklamy"),
        ListDef("hagezi_pro", "HaGeZi Pro", "$GH/hagezi/dns-blocklists/main/wildcard/pro-onlydomains.txt", "Reklamy"),
        ListDef("hagezi_pro_plus", "HaGeZi Pro++ (agresywna)", "$GH/hagezi/dns-blocklists/main/wildcard/pro.plus-onlydomains.txt", "Reklamy"),
        ListDef("adguard_dns", "AdGuard DNS filter", "$GH/AdguardTeam/AdGuardSDNSFilter/gh-pages/Filters/filter.txt", "Reklamy"),
        ListDef("stevenblack", "StevenBlack hosts", "$GH/StevenBlack/hosts/master/hosts", "Reklamy"),
        ListDef("onehosts_lite", "1Hosts Lite", "$GH/badmojr/1Hosts/master/Lite/domains.wildcards", "Reklamy"),
        ListDef("oisd_small", "OISD small", "https://small.oisd.nl/domainswild2", "Reklamy"),
        ListDef("peter_lowe", "Peter Lowe", "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=nohtml&showintro=0&mimetype=plaintext", "Reklamy"),
        ListDef("hagezi_win", "Telemetria Windows / Office (HaGeZi)", "$GH/hagezi/dns-blocklists/main/wildcard/native.winoffice-onlydomains.txt", "Prywatność", true),
        ListDef("hagezi_apple", "Telemetria Apple / OEM (HaGeZi)", "$GH/hagezi/dns-blocklists/main/wildcard/native.apple-onlydomains.txt", "Prywatność"),
        ListDef("easyprivacy", "EasyPrivacy", "$GH/easylist/easylist/gh-pages/easyprivacy.txt", "Prywatność"),
        ListDef("easylist", "EasyList", "$GH/easylist/easylist/gh-pages/easylist.txt", "Prywatność"),
        ListDef("hagezi_fake", "HaGeZi Fake (fałszywe sklepy)", "$GH/hagezi/dns-blocklists/main/wildcard/fake-onlydomains.txt", "Bezpieczeństwo", true),
        // Na komputerze bazy bezpieczeństwa są zwykłymi listami blokera (w telefonie to osobne bazy linków).
        ListDef("cert_polska", "CERT Polska — niebezpieczne strony", "https://hole.cert.pl/domains/v2/domains.txt", "Bezpieczeństwo", true),
        ListDef("hagezi_tif", "HaGeZi Threat Intelligence (mini)", "$GH/hagezi/dns-blocklists/main/wildcard/tif.mini-onlydomains.txt", "Bezpieczeństwo", true),
        ListDef("hagezi_dyndns", "HaGeZi DynDNS (ochrona przed phishingiem)", "$GH/hagezi/dns-blocklists/main/wildcard/dyndns-onlydomains.txt", "Bezpieczeństwo"),
        ListDef("hagezi_gambling", "Hazard (HaGeZi)", "$GH/hagezi/dns-blocklists/main/wildcard/gambling.medium-onlydomains.txt", "Kategorie"),
        ListDef("hagezi_nsfw", "Dla dorosłych (HaGeZi)", "$GH/hagezi/dns-blocklists/main/wildcard/nsfw-onlydomains.txt", "Kategorie"),
        ListDef("hagezi_social", "Media społecznościowe (HaGeZi)", "$GH/hagezi/dns-blocklists/main/wildcard/social-onlydomains.txt", "Kategorie"),
    )
    val defaults: Set<String> = builtin.filter { it.defaultOn }.map { it.id }.toSet()
}

/**
 * Serwery DNS — nazwy jak `DnsUpstream` w telefonie. [udp] to także stały adres serwera DoH: Tarcza sama odpowiada nim na pytanie
 * o nazwę tego serwera, więc szyfrowany DNS nie potrzebuje ani jednego zapytania bez szyfrowania (WireGuard z blokadą ruchu i tak je odrzuca).
 */
enum class Upstream(val label: String, val doh: String?, val udp: String) {
    QUAD9("Quad9 (DoH)", "https://dns.quad9.net/dns-query", "9.9.9.9"),
    CLOUDFLARE("Cloudflare (DoH)", "https://cloudflare-dns.com/dns-query", "1.1.1.1"),
    ADGUARD("AdGuard bez filtrowania (DoH)", "https://unfiltered.adguard-dns.com/dns-query", "94.140.14.140"),
    GOOGLE("Google (DoH)", "https://dns.google/dns-query", "8.8.8.8"),
    CUSTOM("Własny adres DoH", null, "9.9.9.9"),
}

/** Rodzaj blokady — jak liczniki na Starcie telefonu: reklamy i trackery, zagrożenia (bazy bezpieczeństwa), Twoje reguły. */
enum class BlockKind { NONE, AD, THREAT, RULE, WEB }

data class LogEntry(val id: Long, val date: LocalDate, val time: LocalTime, val host: String, val kind: BlockKind, val reason: String) {
    val blocked: Boolean get() = kind != BlockKind.NONE
}

/** Jeden dzień statystyk (plik `stats/<data>.json`). */
data class DayStat(val date: LocalDate, val queries: Long, val blocked: Long, val threats: Long)

data class BlockerState(
    val running: Boolean = false,
    val error: String? = null,
    val domains: Int = 0,
    val todayQueries: Long = 0,
    val todayBlocked: Long = 0,
    val todayThreats: Long = 0,
    val todayRules: Long = 0,
    val cnameBlocked: Long = 0,
    val rebindingBlocked: Long = 0,
    /** Jak zapytania wychodzą teraz z komputera (szyfrowany, chwilowo zwykły, brak odpowiedzi). */
    val dnsLink: DnsLink = DnsLink.AS_CONFIGURED,
    val hourly: List<Int> = List(24) { 0 },
    val top: List<Pair<String, Int>> = emptyList(),
    val log: List<LogEntry> = emptyList(),
)

/**
 * Bloker reklam dla Windows: lokalny serwer DNS (127.0.0.1 i ::1, port 53) z tym samym filtrem co VPN w telefonie
 * (`DnsFilter`, `FilterListParser`, `DnsQuery`) oraz ochroną CNAME cloaking, DNS Rebinding i pamięcią podręczną 60 s.
 * Dozwolone zapytania idą szyfrowanym DNS (DoH po HTTP/2), a gdy DoH zawiedzie — zwykłym UDP przez 30 s
 * (widoczne w [BlockerState.dnsLink]) albo wcale, gdy włączono „Tylko szyfrowany DNS” ([strictDns]).
 */
class Blocker(
    private val store: Store,
    private val dir: File = File(Store.defaultFile().parentFile, "lists"),
    private val port: Int = 53,
    internal val uiThrottleMs: Long = 0L,
    private val upstreamForward: ((ByteArray, String?) -> ByteArray?)? = null,
) {
    private val _state = MutableStateFlow(BlockerState())
    val state: StateFlow<BlockerState> = _state

    @Volatile private var filter = DnsFilter()
    @Volatile private var security = DomainSet.EMPTY
    @Volatile private var userAllowedSet = DomainSet.EMPTY
    @Volatile private var perList: Map<String, DomainSet> = emptyMap()
    private val statsDir = File(dir.parentFile ?: dir, "stats")
    private val threats = AtomicLong()
    private val rules = AtomicLong()
    val cnameHits = AtomicLong()
    val rebindingHits = AtomicLong()
    private val anomalyDetector = io.github.jack4b.shield.engine.dns.DnsAnomalyDetector()
    @Volatile var lastAnomaly: String? = null
        private set
    private val cache = ConcurrentHashMap<String, Pair<Long, ByteArray>>()
    private val saver = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "tarcza-stats").apply { isDaemon = true } }
    private val sockets = mutableListOf<DatagramSocket>()
    private val pool = ThreadPoolExecutor(
        4,
        32,
        30L,
        TimeUnit.SECONDS,
        ArrayBlockingQueue(512),
        { r -> Thread(r, "tarcza-dns").apply { isDaemon = true } },
        ThreadPoolExecutor.DiscardOldestPolicy(),
    )
    private val dohClient: HttpClient by lazy {
        HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_2)
            .connectTimeout(Duration.ofSeconds(4))
            .build()
    }
    private val ids = AtomicLong()
    private val log = ArrayDeque<LogEntry>()
    private val topToday = ConcurrentHashMap<String, Int>()
    private val hourly = IntArray(24)
    private val queries = AtomicLong()
    private val blockedCount = AtomicLong()
    @Volatile private var day = LocalDate.now()
    @Volatile private var lastPublishMs = 0L
    @Volatile private var lastTopSortMs = 0L
    @Volatile private var cachedTop: List<Pair<String, Int>> = emptyList()
    private val publishPending = AtomicBoolean(false)

    // Przed `init`: wczytanie statystyk dnia publikuje stan razem z [dnsLink].
    /** Droga zapytania: DoH, a przy błędzie zwykły DNS na 30 s albo — „Tylko szyfrowany” — wcale (wspólne z telefonem). */
    private val transport = DnsTransportSelector(
        dot = { _, _ -> null },
        doh = { url, q -> dohCall(url, q) },
        plain = { q -> udpCall(q) },
        onLink = { l -> dnsLink = l; _state.update { it.copy(dnsLink = l) } },
    )
    @Volatile private var dnsLink = DnsLink.AS_CONFIGURED

    // Podmieniane w testach.
    internal var dohCall: (String, ByteArray) -> ByteArray? = ::dohQuery
    internal var udpCall: (ByteArray) -> ByteArray? = ::udpQuery

    init {
        loadToday()
        saver.scheduleWithFixedDelay({ runCatching { saveToday() } }, 30, 30, TimeUnit.SECONDS)
    }

    internal fun scheduleUi(delayMs: Long, task: () -> Unit) {
        runCatching { saver.schedule({ runCatching(task) }, delayMs, TimeUnit.MILLISECONDS) }
    }

    // ---------------- konfiguracja (sekcja `adblock` kopii — te same klucze co w telefonie) ----------------
    fun enabledLists(): Set<String> = store.ss("adblock", "lists") ?: Catalog.defaults
    fun setList(id: String, on: Boolean) = store.setSs("adblock", "lists", if (on) enabledLists() + id else enabledLists() - id)
    fun customLists(): List<ListDef> = (store.ss("adblock", "custom_lists") ?: emptySet()).mapNotNull { e ->
        val p = e.split('\t')
        if (p.size < 3) null else ListDef(p[0], p[1], p[2], "Własne", custom = true)
    }
    fun allLists() = Catalog.builtin + customLists()
    fun userBlocked() = store.ss("adblock", "user_blocked") ?: emptySet()
    fun userAllowed() = store.ss("adblock", "user_allowed") ?: emptySet()
    fun setUserRule(domain: String, block: Boolean?) {
        store.setSs("adblock", "user_blocked", if (block == true) userBlocked() + domain else userBlocked() - domain)
        store.setSs("adblock", "user_allowed", if (block == false) userAllowed() + domain else userAllowed() - domain)
        cache.clear()
        rebuild()
    }
    fun upstream(): Upstream = runCatching { Upstream.valueOf(store.str("adblock", "upstream") ?: "QUAD9") }.getOrDefault(Upstream.QUAD9)
        .let { if (it == Upstream.CUSTOM && customDoh() == null) Upstream.QUAD9 else it }
    fun customDoh(): String? = store.str("adblock", "custom_doh")?.takeIf { it.startsWith("https://") }
    fun setUpstream(u: Upstream, custom: String? = null) {
        store.setStr("adblock", "upstream", u.name)
        if (custom != null) store.setStr("adblock", "custom_doh", custom.trim())
        networkChanged()
    }

    /** „Tylko szyfrowany DNS” — ten sam klucz co w telefonie, więc przechodzi z kopią. */
    fun strictDns() = store.bool("adblock", "strict_encrypted_dns") ?: false
    fun setStrictDns(v: Boolean) {
        store.setBool("adblock", "strict_encrypted_dns", v)
        networkChanged()
    }

    /** Inna sieć, VPN albo serwer: od razu spróbuj znowu szyfrowanego DNS i nie używaj starych odpowiedzi. */
    fun networkChanged() {
        cache.clear()
        transport.reset()
    }
    fun nxdomain() = store.bool("adblock", "nxdomain") ?: false
    fun setNxdomain(v: Boolean) = store.setBool("adblock", "nxdomain", v)
    fun cnameUncloaking() = store.bool("adblock", "cname_uncloaking") ?: true
    fun setCnameUncloaking(v: Boolean) { store.setBool("adblock", "cname_uncloaking", v); cache.clear() }
    fun dnsRebinding() = store.bool("adblock", "dns_rebinding") ?: true
    fun setDnsRebinding(v: Boolean) { store.setBool("adblock", "dns_rebinding", v); cache.clear() }
    fun pausedUntil(): Long = store.long("adblock", "paused_until") ?: 0L
    fun pause(minutes: Int) {
        store.setLong("adblock", "paused_until", if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L)
        cache.clear()
    }
    val paused: Boolean get() = pausedUntil() > System.currentTimeMillis()
    fun topTodaySnapshot(): Map<String, Int> = HashMap(topToday)

    fun listFile(id: String) = File(dir, "$id.txt")

    /** Pobiera listę; zwraca liczbę domen albo komunikat błędu. */
    fun download(list: ListDef): Result<Int> = runCatching {
        dir.mkdirs()
        val c = URI(list.url).toURL().openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 90_000
        c.setRequestProperty("User-Agent", "Tarcza (FOSS, Windows)")
        val code = c.responseCode
        require(code in 200..299) { "HTTP $code" }
        val text = c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
        val parsed = FilterListParser.parse(text)
        require(parsed.blocked.isNotEmpty()) {
            if (parsed.cosmetic + parsed.pathRules > 0) "Lista dla wtyczki przeglądarki (${parsed.cosmetic + parsed.pathRules} reguł), bez domen — dodaj ją w uBlock Origin" else "Plik nie zawiera domen"
        }
        val tmp = File(dir, "${list.id}.part")
        tmp.writeText(text)
        listFile(list.id).delete()
        tmp.renameTo(listFile(list.id))
        parsed.blocked.size
    }

    /** Link `abp:subscribe`, `ubo:subscribe` albo adres https → nowa lista (albo włączenie wbudowanej). */
    fun addList(input: String, name: String = ""): Result<String> = runCatching {
        val sub = ListSubscription.parse(input) ?: error("To nie jest adres listy")
        require(sub.isHttps) { "Adres musi zaczynać się od https://" }
        Catalog.builtin.firstOrNull { it.url.equals(sub.url, true) }?.let { b ->
            setList(b.id, true)
            download(b).getOrThrow()
            rebuild()
            return@runCatching "${b.name}: lista wbudowana — włączona"
        }
        val id = "custom_" + java.lang.Long.toHexString(DomainSet.hash(sub.url))
        val def = ListDef(id, name.ifBlank { sub.title ?: sub.url.substringAfter("://").substringBefore('/') }, sub.url, "Własne", custom = true)
        val n = download(def).getOrThrow()
        store.setSs("adblock", "custom_lists", (store.ss("adblock", "custom_lists") ?: emptySet()).filterNot { it.startsWith("$id\t") }.toSet() + "$id\t${def.name.replace('\t', ' ')}\t${def.url}")
        setList(id, true)
        rebuild()
        "${def.name}: dodano $n domen"
    }

    fun removeList(list: ListDef) {
        if (list.custom) store.setSs("adblock", "custom_lists", (store.ss("adblock", "custom_lists") ?: emptySet()).filterNot { it.startsWith("${list.id}\t") }.toSet())
        setList(list.id, false)
        listFile(list.id).delete()
        rebuild()
    }

    /** Odświeża włączone listy (te bez pliku albo wszystkie przy [all]). Zwraca błędy. */
    fun refresh(all: Boolean = false): List<String> {
        val on = enabledLists()
        val errors = allLists().filter { it.id in on && (all || !listFile(it.id).exists()) }
            .mapNotNull { l -> download(l).exceptionOrNull()?.let { "${l.name}: ${it.message}" } }
        rebuild()
        return errors
    }

    /** Buduje filtr z pobranych plików włączonych list i reguł użytkownika. */
    fun rebuild() {
        val on = enabledLists()
        val blocked = DomainSet.Builder()
        val allowed = DomainSet.Builder()
        val sec = DomainSet.Builder()
        val sets = mutableMapOf<String, DomainSet>()
        allLists().filter { it.id in on }.forEach { l ->
            val f = listFile(l.id)
            if (f.exists()) runCatching { FilterListParser.parse(f.readText()) }.getOrNull()?.let { r ->
                blocked.addAll(r.blocked)
                allowed.addAll(r.allowed)
                if (l.group == SECURITY) sec.addAll(r.blocked)
                sets[l.id] = DomainSet.Builder().addAll(r.blocked).build()
            }
        }
        perList = sets
        security = sec.build()
        // Firefox: kanarek DoH → bez szyfrowania omijającego Tarczę (jak w telefonie).
        blocked.add(FIREFOX_CANARY)
        val b = blocked.build()
        val uAllowed = DomainSet.Builder().addAll(userAllowed()).build()
        userAllowedSet = uAllowed
        filter = DnsFilter(b, allowed.build(), DomainSet.Builder().addAll(userBlocked()).build(), uAllowed)
        cache.clear()
        _state.value = _state.value.copy(domains = b.size)
    }

    // ---------------- serwer DNS ----------------
    /** Adres IPv4, na którym słucha serwer (127.0.0.1, a gdy zajęty — inny adres pętli zwrotnej). */
    @Volatile var boundV4: String? = null
        private set
    @Volatile var boundV6: String? = null
        private set

    /** Przepuszczone zapytanie (strażnik zdalnego pulpitu szuka wśród nich stron banków). */
    @Volatile var onHost: ((String) -> Unit)? = null

    /** Domeny „Programów bez filtra”, które teraz działają (dokładne nazwy, bez subdomen) — ustawia [Programs]. */
    @Volatile var programHosts: Set<String> = emptySet()
        set(v) {
            if (v != field) cache.clear()
            field = v
        }

    /**
     * Czy domena była przed chwilą zablokowana jako reklama, tracker albo adres w sieci domowej. Groźnych stron i reguł
     * użytkownika program nie odblokuje. Przeglądarka nie dostaje wyjątku od ochrony routera (DNS Rebinding).
     */
    @Synchronized
    fun blockedForProgram(host: String, browser: Boolean = false): Boolean {
        val since = java.time.LocalDateTime.now().minusSeconds(PROGRAM_WINDOW_S)
        return log.any { e ->
            e.host == host && java.time.LocalDateTime.of(e.date, e.time) >= since &&
                (e.kind == BlockKind.AD || (!browser && e.reason.startsWith(REBINDING)))
        }
    }

    /** Zapytania testowe (Test działania) i próby szyfrowanego DNS przeglądarek. */
    val testHits = AtomicLong()
    val dohAttempts = AtomicLong()
    @Volatile var lastDohHost: String? = null
        private set

    private fun bind(addr: String): DatagramSocket? = runCatching {
        DatagramSocket(null as java.net.SocketAddress?).apply {
            reuseAddress = false
            bind(InetSocketAddress(InetAddress.getByName(addr), this@Blocker.port))
        }
    }.getOrNull()

    @Synchronized
    fun start() {
        if (sockets.isNotEmpty()) return
        rebuild()
        // 127.0.0.1:53 bywa zajęty (udostępnianie internetu, Hyper-V / WSL, Docker) — wtedy inny adres 127.x,
        // Windows i tak pyta adres ustawiony przez Tarczę ([WinDns.enable] dostaje faktyczny adres).
        val v4 = V4_CANDIDATES.firstNotNullOfOrNull { a -> bind(a)?.let { a to it } }
        val v6 = bind("::1")
        boundV4 = v4?.first
        boundV6 = if (v6 != null) "::1" else null
        listOfNotNull(v4?.second, v6).forEach { s ->
            sockets += s
            Thread({ serve(s) }, "tarcza-dns-${s.localAddress.hostAddress}").apply { isDaemon = true }.start()
        }
        _state.value = _state.value.copy(
            running = v4 != null,
            error = if (v4 == null) {
                v6?.let { runCatching { it.close() } }
                sockets.clear()
                val owner = WinDns.portOwner(port)
                "Port $port jest zajęty${owner?.let { " przez: $it" } ?: ""} — serwer DNS Tarczy nie może wystartować."
            } else {
                null
            },
        )
    }

    /** Zapytanie wprost do serwera Tarczy (Test działania): odpowiedź albo null, gdy nie odpowiada w 2 s. */
    fun queryLocal(name: String, type: Int = DnsQuery.TYPE_A): ByteArray? {
        val addr = boundV4 ?: return null
        return runCatching {
            DatagramSocket().use { s ->
                s.soTimeout = 2_000
                val q = buildQuery(name, type)
                s.send(DatagramPacket(q, q.size, InetAddress.getByName(addr), port))
                val buf = ByteArray(1500)
                val p = DatagramPacket(buf, buf.size)
                s.receive(p)
                buf.copyOf(p.length)
            }
        }.getOrNull()
    }

    /** Czas zapytania o example.com przez szyfrowany DNS (ms) albo null, gdy serwer DoH nie odpowiada. */
    fun upstreamTest(): Pair<Boolean, Long>? {
        val q = buildQuery("example.com", DnsQuery.TYPE_A)
        val u = upstream()
        val doh = if (u == Upstream.CUSTOM) customDoh() else u.doh
        val t0 = System.nanoTime()
        doh?.let { dohCall(it, q) }?.let { return true to (System.nanoTime() - t0) / 1_000_000 }
        if (strictDns()) return null
        val t1 = System.nanoTime()
        return udpCall(q)?.let { false to (System.nanoTime() - t1) / 1_000_000 }
    }

    @Synchronized
    fun stop() {
        sockets.forEach { runCatching { it.close() } }
        sockets.clear()
        runCatching { saveToday() }
        _state.value = _state.value.copy(running = false)
    }

    private fun serve(socket: DatagramSocket) {
        val buf = ByteArray(4096)
        while (!socket.isClosed) {
            val packet = DatagramPacket(buf, buf.size)
            runCatching { socket.receive(packet) }.onFailure { return }
            val data = packet.data.copyOf(packet.length)
            val from = packet.socketAddress
            pool.execute { runCatching { answer(data)?.let { socket.send(DatagramPacket(it, it.size, from)) } } }
        }
    }

    /** Odpowiedź na jedno zapytanie: blokada z filtra albo odpowiedź serwera nadrzędnego (z CNAME cloaking, DNS Rebinding i cache). */
    internal fun answer(data: ByteArray): ByteArray? {
        val q = DnsQuery.parse(data) ?: return forward(data, null)
        val host = q.name.lowercase().trimEnd('.')
        // Test działania: zawsze blokowana, bez statystyk — sprawdza, czy Windows pyta Tarczę.
        if (host == TEST_DOMAIN || host.endsWith(".$TEST_DOMAIN")) {
            testHits.incrementAndGet()
            return q.blockedResponse()
        }
        // Szyfrowany DNS przeglądarek (Chrome, Edge, Firefox) omijałby Tarczę — blokada, przeglądarka wraca do DNS systemu.
        if (blockBrowserDoh() && host != ownDohHost() && DOH_HOSTS.any { host == it || host.endsWith(".$it") }) {
            dohAttempts.incrementAndGet()
            lastDohHost = host
            return q.blockedResponse(nxdomain = true)
        }
        // Nazwa serwera DoH Tarczy: stały adres od ręki, bez pytania kogokolwiek zwykłym DNS.
        val builtin = upstream().takeIf { it != Upstream.CUSTOM }
        if (builtin != null && host == ownDohHost() && (q.type == DnsQuery.TYPE_A || q.type == DnsQuery.TYPE_AAAA)) {
            return q.addressResponse(InetAddress.getByName(builtin.udp).address, null)
        }
        val decided = if (paused && host != FIREFOX_CANARY) null else filter.decide(host)
        // Program bez filtra: nigdy nie odblokowuje groźnych stron ani własnych reguł „blokuj”.
        val forProgram = host in programHosts && decided?.reason?.startsWith("Twoja lista") != true && !security.matches(host)
        val decision = decided.takeUnless { forProgram }
        val block = decision?.verdict == DnsVerdict.BLOCK
        val reason = if (forProgram) "Program bez filtra" else decision?.reason.orEmpty()
        val userExplicitAllow = forProgram || (!block && reason.startsWith("Twoja"))
        if (block) {
            val kind = when {
                reason.startsWith("Twoja lista") -> BlockKind.RULE
                security.matches(host) -> BlockKind.THREAT
                else -> BlockKind.AD
            }
            if (host != FIREFOX_CANARY) record(host, kind, reason)
            return q.blockedResponse(nxdomain = nxdomain() || host == FIREFOX_CANARY)
        }

        val cacheKey = "$host:${q.type}"
        val fromCache = if (!paused && !userExplicitAllow && host != FIREFOX_CANARY) getCached(cacheKey, data) else null
        val resp = fromCache ?: coalescedForward(cacheKey, data, host)
        if (resp != null && forProgram && DnsResponse.extractCnames(resp).any(security::matches)) {
            record(host, BlockKind.THREAT, "Program bez filtra: groźna domena pod aliasem")
            return q.blockedResponse(nxdomain = nxdomain())
        }
        if (resp != null && fromCache == null && !paused && !userExplicitAllow && host != FIREFOX_CANARY) {
            // 1. Ochrona przed CNAME cloaking (tracker ukryty pod subdomeną odwiedzanej strony)
            if (cnameUncloaking()) {
                val cnames = DnsResponse.extractCnames(resp)
                for (cname in cnames) {
                    val cd = filter.decide(cname)
                    if (cd.verdict == DnsVerdict.BLOCK) {
                        cnameHits.incrementAndGet()
                        val kind = if (security.matches(cname)) BlockKind.THREAT else BlockKind.AD
                        record(host, kind, "CNAME cloaking ($cname)")
                        return q.blockedResponse(nxdomain = nxdomain())
                    }
                }
            }
            // 2. Ochrona przed DNS Rebinding (IPv4 i IPv6: publiczna domena → prywatny adres LAN/router)
            if (dnsRebinding()) {
                val reboundIp = io.github.jack4b.shield.engine.dns.DnsRebindingGuard.findReboundAddress(host, resp)
                if (reboundIp != null) {
                    rebindingHits.incrementAndGet()
                    record(host, BlockKind.THREAT, "$REBINDING ($reboundIp)")
                    return q.blockedResponse(nxdomain = true)
                }
            }
            // Zapisujemy w cache dopiero po pozytywnej weryfikacji CNAME i DNS Rebinding — trafienia z cache są natychmiastowe!
            putCached(cacheKey, resp)
        }
        // 3. Detektor anomalii DGA (nagły skok losowych domen malware na komputerze)
        if (!paused && host != FIREFOX_CANARY) {
            anomalyDetector.record("windows", "Windows", host)?.let { alert ->
                lastAnomaly = "Wykryto anomalię DNS (DGA): ${alert.uniqueSuspiciousCount} losowych domen w minutę (np. ${alert.sampleDomain})"
            }
        }
        onHost?.invoke(host)
        // Kanarek Firefoksa to sprawa techniczna — nie liczy się jako blokada.
        if (host != FIREFOX_CANARY) record(host, BlockKind.NONE, reason)
        // „Tylko szyfrowany”: program od razu wie, że się nie udało, zamiast czekać na limit czasu.
        return resp ?: if (strictDns()) q.failureResponse() else null
    }

    private val inFlightDns = ConcurrentHashMap<String, java.util.concurrent.CompletableFuture<ByteArray?>>()

    private fun getCached(key: String, reqData: ByteArray): ByteArray? {
        val now = System.currentTimeMillis()
        cache[key]?.let { (exp, body) ->
            if (exp > now && body.size >= 12) {
                return body.copyOf().also { it[0] = reqData[0]; it[1] = reqData[1] }
            }
            cache.remove(key)
        }
        return null
    }

    private fun putCached(key: String, resp: ByteArray) {
        if (resp.size >= 12 && (resp[3].toInt() and 0x0F) == 0) {
            if (cache.size >= 2_000) cache.clear()
            cache[key] = (System.currentTimeMillis() + CACHE_TTL_MS) to resp.copyOf()
        }
    }

    /** Deduplikacja równoległych zapytań o tę samą domenę (np. kilka kart Chrome naraz → 1 zapytanie DoH). */
    private fun coalescedForward(key: String, data: ByteArray, host: String): ByteArray? {
        val own = java.util.concurrent.CompletableFuture<ByteArray?>()
        val existing = inFlightDns.putIfAbsent(key, own)
        if (existing != null) {
            val shared = runCatching { existing.get(5, TimeUnit.SECONDS) }.getOrNull() ?: return null
            return if (shared.size >= 12) shared.copyOf().also { it[0] = data[0]; it[1] = data[1] } else null
        }
        return try {
            val res = forward(data, host)
            own.complete(res)
            res
        } catch (t: Throwable) {
            own.complete(null)
            null
        } finally {
            inFlightDns.remove(key, own)
        }
    }

    /** Czy domena jest blokowana (dla serwera filtrowania stron — CONNECT do zablokowanej domeny nie wychodzi). */
    fun isBlockedHost(host: String): Boolean = !paused && filter.decide(host.lowercase()).verdict == DnsVerdict.BLOCK

    /** Czy użytkownik dodał jawnie regułę „zezwól” dla tej domeny lub jej domeny nadrzędnej. */
    fun isUserAllowed(host: String): Boolean = userAllowedSet.matches(host.lowercase().trimEnd('.'))

    /** Element strony zablokowany przez filtrowanie HTTPS (statystyki i Zdarzenia jak przy DNS). */
    fun recordWeb(what: String, rule: String) = record(what, BlockKind.WEB, rule)

    fun blockBrowserDoh() = store.bool("adblock", "block_browser_doh") ?: true
    fun setBlockBrowserDoh(v: Boolean) = store.setBool("adblock", "block_browser_doh", v)

    private fun ownDohHost(): String? {
        val u = upstream()
        val doh = if (u == Upstream.CUSTOM) customDoh() else u.doh
        return doh?.let { runCatching { URI(it).host?.lowercase() }.getOrNull() }
    }

    /** Liczba domen pobranej i włączonej listy (null = nie wczytana). */
    fun listDomains(id: String): Int? = perList[id]?.size

    /** Nazwa bazy bezpieczeństwa zawierającej domenę (do oceny linków na ekranie Sprawdź). */
    fun securitySource(host: String): String? {
        val h = host.lowercase().trimEnd('.')
        if (!security.matches(h)) return null
        val names = allLists().associate { it.id to it.name }
        return allLists().filter { it.group == SECURITY }.firstOrNull { perList[it.id]?.matches(h) == true }?.let { names[it.id] } ?: "Bazy zagrożeń"
    }

    /** „Dlaczego zablokowana?” — wszystkie źródła blokady domeny (scalony filtr nie pamięta pochodzenia). */
    fun explain(host: String): List<String> {
        val h = host.lowercase().trimEnd('.')
        val out = mutableListOf<String>()
        DomainSet.Builder().addAll(userAllowed()).build().matchedSuffix(h)?.let { out += "Twoja reguła „zezwól”: $it" }
        DomainSet.Builder().addAll(userBlocked()).build().matchedSuffix(h)?.let { out += "Twoja reguła „blokuj”: $it" }
        val names = allLists().associate { it.id to it.name }
        perList.forEach { (id, set) -> set.matchedSuffix(h)?.let { out += "Lista ${names[id] ?: id}: $it" } }
        return out
    }

    private fun forward(data: ByteArray, host: String?): ByteArray? {
        upstreamForward?.let { return it(data, host) }
        val u = upstream()
        val doh = if (u == Upstream.CUSTOM) customDoh() else u.doh
        // Nazwę własnego serwera DoH Windows (i Java) rozwiązuje przez Tarczę — to jedno pytanie musi iść UDP, inaczej pętla.
        if (host != null && host == ownDohHost()) return udpCall(data)
        return transport.forward(data, null, doh, strictDns())
    }

    private fun udpQuery(data: ByteArray): ByteArray? = runCatching {
        DatagramSocket().use { s ->
            s.soTimeout = 3_000
            s.send(DatagramPacket(data, data.size, InetAddress.getByName(upstream().udp), 53))
            val buf = ByteArray(4096)
            val p = DatagramPacket(buf, buf.size)
            s.receive(p)
            buf.copyOf(p.length)
        }
    }.getOrNull()

    private fun dohQuery(url: String, payload: ByteArray): ByteArray? {
        // Serwer zamyka bezczynne połączenie bez uprzedzenia, a Java nie ponawia POST-a — jedna szybka powtórka,
        // żeby zwykłe zamknięcie nie wyglądało na awarię szyfrowanego DNS.
        repeat(2) {
            try {
                val req = HttpRequest.newBuilder(URI(url))
                    .timeout(Duration.ofSeconds(4))
                    .header("Content-Type", "application/dns-message")
                    .header("Accept", "application/dns-message")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(payload))
                    .build()
                val resp = dohClient.send(req, HttpResponse.BodyHandlers.ofByteArray())
                return if (resp.statusCode() == 200) resp.body().takeIf { it.size >= 12 } else null
            } catch (_: java.net.http.HttpTimeoutException) {
                return null
            } catch (_: java.net.ConnectException) {
                return null
            } catch (_: java.io.IOException) {
                // powtórka
            } catch (_: Exception) {
                return null
            }
        }
        return null
    }

    @Synchronized
    private fun record(host: String, kind: BlockKind, reason: String) {
        val today = LocalDate.now()
        if (today != day) {
            saveToday()
            day = today
            queries.set(0); blockedCount.set(0); threats.set(0); rules.set(0); topToday.clear(); hourly.fill(0)
            cachedTop = emptyList()
            lastTopSortMs = 0L
        }
        queries.incrementAndGet()
        val blocked = kind != BlockKind.NONE
        if (kind == BlockKind.THREAT) threats.incrementAndGet()
        if (kind == BlockKind.RULE) rules.incrementAndGet()
        if (blocked) {
            blockedCount.incrementAndGet()
            hourly[LocalTime.now().hour]++
            if (topToday.size < 5_000 || topToday.containsKey(host)) topToday.merge(host, 1, Int::plus)
        }
        log.addFirst(LogEntry(ids.incrementAndGet(), today, LocalTime.now(), host, kind, reason))
        while (log.size > 500) log.removeLast()
        if (uiThrottleMs <= 0L) {
            publish(forceTop = topToday.size <= 20)
        } else {
            val now = System.currentTimeMillis()
            if (now - lastPublishMs >= uiThrottleMs) {
                publishPending.set(false)
                publish(forceTop = false)
            } else if (publishPending.compareAndSet(false, true)) {
                scheduleUi(uiThrottleMs) { flushPublishedState() }
            }
        }
    }

    @Synchronized
    private fun flushPublishedState() {
        publishPending.set(false)
        publish(forceTop = true)
    }

    private fun publish(forceTop: Boolean = true) {
        val now = System.currentTimeMillis()
        lastPublishMs = now
        if (forceTop || topToday.size <= 20 || now - lastTopSortMs >= 2_000L) {
            cachedTop = topToday.entries.sortedByDescending { it.value }.take(10).map { it.key to it.value }
            lastTopSortMs = now
        }
        _state.value = _state.value.copy(
            todayQueries = queries.get(), todayBlocked = blockedCount.get(), todayThreats = threats.get(), todayRules = rules.get(),
            cnameBlocked = cnameHits.get(), rebindingBlocked = rebindingHits.get(), dnsLink = dnsLink,
            hourly = hourly.toList(),
            top = cachedTop,
            log = log.toList(),
        )
    }

    // ---------------- statystyki dni (jak pliki dzienne blokera w telefonie) ----------------
    private fun dayFile(d: LocalDate) = File(statsDir, "$d.json")

    @Synchronized
    fun saveToday() {
        if (queries.get() == 0L) return
        statsDir.mkdirs()
        val top = org.json.JSONObject()
        topToday.entries.sortedByDescending { it.value }.take(300).forEach { top.put(it.key, it.value) }
        val j = org.json.JSONObject().put("queries", queries.get()).put("blocked", blockedCount.get())
            .put("threats", threats.get()).put("rules", rules.get()).put("hourly", org.json.JSONArray(hourly.toList())).put("top", top)
        val tmp = File(statsDir, "$day.tmp")
        tmp.writeText(j.toString())
        dayFile(day).delete()
        tmp.renameTo(dayFile(day))
        // Starsze niż 90 dni — usuwane.
        statsDir.listFiles()?.filter { f -> f.name.removeSuffix(".json").let { n -> runCatching { LocalDate.parse(n) }.getOrNull()?.isBefore(day.minusDays(90)) == true } }?.forEach { it.delete() }
    }

    private fun readDay(d: LocalDate): org.json.JSONObject? = runCatching { org.json.JSONObject(dayFile(d).readText()) }.getOrNull()

    @Synchronized
    private fun loadToday() {
        val j = readDay(day) ?: return
        queries.set(j.optLong("queries")); blockedCount.set(j.optLong("blocked"))
        threats.set(j.optLong("threats")); rules.set(j.optLong("rules"))
        j.optJSONArray("hourly")?.let { a -> for (i in 0 until minOf(24, a.length())) hourly[i] = a.optInt(i) }
        j.optJSONObject("top")?.let { t -> t.keys().forEach { k -> topToday[k] = t.optInt(k) } }
        publish()
    }

    /** Ostatnie [days] dni, od najstarszego; dziś — na żywo. */
    fun history(days: Int = 7): List<DayStat> = (days - 1 downTo 0).map { back ->
        val d = LocalDate.now().minusDays(back.toLong())
        if (d == day) DayStat(d, queries.get(), blockedCount.get(), threats.get())
        else readDay(d)?.let { DayStat(d, it.optLong("queries"), it.optLong("blocked"), it.optLong("threats")) } ?: DayStat(d, 0, 0, 0)
    }

    /** Najczęściej blokowane w ostatnich [days] dniach (dziś na żywo). */
    fun topDomains(days: Int): List<Pair<String, Int>> {
        if (days <= 1) return topToday.entries.sortedByDescending { it.value }.map { it.key to it.value }
        val sum = HashMap<String, Int>(topToday)
        for (back in 1 until days) readDay(LocalDate.now().minusDays(back.toLong()))?.optJSONObject("top")?.let { t ->
            t.keys().forEach { k -> sum.merge(k, t.optInt(k), Int::plus) }
        }
        return sum.entries.sortedByDescending { it.value }.map { it.key to it.value }
    }

    /** Licznik od początku: suma zapisanych dni + dziś, z datą pierwszego dnia. */
    fun lifetime(): Pair<Long, LocalDate?> {
        var total = blockedCount.get()
        var first: LocalDate? = if (total > 0) day else null
        statsDir.listFiles()?.forEach { f ->
            val d = runCatching { LocalDate.parse(f.name.removeSuffix(".json")) }.getOrNull() ?: return@forEach
            if (d == day) return@forEach
            val b = readDay(d)?.optLong("blocked") ?: 0
            if (b > 0) {
                total += b
                if (first == null || d.isBefore(first)) first = d
            }
        }
        return total to first
    }

    companion object {
        const val FIREFOX_CANARY = "use-application-dns.net"
        const val TEST_DOMAIN = "tarcza-test.example.com"
        val V4_CANDIDATES = listOf("127.0.0.1", "127.0.53.53", "127.53.0.1")

        /** Serwery DoH używane przez przeglądarki same z siebie — jak `BrowserDoh` w telefonie. */
        val DOH_HOSTS = listOf(
            "dns.google", "dns.google.com", "cloudflare-dns.com", "mozilla.cloudflare-dns.com", "chrome.cloudflare-dns.com",
            "dns.quad9.net", "dns9.quad9.net", "doh.opendns.com", "dns.nextdns.io", "doh.cleanbrowsing.org", "dns.adguard-dns.com",
            "doh.dns.sb", "dns.controld.com", "doh.mullvad.net", "dns.mullvad.net", "freedns.controld.com", "doh.libredns.gr",
        )

        /** Zapytanie DNS (RD=1) o [name]. */
        fun buildQuery(name: String, type: Int): ByteArray {
            val id = (System.nanoTime() and 0xFFFF).toInt()
            val labels = name.trimEnd('.').split('.').flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() }
            return byteArrayOf((id ushr 8).toByte(), id.toByte(), 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0) +
                labels.toByteArray() + byteArrayOf(0, (type ushr 8).toByte(), type.toByte(), 0, 1)
        }

        /** Pierwszy adres IPv4 z odpowiedzi (do sprawdzenia „0.0.0.0”). */
        fun firstA(resp: ByteArray): String? = if (resp.size >= 4 && resp.size > 16) {
            resp.copyOfRange(resp.size - 4, resp.size).joinToString(".") { (it.toInt() and 0xFF).toString() }
        } else {
            null
        }
        const val SECURITY = "Bezpieczeństwo"
        private const val CACHE_TTL_MS = 60_000L
        private const val REBINDING = "DNS Rebinding"
        /** Wpis w dzienniku Windows pojawia się po ok. 1 s, a odczyt jest co sekundę. */
        private const val PROGRAM_WINDOW_S = 15L
    }
}
