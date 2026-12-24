package io.github.jack4b.shield.data.adblock

import io.github.jack4b.shield.engine.dns.DnsLink
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VpnStatus { OFF, STARTING, ON, STANDBY, ERROR }

enum class WifiAlertKind { OPEN_WIFI, CAPTIVE_PORTAL, SUSPICIOUS_DNS }

data class WifiSecurityAlert(
    val kind: WifiAlertKind,
    val detail: String = "",
    val networkId: String = "",
)

enum class WgLink { CONNECTING, CONNECTED, NO_ANSWER, NO_ADDRESS, KEY_LOST }

data class WgStatus(
    val name: String,
    val link: WgLink = WgLink.CONNECTING,
    val received: Long = 0,
    val sent: Long = 0,
    /** Cały internet idzie przez serwer; wtedy Tarcza HTTPS nie działa. */
    val everything: Boolean = true,
    /** Zapytania DNS idą przez serwer, a nie do serwera wybranego w Blokerze. */
    val dns: Boolean = true,
) {
    val down: Boolean get() = link == WgLink.NO_ANSWER || link == WgLink.NO_ADDRESS || link == WgLink.KEY_LOST

    /** Internet stoi, bo ruch (albo same zapytania DNS) celowo nie wraca na zwykłe łącze. Tunel do domowej sieci bez DNS niczego nie zatrzymuje. */
    val stopsInternet: Boolean get() = down && (everything || dns)
}

data class VpnState(
    val status: VpnStatus = VpnStatus.OFF,
    val startedAt: Long = 0,
    val blocked: Int = 0,
    val total: Int = 0,
    val blockedDomains: Int = 0,
    val error: String? = null,
    /** Prywatny DNS (DoT) z nazwą serwera — omija filtr. */
    val privateDnsBypass: Boolean = false,
    /** Alert ochrony publicznego Wi-Fi (Public Hotspot Guard). */
    val wifiAlert: WifiSecurityAlert? = null,
    /** Identyfikator bieżącej sieci Wi-Fi (bez uprawnień lokalizacji — SSID lub podpis bramy/DNS). */
    val currentWifiId: String? = null,
    /** Czy telefon korzysta obecnie z danych komórkowych (LTE/5G) zamiast Wi-Fi. */
    val onCellular: Boolean = false,
    /** Liczba zablokowanych ataków DNS Rebinding w bieżącej sesji. */
    val rebindingBlocked: Int = 0,
    /** Tryb Bankowy: do kiedy tunel VPN (`tun0`) jest całkowicie zamknięty z automatycznym powrotem. */
    val bankingModeUntil: Long = 0L,
    /** Ostatni alarm anomalii DNS (lawina losowych domen DGA z jednej aplikacji). */
    val anomalyAlert: io.github.jack4b.shield.engine.dns.DnsAnomalyAlert? = null,
    /** 2.3.0: Czy aktywna jest Pełna Zapora TCP/UDP + SNI (zamiast trybu lekkiego „tylko DNS”). */
    val fullFirewallActive: Boolean = false,
    /** Liczba połączeń zablokowanych po TLS SNI / HTTP Host w bieżącej sesji. */
    val sniBlocked: Int = 0,
    /** Liczba pakietów QUIC (UDP 443) zablokowanych w bieżącej sesji. */
    val quicBlocked: Int = 0,
    /** 3.0.0: Czy działa Lokalna Tarcza HTTPS (wymaga Pełnej Zapory + zainstalowanego lokalnego CA). */
    val httpsActive: Boolean = false,
    /** Liczba reklam/trackerów 1st-party zablokowanych w locie przez Tarczę HTTPS. */
    val httpsBlocked: Int = 0,
    /** Liczba stron HTML oczyszczonych z ramek/RODO (wstrzyknięty CSS). */
    val httpsPagesCleaned: Int = 0,
    /** Liczba parametrów śledzących ClearURLs wyciętych w locie z zapytań HTTPS. */
    val httpsParamsCleaned: Int = 0,
    /** Liczba pułapek phishingowych HTML (fałszywy BLIK/bank) zatrzymanych przez Tarczę HTTPS. */
    val httpsPhishingBlocked: Int = 0,
    /** Liczba reguł kosmetycznych i sieciowych załadowanych w silniku WebFilter. */
    val httpsRulesCount: Int = 0,
    val httpsNetworkRules: Int = 0,
    val httpsCosmeticRules: Int = 0,
    val httpsProceduralRules: Int = 0,
    val httpsScriptletRules: Int = 0,
    val httpsHtmlScriptRules: Int = 0,
    /** Domeny chwilowo pomijane przez Tarczę HTTPS po błędzie TLS. */
    val httpsBypassedHosts: Set<String> = emptySet(),
    /** Pakiety przeglądarek, które nie ufają certyfikatowi Tarczy — w nich filtr HTTPS nie działa wcale. */
    val httpsBypassedApps: Set<String> = emptySet(),
    /** Jak zapytania DNS wychodzą teraz z telefonu (szyfrowane / awaryjnie bez szyfrowania). */
    val dnsLink: DnsLink = DnsLink.AS_CONFIGURED,
    /** Ostatni błąd diagnostyczny lokalnego filtra HTTPS (null = brak błędów). */
    val httpsLastError: String? = null,
    /** Połączenie WireGuard działające w tym samym tunelu co bloker; null = wyłączone. */
    val wireGuard: WgStatus? = null,
) {
    /** DNS idzie przez serwer WireGuard, a nie do serwera wybranego w Blokerze. */
    val dnsViaServer: Boolean get() = wireGuard?.dns == true
    /** Tarcza HTTPS łączy się ze stronami sama, zwykłym łączem, więc przy pełnym tunelu musi stać. */
    val httpsPausedByServer: Boolean get() = wireGuard?.everything == true
    val serverDown: Boolean get() = wireGuard?.stopsInternet == true

    fun isBankingMode(now: Long = System.currentTimeMillis()): Boolean = bankingModeUntil > now
}

data class QueryLogEntry(
    val time: Long,
    val name: String,
    val blocked: Boolean,
    val reason: String,
    val app: String?,
    val packageName: String? = null,
    /** Unikalny numer wpisu (klucz listy — A i AAAA tej samej domeny przychodzą w tej samej milisekundzie). */
    val id: Long = nextId.incrementAndGet(),
) {
    companion object {
        private val nextId = java.util.concurrent.atomic.AtomicLong()
    }
}

/** Statystyki dnia: zapytania i blokady w każdej godzinie (do wykresu i powiadomienia). */
data class DayStats(val day: Int = 0, val total: IntArray = IntArray(24), val blocked: IntArray = IntArray(24)) {
    val totalSum: Int get() = total.sum()
    val blockedSum: Int get() = blocked.sum()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DayStats) return false
        return day == other.day && total.contentEquals(other.total) && blocked.contentEquals(other.blocked)
    }

    override fun hashCode(): Int {
        var result = day
        result = 31 * result + total.contentHashCode()
        result = 31 * result + blocked.contentHashCode()
        return result
    }
}

/** Stan działającego VPN dla ekranów (usługa ↔ UI w jednym procesie). */
class AdblockRuntime {
    private val _state = MutableStateFlow(VpnState())
    val state: StateFlow<VpnState> = _state.asStateFlow()

    private val _log = MutableStateFlow<List<QueryLogEntry>>(emptyList())
    val log: StateFlow<List<QueryLogEntry>> = _log.asStateFlow()

    /** Ostatnie blokady (tylko RAM, tylko zablokowane — nigdy odwiedzane strony). Działa nawet przy wyłączonym pełnym dzienniku. */
    private val _recentBlocks = MutableStateFlow<List<QueryLogEntry>>(emptyList())
    val recentBlocks: StateFlow<List<QueryLogEntry>> = _recentBlocks.asStateFlow()

    private val _stopRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val stopRequests: SharedFlow<Unit> = _stopRequests.asSharedFlow()

    val blocked = AtomicInteger()
    val total = AtomicInteger()

    private val _today = MutableStateFlow(DayStats())
    val today: StateFlow<DayStats> = _today.asStateFlow()

    private var dayTotal = IntArray(24)
    private var dayBlocked = IntArray(24)
    private var day = 0

    /** Licznik godzinowy (wywoływany z wątku DNS). */
    @Synchronized
    fun count(blocked: Boolean, now: java.util.Calendar = java.util.Calendar.getInstance()) {
        val d = now.get(java.util.Calendar.YEAR) * 1000 + now.get(java.util.Calendar.DAY_OF_YEAR)
        if (d != day) { day = d; dayTotal = IntArray(24); dayBlocked = IntArray(24) }
        val h = now.get(java.util.Calendar.HOUR_OF_DAY)
        dayTotal[h]++
        if (blocked) dayBlocked[h]++
    }

    /** Dolicza blokadę wykrytą dopiero po odpowiedzi DNS (CNAME cloaking), bez dublowania [dayTotal]. */
    @Synchronized
    fun markBlocked(now: java.util.Calendar = java.util.Calendar.getInstance()) {
        val d = now.get(java.util.Calendar.YEAR) * 1000 + now.get(java.util.Calendar.DAY_OF_YEAR)
        if (d != day) { day = d; dayTotal = IntArray(24); dayBlocked = IntArray(24) }
        val h = now.get(java.util.Calendar.HOUR_OF_DAY)
        dayBlocked[h]++
    }

    /** Publikuje statystyki dnia (co sekundę z usługi). */
    @Synchronized
    fun publishDay() { _today.value = DayStats(day, dayTotal.copyOf(), dayBlocked.copyOf()) }

    /** Przywraca statystyki dnia po restarcie usługi. */
    @Synchronized
    fun restoreDay(stats: DayStats) {
        if (stats.day == 0) return
        day = stats.day; dayTotal = stats.total.copyOf(); dayBlocked = stats.blocked.copyOf()
        _today.value = stats
    }

    fun update(transform: (VpnState) -> VpnState) {
        while (true) {
            val cur = _state.value
            val next = transform(cur)
            if (_state.compareAndSet(cur, next)) return
        }
    }

    fun publishCounters() = update { it.copy(blocked = blocked.get(), total = total.get()) }

    @Synchronized
    fun record(entry: QueryLogEntry) {
        val cur = _log.value
        val next = ArrayList<QueryLogEntry>(minOf(cur.size + 1, MAX_LOG))
        next.add(entry)
        val keep = minOf(cur.size, MAX_LOG - 1)
        for (i in 0 until keep) next.add(cur[i])
        _log.value = next
    }

    /** Zapisuje zablokowane zdarzenie do pierścienia „Ostatnie blokady” (zawsze) oraz do pełnego dziennika (jeśli włączony). */
    @Synchronized
    fun recordBlock(entry: QueryLogEntry, fullLog: Boolean) {
        val cur = _recentBlocks.value
        val next = ArrayList<QueryLogEntry>(minOf(cur.size + 1, MAX_RECENT_BLOCKS))
        next.add(entry)
        val keep = minOf(cur.size, MAX_RECENT_BLOCKS - 1)
        for (i in 0 until keep) next.add(cur[i])
        _recentBlocks.value = next
        if (fullLog) record(entry)
    }

    fun clearLog() {
        _log.value = emptyList()
        _recentBlocks.value = emptyList()
    }

    fun requestStop() { _stopRequests.tryEmit(Unit) }

    /** Blokady per aplikacja dziś (raport); publikowane co kilka sekund przez usługę. */
    val appStats = AppStatsCollector()
    private val _appToday = MutableStateFlow<Map<String, AppStat>>(emptyMap())
    val appToday: StateFlow<Map<String, AppStat>> = _appToday.asStateFlow()
    /** Zablokowane domeny dziś (bez podziału na aplikacje). */
    val domainCounter = DomainCounter()
    private val _domainsToday = MutableStateFlow<Map<String, Int>>(emptyMap())
    val domainsToday: StateFlow<Map<String, Int>> = _domainsToday.asStateFlow()

    fun publishApps() {
        _appToday.value = appStats.snapshot()
        _domainsToday.value = domainCounter.snapshot()
    }

    /** Nazwy aktywnych reguł harmonogramu (do ekranu i powiadomienia). */
    private val _activeSchedules = MutableStateFlow<List<String>>(emptyList())
    val activeSchedules: StateFlow<List<String>> = _activeSchedules.asStateFlow()
    fun setActiveSchedules(names: List<String>) { if (_activeSchedules.value != names) _activeSchedules.value = names }

    fun reset() {
        blocked.set(0); total.set(0)
    }

    companion object {
        const val MAX_LOG = 300
        const val MAX_RECENT_BLOCKS = 200
    }
}
