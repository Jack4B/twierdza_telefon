package io.github.jack4b.shield.feature.adblock

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.adblock.FilterList
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.adblock.AdblockRuntime
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.DnsUpstream
import io.github.jack4b.shield.data.adblock.ListStatus
import io.github.jack4b.shield.data.adblock.QueryLogEntry
import io.github.jack4b.shield.data.adblock.VpnState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AdblockUiState(
    val settings: AdblockSettings = AdblockSettings(),
    val vpn: VpnState = VpnState(),
    val lists: Map<String, ListStatus> = emptyMap(),
    val log: List<QueryLogEntry> = emptyList(),
    val downloading: Set<String> = emptySet(),
    val message: String? = null,
    val today: io.github.jack4b.shield.data.adblock.DayStats = io.github.jack4b.shield.data.adblock.DayStats(),
    val appsToday: Map<String, io.github.jack4b.shield.data.adblock.AppStat> = emptyMap(),
    /** Licznik od początku działania blokera. */
    val lifetime: io.github.jack4b.shield.data.adblock.AdblockLifetime.Lifetime = io.github.jack4b.shield.data.adblock.AdblockLifetime.Lifetime(),
    /** Ostatnie blokady (zawsze zbierane w RAM dla asystenta „Ostatnie blokady”). */
    val recentBlocks: List<QueryLogEntry> = emptyList(),
)

/** Wynik „Sprawdź domenę” w edytorze list. */
data class DomainCheck(
    val domain: String,
    val blocked: Boolean,
    /** Własna reguła użytkownika, która rozstrzyga (zezwól/blokuj), jeśli jest. */
    val userAllowed: Boolean = false,
    val userBlocked: Boolean = false,
    /** Listy zawierające domenę: (lista, dopasowany wpis). */
    val lists: List<Pair<FilterList, String>> = emptyList(),
    val running: Boolean = false,
)

/** Wyniki pomiaru serwerów DNS: brak klucza = nie mierzono, null = nie odpowiedział. */
data class DnsProbe(val results: Map<DnsUpstream, Long?> = emptyMap(), val running: Boolean = false)

class AdblockViewModel(
    private val repo: AdblockRepository,
    private val runtime: AdblockRuntime,
    lifetime: kotlinx.coroutines.flow.Flow<io.github.jack4b.shield.data.adblock.AdblockLifetime.Lifetime> = kotlinx.coroutines.flow.flowOf(io.github.jack4b.shield.data.adblock.AdblockLifetime.Lifetime()),
) : ViewModel() {
    private val _domainCheck = MutableStateFlow<DomainCheck?>(null)
    val domainCheck: StateFlow<DomainCheck?> = _domainCheck

    fun checkDomain(input: String) {
        val d = AdblockRepository.normalizeDomain(input) ?: run { message(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_not_domain)); return }
        viewModelScope.launch {
            _domainCheck.value = DomainCheck(d, blocked = false, running = true)
            val s = repo.current()
            val suffixes = d.split('.').let { p -> (0 until p.size - 1).map { p.drop(it).joinToString(".") } }
            val allowed = suffixes.any { it in s.userAllowed }
            val blockedByUser = suffixes.any { it in s.userBlocked }
            val lists = repo.listsContaining(d, s.allLists.filter { it.id in s.lists })
            // Filtr w pamięci istnieje tylko, gdy bloker działa — dlatego także listy i reguły sprawdzane wprost.
            val verdict = !allowed && (blockedByUser || lists.isNotEmpty() || repo.filter.decide(d).verdict == io.github.jack4b.shield.engine.dns.DnsVerdict.BLOCK)
            _domainCheck.value = DomainCheck(d, verdict, allowed, blockedByUser, lists)
        }
    }

    fun clearDomainCheck() { _domainCheck.value = null }
    fun refreshList(list: FilterList) = launch { downloadInternal(list) }
    fun hideList(list: FilterList) = launch { repo.hideList(list) }
    fun unhideList(id: String) = launch { repo.unhideList(id) }
    fun clearListData(list: FilterList) = launch { repo.clearListData(list) }
    fun editCustomList(list: FilterList, name: String, url: String) = launch {
        local.update { it.copy(first = it.first + list.id) }
        repo.editCustomList(list, name, url)
            .onFailure { e -> message(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_add_failed, e.message ?: "")) }
        local.update { it.copy(first = it.first - list.id) }
    }

    private val local = MutableStateFlow(Pair(emptySet<String>(), null as String?))

    val uiState: StateFlow<AdblockUiState> = combine(
        combine(repo.settings, runtime.state, repo.listStatus, runtime.log, local) { s, vpn, lists, log, l ->
            AdblockUiState(s, vpn, lists, log, l.first, l.second)
        },
        runtime.today,
        runtime.appToday,
        lifetime,
        runtime.recentBlocks,
    ) { st, today, apps, life, blocks -> st.copy(today = today, appsToday = apps, lifetime = life, recentBlocks = blocks) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AdblockUiState())

    fun unblockApp(pkg: String, minutes: Int) = launch { repo.unblockAppFor(pkg, minutes) }
    fun blockApp(pkg: String) = launch { repo.setAppBlocked(pkg, true) }
    fun allowDomainInApp(pkg: String, domain: String) = launch { repo.setAppAllowed(pkg, domain, true) }

    /** Włączenie po zgodzie na VPN: najpierw brakujące listy (przy pierwszym uruchomieniu), potem usługa. */
    fun start(context: Context) {
        viewModelScope.launch {
            val s = repo.current()
            s.allLists.filter { it.id in s.lists && it.id !in repo.listStatus.value }.forEach { downloadInternal(it) }
            repo.setEnabled(true)
            ShieldVpnService.start(context.applicationContext)
        }
    }

    fun stop(context: Context) {
        viewModelScope.launch {
            repo.setEnabled(false)
            ShieldVpnService.stop(context.applicationContext)
        }
    }

    fun pause(minutes: Int) = launch { repo.pauseFor(minutes) }
    fun resume() = launch { repo.resume() }
    fun setList(list: FilterList, on: Boolean) = launch {
        repo.setList(list.id, on)
        if (on && list.id !in repo.listStatus.value) downloadInternal(list)
    }
    fun refreshLists() = launch {
        val s = repo.current()
        s.allLists.filter { it.id in s.lists }.forEach { downloadInternal(it) }
    }
    fun addCustomList(name: String, url: String) = launch {
        local.update { it.copy(first = it.first + "custom_new") }
        repo.addCustomList(name, url)
            .onSuccess { (l, n) ->
                val fmt = { v: Int -> "%,d".format(v).replace(',', '\u00A0') }
                val browser = repo.browserOnlyRules(l.id)
                // Lista mieszana (np. Polskie Filtry Irytujące: 7 domen + 11 tys. reguł dla przeglądarki) — powiedz wprost, co z niej działa.
                message(
                    if (browser > n) io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_list_added_partial, l.displayName, fmt(n), fmt(browser))
                    else io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_list_added, l.displayName, fmt(n)),
                )
            }
            .onFailure { e -> message(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_add_failed, e.message ?: io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.err_generic))) }
        local.update { it.copy(first = it.first - "custom_new") }
    }
    fun removeCustomList(list: FilterList) = launch { repo.removeCustomList(list) }

    /** Link „Subskrybuj” — dodanie od razu; w trakcie pobierania lista widoczna jako „pobieranie”. */
    suspend fun subscribe(link: String): io.github.jack4b.shield.data.adblock.SubscribeResult {
        local.update { it.copy(first = it.first + "custom_new") }
        return try { repo.subscribe(link) } finally { local.update { it.copy(first = it.first - "custom_new") } }
    }
    fun undoSubscribe(r: io.github.jack4b.shield.data.adblock.SubscribeResult) = launch { repo.undoSubscribe(r) }
    fun setSecurity(v: Boolean) = launch { repo.setSecurityFeeds(v) }
    fun setUpstream(v: DnsUpstream) = launch { repo.setUpstream(v) }
    fun setCustomDoh(url: String) = launch { repo.setCustomDoh(url) }
    fun setNxdomain(v: Boolean) = launch { repo.setNxdomain(v) }
    fun setLog(v: Boolean) = launch {
        repo.setLogEnabled(v)
        if (!v) runtime.clearLog()
    }
    fun clearLog() = runtime.clearLog()
    fun setBlockBrowserDoh(v: Boolean) = launch { repo.setBlockBrowserDoh(v) }
    fun setIpv6(v: Boolean) = launch { repo.setIpv6(v) }
    fun setAutostart(v: Boolean) = launch { repo.setAutostart(v) }
    fun setAutoResumeAfterVpn(v: Boolean) = launch { repo.setAutoResumeAfterVpn(v) }
    fun setCnameUncloaking(v: Boolean) = launch { repo.setCnameUncloaking(v) }
    fun setDnsRebindingGuard(v: Boolean) = launch { repo.setDnsRebindingGuard(v) }
    fun setPublicWifiGuard(v: Boolean) = launch { repo.setPublicWifiGuard(v) }
    fun setBlockNewApps(v: Boolean) = launch { repo.setBlockNewApps(v) }
    fun setNrdEnabled(v: Boolean) = launch {
        io.github.jack4b.shield.data.adblock.FilterCatalog.byId("hagezi_nrd")?.let { list ->
            repo.setList(list.id, v)
            if (v && list.id !in repo.listStatus.value) downloadInternal(list)
        }
    }
    fun setExcludeBankingApps(v: Boolean) = launch { repo.setExcludeBankingApps(v) }
    fun setBankingForceFiltered(pkg: String, forceFilter: Boolean) = launch { repo.setBankingForceFiltered(pkg, forceFilter) }
    fun setAutoRefresh(v: Boolean) = launch { repo.setAutoRefresh(v) }
    fun setNotificationStats(v: Boolean) = launch { repo.setNotificationStats(v) }
    fun setCacheSeconds(v: Int) = launch { repo.setCacheSeconds(v) }
    fun setEncryptedDns(v: Boolean) = launch { repo.setEncryptedDns(v) }
    fun setStrictDns(v: Boolean) = launch { repo.setStrictEncryptedDns(v) }
    fun setDnsTransport(v: io.github.jack4b.shield.data.adblock.DnsTransport) = launch { repo.setDnsTransport(v) }
    fun setAppScreenOffBlocked(pkg: String, block: Boolean) = launch { repo.setAppScreenOffBlocked(pkg, block) }
    fun setAppsScreenOffBlocked(pkgs: Collection<String>, block: Boolean) = launch { repo.setAppsScreenOffBlocked(pkgs, block) }
    fun setAppsCellularBlocked(pkgs: Collection<String>, block: Boolean) = launch { repo.setAppsCellularBlocked(pkgs, block) }
    fun setAppsExcluded(pkgs: Collection<String>, bypass: Boolean) = launch { repo.setAppsExcluded(pkgs, bypass) }
    fun setTrustedWifi(networkId: String, trusted: Boolean) = launch { repo.setTrustedWifi(networkId, trusted) }
    fun saveTrustedWifi(id: String, ssid: String, note: String, replaceRaw: String? = null) = launch {
        repo.saveTrustedWifi(id = id, ssid = ssid, note = note, replaceRaw = replaceRaw)
    }
    fun removeTrustedWifi(rawOrId: String) = launch { repo.removeTrustedWifi(rawOrId) }
    fun setLockdownMode(v: Boolean) = launch { repo.setLockdownMode(v) }
    fun setAnomalyGuard(v: Boolean) = launch { repo.setAnomalyGuard(v) }
    fun setFullFirewall(v: Boolean) = launch { repo.setFullFirewall(v) }
    fun setSniBlocking(v: Boolean) = launch { repo.setSniBlocking(v) }
    fun setBlockQuic(v: Boolean) = launch { repo.setBlockQuic(v) }
    fun setProtections(p: io.github.jack4b.shield.data.adblock.NetworkProtections) = launch {
        repo.setProtections(p)
        val fresh = io.github.jack4b.shield.data.adblock.FilterCatalog.byId(io.github.jack4b.shield.data.adblock.NetworkProtections.FRESH_DOMAINS_LIST)
        if (p.freshDomains && fresh != null && fresh.id !in repo.listStatus.value) downloadInternal(fresh)
    }

    /** Czas odpowiedzi serwerów DNS (ms; null = nie odpowiedział). Pomiar tylko z ekranu Serwer DNS. */
    private val _dnsProbe = MutableStateFlow(DnsProbe())
    val dnsProbe: StateFlow<DnsProbe> = _dnsProbe

    /** Zmierz [servers] — jedno zapytanie o example.com do każdego, wybranym sposobem szyfrowania. */
    fun probeDns(servers: List<DnsUpstream>) = launch {
        if (_dnsProbe.value.running) return@launch
        _dnsProbe.update { it.copy(running = true) }
        try {
            val s = repo.current()
            kotlinx.coroutines.coroutineScope {
                servers.forEach { u ->
                    launch(kotlinx.coroutines.Dispatchers.IO) {
                        val doh = if (u == DnsUpstream.CUSTOM) s.customDoh.trim().takeIf(io.github.jack4b.shield.data.adblock.DohClient::isValidUrl) else u.doh
                        val dot = u.dotHost?.takeIf { s.dnsTransport == io.github.jack4b.shield.data.adblock.DnsTransport.DOT }
                        val ms = when {
                            dot != null -> io.github.jack4b.shield.data.adblock.DotClient.probe(dot)
                            doh != null -> io.github.jack4b.shield.data.adblock.DohClient.probe(doh)
                            else -> return@launch
                        }
                        _dnsProbe.update { it.copy(results = it.results + (u to ms)) }
                    }
                }
            }
        } finally {
            _dnsProbe.update { it.copy(running = false) }
        }
    }

    fun startBankingMode(context: Context, minutes: Int = 5) {
        ShieldVpnService.startBankingMode(context.applicationContext, minutes)
    }
    fun resumeBankingMode(context: Context) {
        ShieldVpnService.resumeBankingMode(context.applicationContext)
    }
    fun dismissAnomalyAlert() = runtime.update { it.copy(anomalyAlert = null) }
    fun addDomain(domain: String, block: Boolean) = launch {
        val ok = repo.addUserDomain(domain, block)
        message(if (ok) null else io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_not_domain))
    }
    fun removeDomain(domain: String) = launch { repo.removeUserDomain(domain) }
    fun setDomainAllowedInApp(pkg: String, domain: String, allow: Boolean) = launch { repo.setAppAllowed(pkg, domain, allow) }
    fun consumeMessage() = message(null)

    private fun message(m: String?) = local.update { it.copy(second = m) }

    private suspend fun downloadInternal(list: FilterList) {
        local.update { it.copy(first = it.first + list.id) }
        repo.download(list).onFailure { e -> message(list.displayName + ": " + (e.message ?: io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.err_download))) }
        local.update { it.copy(first = it.first - list.id) }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                AdblockViewModel(c.adblockRepository, c.adblockRuntime, c.adblockLifetime.state)
            }
        }
    }
}
