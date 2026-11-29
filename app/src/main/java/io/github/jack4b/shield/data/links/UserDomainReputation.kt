package io.github.jack4b.shield.data.links

import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.AppText
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.link.DomainReputation
import io.github.jack4b.shield.engine.link.InMemoryDomainReputation
import io.github.jack4b.shield.engine.link.ReputationHit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Reguły domen użytkownika (Link Shield) — sprawdzane przed bazami. Czytane z DataStore przy każdym
 * sprawdzeniu (DataStore trzyma wartość w pamięci), więc nowa reguła działa od razu, bez restartu.
 * Analiza linków zawsze biegnie poza wątkiem głównym.
 */
class UserDomainReputation(private val settings: SettingsRepository) : DomainReputation {
    @Volatile private var cache: Triple<Set<String>, Set<String>, InMemoryDomainReputation>? = null

    override fun lookup(host: String, path: String): ReputationHit? {
        val s = runBlocking { settings.settings.first() }
        if (s.trustedDomains.isEmpty() && s.blockedDomains.isEmpty()) return null
        val current = cache?.takeIf { it.first == s.trustedDomains && it.second == s.blockedDomains }
            ?: run {
                val label = AppText.get(R.string.ld_source)
                Triple(
                    s.trustedDomains, s.blockedDomains,
                    InMemoryDomainReputation(
                        blocked = s.blockedDomains.associateWith { label },
                        trusted = s.trustedDomains.associateWith { label },
                    ),
                ).also { cache = it }
            }
        return current.third.lookup(host, path)
    }
}
