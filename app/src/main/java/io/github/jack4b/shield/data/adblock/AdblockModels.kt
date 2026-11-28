package io.github.jack4b.shield.data.adblock

/** Listy filtrów reklam/trackerów (pobierane przez telefon, nie dołączone do APK — licencje NC/SA). */
enum class AdblockList(
    val id: String,
    val displayName: String,
    val description: String,
    val url: String,
    val license: String,
    val defaultOn: Boolean,
) {
    MAJKIIT_ADS(
        "majkiit_ads", "Polskie Filtry — reklamy",
        "Serwery reklamowe i śledzące na polskich stronach i w aplikacjach (MajkiIT, Pi-hole, ok. 42 tys.).",
        "https://raw.githubusercontent.com/MajkiIT/polish-ads-filter/master/polish-pihole-filters/adservers.txt",
        "CC BY-NC-SA 4.0", true,
    ),
    MAJKIIT_SCAM(
        "majkiit_scam", "Polskie Filtry — oszustwa",
        "Fałszywe serwisy informacyjne i inne przekręty (MajkiIT).",
        "https://raw.githubusercontent.com/MajkiIT/polish-ads-filter/master/polish-pihole-filters/hostfile.txt",
        "CC BY-NC-SA 4.0", true,
    ),
    MAJKIIT_ABP(
        "majkiit_abp", "Polskie Filtry — reguły domenowe",
        "Domenowe reguły z głównej listy Polskich Filtrów (reguły kosmetyczne są pomijane — nie działają przez DNS).",
        "https://raw.githubusercontent.com/MajkiIT/polish-ads-filter/master/polish-adblock-filters/adblock.txt",
        "CC BY-NC-SA 4.0", true,
    ),
    HAGEZI_LIGHT(
        "hagezi_light", "HaGeZi Light",
        "Reklamy, trackery, telemetria — wersja z najmniejszym ryzykiem zepsucia aplikacji (ok. 80 tys.).",
        "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/light-onlydomains.txt",
        "GPL-3.0", true,
    ),
    HAGEZI_PRO(
        "hagezi_pro", "HaGeZi Pro",
        "Mocniejsza (ok. 240 tys.). Lepsza skuteczność, czasem trzeba odblokować domenę.",
        "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/pro-onlydomains.txt",
        "GPL-3.0", false,
    ),
    ADGUARD_DNS(
        "adguard_dns", "AdGuard DNS filter",
        "Lista używana przez AdGuard DNS — reklamy i trackery z całego świata.",
        "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt",
        "GPL-3.0", false,
    ),
    ;

    companion object {
        val defaults: Set<AdblockList> = entries.filter { it.defaultOn }.toSet()
        fun fromId(id: String) = entries.firstOrNull { it.id == id }
    }
}

/** Serwer DNS, do którego Tarcza przekazuje dozwolone zapytania. */
enum class DnsUpstream(val label: String, val description: String, val servers: List<String>) {
    SYSTEM("Sieć (operator / Wi-Fi)", "Ten sam DNS co bez Tarczy", emptyList()),
    QUAD9("Quad9", "Szwajcaria, dodatkowo blokuje malware", listOf("9.9.9.9", "149.112.112.112")),
    CLOUDFLARE("Cloudflare", "Szybki, bez filtrowania", listOf("1.1.1.1", "1.0.0.1")),
    ADGUARD("AdGuard DNS (bez filtrowania)", "Cypr, bez filtrowania", listOf("94.140.14.140", "94.140.14.141")),
    GOOGLE("Google", "Bez filtrowania", listOf("8.8.8.8", "8.8.4.4")),
}

data class AdblockSettings(
    val enabled: Boolean = false,
    /** Do kiedy filtrowanie jest wstrzymane (ms od epoki); 0 = nie jest. */
    val pausedUntil: Long = 0,
    /** Aplikacje, których ruch omija VPN (bank, Android Auto, gry). */
    val excludedApps: Set<String> = emptySet(),
    val userBlocked: Set<String> = emptySet(),
    val userAllowed: Set<String> = emptySet(),
    val lists: Set<AdblockList> = AdblockList.defaults,
    /** Blokuj też domeny z baz bezpieczeństwa Tarczy (CERT, KAD, HaGeZi TIF…) — dla wszystkich aplikacji. */
    val securityFeeds: Boolean = true,
    val upstream: DnsUpstream = DnsUpstream.SYSTEM,
    /** Odpowiedź dla zablokowanych: NXDOMAIN zamiast 0.0.0.0. */
    val nxdomain: Boolean = false,
    /** Dziennik zapytań (tylko w pamięci, ostatnie 300). */
    val logEnabled: Boolean = false,
) {
    fun isPaused(now: Long = System.currentTimeMillis()) = pausedUntil > now
}

data class ListStatus(val entries: Int, val updatedAt: Long)
