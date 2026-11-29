package io.github.jack4b.shield.engine.link

/** Usuwa parametry śledzące z zapytania URL, zachowując kolejność i kodowanie pozostałych. */
object UrlCleaner {

    data class Result(val query: String?, val removed: List<String>)

    fun cleanQuery(url: ParsedUrl): Result {
        val query = url.query ?: return Result(null, emptyList())
        val registrable = Domains.registrableDomain(url.hostKey)
        val pairs = query.split('&').filter { it.isNotEmpty() }
        // Reguły ClearURLs dla tego adresu (dostawcy dopasowani raz na adres).
        val clear = ClearUrls.DEFAULT?.trackingParams(url.toUrlString(), pairs.map { it.substringBefore('=') }).orEmpty()
        val kept = mutableListOf<String>()
        val removed = mutableListOf<String>()
        for (pair in pairs) {
            val name = pair.substringBefore('=')
            if (name in clear || isTracker(name, registrable)) removed += name else kept += pair
        }
        return Result(kept.joinToString("&").ifEmpty { null }, removed)
    }

    private fun isTracker(name: String, registrableDomain: String): Boolean {
        val lower = name.lowercase()
        val scope = KnownLists.HOST_SCOPED_PARAMS[lower]
        if (scope != null) return registrableDomain in scope
        return KnownLists.TRACKING_PARAMS.any { rule ->
            if (rule.endsWith('*')) lower.startsWith(rule.dropLast(1).lowercase()) else lower == rule.lowercase()
        }
    }
}
