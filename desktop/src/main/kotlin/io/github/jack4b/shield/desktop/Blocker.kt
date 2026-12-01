package io.github.jack4b.shield.desktop

import io.github.jack4b.shield.engine.dns.DnsFilter
import io.github.jack4b.shield.engine.dns.DnsQuery
import io.github.jack4b.shield.engine.dns.DnsVerdict
import io.github.jack4b.shield.engine.dns.DomainSet
import io.github.jack4b.shield.engine.dns.FilterListParser
import io.github.jack4b.shield.engine.dns.ListSubscription
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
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
        ListDef("hagezi_multi", "HaGeZi Multi Normal", "$GH/hagezi/dns-blocklists/main/wildcard/multi-onlydomains.txt", "Reklamy"),
        ListDef("hagezi_pro", "HaGeZi Pro", "$GH/hagezi/dns-blocklists/main/wildcard/pro-onlydomains.txt", "Reklamy"),
        ListDef("adguard_dns", "AdGuard DNS filter", "$GH/AdguardTeam/AdGuardSDNSFilter/gh-pages/Filters/filter.txt", "Reklamy"),
        ListDef("stevenblack", "StevenBlack hosts", "$GH/StevenBlack/hosts/master/hosts", "Reklamy"),
        ListDef("onehosts_lite", "1Hosts Lite", "$GH/badmojr/1Hosts/master/Lite/domains.wildcards", "Reklamy"),
        ListDef("oisd_small", "OISD small", "https://small.oisd.nl/domainswild2", "Reklamy"),
        ListDef("peter_lowe", "Peter Lowe", "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=nohtml&showintro=0&mimetype=plaintext", "Reklamy"),
        ListDef("easyprivacy", "EasyPrivacy", "$GH/easylist/easylist/gh-pages/easyprivacy.txt", "Prywatność"),
        ListDef("easylist", "EasyList", "$GH/easylist/easylist/gh-pages/easylist.txt", "Prywatność"),
        ListDef("hagezi_fake", "HaGeZi Fake (fałszywe sklepy)", "$GH/hagezi/dns-blocklists/main/wildcard/fake-onlydomains.txt", "Bezpieczeństwo", true),
        // Na komputerze bazy bezpieczeństwa są zwykłymi listami blokera (w telefonie to osobne bazy linków).
        ListDef("cert_polska", "CERT Polska — niebezpieczne strony", "https://hole.cert.pl/domains/v2/domains.txt", "Bezpieczeństwo", true),
        ListDef("hagezi_tif", "HaGeZi Threat Intelligence (mini)", "$GH/hagezi/dns-blocklists/main/wildcard/tif.mini-onlydomains.txt", "Bezpieczeństwo", true),
        ListDef("hagezi_gambling", "Hazard (HaGeZi)", "$GH/hagezi/dns-blocklists/main/wildcard/gambling.medium-onlydomains.txt", "Kategorie"),
        ListDef("hagezi_nsfw", "Dla dorosłych (HaGeZi)", "$GH/hagezi/dns-blocklists/main/wildcard/nsfw-onlydomains.txt", "Kategorie"),
        ListDef("hagezi_social", "Media społecznościowe (HaGeZi)", "$GH/hagezi/dns-blocklists/main/wildcard/social-onlydomains.txt", "Kategorie"),
    )
    val defaults: Set<String> = builtin.filter { it.defaultOn }.map { it.id }.toSet()
}

/** Serwery DNS — nazwy jak `DnsUpstream` w telefonie. */
enum class Upstream(val label: String, val doh: String?, val udp: String) {
    QUAD9("Quad9 (DoH)", "https://dns.quad9.net/dns-query", "9.9.9.9"),
    CLOUDFLARE("Cloudflare (DoH)", "https://cloudflare-dns.com/dns-query", "1.1.1.1"),
    ADGUARD("AdGuard bez filtrowania (DoH)", "https://unfiltered.adguard-dns.com/dns-query", "94.140.14.140"),
    GOOGLE("Google (DoH)", "https://dns.google/dns-query", "8.8.8.8"),
    CUSTOM("Własny adres DoH", null, "9.9.9.9"),
}

data class LogEntry(val id: Long, val time: LocalTime, val host: String, val blocked: Boolean, val reason: String)

data class BlockerState(
    val running: Boolean = false,
    val error: String? = null,
    val domains: Int = 0,
    val todayQueries: Long = 0,
    val todayBlocked: Long = 0,
    val hourly: List<Int> = List(24) { 0 },
    val top: List<Pair<String, Int>> = emptyList(),
    val log: List<LogEntry> = emptyList(),
)

/**
 * Bloker reklam dla Windows: lokalny serwer DNS (127.0.0.1 i ::1, port 53) z tym samym filtrem co VPN w telefonie
 * (`DnsFilter`, `FilterListParser`, `DnsQuery`). Dozwolone zapytania idą szyfrowanym DNS (DoH), a gdy DoH zawiedzie —
 * zwykłym UDP. Windows kieruje się do niego dopiero po „Włącz ochronę” ([WinDns]).
 */
class Blocker(private val store: Store, private val dir: File = File(Store.defaultFile().parentFile, "lists"), private val port: Int = 53) {
    private val _state = MutableStateFlow(BlockerState())
    val state: StateFlow<BlockerState> = _state

    @Volatile private var filter = DnsFilter()
    private val sockets = mutableListOf<DatagramSocket>()
    private val pool = Executors.newFixedThreadPool(16) { r -> Thread(r, "tarcza-dns").apply { isDaemon = true } }
    private val ids = AtomicLong()
    private val log = ArrayDeque<LogEntry>()
    private val topToday = ConcurrentHashMap<String, Int>()
    private val hourly = IntArray(24)
    private val queries = AtomicLong()
    private val blockedCount = AtomicLong()
    @Volatile private var day = LocalDate.now()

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
        rebuild()
    }
    fun upstream(): Upstream = runCatching { Upstream.valueOf(store.str("adblock", "upstream") ?: "QUAD9") }.getOrDefault(Upstream.QUAD9)
        .let { if (it == Upstream.CUSTOM && customDoh() == null) Upstream.QUAD9 else it }
    fun customDoh(): String? = store.str("adblock", "custom_doh")?.takeIf { it.startsWith("https://") }
    fun setUpstream(u: Upstream, custom: String? = null) {
        store.setStr("adblock", "upstream", u.name)
        if (custom != null) store.setStr("adblock", "custom_doh", custom.trim())
    }
    fun nxdomain() = store.bool("adblock", "nxdomain") ?: false
    fun setNxdomain(v: Boolean) = store.setBool("adblock", "nxdomain", v)
    fun pausedUntil(): Long = store.long("adblock", "paused_until") ?: 0L
    fun pause(minutes: Int) = store.setLong("adblock", "paused_until", if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L)
    val paused: Boolean get() = pausedUntil() > System.currentTimeMillis()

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
        allLists().filter { it.id in on }.forEach { l ->
            val f = listFile(l.id)
            if (f.exists()) runCatching { FilterListParser.parse(f.readText()) }.getOrNull()?.let { r ->
                blocked.addAll(r.blocked)
                allowed.addAll(r.allowed)
            }
        }
        // Firefox: kanarek DoH → bez szyfrowania omijającego Tarczę (jak w telefonie).
        blocked.add(FIREFOX_CANARY)
        val b = blocked.build()
        filter = DnsFilter(b, allowed.build(), DomainSet.Builder().addAll(userBlocked()).build(), DomainSet.Builder().addAll(userAllowed()).build())
        _state.value = _state.value.copy(domains = b.size)
    }

    // ---------------- serwer DNS ----------------
    @Synchronized
    fun start() {
        if (sockets.isNotEmpty()) return
        rebuild()
        val errors = mutableListOf<String>()
        for (addr in listOf("127.0.0.1", "::1")) {
            runCatching { DatagramSocket(InetSocketAddress(InetAddress.getByName(addr), port)) }
                .onSuccess { s -> sockets += s; Thread({ serve(s) }, "tarcza-dns-$addr").apply { isDaemon = true }.start() }
                .onFailure { errors += "$addr:$port — ${it.message}" }
        }
        _state.value = _state.value.copy(
            running = sockets.isNotEmpty(),
            error = if (sockets.isEmpty()) "Nie można uruchomić serwera DNS (${errors.joinToString()}). Port $port może zajmować inny program." else null,
        )
    }

    @Synchronized
    fun stop() {
        sockets.forEach { runCatching { it.close() } }
        sockets.clear()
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

    /** Odpowiedź na jedno zapytanie: blokada z filtra albo odpowiedź serwera nadrzędnego. */
    internal fun answer(data: ByteArray): ByteArray? {
        val q = DnsQuery.parse(data) ?: return forward(data, null)
        val host = q.name.lowercase().trimEnd('.')
        val decision = if (paused && host != FIREFOX_CANARY) null else filter.decide(host)
        val block = decision?.verdict == DnsVerdict.BLOCK
        record(host, block, decision?.reason.orEmpty())
        return if (block) q.blockedResponse(nxdomain = nxdomain() || host == FIREFOX_CANARY) else forward(data, host)
    }

    private fun forward(data: ByteArray, host: String?): ByteArray? {
        val u = upstream()
        val doh = if (u == Upstream.CUSTOM) customDoh() else u.doh
        // Adres serwera DoH Windows (i Java) rozwiązuje przez Tarczę — to zapytanie musi iść UDP, inaczej pętla.
        val dohHost = doh?.let { runCatching { URI(it).host?.lowercase() }.getOrNull() }
        if (doh != null && host != dohHost) dohQuery(doh, data)?.let { return it }
        return runCatching {
            DatagramSocket().use { s ->
                s.soTimeout = 3_000
                s.send(DatagramPacket(data, data.size, InetAddress.getByName(u.udp), 53))
                val buf = ByteArray(4096)
                val p = DatagramPacket(buf, buf.size)
                s.receive(p)
                buf.copyOf(p.length)
            }
        }.getOrNull()
    }

    private fun dohQuery(url: String, payload: ByteArray): ByteArray? = runCatching {
        val c = URI(url).toURL().openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 4_000
        c.readTimeout = 4_000
        c.doOutput = true
        c.useCaches = false
        c.setRequestProperty("Content-Type", "application/dns-message")
        c.setRequestProperty("Accept", "application/dns-message")
        c.outputStream.use { it.write(payload) }
        if (c.responseCode != 200) {
            c.errorStream?.use { it.readBytes() }
            return@runCatching null
        }
        c.inputStream.use { it.readBytes() }.takeIf { it.size >= 12 }
    }.getOrNull()

    @Synchronized
    private fun record(host: String, blocked: Boolean, reason: String) {
        val today = LocalDate.now()
        if (today != day) {
            day = today
            queries.set(0); blockedCount.set(0); topToday.clear(); hourly.fill(0)
        }
        queries.incrementAndGet()
        if (blocked) {
            blockedCount.incrementAndGet()
            hourly[LocalTime.now().hour]++
            if (topToday.size < 5_000 || topToday.containsKey(host)) topToday.merge(host, 1, Int::plus)
        }
        log.addFirst(LogEntry(ids.incrementAndGet(), LocalTime.now(), host, blocked, reason))
        while (log.size > 500) log.removeLast()
        // Odświeżanie stanu dla UI co najwyżej co ~250 ms wystarczy — tu po prostu po każdym zapytaniu.
        _state.value = _state.value.copy(
            todayQueries = queries.get(), todayBlocked = blockedCount.get(), hourly = hourly.toList(),
            top = topToday.entries.sortedByDescending { it.value }.take(10).map { it.key to it.value },
            log = log.toList(),
        )
    }

    companion object {
        const val FIREFOX_CANARY = "use-application-dns.net"
    }
}
