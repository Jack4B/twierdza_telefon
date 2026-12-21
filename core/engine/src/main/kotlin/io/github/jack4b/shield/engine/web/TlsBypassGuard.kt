package io.github.jack4b.shield.engine.web

/**
 * Wyłącznik awaryjny filtrowania HTTPS: decyduje, kiedy po błędzie TLS po stronie aplikacji
 * przestać odszyfrowywać połączenia (inaczej strona lub aplikacja by nie działała).
 *
 * Rozróżnia dwa przypadki:
 * - **odrzucenie certyfikatu** ([Failure.REJECTED]) — aplikacja wysłała alert TLS „nie ufam temu certyfikatowi”.
 *   Host jest omijany od razu, a po dwóch różnych hostach omijana jest cała aplikacja (na [REJECTED_TTL_MS]);
 * - **zerwane połączenie** ([Failure.DROPPED]) — reset, EOF, zamknięcie w trakcie. To zwykle zmiana sieci,
 *   anulowane wczytywanie albo połączenie „na zapas” przeglądarki, więc potrzebne jest powtórzenie na tym samym hoście,
 *   obejście jest krótkie ([DROPPED_TTL_MS]), a cała aplikacja jest omijana dopiero po [DROPPED_APP_HOSTS] hostach
 *   w ciągu [STRIKE_WINDOW_MS] i tylko wtedy, gdy nigdy nie przeszło przez filtr żadne jej żądanie.
 */
class TlsBypassGuard(private val clock: () -> Long = System::currentTimeMillis) {
    enum class Failure { REJECTED, DROPPED }

    private val lock = Any()
    private val hostUntil = HashMap<String, Long>() // "pkg|host" → do kiedy
    private val appUntil = HashMap<String, Long>() // pkg → do kiedy
    private val rejectedHosts = HashMap<String, MutableSet<String>>() // pkg → hosty z odrzuconym certyfikatem od ostatniego sukcesu
    private val drops = LinkedHashMap<String, Long>() // "pkg|host" → ostatnie zerwanie
    private val trusted = HashSet<String>() // aplikacje, których żądanie przeszło przez filtr (ufają certyfikatowi)

    fun isBypassed(pkg: String?, host: String): Boolean = synchronized(lock) {
        val now = clock()
        alive(appUntil, pkg.orEmpty(), now) || alive(hostUntil, key(pkg, host), now)
    }

    /** Zapisuje błąd; `true` = właśnie dodano nowe obejście (hosta albo aplikacji). */
    fun onFailure(pkg: String?, host: String, failure: Failure): Boolean = synchronized(lock) {
        val now = clock()
        if (hostUntil.size + drops.size + rejectedHosts.size + trusted.size > MAX_ENTRIES) trim(now)
        val key = key(pkg, host)
        val app = pkg?.takeIf { it.isNotBlank() }
        when (failure) {
            Failure.REJECTED -> {
                var added = put(hostUntil, key, now, REJECTED_TTL_MS)
                if (app != null) {
                    val hosts = rejectedHosts.getOrPut(app) { HashSet() }
                    if (hosts.size < 32) hosts += norm(host)
                    if (hosts.size >= REJECTED_APP_HOSTS) added = put(appUntil, app, now, REJECTED_TTL_MS) || added
                }
                added
            }
            Failure.DROPPED -> {
                val previous = drops.put(key, now)
                var added = previous != null && now - previous <= STRIKE_WINDOW_MS && put(hostUntil, key, now, DROPPED_TTL_MS)
                if (app != null && app !in trusted) {
                    val recent = drops.count { (k, at) -> now - at <= STRIKE_WINDOW_MS && k.substringBefore('|') == app }
                    if (recent >= DROPPED_APP_HOSTS) added = put(appUntil, app, now, DROPPED_TTL_MS) || added
                }
                added
            }
        }
    }

    /** Żądanie HTTP przeszło przez TLS z certyfikatem Tarczy — aplikacja mu ufa. */
    fun onSuccess(pkg: String?, host: String): Unit = synchronized(lock) {
        drops.remove(key(pkg, host))
        val app = pkg?.takeIf { it.isNotBlank() } ?: return
        rejectedHosts.remove(app)
        trusted += app
    }

    /** Pojedyncze omijane hosty (bez aplikacji omijanych w całości). */
    fun hosts(): Set<String> = synchronized(lock) {
        val now = clock()
        hostUntil.values.removeIf { it <= now }
        hostUntil.keys.mapTo(LinkedHashSet()) { it.substringAfter('|') }
    }

    /** Pakiety aplikacji omijanych w całości. */
    fun apps(): Set<String> = synchronized(lock) {
        val now = clock()
        appUntil.values.removeIf { it <= now }
        appUntil.keys.toSet()
    }

    fun clear(): Unit = synchronized(lock) {
        hostUntil.clear()
        appUntil.clear()
        rejectedHosts.clear()
        drops.clear()
        trusted.clear()
    }

    private fun trim(now: Long) {
        hostUntil.values.removeIf { it <= now }
        drops.values.removeIf { now - it > STRIKE_WINDOW_MS }
        if (hostUntil.size > MAX_ENTRIES) hostUntil.clear()
        if (drops.size > MAX_ENTRIES) drops.clear()
        if (rejectedHosts.size > MAX_ENTRIES) rejectedHosts.clear()
        if (trusted.size > MAX_ENTRIES) trusted.clear()
    }

    private fun put(map: MutableMap<String, Long>, key: String, now: Long, ttl: Long): Boolean {
        val old = map[key]
        map[key] = maxOf(old ?: 0L, now + ttl)
        return old == null || old <= now
    }

    private fun alive(map: MutableMap<String, Long>, key: String, now: Long): Boolean {
        val until = map[key] ?: return false
        if (until > now) return true
        map.remove(key)
        return false
    }

    private fun key(pkg: String?, host: String) = "${pkg.orEmpty()}|${norm(host)}"
    private fun norm(host: String) = host.trim().lowercase().trimEnd('.')

    companion object {
        const val REJECTED_TTL_MS = 6L * 3600 * 1000
        const val DROPPED_TTL_MS = 10L * 60 * 1000
        const val STRIKE_WINDOW_MS = 60_000L
        const val REJECTED_APP_HOSTS = 2
        const val DROPPED_APP_HOSTS = 4
        private const val MAX_ENTRIES = 1024

        /** Alerty TLS, którymi aplikacja mówi wprost, że nie ufa certyfikatowi (Java: `certificate_unknown`, BoringSSL: `CERTIFICATE_UNKNOWN`). */
        private val REJECTION_ALERTS = listOf("unknown_ca", "certificate_unknown", "bad_certificate", "unsupported_certificate", "certificate_revoked", "certificate_expired")

        fun classify(detail: String): Failure {
            val d = detail.lowercase()
            return if (REJECTION_ALERTS.any { it in d }) Failure.REJECTED else Failure.DROPPED
        }
    }
}
