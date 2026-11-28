package io.github.jack4b.shield.engine.link

/** Wynik sprawdzenia domeny w lokalnych listach. */
sealed interface ReputationHit {
    /** Nazwa źródła, np. "OpenPhish", "URLhaus", "Twoja reguła". */
    val source: String

    data class Blocked(override val source: String) : ReputationHit
    data class Trusted(override val source: String) : ReputationHit
}

/**
 * Źródło reputacji domen — lokalne (offline). Implementacje: reguły użytkownika,
 * zaimportowane feedy (OpenPhish, URLhaus, StevenBlack hosts) w Room.
 */
fun interface DomainReputation {
    /** [host] w postaci ASCII (punycode), małe litery. */
    fun lookup(host: String): ReputationHit?

    companion object {
        val NONE = DomainReputation { null }
    }
}

/** Prosta implementacja w pamięci — dopasowuje host i wszystkie jego domeny nadrzędne. */
class InMemoryDomainReputation(
    blocked: Map<String, String> = emptyMap(),
    trusted: Map<String, String> = emptyMap(),
) : DomainReputation {
    private val blocked = blocked.mapKeys { it.key.lowercase() }
    private val trusted = trusted.mapKeys { it.key.lowercase() }

    override fun lookup(host: String): ReputationHit? {
        for (candidate in candidates(host.lowercase())) {
            trusted[candidate]?.let { return ReputationHit.Trusted(it) }
            blocked[candidate]?.let { return ReputationHit.Blocked(it) }
        }
        return null
    }

    private fun candidates(host: String): Sequence<String> =
        generateSequence(host) { h -> h.substringAfter('.', "").takeIf { '.' in it } }
}

/** Łączy kilka źródeł; zaufanie użytkownika wygrywa z blokadą z feedu tylko, jeśli jest pierwsze na liście. */
class CompositeDomainReputation(private val sources: List<DomainReputation>) : DomainReputation {
    override fun lookup(host: String): ReputationHit? = sources.firstNotNullOfOrNull { it.lookup(host) }
}
