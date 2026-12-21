package io.github.jack4b.shield.data.adblock

/** Zestaw dziewięciu zabezpieczeń z ekranu Bloker → Ochrona sieci. */
data class NetworkProtections(
    val securityFeeds: Boolean,
    val freshDomains: Boolean,
    val anomalyGuard: Boolean,
    val hiddenTrackers: Boolean,
    val browserDoh: Boolean,
    val fullFirewall: Boolean,
    val openWifi: Boolean,
    val localNetwork: Boolean,
    val blockNewApps: Boolean,
) {
    private val all get() = listOf(securityFeeds, freshDomains, anomalyGuard, hiddenTrackers, browserDoh, fullFirewall, openWifi, localNetwork, blockNewApps)
    val active: Int get() = all.count { it }
    val total: Int get() = all.size

    /** Czy [next] wyłącza coś, co teraz działa — w trybie rodzinnym wymaga PIN-u. */
    fun isLoosenedBy(next: NetworkProtections): Boolean = all.zip(next.all).any { (now, then) -> now && !then }

    companion object {
        /** Lista „Bardzo świeże domeny” jest zwykłą listą filtrów, więc jej stan wynika z włączonych list. */
        const val FRESH_DOMAINS_LIST = "hagezi_nrd"

        fun of(s: AdblockSettings) = NetworkProtections(
            securityFeeds = s.securityFeeds,
            freshDomains = FRESH_DOMAINS_LIST in s.lists,
            anomalyGuard = s.anomalyGuard,
            hiddenTrackers = s.cnameUncloaking,
            browserDoh = s.blockBrowserDoh,
            fullFirewall = s.fullFirewall,
            openWifi = s.publicWifiGuard,
            localNetwork = s.dnsRebindingGuard,
            blockNewApps = s.blockNewApps,
        )
    }
}

/**
 * Poziom ochrony sieci: jeden wybór zamiast dziewięciu przełączników. Poziom nie jest zapisywany — wynika z ustawień,
 * więc ręczna zmiana jednego przełącznika od razu pokazuje „własny” zestaw i nic się nie rozjeżdża.
 */
enum class ProtectionLevel(val protections: NetworkProtections) {
    /** Tylko to, co praktycznie nie psuje aplikacji. */
    BASIC(
        NetworkProtections(
            securityFeeds = true, freshDomains = false, anomalyGuard = false, hiddenTrackers = false, browserDoh = true,
            fullFirewall = false, openWifi = true, localNetwork = false, blockNewApps = false,
        ),
    ),

    /** Taki sam jak ustawienia domyślne świeżo zainstalowanej Tarczy (pilnuje tego test). */
    RECOMMENDED(
        NetworkProtections(
            securityFeeds = true, freshDomains = false, anomalyGuard = true, hiddenTrackers = true, browserDoh = true,
            fullFirewall = false, openWifi = true, localNetwork = true, blockNewApps = false,
        ),
    ),
    MAXIMUM(
        NetworkProtections(
            securityFeeds = true, freshDomains = true, anomalyGuard = true, hiddenTrackers = true, browserDoh = true,
            fullFirewall = true, openWifi = true, localNetwork = true, blockNewApps = true,
        ),
    ),
    ;

    /** Ustawienia po wyborze poziomu. Czyszczenie stron (HTTPS) wymaga pełnej zapory — poziom jej wtedy nie wyłącza. */
    fun applied(httpsFiltering: Boolean): NetworkProtections =
        if (httpsFiltering) protections.copy(fullFirewall = true) else protections

    companion object {
        /** Poziom pasujący do ustawień albo null („własny” zestaw). */
        fun of(s: AdblockSettings): ProtectionLevel? {
            val now = NetworkProtections.of(s)
            return entries.firstOrNull { it.applied(s.httpsFiltering) == now }
        }
    }
}
