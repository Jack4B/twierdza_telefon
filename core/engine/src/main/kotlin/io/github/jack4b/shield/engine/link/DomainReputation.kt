package io.github.jack4b.shield.engine.link

/** Wynik sprawdzenia domeny w lokalnych listach. */
sealed interface ReputationHit {
    /** Nazwa źródła, np. "OpenPhish", "URLhaus", "Twoja reguła". */
    val source: String

    data class Blocked(override val source: String) : ReputationHit
    data class Trusted(override val source: String) : ReputationHit
}

/**
 * Źródło reputacji — lokalne (offline). Implementacje: reguły użytkownika,
 * zaimportowane feedy (OpenPhish, URLhaus) — patrz [FeedIndex].
 */
fun interface DomainReputation {
    /**
     * @param host host w postaci ASCII (punycode), małe litery
     * @param path ścieżka URL (np. `/forms/d/abc`) — potrzebna dla hostingów współdzielonych
     */
    fun lookup(host: String, path: String): ReputationHit?

    companion object {
        val NONE = DomainReputation { _, _ -> null }
    }
}

/** Prosta implementacja w pamięci — dopasowuje host i wszystkie jego domeny nadrzędne (bez ścieżek). */
class InMemoryDomainReputation(
    blocked: Map<String, String> = emptyMap(),
    trusted: Map<String, String> = emptyMap(),
) : DomainReputation {
    private val blocked = blocked.mapKeys { it.key.lowercase() }
    private val trusted = trusted.mapKeys { it.key.lowercase() }

    override fun lookup(host: String, path: String): ReputationHit? {
        for (candidate in hostCandidates(host.lowercase())) {
            trusted[candidate]?.let { return ReputationHit.Trusted(it) }
            blocked[candidate]?.let { return ReputationHit.Blocked(it) }
        }
        return null
    }
}

/** Łączy kilka źródeł; pierwsze trafienie wygrywa (kolejność = priorytet). */
class CompositeDomainReputation(private val sources: List<DomainReputation>) : DomainReputation {
    override fun lookup(host: String, path: String): ReputationHit? = sources.firstNotNullOfOrNull { it.lookup(host, path) }
}

/** `a.b.example.com` → `a.b.example.com`, `b.example.com`, `example.com`. */
internal fun hostCandidates(host: String): Sequence<String> =
    generateSequence(host) { h -> h.substringAfter('.', "").takeIf { '.' in it } }
