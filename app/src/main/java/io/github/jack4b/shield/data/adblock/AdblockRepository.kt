package io.github.jack4b.shield.data.adblock

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.jack4b.shield.data.db.FeedDao
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.engine.dns.DnsFilter
import io.github.jack4b.shield.engine.dns.DomainSet
import io.github.jack4b.shield.engine.dns.FilterListParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import java.util.concurrent.ConcurrentHashMap
import java.io.File
import java.io.IOException
import java.net.URL
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection

private val Context.adblockStore: DataStore<Preferences> by preferencesDataStore(name = "adblock")

/** Ustawienia, listy i aktualny filtr blokera reklam. */
class AdblockRepository(context: Context, private val feeds: FeedDao, private val securityConsent: suspend () -> Set<FeedSource>) {
    private val app = context.applicationContext
    private val store = app.adblockStore
    private val dir = File(app.filesDir, "adblock").apply { mkdirs() }
    private val meta = app.getSharedPreferences("adblock_lists", Context.MODE_PRIVATE)

    val settings: Flow<AdblockSettings> = store.data.map { p ->
        AdblockSettings(
            enabled = p[ENABLED] ?: false,
            pausedUntil = p[PAUSED] ?: 0,
            excludedApps = p[EXCLUDED] ?: emptySet(),
            userBlocked = p[USER_BLOCKED] ?: emptySet(),
            userAllowed = p[USER_ALLOWED] ?: emptySet(),
            lists = p[LISTS] ?: FilterCatalog.defaults,
            hiddenLists = p[HIDDEN].orEmpty(),
            customLists = p[CUSTOM].orEmpty().mapNotNull { e ->
                val parts = e.split('\t')
                if (parts.size < 3) null else FilterList(parts[0], parts[1], io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_custom_list), parts[2], "—", ListCategory.CUSTOM, custom = true)
            }.sortedBy { it.displayName.lowercase() },
            securityFeeds = p[SECURITY] ?: true,
            upstream = p[UPSTREAM]?.let { runCatching { DnsUpstream.valueOf(it) }.getOrNull() } ?: DnsUpstream.QUAD9,
            customDoh = p[CUSTOM_DOH] ?: "",
            nxdomain = p[NXDOMAIN] ?: false,
            logEnabled = p[LOG] ?: false,
            tempExcluded = p[TEMP_EXCLUDED].orEmpty().mapNotNull { e ->
                val pkg = e.substringBefore('|'); val until = e.substringAfter('|').toLongOrNull()
                if (until == null) null else pkg to until
            }.toMap(),
            blockBrowserDoh = p[DOH] ?: true,
            ipv6 = p[IPV6] ?: true,
            autostart = p[AUTOSTART] ?: true,
            autoResumeAfterVpn = p[AUTO_RESUME_VPN] ?: true,
            cnameUncloaking = p[CNAME_UNCLOAKING] ?: true,
            autoRefresh = p[AUTOREFRESH] ?: true,
            notificationStats = p[NOTIF_STATS] ?: true,
            cacheSeconds = p[CACHE] ?: 60,
            encryptedDns = p[ENCRYPTED_DNS] ?: true,
            strictEncryptedDns = p[STRICT_DNS] ?: false,
            statsEnabled = p[STATS] ?: true,
            family = FamilySettings(
                enabled = p[FAMILY] ?: false,
                categories = p[FAMILY_CATS]?.mapNotNull { runCatching { ContentCategory.valueOf(it) }.getOrNull() }?.toSet()
                    ?: FamilySettings().categories,
                pin = p[FAMILY_PIN],
                safeSearch = p[FAMILY_SAFESEARCH] ?: true,
            ),
            schedules = p[SCHEDULES].orEmpty().mapNotNull(ScheduleRule::decode).sortedBy { it.startMinute },
            blockedApps = p[BLOCKED_APPS] ?: emptySet(),
            appAllowed = p[APP_ALLOWED].orEmpty()
                .mapNotNull { e -> e.split('|').takeIf { it.size == 2 }?.let { it[0] to it[1] } }
                .groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() },
            favoriteApps = p[FAVORITES].orEmpty(),
            excludeBankingApps = p[EXCLUDE_BANKING] ?: true,
            bankingForceFiltered = p[BANKING_FORCE_FILTERED] ?: emptySet(),
            dnsRebindingGuard = p[DNS_REBINDING] ?: true,
            publicWifiGuard = p[PUBLIC_WIFI_GUARD] ?: true,
            blockNewApps = p[BLOCK_NEW_APPS] ?: false,
            cellularBlockedApps = p[CELLULAR_BLOCKED_APPS] ?: emptySet(),
            dnsTransport = p[DNS_TRANSPORT]?.let { runCatching { DnsTransport.valueOf(it) }.getOrNull() } ?: DnsTransport.DOH,
            screenOffBlockedApps = p[SCREEN_OFF_BLOCKED_APPS] ?: emptySet(),
            lockdownMode = p[LOCKDOWN_MODE] ?: false,
            anomalyGuard = p[ANOMALY_GUARD] ?: true,
            fullFirewall = p[FULL_FIREWALL] ?: false,
            sniBlocking = p[SNI_BLOCKING] ?: true,
            blockQuic = p[BLOCK_QUIC] ?: true,
            httpsFiltering = p[HTTPS_FILTERING] ?: false,
            httpsCaMode = p[HTTPS_CA_MODE]?.let { runCatching { io.github.jack4b.shield.engine.web.CaMode.valueOf(it) }.getOrNull() }
                ?: io.github.jack4b.shield.engine.web.CaMode.PORTALS,
            httpsSites = p[HTTPS_SITES] ?: io.github.jack4b.shield.engine.web.LocalCa.DEFAULT_PORTAL_SITES,
            httpsCosmeticCss = p[HTTPS_COSMETIC_CSS] ?: true,
            httpsClearUrls = p[HTTPS_CLEAR_URLS] ?: true,
            httpsPhishingGuard = p[HTTPS_PHISHING_GUARD] ?: true,
            httpsExcludedBrowsers = p[HTTPS_EXCLUDED_BROWSERS] ?: emptySet(),
            httpsBypassDomains = p[HTTPS_BYPASS_DOMAINS] ?: emptySet(),
            httpsUserRules = p[HTTPS_USER_RULES] ?: emptySet(),
            trustedWifiNetworks = p[TRUSTED_WIFI_NETWORKS] ?: emptySet(),
        )
    }

    /** Zezwól domenie tylko w jednej aplikacji (albo cofnij). Działa od razu — filtr czyta ustawienia przy każdym zapytaniu. */
    suspend fun setAppAllowed(pkg: String, domain: String, allow: Boolean): Boolean {
        val d = normalizeDomain(domain) ?: return false
        store.edit { val cur = it[APP_ALLOWED].orEmpty(); it[APP_ALLOWED] = if (allow) cur + "$pkg|$d" else cur - "$pkg|$d" }
        return true
    }

    suspend fun setFavorite(pkg: String, on: Boolean) = store.edit {
        val cur = it[FAVORITES].orEmpty(); it[FAVORITES] = if (on) cur + pkg else cur - pkg
    }

    /**
     * Dlaczego domena jest (albo byłaby) blokowana: Twoje reguły, listy filtrów (przegląd plików), bazy bezpieczeństwa,
     * blokada DoH przeglądarek i kategorie trybu rodzinnego. Na żądanie — filtr w pamięci nie pamięta źródeł.
     */
    suspend fun explain(domain: String, s: AdblockSettings, pkg: String? = null): BlockExplanation =
        runCatching { explainUnsafe(domain, s, pkg) }.getOrElse { BlockExplanation(domain, emptyList()) }

    private suspend fun explainUnsafe(domain: String, s: AdblockSettings, pkg: String?): BlockExplanation = withContext(Dispatchers.IO) {
        val d = normalizeDomain(domain) ?: domain.lowercase()
        val parts = d.split('.')
        val candidates = (0 until (parts.size - 1).coerceAtLeast(1)).map { parts.drop(it).joinToString(".") }
        val sources = mutableListOf<BlockSource>()
        candidates.firstOrNull { it in s.userBlocked }?.let { sources += BlockSource.User(it) }
        listsContaining(d, s.allLists.filter { it.id in s.lists }).forEach { (list, entry) -> sources += BlockSource.List(list, entry) }
        if (s.securityFeeds) {
            val consent = securityConsent().filter { it in FeedSource.LINK_SOURCES }.map { it.name }.toSet()
            runCatching { feeds.findByHosts(candidates) }.getOrDefault(emptyList())
                .filter { it.path == null && it.source in consent }
                .distinctBy { it.source }
                .forEach { row -> FeedSource.entries.firstOrNull { it.name == row.source }?.let { sources += BlockSource.Security(it, row.host) } }
        }
        if (s.blockBrowserDoh && candidates.any { it in BrowserDoh.hosts }) sources += BlockSource.BrowserDoh
        if (s.family.enabled) {
            val sets = categorySets
            s.family.categories.filter { sets[it]?.matches(d) == true }.forEach { sources += BlockSource.Family(it) }
        }
        val appAllowedEntry = pkg?.let { s.matchedAllowedInApp(it, d) }
        BlockExplanation(
            domain = d,
            sources = sources,
            userAllowed = candidates.firstOrNull { it in s.userAllowed },
            appAllowed = appAllowedEntry != null,
            appAllowedEntry = appAllowedEntry,
        )
    }

    suspend fun setStatsEnabled(v: Boolean) = store.edit { it[STATS] = v }
    suspend fun setFamilyEnabled(v: Boolean) = store.edit { it[FAMILY] = v }
    suspend fun setFamilyCategory(c: ContentCategory, on: Boolean) = store.edit {
        val cur = it[FAMILY_CATS] ?: FamilySettings().categories.map { x -> x.name }.toSet()
        it[FAMILY_CATS] = if (on) cur + c.name else cur - c.name
    }
    suspend fun setFamilySafeSearch(v: Boolean) = store.edit { it[FAMILY_SAFESEARCH] = v }
    suspend fun setFamilyPin(pin: String?) = store.edit { if (pin.isNullOrBlank()) it.remove(FAMILY_PIN) else it[FAMILY_PIN] = Pin.hash(pin) }
    suspend fun saveSchedule(rule: ScheduleRule) = store.edit {
        it[SCHEDULES] = it[SCHEDULES].orEmpty().filterNot { e -> e.startsWith(rule.id + "|") }.toSet() + rule.encode()
    }
    suspend fun deleteSchedule(id: String) = store.edit { it[SCHEDULES] = it[SCHEDULES].orEmpty().filterNot { e -> e.startsWith("$id|") }.toSet() }

    /** Pobiera brakujące listy kategorii (tryb rodzinny, harmonogram). */
    suspend fun ensureCategoryLists(s: AdblockSettings): List<String> {
        val errors = mutableListOf<String>()
        s.neededCategories.mapNotNull { it.listId }.distinct().mapNotNull(FilterCatalog::byId)
            .filter { it.id !in listStatus.value }
            .forEach { l -> download(l).onFailure { e -> errors += "${l.displayName}: ${e.message}" } }
        return errors
    }

    private val categoryRef = AtomicReference<Map<ContentCategory, DomainSet>>(emptyMap())
    val categorySets: Map<ContentCategory, DomainSet> get() = categoryRef.get()

    suspend fun setBlockBrowserDoh(v: Boolean) = store.edit { it[DOH] = v }
    suspend fun setIpv6(v: Boolean) = store.edit { it[IPV6] = v }
    suspend fun setAutostart(v: Boolean) = store.edit { it[AUTOSTART] = v }
    suspend fun setAutoResumeAfterVpn(v: Boolean) = store.edit { it[AUTO_RESUME_VPN] = v }
    suspend fun setCnameUncloaking(v: Boolean) = store.edit { it[CNAME_UNCLOAKING] = v }
    suspend fun setAutoRefresh(v: Boolean) = store.edit { it[AUTOREFRESH] = v }
    suspend fun setNotificationStats(v: Boolean) = store.edit { it[NOTIF_STATS] = v }
    suspend fun setStrictEncryptedDns(v: Boolean) = store.edit { it[STRICT_DNS] = v }
    suspend fun setEncryptedDns(v: Boolean) = store.edit { it[ENCRYPTED_DNS] = v }
    suspend fun setCacheSeconds(v: Int) = store.edit { it[CACHE] = v }

    /** Listy starsze niż [maxAgeMs] (do automatycznego odświeżania). */
    fun staleLists(s: AdblockSettings, maxAgeMs: Long): List<FilterList> {
        val now = System.currentTimeMillis()
        return s.allLists.filter { it.id in s.lists }.filter { l -> (listStatus.value[l.id]?.updatedAt ?: 0) < now - maxAgeMs }
    }

    suspend fun current(): AdblockSettings = settings.first()

    suspend fun exportPrefs(): org.json.JSONObject = io.github.jack4b.shield.data.backup.PrefsJson.encode(store.data.first())

    suspend fun importPrefs(json: org.json.JSONObject) = store.edit { io.github.jack4b.shield.data.backup.PrefsJson.decodeInto(it, json) }

    suspend fun setEnabled(v: Boolean) = store.edit { it[ENABLED] = v; if (!v) it[PAUSED] = 0 }
    suspend fun pauseFor(minutes: Int) = store.edit { it[PAUSED] = System.currentTimeMillis() + minutes * 60_000L }
    suspend fun resume() = store.edit { it[PAUSED] = 0 }
    suspend fun setExcludeBankingApps(v: Boolean) = store.edit { it[EXCLUDE_BANKING] = v }

    /** Ręczne wymuszenie filtrowania (lub przywrócenie pomijania) dla pojedynczej aplikacji bankowej/eID. */
    suspend fun setBankingForceFiltered(pkg: String, forceFilter: Boolean) = store.edit {
        val cur = it[BANKING_FORCE_FILTERED] ?: emptySet()
        it[BANKING_FORCE_FILTERED] = if (forceFilter) cur + pkg else cur - pkg
        if (forceFilter) {
            it[EXCLUDED] = (it[EXCLUDED] ?: emptySet()) - pkg
        } else {
            it[BLOCKED_APPS] = (it[BLOCKED_APPS] ?: emptySet()) - pkg
        }
    }

    suspend fun setDnsRebindingGuard(v: Boolean) = store.edit { it[DNS_REBINDING] = v }
    suspend fun setPublicWifiGuard(v: Boolean) = store.edit { it[PUBLIC_WIFI_GUARD] = v }
    suspend fun setBlockNewApps(v: Boolean) = store.edit { it[BLOCK_NEW_APPS] = v }
    suspend fun setDnsTransport(t: DnsTransport) = store.edit {
        it[DNS_TRANSPORT] = t.name
        it[ENCRYPTED_DNS] = t != DnsTransport.UDP
    }
    suspend fun setAppScreenOffBlocked(pkg: String, block: Boolean) = store.edit {
        val cur = it[SCREEN_OFF_BLOCKED_APPS] ?: emptySet()
        it[SCREEN_OFF_BLOCKED_APPS] = if (block) cur + pkg else cur - pkg
    }
    /** Hurtowe włączenie/wyłączenie zapory przy zgaszonym ekranie dla całej kategorii aplikacji w jednej transakcji. */
    suspend fun setAppsScreenOffBlocked(pkgs: Collection<String>, block: Boolean) {
        if (pkgs.isEmpty()) return
        store.edit {
            val cur = it[SCREEN_OFF_BLOCKED_APPS] ?: emptySet()
            it[SCREEN_OFF_BLOCKED_APPS] = if (block) cur + pkgs else cur - pkgs.toSet()
        }
    }

    /** Hurtowe włączenie/wyłączenie trybu „Tylko Wi-Fi” (blokada LTE/5G) dla całej kategorii aplikacji. */
    suspend fun setAppsCellularBlocked(pkgs: Collection<String>, block: Boolean) {
        if (pkgs.isEmpty()) return
        val pkgSet = pkgs.toSet()
        store.edit {
            val cur = it[CELLULAR_BLOCKED_APPS] ?: emptySet()
            it[CELLULAR_BLOCKED_APPS] = if (block) cur + pkgSet else cur - pkgSet
            if (block) {
                it[BLOCKED_APPS] = (it[BLOCKED_APPS] ?: emptySet()) - pkgSet
                it[EXCLUDED] = (it[EXCLUDED] ?: emptySet()) - pkgSet
            }
        }
    }

    /** Hurtowe włączenie/wyłączenie pomijania filtra („Omiń filtr”) dla całej kategorii aplikacji. */
    suspend fun setAppsExcluded(pkgs: Collection<String>, bypass: Boolean) {
        if (pkgs.isEmpty()) return
        val pkgSet = pkgs.toSet()
        store.edit {
            val cur = it[EXCLUDED] ?: emptySet()
            it[EXCLUDED] = if (bypass) cur + pkgSet else cur - pkgSet
            if (bypass) {
                it[BLOCKED_APPS] = (it[BLOCKED_APPS] ?: emptySet()) - pkgSet
                it[CELLULAR_BLOCKED_APPS] = (it[CELLULAR_BLOCKED_APPS] ?: emptySet()) - pkgSet
            }
        }
    }

    /** Dodaje lub usuwa sieć Wi-Fi z listy zaufanych sieci (WifiGuard nie alarmuje na zaufanych sieciach). */
    suspend fun setTrustedWifi(networkId: String, trusted: Boolean) {
        val clean = networkId.trim()
        if (clean.isEmpty()) return
        if (trusted) {
            saveTrustedWifi(id = clean, ssid = "", note = "")
        } else {
            removeTrustedWifi(clean)
        }
    }

    /**
     * Zapisuje lub aktualizuje zaufaną sieć Wi-Fi z nazwą (SSID) i odręczną notatką (np. „Dom”, „Praca”, „Hotel”, „Teść”).
     * Gdy [replaceRaw] nie jest null (edycja istniejącego wpisu), podmienia dokładnie ten wpis bez duplikatów.
     */
    suspend fun saveTrustedWifi(
        id: String,
        ssid: String,
        note: String,
        replaceRaw: String? = null,
    ) {
        val entry = TrustedWifiEntry(
            id = id.trim().ifEmpty { ssid.trim().ifEmpty { note.trim() } },
            ssid = ssid.trim(),
            note = note.trim(),
        )
        val encoded = entry.encode()
        if (encoded.isEmpty()) return
        val key = entry.identityKey()
        store.edit { prefs ->
            val cur = prefs[TRUSTED_WIFI_NETWORKS] ?: emptySet()
            val cleaned = cur.filterTo(LinkedHashSet()) { raw ->
                if (replaceRaw != null && raw == replaceRaw) return@filterTo false
                val decoded = TrustedWifiEntry.decode(raw)
                decoded == null || decoded.identityKey() != key
            }
            cleaned += encoded
            prefs[TRUSTED_WIFI_NETWORKS] = cleaned
        }
    }

    /** Usuwa zaufaną sieć Wi-Fi po surowym wpisie albo identyfikatorze/SSID. */
    suspend fun removeTrustedWifi(rawOrId: String) {
        val clean = rawOrId.trim()
        if (clean.isEmpty()) return
        store.edit { prefs ->
            val cur = prefs[TRUSTED_WIFI_NETWORKS] ?: emptySet()
            prefs[TRUSTED_WIFI_NETWORKS] = cur.filterNotTo(LinkedHashSet()) { raw ->
                raw == clean || TrustedWifiEntry.decode(raw)?.matches(clean) == true
            }
        }
    }

    /**
     * Sprząta osierocone reguły po odinstalowanych aplikacjach ze wszystkich zbiorów zapory i harmonogramów.
     * Zwraca liczbę usuniętych nieistniejących pakietów.
     */
    suspend fun pruneUninstalledApps(installedPackages: Set<String>): Int {
        if (installedPackages.isEmpty()) return 0
        var removedCount = 0
        store.edit { p ->
            val removedPkgs = HashSet<String>()
            fun pruneSet(key: Preferences.Key<Set<String>>) {
                val cur = p[key] ?: return
                val kept = cur.filterTo(LinkedHashSet()) { pkg ->
                    val ok = pkg in installedPackages
                    if (!ok) removedPkgs += pkg
                    ok
                }
                if (kept.size != cur.size) p[key] = kept
            }
            pruneSet(EXCLUDED)
            pruneSet(BLOCKED_APPS)
            pruneSet(CELLULAR_BLOCKED_APPS)
            pruneSet(SCREEN_OFF_BLOCKED_APPS)
            pruneSet(FAVORITES)
            pruneSet(BANKING_FORCE_FILTERED)
            pruneSet(HTTPS_EXCLUDED_BROWSERS)

            p[TEMP_EXCLUDED]?.let { cur ->
                val kept = cur.filterTo(LinkedHashSet()) { entry ->
                    val pkg = entry.substringBefore('|')
                    val ok = pkg in installedPackages
                    if (!ok) removedPkgs += pkg
                    ok
                }
                if (kept.size != cur.size) p[TEMP_EXCLUDED] = kept
            }
            p[APP_ALLOWED]?.let { cur ->
                val kept = cur.filterTo(LinkedHashSet()) { entry ->
                    val pkg = entry.substringBefore('|')
                    val ok = pkg in installedPackages
                    if (!ok) removedPkgs += pkg
                    ok
                }
                if (kept.size != cur.size) p[APP_ALLOWED] = kept
            }
            p[SCHEDULES]?.let { cur ->
                var changed = false
                val updated = cur.mapNotNull { raw ->
                    val rule = ScheduleRule.decode(raw) ?: return@mapNotNull null
                    val keptApps = rule.apps.filterTo(LinkedHashSet()) { pkg ->
                        val ok = pkg in installedPackages
                        if (!ok) removedPkgs += pkg
                        ok
                    }
                    if (keptApps.size != rule.apps.size) {
                        changed = true
                        rule.copy(apps = keptApps).encode()
                    } else raw
                }.toSet()
                if (changed) p[SCHEDULES] = updated
            }
            removedCount = removedPkgs.size
        }
        return removedCount
    }

    /** Cały zestaw zabezpieczeń naraz (poziom ochrony) — jedna transakcja, więc tunel zestawia się ponownie najwyżej raz. */
    suspend fun setProtections(p: NetworkProtections) = store.edit {
        it[SECURITY] = p.securityFeeds
        val lists = it[LISTS] ?: FilterCatalog.defaults
        it[LISTS] = if (p.freshDomains) lists + NetworkProtections.FRESH_DOMAINS_LIST else lists - NetworkProtections.FRESH_DOMAINS_LIST
        it[ANOMALY_GUARD] = p.anomalyGuard
        it[CNAME_UNCLOAKING] = p.hiddenTrackers
        it[DOH] = p.browserDoh
        it[FULL_FIREWALL] = p.fullFirewall
        it[PUBLIC_WIFI_GUARD] = p.openWifi
        it[DNS_REBINDING] = p.localNetwork
        it[BLOCK_NEW_APPS] = p.blockNewApps
    }

    suspend fun setLockdownMode(v: Boolean) = store.edit { it[LOCKDOWN_MODE] = v }
    suspend fun setAnomalyGuard(v: Boolean) = store.edit { it[ANOMALY_GUARD] = v }
    suspend fun setFullFirewall(v: Boolean) = store.edit { it[FULL_FIREWALL] = v }
    suspend fun setSniBlocking(v: Boolean) = store.edit { it[SNI_BLOCKING] = v }
    suspend fun setBlockQuic(v: Boolean) = store.edit { it[BLOCK_QUIC] = v }
    suspend fun setHttpsFiltering(v: Boolean) = store.edit {
        it[HTTPS_FILTERING] = v
        if (v) it[FULL_FIREWALL] = true
    }
    suspend fun setHttpsCaMode(mode: io.github.jack4b.shield.engine.web.CaMode) = store.edit { it[HTTPS_CA_MODE] = mode.name }
    suspend fun setHttpsSites(sites: Set<String>) = store.edit {
        it[HTTPS_SITES] = io.github.jack4b.shield.engine.web.LocalCa.normalizeSites(sites)
    }
    suspend fun setHttpsCosmeticCss(v: Boolean) = store.edit { it[HTTPS_COSMETIC_CSS] = v }
    suspend fun setHttpsClearUrls(v: Boolean) = store.edit { it[HTTPS_CLEAR_URLS] = v }
    suspend fun setHttpsPhishingGuard(v: Boolean) = store.edit { it[HTTPS_PHISHING_GUARD] = v }
    suspend fun toggleHttpsExcludedBrowser(pkg: String) = store.edit {
        val cur = it[HTTPS_EXCLUDED_BROWSERS] ?: emptySet()
        it[HTTPS_EXCLUDED_BROWSERS] = if (pkg in cur) cur - pkg else cur + pkg
    }
    suspend fun addHttpsBypassDomain(domain: String): Boolean {
        val clean = normalizeDomain(domain) ?: return false
        store.edit { it[HTTPS_BYPASS_DOMAINS] = (it[HTTPS_BYPASS_DOMAINS] ?: emptySet()) + clean }
        return true
    }
    suspend fun removeHttpsBypassDomain(domain: String) = store.edit {
        it[HTTPS_BYPASS_DOMAINS] = (it[HTTPS_BYPASS_DOMAINS] ?: emptySet()) - domain.trim().lowercase()
    }
    suspend fun addHttpsUserRule(rule: String): Boolean {
        val clean = rule.trim().take(512)
        if (clean.isEmpty() || clean.startsWith('!')) return false
        store.edit { it[HTTPS_USER_RULES] = (it[HTTPS_USER_RULES] ?: emptySet()) + clean }
        return true
    }
    suspend fun removeHttpsUserRule(rule: String) = store.edit {
        it[HTTPS_USER_RULES] = (it[HTTPS_USER_RULES] ?: emptySet()) - rule
    }

    suspend fun setExcluded(pkg: String, excluded: Boolean) = store.edit {
        val cur = it[EXCLUDED] ?: emptySet()
        val isBanking = io.github.jack4b.shield.engine.apps.BankingApps.isBankingOrEid(pkg)
        val bankingProfileOn = it[EXCLUDE_BANKING] ?: true
        if (excluded) {
            if (!isBanking || !bankingProfileOn) it[EXCLUDED] = cur + pkg
            it[BLOCKED_APPS] = (it[BLOCKED_APPS] ?: emptySet()) - pkg
            it[CELLULAR_BLOCKED_APPS] = (it[CELLULAR_BLOCKED_APPS] ?: emptySet()) - pkg
            it[BANKING_FORCE_FILTERED] = (it[BANKING_FORCE_FILTERED] ?: emptySet()) - pkg
        } else {
            it[EXCLUDED] = cur - pkg
            if (isBanking) it[BANKING_FORCE_FILTERED] = (it[BANKING_FORCE_FILTERED] ?: emptySet()) + pkg
        }
    }

    /** Aplikacja bez internetu (wyklucza pomijanie i tryb tylko Wi-Fi — zablokowana musi przechodzić przez filtr). */
    suspend fun setAppBlocked(pkg: String, blocked: Boolean) = store.edit {
        val cur = it[BLOCKED_APPS] ?: emptySet()
        it[BLOCKED_APPS] = if (blocked) cur + pkg else cur - pkg
        if (blocked) {
            it[EXCLUDED] = (it[EXCLUDED] ?: emptySet()) - pkg
            it[CELLULAR_BLOCKED_APPS] = (it[CELLULAR_BLOCKED_APPS] ?: emptySet()) - pkg
        }
    }

    /** Zapora Wi-Fi vs Dane komórkowe: aplikacja działa tylko na Wi-Fi (blokada na LTE/5G). */
    suspend fun setAppCellularBlocked(pkg: String, wifiOnly: Boolean) = store.edit {
        val cur = it[CELLULAR_BLOCKED_APPS] ?: emptySet()
        it[CELLULAR_BLOCKED_APPS] = if (wifiOnly) cur + pkg else cur - pkg
        if (wifiOnly) {
            it[EXCLUDED] = (it[EXCLUDED] ?: emptySet()) - pkg
            it[BLOCKED_APPS] = (it[BLOCKED_APPS] ?: emptySet()) - pkg
        }
    }
    /** Odblokuj aplikację na [minutes] minut (0 = zdejmij tymczasowe odblokowanie). */
    suspend fun unblockAppFor(pkg: String, minutes: Int) = store.edit {
        val now = System.currentTimeMillis()
        val cur = it[TEMP_EXCLUDED].orEmpty().filter { e -> e.substringBefore('|') != pkg && (e.substringAfter('|').toLongOrNull() ?: 0) > now }
        it[TEMP_EXCLUDED] = if (minutes > 0) (cur + "$pkg|${now + minutes * 60_000L}").toSet() else cur.toSet()
    }

    /**
     * Atomowa zmiana trybu zapory pojedynczej aplikacji w JEDNEJ transakcji DataStore
     * (zapobiega wyścigom i wielokrotnemu restartowaniu tunelu VPN przy przełączaniu trybu).
     */
    suspend fun applyAppMode(pkg: String, bypass: Boolean, blocked: Boolean, wifiOnly: Boolean) = store.edit {
        val now = System.currentTimeMillis()
        val isBanking = io.github.jack4b.shield.engine.apps.BankingApps.isBankingOrEid(pkg)
        val bankingProfileOn = it[EXCLUDE_BANKING] ?: true
        val curExcl = it[EXCLUDED] ?: emptySet()
        val curBlocked = it[BLOCKED_APPS] ?: emptySet()
        val curCellular = it[CELLULAR_BLOCKED_APPS] ?: emptySet()
        val curForce = it[BANKING_FORCE_FILTERED] ?: emptySet()

        when {
            bypass -> {
                if (!isBanking || !bankingProfileOn) it[EXCLUDED] = curExcl + pkg
                it[BLOCKED_APPS] = curBlocked - pkg
                it[CELLULAR_BLOCKED_APPS] = curCellular - pkg
                it[BANKING_FORCE_FILTERED] = curForce - pkg
            }
            blocked -> {
                it[BLOCKED_APPS] = curBlocked + pkg
                it[EXCLUDED] = curExcl - pkg
                it[CELLULAR_BLOCKED_APPS] = curCellular - pkg
            }
            wifiOnly -> {
                it[CELLULAR_BLOCKED_APPS] = curCellular + pkg
                it[EXCLUDED] = curExcl - pkg
                it[BLOCKED_APPS] = curBlocked - pkg
            }
            else -> { // FILTERED
                it[EXCLUDED] = curExcl - pkg
                it[BLOCKED_APPS] = curBlocked - pkg
                it[CELLULAR_BLOCKED_APPS] = curCellular - pkg
                if (isBanking) it[BANKING_FORCE_FILTERED] = curForce + pkg
            }
        }
        if (!bypass) {
            val keptTemp = it[TEMP_EXCLUDED].orEmpty().filter { e ->
                e.substringBefore('|') != pkg && (e.substringAfter('|').toLongOrNull() ?: 0) > now
            }.toSet()
            it[TEMP_EXCLUDED] = keptTemp
        }
    }

    suspend fun setList(id: String, on: Boolean) = store.edit {
        val cur = it[LISTS] ?: FilterCatalog.defaults
        it[LISTS] = if (on) cur + id else cur - id
    }

    /**
     * Własna lista z adresu albo linku subskrypcji (`abp:subscribe?location=…&title=…`): najpierw pobranie
     * i sprawdzenie (czy są domeny), dopiero potem zapis. Nazwa pusta → tytuł z linku → host.
     */
    suspend fun addCustomList(name: String, url: String): Result<Pair<FilterList, Int>> {
        val sub = io.github.jack4b.shield.engine.dns.ListSubscription.parse(url)
            ?: return Result.failure(IOException(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_link_invalid)))
        if (!sub.isHttps) return Result.failure(IOException(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_https_only)))
        val clean = sub.url
        val id = "custom_" + java.lang.Long.toHexString(DomainSet.hash(clean))
        val list = FilterList(id, name.trim().ifBlank { sub.title ?: clean.substringAfter("://").substringBefore('/') }, io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_custom_list), clean, "—", ListCategory.CUSTOM, custom = true)
        return download(list).map { count ->
            store.edit {
                it[CUSTOM] = it[CUSTOM].orEmpty().filterNot { e -> e.startsWith("$id\t") }.toSet() + "${list.id}\t${list.displayName.replace('\t', ' ')}\t${list.url}"
                it[LISTS] = (it[LISTS] ?: FilterCatalog.defaults) + id
            }
            list to count
        }
    }

    /**
     * Link „Subskrybuj” (`abp:` / `ubo:` / adres): lista wbudowana → włącz ją; już dodana → nic; inaczej pobierz
     * i dodaj od razu (bez okna) — lista z samymi regułami dla przeglądarki nie jest dodawana (komunikat dlaczego).
     */
    suspend fun subscribe(link: String): SubscribeResult {
        val sub = io.github.jack4b.shield.engine.dns.ListSubscription.parse(link)
            ?: return SubscribeResult.Failed(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_link_invalid))
        if (!sub.isHttps) return SubscribeResult.Failed(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_https_only))
        val s = current()
        FilterCatalog.byUrl(sub.url)?.let { builtin ->
            val wasOn = builtin.id in s.lists
            if (builtin.id in s.hiddenLists) unhideList(builtin.id)
            setList(builtin.id, true)
            if (builtin.id !in listStatus.value) download(builtin).onFailure { e -> return SubscribeResult.Failed(e.message.orEmpty()) }
            return SubscribeResult.Builtin(builtin, wasOn)
        }
        s.customLists.firstOrNull { it.url.equals(sub.url, ignoreCase = true) }?.let { existing ->
            setList(existing.id, true)
            return SubscribeResult.Already(existing)
        }
        return addCustomList(sub.title.orEmpty(), sub.url).fold(
            onSuccess = { (list, n) -> SubscribeResult.Added(list, n, browserOnlyRules(list.id)) },
            onFailure = { e -> SubscribeResult.Failed(e.message.orEmpty()) },
        )
    }

    /** „Cofnij” po subskrypcji: wyłącz wbudowaną (jeśli była wyłączona) albo usuń dodaną. */
    suspend fun undoSubscribe(r: SubscribeResult) {
        when (r) {
            is SubscribeResult.Builtin -> if (!r.wasOn) setList(r.list.id, false)
            is SubscribeResult.Added -> removeCustomList(r.list)
            else -> Unit
        }
    }

    suspend fun removeCustomList(list: FilterList) {
        store.edit {
            it[CUSTOM] = it[CUSTOM].orEmpty().filterNot { e -> e.startsWith("${list.id}\t") }.toSet()
            it[LISTS] = (it[LISTS] ?: FilterCatalog.defaults) - list.id
        }
        deleteList(list)
    }
    /** Zmiana nazwy lub adresu własnej listy (nowy adres = nowa lista, stara usuwana dopiero po udanym pobraniu). */
    suspend fun editCustomList(list: FilterList, name: String, url: String): Result<Pair<FilterList, Int>> {
        val clean = io.github.jack4b.shield.engine.dns.ListSubscription.parse(url)?.url ?: url.trim()
        if (clean == list.url) {
            val newName = name.trim().ifBlank { list.displayName }.replace('\t', ' ')
            store.edit {
                it[CUSTOM] = it[CUSTOM].orEmpty().map { e -> if (e.startsWith("${list.id}\t")) "${list.id}\t$newName\t${list.url}" else e }.toSet()
            }
            return Result.success(list.copy(displayName = newName) to (listStatus.value[list.id]?.entries ?: 0))
        }
        val wasOn = list.id in current().lists
        return addCustomList(name, clean).onSuccess { (added, _) ->
            removeCustomList(list)
            if (!wasOn) setList(added.id, false)
        }
    }

    /** Ukrycie wbudowanej listy: wyłączona, pobrane dane usunięte, znika z edytora (do przywrócenia). */
    suspend fun hideList(list: FilterList) {
        store.edit {
            it[LISTS] = (it[LISTS] ?: FilterCatalog.defaults) - list.id
            it[HIDDEN] = it[HIDDEN].orEmpty() + list.id
        }
        deleteList(list)
    }

    suspend fun unhideList(id: String) = store.edit { it[HIDDEN] = it[HIDDEN].orEmpty() - id }

    /** Usunięcie pobranych danych listy (zwalnia miejsce) — lista zostaje, wyłączona. */
    suspend fun clearListData(list: FilterList) {
        setList(list.id, false)
        deleteList(list)
    }

    /**
     * Które pobrane listy zawierają domenę (lub domenę nadrzędną). Przegląd plików na żądanie —
     * scalony filtr nie pamięta, z której listy pochodzi wpis.
     */
    suspend fun listsContaining(domain: String, lists: List<FilterList>): List<Pair<FilterList, String>> = withContext(Dispatchers.IO) {
        val d = normalizeDomain(domain) ?: return@withContext emptyList()
        val parts = d.split('.')
        val candidates = (0 until parts.size - 1).map { parts.drop(it).joinToString(".") }.toSet()
        lists.mapNotNull { list ->
            val f = file(list.id)
            if (!f.exists()) return@mapNotNull null
            var hit: String? = null
            // Jedna uszkodzona lista nie może wywrócić całego sprawdzania (crash w „Dlaczego zablokowana?”).
            runCatching {
                f.bufferedReader().useLines { lines ->
                    for (raw in lines) {
                        val line = raw.trim()
                        if (line.isEmpty() || line[0] == '#' || line[0] == '!' || line.startsWith("@@")) continue
                        // Reguły ABP/AdGuard bez domeny („||$popup”, „$third-party”, „/reklama/*”) dają pusty token — pomijamy.
                        val token = line.removePrefix("||").substringBefore('^').substringBefore('$')
                            .split(' ', '\t').lastOrNull { it.isNotBlank() }?.lowercase()?.removeSuffix(".") ?: continue
                        if (token in candidates) { hit = token; break }
                    }
                }
            }
            hit?.let { list to it }
        }
    }

    suspend fun setSecurityFeeds(v: Boolean) = store.edit { it[SECURITY] = v }
    suspend fun setUpstream(v: DnsUpstream) = store.edit { it[UPSTREAM] = v.name }
    suspend fun setCustomDoh(url: String) = store.edit { it[CUSTOM_DOH] = url.trim() }
    suspend fun setNxdomain(v: Boolean) = store.edit { it[NXDOMAIN] = v }
    suspend fun setLogEnabled(v: Boolean) = store.edit { it[LOG] = v }

    /** Własna reguła domeny; dodanie do jednej listy usuwa z drugiej. */
    suspend fun addUserDomain(domain: String, block: Boolean): Boolean {
        val d = normalizeDomain(domain) ?: return false
        store.edit {
            val blocked = it[USER_BLOCKED] ?: emptySet()
            val allowed = it[USER_ALLOWED] ?: emptySet()
            it[USER_BLOCKED] = if (block) blocked + d else blocked - d
            it[USER_ALLOWED] = if (block) allowed - d else allowed + d
        }
        return true
    }

    suspend fun removeUserDomain(domain: String) = store.edit {
        it[USER_BLOCKED] = (it[USER_BLOCKED] ?: emptySet()) - domain
        it[USER_ALLOWED] = (it[USER_ALLOWED] ?: emptySet()) - domain
    }

    // ---------- Listy ----------

    private val _status = MutableStateFlow(readStatus())
    /** Stan pobranych list wg id (wbudowane i własne). */
    val listStatus: StateFlow<Map<String, ListStatus>> = _status.asStateFlow()

    private fun readStatus(): Map<String, ListStatus> = dir.listFiles().orEmpty()
        .filter { it.name.endsWith(".txt") }
        .mapNotNull { f ->
            val id = f.name.removeSuffix(".txt")
            val count = meta.getInt("$id.count", -1)
            if (count < 0) null else id to ListStatus(count, meta.getLong("$id.updated", 0), f.length())
        }.toMap()

    private fun file(id: String) = File(dir, "$id.txt")

    /** Pobiera listę (tylko po akcji użytkownika albo przy pierwszym włączeniu modułu). */
    suspend fun download(list: FilterList): Result<Int> {
        val asked = System.currentTimeMillis()
        return downloadLocks.getOrPut(list.id) { Mutex() }.withLock {
            // Ktoś inny (np. „Pobierz wszystko”) pobrał tę listę, gdy czekaliśmy na swoją kolej.
            listStatus.value[list.id]?.takeIf { it.updatedAt >= asked }?.let { return@withLock Result.success(it.entries) }
            downloadNow(list)
        }
    }

    private val downloadLocks = ConcurrentHashMap<String, Mutex>()

    /** Listy pobierają się równolegle, więc odczyt katalogu i podmiana stanu muszą iść razem. */
    private fun publishStatus() = synchronized(downloadLocks) { _status.value = readStatus() }

    private suspend fun downloadNow(list: FilterList): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = File(dir, "${list.id}.part")
            try {
                val c = URL(list.url).openConnection() as HttpsURLConnection
                try {
                    c.connectTimeout = 20_000; c.readTimeout = 90_000
                    c.setRequestProperty("User-Agent", "Tarcza (FOSS)")
                    if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
                    c.inputStream.use { input ->
                        tmp.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var total = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > MAX_BYTES) throw IOException(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_list_too_big))
                                out.write(buf, 0, n)
                            }
                        }
                    }
                } finally {
                    c.disconnect()
                }
                val parsed = tmp.bufferedReader().useLines { FilterListParser.parseLines(it) }
                val browserRules = parsed.cosmetic + parsed.pathRules
                val count = if (parsed.blocked.isNotEmpty()) parsed.blocked.size else if (list.id in COSMETIC_CAPABLE_LISTS) browserRules else 0
                if (count == 0) {
                    throw IOException(noDomainsMessage(parsed))
                }
                val target = file(list.id)
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                meta.edit().putInt("${list.id}.count", count).putInt("${list.id}.browser", browserRules)
                    .putLong("${list.id}.updated", System.currentTimeMillis()).apply()
                publishStatus()
                count
            } catch (e: Throwable) {
                tmp.delete()
                throw e
            }
        }
    }

    /**
     * Lista bez ani jednej domeny: najczęściej lista dla wtyczki przeglądarki (np. Polskie Filtry Społecznościowe —
     * 10 tys. reguł kosmetycznych i ~700 reguł dla pojedynczych plików), której bloker DNS nie może użyć.
     */
    private fun noDomainsMessage(r: FilterListParser.Result): String {
        val nf = java.text.NumberFormat.getIntegerInstance()
        return if (r.cosmetic + r.pathRules > 0) {
            io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_list_browser_only, nf.format(r.cosmetic), nf.format(r.pathRules))
        } else {
            io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_list_no_domains)
        }
    }

    /** Ile reguł pobranej listy działa tylko we wtyczce przeglądarki (kosmetyczne + dla pojedynczych plików). */
    fun browserOnlyRules(id: String): Int = meta.getInt("$id.browser", 0)

    suspend fun deleteList(list: FilterList) = withContext(Dispatchers.IO) {
        file(list.id).delete()
        meta.edit().remove("${list.id}.browser").remove("${list.id}.count").remove("${list.id}.updated").apply()
        publishStatus()
    }

    // ---------- Filtr ----------

    private val filterRef = AtomicReference(DnsFilter())
    val filter: DnsFilter get() = filterRef.get()

    /** Buduje filtr z włączonych list, baz bezpieczeństwa i własnych reguł (~1 s dla 400 tys. domen). */
    suspend fun rebuild(): DnsFilter = rebuild(current())

    suspend fun rebuild(s: AdblockSettings): DnsFilter = withContext(Dispatchers.Default) {
        val blocked = DomainSet.Builder()
        val allowed = DomainSet.Builder()
        for (id in s.lists) {
            val f = file(id)
            if (!f.exists()) continue
            val r = f.bufferedReader().useLines { FilterListParser.parseLines(it) }
            blocked.addAll(r.blocked); allowed.addAll(r.allowed)
        }
        if (s.securityFeeds) {
            val sources = securityConsent().filter { it in FeedSource.LINK_SOURCES }.map { it.name }
            if (sources.isNotEmpty()) blocked.addAll(feeds.domainHosts(sources))
        }
        if (s.blockBrowserDoh) blocked.addAll(io.github.jack4b.shield.data.adblock.BrowserDoh.hosts)
        // Kategorie (tryb rodzinny, harmonogram) — osobne zbiory, sprawdzane tylko gdy reguła jest aktywna.
        categoryRef.set(
            s.neededCategories.associateWith { cat ->
                val b = DomainSet.Builder().addAll(cat.builtin)
                cat.listId?.let { id ->
                    file(id).takeIf { it.exists() }?.let { f ->
                        b.addAll(f.bufferedReader().useLines { FilterListParser.parseLines(it).blocked })
                    }
                }
                b.build()
            },
        )
        DnsFilter(
            blocked = blocked.build(),
            allowed = allowed.build(),
            userBlocked = DomainSet.Builder().addAll(s.userBlocked).build(),
            userAllowed = DomainSet.Builder().addAll(s.userAllowed).build(),
        ).also(filterRef::set)
    }

    private val webFilterMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Pobiera brakujące listy kosmetyczne/ABP używane przez Lokalną Tarczę HTTPS.
     * Gdy [enableCorePack] = true (akcja użytkownika „Pobierz pełny pakiet filtrów HTTPS”), włącza atomowo
     * (jednym zapisem DataStore!) i pobiera komplet: Polskie Filtry (ABP + uBO CSS), RODO-Ciasteczkowe,
     * Elementy Irytujące oraz EasyList.
     */
    suspend fun ensureHttpsFilterLists(enableCorePack: Boolean = false): Int = withContext(Dispatchers.IO) {
        val targetIds = if (enableCorePack) {
            store.edit {
                it[LISTS] = (it[LISTS] ?: FilterCatalog.defaults) + HTTPS_CORE_LISTS
                it[HIDDEN] = it[HIDDEN].orEmpty() - HTTPS_CORE_LISTS.toSet()
            }
            HTTPS_CORE_LISTS
        } else {
            current().lists.filter { it in COSMETIC_CAPABLE_LISTS }
        }
        var downloaded = 0
        for (id in targetIds) {
            if (!file(id).exists()) {
                FilterCatalog.byId(id)?.let { list ->
                    if (download(list).isSuccess) downloaded++
                }
            }
        }
        downloaded
    }

    /** Czy wszystkie listy z pełnego pakietu HTTPS są włączone i pobrane na dysku. */
    fun hasFullHttpsPack(s: AdblockSettings): Boolean =
        HTTPS_CORE_LISTS.all { it in s.lists && file(it).exists() }

    /**
     * Buduje lekki filtr kosmetyczny i sieciowy ([io.github.jack4b.shield.engine.web.WebFilter]) dla Lokalnej Tarczy HTTPS
     * oraz trybu „Otwórz czysto” (wycinanie ramek reklamowych, banerów RODO, reguł :style() i reklam 1st-party).
     * Chroniony przez [webFilterMutex], aby równoległe wywołania nigdy nie alokowały dwóch filtrów naraz.
     */
    suspend fun buildWebFilter(): io.github.jack4b.shield.engine.web.WebFilter = webFilterMutex.withLock {
        withContext(Dispatchers.Default) {
            val s = current()
            // Budżet 3 500 ogólnych selektorów CSS: 100% reguł domenowych (wp.pl, onet.pl, interia.pl, EasyList...)
            // oraz 100% reguł :style()/#$# działa bez limitu, ale przeglądarka nie dławi się 35 tys. globalnych reguł!
            val builder = io.github.jack4b.shield.engine.web.WebFilter.Builder(maxGenericSelectors = MAX_MOBILE_GENERIC_CSS)
            // Uniwersalne reguły kosmetyczne (wycinają puste ramki reklamowe, boksy sponsorowane i nakładki).
            UNIVERSAL_COSMETIC_RULES.forEach(builder::addLine)
            // Własne reguły kosmetyczne / filtrujące użytkownika (mają pierwszeństwo przed listami).
            s.httpsUserRules.forEach(builder::addLine)
            // Priorytet: polskie listy i własne listy przed EasyList, aby polskie ogólne selektory miały pierwszeństwo.
            val orderedIds = buildList {
                HTTPS_LIST_PRIORITY.forEach { if (it in s.lists) add(it) }
                s.lists.forEach { if (it.startsWith("custom_") && it !in this) add(it) }
                s.lists.forEach { if (it in COSMETIC_CAPABLE_LISTS && it !in this) add(it) }
            }
            for (id in orderedIds) {
                val f = file(id)
                if (f.exists() && f.length() <= 12L * 1024 * 1024) {
                    runCatching { f.bufferedReader().useLines { lines -> lines.forEach(builder::addLine) } }
                }
            }
            builder.build()
        }
    }

    companion object {
        private const val MAX_BYTES = 32L * 1024 * 1024
        private const val MAX_MOBILE_GENERIC_CSS = 3_500
        val HTTPS_CORE_LISTS = listOf(
            "majkiit_abp", "majkiit_ublock", "pl_anti_adblock", "ublock_quick_fixes",
            "ublock_filters", "pl_cookies", "pl_annoy", "adguard_mobile", "easylist",
        )
        private val HTTPS_LIST_PRIORITY = listOf(
            "majkiit_abp", "majkiit_ublock", "pl_anti_adblock", "ublock_quick_fixes",
            "ublock_filters", "pl_cookies", "pl_annoy", "adguard_mobile", "easylist", "easyprivacy",
        )
        // Tylko listy zawierające reguły kosmetyczne CSS, skryptlety anty-adblock lub ścieżkowe URL; czyste listy DNS
        // (np. adguard_dns — 195 tys. domen) są już aktywne w DnsFilter / SNI i nie muszą obciążać WebFiltera.
        private val COSMETIC_CAPABLE_LISTS = setOf(
            "majkiit_abp", "majkiit_ublock", "pl_anti_adblock", "ublock_quick_fixes",
            "ublock_filters", "pl_cookies", "pl_annoy", "adguard_mobile", "easylist", "easyprivacy",
        )
        // Bezpieczne reguły bazowe (bez ogólnych klas-przynęt typu `.ad-banner` / `.adsbygoogle`, które uruchamiały
        // detektory anty-adblock na donald.pl i polskich portalach; szczegółowe reguły dostarczają listy filtrów).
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
        private val ENABLED = booleanPreferencesKey("enabled")
        private val PAUSED = longPreferencesKey("paused_until")
        private val EXCLUDED = stringSetPreferencesKey("excluded_apps")
        private val USER_BLOCKED = stringSetPreferencesKey("user_blocked")
        private val USER_ALLOWED = stringSetPreferencesKey("user_allowed")
        private val LISTS = stringSetPreferencesKey("lists")
        private val SECURITY = booleanPreferencesKey("security_feeds")
        private val UPSTREAM = stringPreferencesKey("upstream")
        private val CUSTOM_DOH = stringPreferencesKey("custom_doh")
        private val NXDOMAIN = booleanPreferencesKey("nxdomain")
        private val LOG = booleanPreferencesKey("log")
        private val TEMP_EXCLUDED = stringSetPreferencesKey("temp_excluded")
        private val CUSTOM = stringSetPreferencesKey("custom_lists")
        private val HIDDEN = stringSetPreferencesKey("hidden_lists")
        private val DOH = booleanPreferencesKey("block_browser_doh")
        private val IPV6 = booleanPreferencesKey("ipv6")
        private val AUTOSTART = booleanPreferencesKey("autostart")
        private val AUTO_RESUME_VPN = booleanPreferencesKey("auto_resume_after_vpn")
        private val CNAME_UNCLOAKING = booleanPreferencesKey("cname_uncloaking")
        private val AUTOREFRESH = booleanPreferencesKey("auto_refresh")
        private val NOTIF_STATS = booleanPreferencesKey("notification_stats")
        private val CACHE = androidx.datastore.preferences.core.intPreferencesKey("cache_seconds")
        private val STATS = booleanPreferencesKey("stats_enabled")
        private val STRICT_DNS = booleanPreferencesKey("strict_encrypted_dns")
        private val ENCRYPTED_DNS = booleanPreferencesKey("encrypted_dns")
        private val FAMILY = booleanPreferencesKey("family_enabled")
        private val FAMILY_CATS = stringSetPreferencesKey("family_categories")
        private val FAMILY_PIN = stringPreferencesKey("family_pin")
        private val FAMILY_SAFESEARCH = booleanPreferencesKey("family_safesearch")
        private val SCHEDULES = stringSetPreferencesKey("schedules")
        private val BLOCKED_APPS = stringSetPreferencesKey("blocked_apps")
        private val APP_ALLOWED = stringSetPreferencesKey("app_allowed")
        private val FAVORITES = stringSetPreferencesKey("favorite_apps")
        private val EXCLUDE_BANKING = booleanPreferencesKey("exclude_banking_apps")
        private val BANKING_FORCE_FILTERED = stringSetPreferencesKey("banking_force_filtered")
        private val DNS_REBINDING = booleanPreferencesKey("dns_rebinding_guard")
        private val PUBLIC_WIFI_GUARD = booleanPreferencesKey("public_wifi_guard")
        private val BLOCK_NEW_APPS = booleanPreferencesKey("block_new_apps")
        private val CELLULAR_BLOCKED_APPS = stringSetPreferencesKey("cellular_blocked_apps")
        private val DNS_TRANSPORT = stringPreferencesKey("dns_transport")
        private val SCREEN_OFF_BLOCKED_APPS = stringSetPreferencesKey("screen_off_blocked_apps")
        private val LOCKDOWN_MODE = booleanPreferencesKey("lockdown_mode")
        private val ANOMALY_GUARD = booleanPreferencesKey("anomaly_guard")
        private val FULL_FIREWALL = booleanPreferencesKey("full_firewall")
        private val SNI_BLOCKING = booleanPreferencesKey("sni_blocking")
        private val BLOCK_QUIC = booleanPreferencesKey("block_quic")
        private val HTTPS_FILTERING = booleanPreferencesKey("https_filtering")
        private val HTTPS_CA_MODE = stringPreferencesKey("https_ca_mode")
        private val HTTPS_SITES = stringSetPreferencesKey("https_sites")
        private val HTTPS_COSMETIC_CSS = booleanPreferencesKey("https_cosmetic_css")
        private val HTTPS_CLEAR_URLS = booleanPreferencesKey("https_clear_urls")
        private val HTTPS_PHISHING_GUARD = booleanPreferencesKey("https_phishing_guard")
        private val HTTPS_EXCLUDED_BROWSERS = stringSetPreferencesKey("https_excluded_browsers")
        private val HTTPS_BYPASS_DOMAINS = stringSetPreferencesKey("https_bypass_domains")
        private val HTTPS_USER_RULES = stringSetPreferencesKey("https_user_rules")
        private val TRUSTED_WIFI_NETWORKS = stringSetPreferencesKey("trusted_wifi_networks")

        private val DOMAIN = Regex("^[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?(\\.[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?)+$")

        /** „https://Www.Reklamy.pl/x” → „www.reklamy.pl”; śmieci → null. */
        fun normalizeDomain(input: String): String? {
            val d = input.trim().lowercase().substringAfter("://").substringBefore('/').substringBefore(':').trimEnd('.').removePrefix("*.")
            return d.takeIf { it.length <= 253 && DOMAIN.matches(it) }
        }
    }
}
