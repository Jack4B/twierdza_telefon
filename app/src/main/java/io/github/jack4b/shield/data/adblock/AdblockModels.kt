package io.github.jack4b.shield.data.adblock

import io.github.jack4b.shield.R

enum class ListCategory(@androidx.annotation.StringRes val label: Int) {
    POLISH(R.string.lc_polish),
    ADS(R.string.lc_ads),
    PRIVACY(R.string.lc_privacy),
    SECURITY(R.string.lc_security),
    CUSTOM(R.string.lc_custom),
    /** Listy kategorii (tryb rodzinny, harmonogram) — nie pokazywane jako zwykłe listy reklam. */
    CATEGORY(R.string.lc_category),
}

/**
 * Lista filtrów (pobierana przez telefon, nie dołączona do APK — licencje NC/SA).
 * Wbudowane sprawdzone 28.11.2026 na prawdziwych danych: liczba domen i brak blokad popularnych polskich stron.
 */
data class FilterList(
    val id: String,
    val displayName: String,
    val description: String,
    val url: String,
    val license: String,
    val category: ListCategory,
    val defaultOn: Boolean = false,
    val custom: Boolean = false,
)

/** Serwery DoH, których przeglądarki używają same z siebie — zablokowane, przeglądarka wraca do zwykłego DNS (czyli do Tarczy). */
object BrowserDoh {
    /** Firefox: odpowiedź NXDOMAIN dla tej domeny = „nie włączaj DoH” (oficjalny mechanizm Mozilli). */
    const val FIREFOX_CANARY = "use-application-dns.net"
    val hosts = listOf(
        "dns.google", "dns.google.com", "cloudflare-dns.com", "mozilla.cloudflare-dns.com", "chrome.cloudflare-dns.com",
        "dns.quad9.net", "dns9.quad9.net", "doh.opendns.com", "dns.nextdns.io", "doh.cleanbrowsing.org", "dns.adguard-dns.com",
        "dns.adguard.com", "doh.dns.sb", "dns.controld.com", "doh.mullvad.net", "dns.mullvad.net", "base.dns.mullvad.net",
        "adblock.dns.mullvad.net", "freedns.controld.com", "doh.libredns.gr", "doh.dns.apple.com", "mask.icloud.com",
        "mask-h2.icloud.com", "sky.rethinkdns.com", "dns.surfsharkdns.com",
    )
}

object FilterCatalog {
    private const val GH = "https://raw.githubusercontent.com"

    val builtin: List<FilterList> = listOf(
        FilterList("majkiit_ads", "Polskie Filtry — reklamy", "Serwery reklamowe i śledzące na polskich stronach i w aplikacjach (MajkiIT, ok. 42 tys.).",
            "$GH/MajkiIT/polish-ads-filter/master/polish-pihole-filters/adservers.txt", "CC BY-NC-SA 4.0", ListCategory.POLISH, defaultOn = true),
        FilterList("majkiit_scam", "Polskie Filtry — oszustwa", "Fałszywe serwisy informacyjne i inne przekręty (MajkiIT).",
            "$GH/MajkiIT/polish-ads-filter/master/polish-pihole-filters/hostfile.txt", "CC BY-NC-SA 4.0", ListCategory.POLISH, defaultOn = true),
        FilterList("majkiit_abp", "Polskie Filtry — reguły domenowe i kosmetyczne", "Główna lista Polskich Filtrów (reguły domenowe + kosmetyczne dla Tarczy HTTPS).",
            "$GH/MajkiIT/polish-ads-filter/master/polish-adblock-filters/adblock.txt", "CC BY-NC-SA 4.0", ListCategory.POLISH, defaultOn = true),
        FilterList("pl_cookies", "Polskie Filtry RODO-Ciasteczkowe", "Ukrywa wyskakujące banery RODO i zgody na ciasteczka na polskich stronach (dla Tarczy HTTPS).",
            "$GH/MajkiIT/polish-ads-filter/master/cookies_filters/adblock_cookies.txt", "CC BY-NC-SA 4.0", ListCategory.POLISH),
        FilterList("majkiit_ublock", "Polskie Filtry — rozszerzenia CSS/uBO", "Dodatkowe reguły CSS i skryptlety anty-adblock (WP, Onet, Interia, Wykop, Donald) dla Tarczy HTTPS.",
            "$GH/MajkiIT/polish-ads-filter/master/polish-adblock-filters/adblock_ublock.txt", "CC BY-NC-SA 4.0", ListCategory.POLISH),
        FilterList("pl_anti_adblock", "Polskie Filtry Anty-Adblock", "Skryptlety i obejścia komunikatów o wykrywaniu blokera reklam na polskich portalach (dla Tarczy HTTPS).",
            "$GH/olegwukr/polish-privacy-filters/master/anti-adblock-suplement.txt", "GPL-3.0", ListCategory.POLISH),
        FilterList("pl_annoy", "Polskie Filtry Elementów Irytujących", "Ukrywa puste ramki, newslettery, wyskakujące okna i boksy sponsorowane na polskich portalach (FiltersHeroes).",
            "$GH/FiltersHeroes/PolishAnnoyanceFilters/master/PPB.txt", "CC BY-SA 4.0", ListCategory.POLISH),
        FilterList("ublock_quick_fixes", "uBlock Origin — Quick Fixes (Anty-Adblock)", "Codziennie aktualizowane poprawki anty-adblockowe (Google Funding Choices, Admiral, serwisy WWW) dla Tarczy HTTPS.",
            "$GH/uBlockOrigin/uAssets/master/filters/quick-fixes.txt", "GPL-3.0", ListCategory.ADS),
        FilterList("ublock_filters", "uBlock Origin — Filters (Anty-Adblock)", "Główna lista skryptletów i surogatów \$redirect= uBlock Origin (dla Tarczy HTTPS).",
            "$GH/uBlockOrigin/uAssets/master/filters/filters.txt", "GPL-3.0", ListCategory.ADS),
        FilterList("kad_przekrety", "KAD — Przekręty", "Polska lista przekrętów: subskrypcje SMS, fałszywe sklepy, wyłudzenia (FiltersHeroes, ok. 1 tys.).",
            "$GH/FiltersHeroes/KAD/master/sections/przekrety.txt", "CC BY-SA 4.0", ListCategory.POLISH, defaultOn = true),
        FilterList("kadhosts", "KADhosts", "Pełna lista KAD: przekręty, ostrzeżenia KNF, nielegalny hazard, piractwo (ok. 25 tys.).",
            "$GH/FiltersHeroes/KADhosts/master/KADhosts.txt", "CC BY-SA 4.0", ListCategory.POLISH),
        FilterList("hagezi_light", "HaGeZi Light", "Reklamy, trackery, telemetria — najmniejsze ryzyko zepsucia aplikacji (ok. 80 tys.).",
            "$GH/hagezi/dns-blocklists/main/wildcard/light-onlydomains.txt", "GPL-3.0", ListCategory.ADS, defaultOn = true),
        FilterList("hagezi_multi", "HaGeZi Multi Normal", "Złoty środek: reklamy, trackery, malware (ok. 180 tys.).",
            "$GH/hagezi/dns-blocklists/main/wildcard/multi-onlydomains.txt", "GPL-3.0", ListCategory.ADS),
        FilterList("hagezi_pro", "HaGeZi Pro", "Mocniejsza (ok. 240 tys.). Czasem trzeba odblokować domenę.",
            "$GH/hagezi/dns-blocklists/main/wildcard/pro-onlydomains.txt", "GPL-3.0", ListCategory.ADS),
        FilterList("adguard_dns", "AdGuard DNS filter", "Lista AdGuard DNS — reklamy i trackery z całego świata (ok. 195 tys.).",
            "$GH/AdguardTeam/AdGuardSDNSFilter/gh-pages/Filters/filter.txt", "GPL-3.0", ListCategory.ADS),
        FilterList("adguard_mobile", "AdGuard Mobile Ads", "Mobilne reklamy, pływające banery dolne i puste ramki w przeglądarkach na Androidzie (AdGuard, dla Tarczy HTTPS).",
            "https://filters.adtidy.org/extension/ublock/filters/11.txt", "GPL-3.0", ListCategory.ADS),
        FilterList("stevenblack", "StevenBlack hosts", "Klasyczny plik hosts: reklamy i malware (ok. 82 tys.).",
            "$GH/StevenBlack/hosts/master/hosts", "MIT", ListCategory.ADS),
        FilterList("onehosts_lite", "1Hosts Lite", "Reklamy i trackery, nastawiona na brak fałszywych blokad (ok. 100 tys.).",
            "$GH/badmojr/1Hosts/master/Lite/domains.wildcards", "MPL-2.0", ListCategory.ADS),
        FilterList("oisd_small", "OISD small", "Popularna lista Pi-hole — tylko pewne wpisy.",
            "https://small.oisd.nl/domainswild2", "oisd.nl", ListCategory.ADS),
        FilterList("oisd_big", "OISD big", "Rozszerzona lista OISD — szersze blokowanie reklam i trackerów.",
            "https://big.oisd.nl/domainswild2", "oisd.nl", ListCategory.ADS),
        FilterList("peter_lowe", "Peter Lowe", "Długo prowadzona, mała lista serwerów reklamowych (ok. 3,5 tys.).",
            "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=nohtml&showintro=0&mimetype=plaintext", "pgl.yoyo.org", ListCategory.ADS),
        FilterList("easyprivacy", "EasyPrivacy", "Trackery i analityka — reguły domenowe (ok. 47 tys.).",
            "$GH/easylist/easylist/gh-pages/easyprivacy.txt", "GPL-3.0 / CC BY-SA 3.0", ListCategory.PRIVACY),
        FilterList("hagezi_native_oppo", "Telemetria Oppo / Realme", "Blokuje systemową telemetrię i reklamy OEM w ColorOS / Realme UI / OxygenOS (HaGeZi).",
            "$GH/hagezi/dns-blocklists/main/wildcard/native.oppo-realme-onlydomains.txt", "GPL-3.0", ListCategory.PRIVACY),
        FilterList("hagezi_native_xiaomi", "Telemetria Xiaomi", "Blokuje systemową telemetrię i reklamy w MIUI / HyperOS (HaGeZi).",
            "$GH/hagezi/dns-blocklists/main/wildcard/native.xiaomi-onlydomains.txt", "GPL-3.0", ListCategory.PRIVACY),
        FilterList("hagezi_native_samsung", "Telemetria Samsung", "Blokuje systemową telemetrię urządzeń Samsung (HaGeZi).",
            "$GH/hagezi/dns-blocklists/main/wildcard/native.samsung-onlydomains.txt", "GPL-3.0", ListCategory.PRIVACY),
        FilterList("hagezi_fake", "HaGeZi Fake", "Fałszywe sklepy, oszustwa inwestycyjne i inne naciągactwa (ok. 11 tys.).",
            "$GH/hagezi/dns-blocklists/main/wildcard/fake-onlydomains.txt", "GPL-3.0", ListCategory.SECURITY, defaultOn = true),
        FilterList("hagezi_nrd", "Świeże domeny phishingowe (NRD)", "Nowo zarejestrowane domeny wysokiego ryzyka z ostatnich 7 dni (HaGeZi NRD/DGA).",
            "$GH/hagezi/nrd/main/domains/dga7.txt", "GPL-3.0", ListCategory.SECURITY),
        FilterList("hagezi_gambling", "Hazard (HaGeZi)", "Kasyna i zakłady online (ok. 110 tys.).",
            "$GH/hagezi/dns-blocklists/main/wildcard/gambling.medium-onlydomains.txt", "GPL-3.0", ListCategory.CATEGORY),
        FilterList("hagezi_nsfw", "Dla dorosłych (HaGeZi)", "Treści pornograficzne (ok. 100 tys.).",
            "$GH/hagezi/dns-blocklists/main/wildcard/nsfw-onlydomains.txt", "GPL-3.0", ListCategory.CATEGORY),
        FilterList("hagezi_social", "Media społecznościowe (HaGeZi)", "Serwisy społecznościowe (ok. 8 tys.).",
            "$GH/hagezi/dns-blocklists/main/wildcard/social-onlydomains.txt", "GPL-3.0", ListCategory.CATEGORY),
        FilterList("easylist", "EasyList", "Najpopularniejsza lista reklam — tylko reguły domenowe (ok. 48 tys.).",
            "$GH/easylist/easylist/gh-pages/easylist.txt", "GPL-3.0 / CC BY-SA 3.0", ListCategory.PRIVACY),
    )

    val defaults: Set<String> = builtin.filter { it.defaultOn }.map { it.id }.toSet()

    fun byId(id: String) = builtin.firstOrNull { it.id == id }

    /** Te same listy pod innym adresem (strona list filtrów linkuje do easylist.to, Tarcza pobiera kopię z GitHuba). */
    private val ALIASES = mapOf(
        "https://easylist.to/easylist/easylist.txt" to "easylist",
        "https://easylist.to/easylist/easyprivacy.txt" to "easyprivacy",
    )

    /** Wbudowana lista o tym adresie (po sprowadzeniu kopii z CDN do oryginału). */
    fun byUrl(url: String): FilterList? = builtin.firstOrNull { it.url.equals(url, ignoreCase = true) } ?: ALIASES[url.lowercase()]?.let(::byId)
}

/** Wynik linku „Subskrybuj” ze strony z listami filtrów. */
sealed interface SubscribeResult {
    /** Ta sama lista jest wbudowana — włączona ([wasOn] = była już włączona). */
    data class Builtin(val list: FilterList, val wasOn: Boolean) : SubscribeResult
    data class Added(val list: FilterList, val domains: Int, val browserOnly: Int) : SubscribeResult
    data class Already(val list: FilterList) : SubscribeResult
    data class Failed(val message: String) : SubscribeResult
}

/** Sposób transportu zapytań DNS do wybranego dostawcy. */
enum class DnsTransport(@androidx.annotation.StringRes val label: Int) {
    DOH(R.string.dns_tr_doh),
    DOT(R.string.dns_tr_dot),
    UDP(R.string.dns_tr_udp),
}

/** Serwer DNS, do którego Tarcza przekazuje dozwolone zapytania. */
enum class DnsUpstream(
    @androidx.annotation.StringRes val label: Int,
    @androidx.annotation.StringRes val description: Int,
    val servers: List<String>,
    val doh: String? = null,
    val dotHost: String? = null,
) {
    SYSTEM(R.string.dns_system, R.string.dns_system_text, emptyList()),
    QUAD9(R.string.dns_quad9, R.string.dns_quad9_text, listOf("9.9.9.9", "149.112.112.112"), "https://dns.quad9.net/dns-query", "dns.quad9.net"),
    CLOUDFLARE(R.string.dns_cloudflare, R.string.dns_cloudflare_text, listOf("1.1.1.1", "1.0.0.1"), "https://cloudflare-dns.com/dns-query", "cloudflare-dns.com"),
    ADGUARD(R.string.dns_adguard, R.string.dns_adguard_text, listOf("94.140.14.140", "94.140.14.141"), "https://unfiltered.adguard-dns.com/dns-query", "unfiltered.adguard-dns.com"),
    GOOGLE(R.string.dns_google, R.string.dns_google_text, listOf("8.8.8.8", "8.8.4.4"), "https://dns.google/dns-query", "dns.google"),
    /** Własny serwer DoH (np. NextDNS, własny AdGuard Home); zapasowo DNS sieci. */
    CUSTOM(R.string.dns_custom, R.string.dns_custom_text, emptyList()),
}

data class AdblockSettings(
    val enabled: Boolean = false,
    /** Do kiedy filtrowanie jest wstrzymane (ms od epoki); 0 = nie jest. */
    val pausedUntil: Long = 0,
    /** Aplikacje, których ruch omija VPN (bank, Android Auto, gry). */
    val excludedApps: Set<String> = emptySet(),
    val userBlocked: Set<String> = emptySet(),
    val userAllowed: Set<String> = emptySet(),
    /** Włączone listy (id wbudowanych i własnych). */
    val lists: Set<String> = FilterCatalog.defaults,
    /** Listy dodane przez użytkownika z adresu URL. */
    val customLists: List<FilterList> = emptyList(),
    /** Wbudowane listy ukryte przez użytkownika (edytor list) — nie pokazywane i nieużywane. */
    val hiddenLists: Set<String> = emptySet(),
    /** Blokuj też domeny z baz bezpieczeństwa Tarczy (CERT, KAD, HaGeZi TIF…) — dla wszystkich aplikacji. */
    val securityFeeds: Boolean = true,
    /** Od 0.26 domyślnie Quad9 z DoH (szyfrowane, bez filtrowania po stronie serwera, z ochroną przed malware). */
    val upstream: DnsUpstream = DnsUpstream.QUAD9,
    /** Adres własnego serwera DoH (dla [DnsUpstream.CUSTOM]). */
    val customDoh: String = "",
    /** Odpowiedź dla zablokowanych: NXDOMAIN zamiast 0.0.0.0. */
    val nxdomain: Boolean = false,
    /** Dziennik zapytań (tylko w pamięci, ostatnie 300). */
    val logEnabled: Boolean = false,
    /** Aplikacje odblokowane na chwilę: pakiet → do kiedy (ms). */
    val tempExcluded: Map<String, Long> = emptyMap(),
    /** Blokuj wbudowany „bezpieczny DNS” przeglądarek (DoH), który omija filtr. */
    val blockBrowserDoh: Boolean = true,
    val ipv6: Boolean = true,
    /** Włącz bloker po restarcie telefonu. */
    val autostart: Boolean = true,
    /** Wznów bloker automatycznie po rozłączeniu innego VPN (stan gotowości zamiast wyłączenia). */
    val autoResumeAfterVpn: Boolean = true,
    /** Ochrona przed CNAME cloaking: blokuj trackery ukryte za subdomeną odwiedzanej strony. */
    val cnameUncloaking: Boolean = true,
    /** Odświeżaj listy co 7 dni, tylko przez Wi-Fi. */
    val autoRefresh: Boolean = true,
    /** Licznik blokad w stałym powiadomieniu. */
    val notificationStats: Boolean = true,
    /** Pamięć podręczna odpowiedzi DNS (s); 0 = wyłączona. */
    val cacheSeconds: Int = 60,
    /** Szyfrowany DNS (DNS przez HTTPS/TLS) do wybranego serwera — operator nie widzi zapytań. */
    val encryptedDns: Boolean = true,
    /** Wybrany protokół szyfrowanego DNS (DoH 443 / DoT 853 / UDP 53). */
    val dnsTransport: DnsTransport = DnsTransport.DOH,
    /** Nigdy nie wysyłaj zapytań bez szyfrowania, nawet gdy serwer szyfrowany nie odpowiada. */
    val strictEncryptedDns: Boolean = false,
    /** Raport aplikacji (które aplikacje łączą się z reklamami/trackerami) — tylko na telefonie, 7 dni. */
    val statsEnabled: Boolean = true,
    val family: FamilySettings = FamilySettings(),
    val schedules: List<ScheduleRule> = emptyList(),
    /** Aplikacje bez internetu: każde ich zapytanie DNS dostaje „domena nie istnieje”. */
    val blockedApps: Set<String> = emptySet(),
    /** Domeny dozwolone tylko w danej aplikacji: pakiet → domeny (z subdomenami). Reszta telefonu dalej je blokuje. */
    val appAllowed: Map<String, Set<String>> = emptyMap(),
    /** Ulubione aplikacje — szybkie przełączniki w Sieci. */
    val favoriteApps: Set<String> = emptySet(),
    /** Automatyczne pomijanie tunelu VPN dla wbudowanego profilu aplikacji bankowych, mObywatel, mojeIKP i eID (PL/UK/EU). */
    val excludeBankingApps: Boolean = true,
    /** Aplikacje bankowe/eID, dla których użytkownik ręcznie wymusił filtrowanie mimo włączonego profilu. */
    val bankingForceFiltered: Set<String> = emptySet(),
    /** Ochrona przed DNS Rebinding: blokuj odpowiedzi publicznych domen wskazujące na lokalne IP (router/IoT). */
    val dnsRebindingGuard: Boolean = true,
    /** Ochrona publicznego Wi-Fi (Public Hotspot Guard): alert przy otwartym Wi-Fi lub podejrzanym DNS. */
    val publicWifiGuard: Boolean = true,
    /** Tryb „Blokuj nowe aplikacje”: automatycznie odetnij internet nowo zainstalowanym aplikacjom do zgody. */
    val blockNewApps: Boolean = false,
    /** Zapora Wi-Fi vs Dane komórkowe: aplikacje działające tylko na Wi-Fi (zablokowany transfer LTE/5G). */
    val cellularBlockedApps: Set<String> = emptySet(),
    /** Zapora przy zgaszonym ekranie (Screen-Off Firewall): aplikacje odcinane od sieci po wygaszeniu ekranu. */
    val screenOffBlockedApps: Set<String> = emptySet(),
    /** Tryb Paniki (Kill-Switch / Lockdown): odcina internet wszystkim aplikacjom spoza systemu. */
    val lockdownMode: Boolean = false,
    /** Alarm anomalii DNS (wykrywanie lawiny zapytań DGA/C2 z jednej aplikacji). */
    val anomalyGuard: Boolean = true,
    /** 2.3.0: Pełna zapora TCP/UDP (kieruje cały ruch aplikacji przez tunel VPN; banki/eID nadal omijają VPN). */
    val fullFirewall: Boolean = false,
    /** 2.3.0: Inspekcja TLS SNI i nagłówka HTTP Host (łapie trackery i phishing mimo DoH, bez certyfikatu CA). */
    val sniBlocking: Boolean = true,
    /** 2.3.0: Blokada QUIC (UDP:443) w trybie Pełnej Zapory — wymusza bezpieczny fallback przeglądarek na TCP HTTPS. */
    val blockQuic: Boolean = true,
    /** 3.0.0: Lokalna Tarcza HTTPS (opcjonalna, opt-in — wymaga Pełnej Zapory i zainstalowanego lokalnego CA). */
    val httpsFiltering: Boolean = false,
    /** 3.0.0: Tryb zakresu lokalnego CA: PORTALS (tylko portale — 0% ryzyka banków) lub BROAD (z wykluczeniem banków/gov.pl). */
    val httpsCaMode: io.github.jack4b.shield.engine.web.CaMode = io.github.jack4b.shield.engine.web.CaMode.PORTALS,
    /** 3.0.0: Lista domen filtrowanych przez Tarczę HTTPS w trybie Portale. */
    val httpsSites: Set<String> = io.github.jack4b.shield.engine.web.LocalCa.DEFAULT_PORTAL_SITES,
    /** 3.0.0: Wstrzykiwanie lekkiego CSS kosmetycznego (wycinanie pustych ramek i banerów RODO). */
    val httpsCosmeticCss: Boolean = true,
    /** 3.0.0: Usuwanie parametrów śledzących ClearURLs (fbclid, gclid, utm_*) w locie. */
    val httpsClearUrls: Boolean = true,
    /** 3.0.0: Lokalna analiza anty-phishingowa HTML (wykrywanie fałszywych formularzy BLIK i banków). */
    val httpsPhishingGuard: Boolean = true,
    /** 3.2.0: Przeglądarki ręcznie wyłączone z Lokalnej Tarczy HTTPS (1-tap przełącznik na ekranie HTTPS Shield). */
    val httpsExcludedBrowsers: Set<String> = emptySet(),
    /** 3.8.1: Domeny 1-tap wyłączone z Lokalnej Tarczy HTTPS (bez przebudowy certyfikatu CA). */
    val httpsBypassDomains: Set<String> = emptySet(),
    /** 3.8.1: Własne reguły kosmetyczne / filtrujące użytkownika (np. `wykop.pl##.boks`, `@@||strona.pl^`). */
    val httpsUserRules: Set<String> = emptySet(),
    /** 3.5.0 / 3.8.1: Zaufane sieci Wi-Fi (format `id` lub `id|ssid|note`, np. `Wi-Fi 192.168.1.1|FunBox-5G|Dom`). */
    val trustedWifiNetworks: Set<String> = emptySet(),
) {
    /** Zdekodowana i posortowana lista zaufanych sieci Wi-Fi (z SSID i odręczną notatką). */
    val trustedWifiEntries: List<TrustedWifiEntry>
        get() = trustedWifiNetworks.mapNotNull(TrustedWifiEntry::decode).sortedBy { it.displayLabel().lowercase() }

    /** Czy sieć [networkId] (SSID lub podpis bramy/DNS) znajduje się na liście zaufanych sieci Wi-Fi. */
    fun isTrustedWifi(networkId: String?): Boolean {
        val q = networkId?.trim()
        if (q.isNullOrEmpty()) return false
        return trustedWifiNetworks.any { raw ->
            raw.equals(q, ignoreCase = true) || TrustedWifiEntry.decode(raw)?.matches(q) == true
        }
    }

    /** Czy domena [host] (lub domena nadrzędna) jest wykluczona 1-tap z Lokalnej Tarczy HTTPS. */
    fun isHttpsBypassedDomain(host: String): Boolean = matchDomainInSet(host, httpsBypassDomains) != null
    /** Ile nieistniejących (odinstalowanych) pakietów zalega jeszcze w regułach zapory i harmonogramach. */
    fun orphanedAppCount(installedPackages: Set<String>): Int {
        if (installedPackages.isEmpty()) return 0
        val referenced = HashSet<String>()
        referenced.addAll(excludedApps)
        referenced.addAll(blockedApps)
        referenced.addAll(cellularBlockedApps)
        referenced.addAll(screenOffBlockedApps)
        referenced.addAll(favoriteApps)
        referenced.addAll(tempExcluded.keys)
        referenced.addAll(bankingForceFiltered)
        referenced.addAll(appAllowed.keys)
        referenced.addAll(httpsExcludedBrowsers)
        schedules.forEach { referenced.addAll(it.apps) }
        return referenced.count { it !in installedPackages }
    }

    /** Pasujący wpis w `appAllowed` dla aplikacji [pkg] i hosta [host] (bez wrażliwości na wielkość liter i kropkę końcową). */
    fun matchedAllowedInApp(pkg: String?, host: String): String? {
        val set = appAllowed[pkg ?: return null] ?: return null
        return matchDomainInSet(host, set)
    }

    /** Czy [host] (albo domena nadrzędna) jest dozwolony w aplikacji [pkg]. */
    fun isAllowedInApp(pkg: String?, host: String): Boolean = matchedAllowedInApp(pkg, host) != null

    /** Czy [host] jest dozwolony w którymkolwiek z pakietów współdzielących UID (np. wielopakietowy UID Androida). */
    fun isAllowedInAnyApp(pkgs: Collection<String>, host: String): Boolean =
        pkgs.any { matchedAllowedInApp(it, host) != null }

    /** Czy [host] (albo domena nadrzędna) jest na globalnej liście dozwolonych użytkownika. */
    fun isUserAllowed(host: String): Boolean = matchDomainInSet(host, userAllowed) != null

    /** Czy aplikacja ma jawnie dozwoloną choć jedną domenę DoH (wtedy zapora nie ucina jej portu 853/IP DoH). */
    fun hasAllowedDohInApp(pkgs: Collection<String>): Boolean =
        pkgs.any { pkg ->
            val set = appAllowed[pkg] ?: return@any false
            BrowserDoh.hosts.any { dohHost -> matchDomainInSet(dohHost, set) != null }
        }

    /** Adres DoH do użycia albo null (DNS bez szyfrowania lub wybrany DoT). */
    val dohUrl: String?
        get() = if (!encryptedDns || dnsTransport == DnsTransport.UDP || dnsTransport == DnsTransport.DOT) null
        else if (upstream == DnsUpstream.CUSTOM) customDoh.trim().takeIf(DohClient::isValidUrl) else upstream.doh

    /** Host własnego serwera DoH do pokazania w stanie blokera (zamiast „Własny serwer”). */
    val customDohHost: String?
        get() = if (upstream != DnsUpstream.CUSTOM) null
        else runCatching { java.net.URI(customDoh.trim()).host }.getOrNull()?.takeIf { it.isNotBlank() }

    /** Host DNS-over-TLS (port 853), jeśli wybrano DoT. */
    val dotHost: String?
        get() = if (!encryptedDns || dnsTransport != DnsTransport.DOT) null else upstream.dotHost

    /** Czy DNS wychodzący jest szyfrowany (DoH lub DoT). */
    val isDnsEncryptedEffective: Boolean
        get() = dohUrl != null || dotHost != null
    /** Zablokowane teraz (tymczasowe odblokowanie zdejmuje blokadę na czas odliczania). */
    fun effectiveBlockedApps(now: Long = System.currentTimeMillis()): Set<String> =
        blockedApps - tempExcluded.filterValues { it > now }.keys

    /** Aplikacje z zablokowanymi danymi komórkowymi (tylko Wi-Fi), z uwzględnieniem tymczasowego odblokowania. */
    fun effectiveCellularBlockedApps(now: Long = System.currentTimeMillis()): Set<String> =
        cellularBlockedApps - tempExcluded.filterValues { it > now }.keys

    /** Kategorie potrzebne teraz lub w harmonogramach (do pobrania list). */
    val neededCategories: Set<ContentCategory>
        get() = (if (family.enabled) family.categories else emptySet()) + schedules.filter { it.enabled }.flatMap { it.categories }
    fun isPaused(now: Long = System.currentTimeMillis()) = pausedUntil > now

    val allLists: List<FilterList> get() = FilterCatalog.builtin + customLists

    /** Aplikacje omijające VPN teraz: na stałe + odblokowane na chwilę + wykryty profil bankowy/eID (jeśli włączony). */
    fun effectiveExcluded(now: Long = System.currentTimeMillis(), installedBanking: Set<String> = emptySet()): Set<String> {
        val banking = if (excludeBankingApps) installedBanking - bankingForceFiltered - blockedApps - cellularBlockedApps else emptySet()
        return excludedApps + tempExcluded.filterValues { it > now }.keys + banking
    }

    /** Czy aplikacja omija VPN automatycznie dzięki wbudowanemu profilowi banków/eID. */
    fun isAutoExcludedBanking(pkg: String): Boolean =
        excludeBankingApps &&
            io.github.jack4b.shield.engine.apps.BankingApps.isBankingOrEid(pkg) &&
            pkg !in bankingForceFiltered &&
            pkg !in blockedApps &&
            pkg !in cellularBlockedApps &&
            pkg !in excludedApps

    /** Najbliższy moment, gdy kończy się tymczasowe odblokowanie (do ponownego zestawienia tunelu). */
    fun nextTempExpiry(now: Long = System.currentTimeMillis()): Long? = tempExcluded.values.filter { it > now }.minOrNull()

    companion object {
        /** Aplikacje Proton (Mail/Calendar/Drive/Pass/VPN) korzystające z Alternative Routing (DoH/DoT) i pinowania TLS. */
        val PROTON_PACKAGES: Set<String> = setOf(
            "ch.protonmail.android",
            "ch.protonmail.android.beta",
            "me.proton.android.mail",
            "me.proton.android.calendar",
            "me.proton.android.drive",
            "proton.android.pass",
            "ch.protonvpn.android",
        )

        fun isProtonApp(pkg: String?): Boolean = pkg != null && (pkg in PROTON_PACKAGES || pkg.startsWith("ch.protonmail.") || pkg.startsWith("me.proton.android."))

        fun isProtonApp(pkgs: Collection<String>): Boolean = pkgs.any(::isProtonApp)

        /** Zwraca najdłuższy pasujący sufiks domeny z [set] (bez wrażliwości na wielkość liter i kropkę końcową). */
        fun matchDomainInSet(host: String, set: Set<String>): String? {
            if (set.isEmpty()) return null
            var h = host.trim().substringBefore('/').substringBefore('?').trimEnd('.').lowercase()
            if (h.isEmpty()) return null
            while (true) {
                if (h in set) return h
                val dot = h.indexOf('.')
                if (dot < 0) return null
                h = h.substring(dot + 1)
            }
        }
    }
}

data class ListStatus(val entries: Int, val updatedAt: Long, val bytes: Long = 0)

/** Źródło blokady domeny (odpowiedź na „dlaczego zablokowana?”). */
sealed interface BlockSource {
    data class User(val entry: String) : BlockSource
    data class List(val list: FilterList, val entry: String) : BlockSource
    data class Security(val feed: io.github.jack4b.shield.data.feeds.FeedSource, val entry: String) : BlockSource
    data object BrowserDoh : BlockSource
    data class Family(val category: ContentCategory) : BlockSource
}

data class BlockExplanation(
    val domain: String,
    val sources: kotlin.collections.List<BlockSource>,
    /** Twoja reguła „zezwól” (wszędzie), która wygrywa z listami — wpis, który pasuje. */
    val userAllowed: String? = null,
    /** Domena dozwolona w tej aplikacji. */
    val appAllowed: Boolean = false,
    /** Dokładny wpis z `appAllowed` pasujący do tej domeny (może być domeną nadrzędną — do poprawnego cofnięcia). */
    val appAllowedEntry: String? = null,
)

/**
 * Licznik od początku działania blokera (ile zapytań zablokowano łącznie i od kiedy). SharedPreferences — zapis co 30 s
 * z usługi; przy pierwszym użyciu startuje od sumy zapisanych dni (do 7 wstecz), żeby nie zaczynać od zera.
 */
class AdblockLifetime(context: android.content.Context, private val week: () -> kotlin.collections.List<DayReport>) {
    private val prefs = context.applicationContext.getSharedPreferences("adblock_lifetime", android.content.Context.MODE_PRIVATE)
    private val _state = kotlinx.coroutines.flow.MutableStateFlow(read())
    val state: kotlinx.coroutines.flow.StateFlow<Lifetime> = _state

    data class Lifetime(val blocked: Long = 0, val since: java.time.LocalDate? = null)

    private fun read(): Lifetime {
        val since = prefs.getLong("since_epoch_day", -1)
        return Lifetime(prefs.getLong("blocked", 0), if (since < 0) null else java.time.LocalDate.ofEpochDay(since))
    }

    /** Pierwsze uruchomienie: suma zapisanych dni jako punkt startu. */
    @Synchronized
    fun seedIfNeeded() {
        if (prefs.contains("since_epoch_day")) return
        val days = runCatching(week).getOrDefault(emptyList())
        val first = days.firstOrNull { it.blocked > 0 }?.date ?: java.time.LocalDate.now()
        // Dzisiejszy dzień dolicza usługa na bieżąco — z plików bierzemy tylko dni poprzednie.
        val past = days.filter { it.date.isBefore(java.time.LocalDate.now()) }.sumOf { it.blocked.toLong() }
        prefs.edit().putLong("since_epoch_day", first.toEpochDay()).putLong("blocked", past).apply()
        _state.value = read()
    }

    @Synchronized
    fun add(blocked: Int) {
        if (blocked <= 0) return
        seedIfNeeded()
        prefs.edit().putLong("blocked", prefs.getLong("blocked", 0) + blocked).apply()
        _state.value = read()
    }
}

/**
 * Zaufana sieć Wi-Fi z nazwą (SSID) i odręczną notatką (np. „Dom”, „Praca”, „Hotel”, „Teść”).
 * Kodowana wstecznie kompatybilnie w zbiorze `trusted_wifi_networks`:
 * - stary format: `"Wi-Fi 192.168.1.1"` → `TrustedWifiEntry(id = "Wi-Fi 192.168.1.1", ssid = "", note = "")`
 * - nowy format: `"id|ssid|note"` (np. `"Wi-Fi 192.168.1.1|FunBox-5G|Dom"`).
 */
data class TrustedWifiEntry(
    val id: String,
    val ssid: String = "",
    val note: String = "",
    val raw: String = "",
) {
    fun encode(): String {
        val cId = sanitize(id)
        val cSsid = sanitize(ssid)
        val cNote = sanitize(note)
        val effectiveId = cId.ifEmpty { cSsid.ifEmpty { cNote } }
        return if (cSsid.isEmpty() && cNote.isEmpty()) effectiveId else "$effectiveId|$cSsid|$cNote"
    }

    /** Czytelna etykieta wyświetlana na chipie/liście (np. „Dom · FunBox-5G”, „Teść · Wi-Fi 192.168.0.1”). */
    fun displayLabel(): String {
        val primary = ssid.ifBlank { id }
        return when {
            note.isNotBlank() && primary.isNotBlank() && !note.equals(primary, ignoreCase = true) -> "$note · $primary"
            note.isNotBlank() -> note
            else -> primary
        }
    }

    /** Pomocniczy podpis techniczny (np. `Wi-Fi 192.168.1.1`), jeśli różni się od wyświetlanego SSID. */
    fun technicalSubtitle(): String? {
        if (id.isBlank()) return null
        if (ssid.isNotBlank() && !id.equals(ssid, ignoreCase = true)) return id
        return null
    }

    /** Dopasowuje zarówno po identyfikatorze technicznym (np. `Wi-Fi 192.168.1.1`), jak i po wpisanym SSID. */
    fun matches(networkId: String): Boolean {
        val q = networkId.trim()
        if (q.isEmpty()) return false
        if (id.isNotEmpty() && id.equals(q, ignoreCase = true)) return true
        if (ssid.isNotEmpty() && ssid.equals(q, ignoreCase = true)) return true
        return false
    }

    /** Klucz deduplikacji przy aktualizacji istniejącego wpisu. */
    fun identityKey(): String = id.ifBlank { ssid }.lowercase()

    companion object {
        private fun sanitize(s: String): String =
            s.trim().replace('|', ' ').replace('\n', ' ').replace('\r', ' ').take(64)

        fun decode(raw: String): TrustedWifiEntry? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            if ('|' !in trimmed) {
                return TrustedWifiEntry(id = trimmed, raw = raw)
            }
            val parts = trimmed.split('|', limit = 3)
            val id = parts.getOrElse(0) { "" }.trim()
            val ssid = parts.getOrElse(1) { "" }.trim()
            val note = parts.getOrElse(2) { "" }.trim()
            if (id.isEmpty() && ssid.isEmpty() && note.isEmpty()) return null
            return TrustedWifiEntry(
                id = id.ifEmpty { ssid.ifEmpty { note } },
                ssid = ssid,
                note = note,
                raw = raw,
            )
        }
    }
}

