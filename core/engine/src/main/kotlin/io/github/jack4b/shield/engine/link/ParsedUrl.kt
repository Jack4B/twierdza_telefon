package io.github.jack4b.shield.engine.link

import java.net.IDN

/**
 * Tolerancyjnie sparsowany URL.
 *
 * Własny parser zamiast [java.net.URI], bo URI odrzuca lub "gubi" hosty z nie-ASCII znakami,
 * a właśnie takie hosty (homografy) są dla nas najciekawsze.
 */
data class ParsedUrl(
    val scheme: String,
    val userInfo: String?,
    /** Host w postaci, w jakiej przyszedł (małe litery, może zawierać Unicode lub punycode). */
    val rawHost: String,
    val port: Int?,
    val path: String,
    val query: String?,
    val fragment: String?,
) {
    /** Host w ASCII (punycode). `null`, jeśli host nie jest poprawną nazwą IDN. */
    val asciiHost: String? = runCatching { IDN.toASCII(rawHost, IDN.ALLOW_UNASSIGNED).lowercase() }.getOrNull()

    /** Host w postaci Unicode — to widzi człowiek. */
    val unicodeHost: String = runCatching { IDN.toUnicode(asciiHost ?: rawHost, IDN.ALLOW_UNASSIGNED) }
        .getOrDefault(rawHost)
        .lowercase()

    /** Najlepszy klucz hosta do porównań z listami (ASCII, jeśli się da). */
    val hostKey: String get() = asciiHost ?: rawHost

    val isHttps: Boolean get() = scheme == "https"

    fun toUrlString(
        query: String? = this.query,
        includeUserInfo: Boolean = true,
    ): String = buildString {
        append(scheme).append("://")
        if (includeUserInfo && userInfo != null) append(userInfo).append('@')
        append(rawHost)
        if (port != null) append(':').append(port)
        append(path)
        if (!query.isNullOrEmpty()) append('?').append(query)
        if (fragment != null) append('#').append(fragment)
    }

    companion object {
        private val SCHEME = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):")

        /**
         * Parsuje tekst jako URL. Tekst bez schematu (np. `allegro.pl/oferta`) traktowany jest jako `https://`.
         * Zwraca `null`, jeśli nie da się wyłuskać hosta.
         */
        fun parse(input: String): ParsedUrl? {
            val text = input.trim().trim('<', '>', '"', '\'')
            if (text.isEmpty() || text.any { it.isWhitespace() }) return null

            val schemeMatch = SCHEME.find(text)
            val scheme: String
            val rest: String
            if (schemeMatch != null && text.startsWith(schemeMatch.value + "//")) {
                scheme = schemeMatch.groupValues[1].lowercase()
                rest = text.substring(schemeMatch.value.length + 2)
            } else if (schemeMatch != null && schemeMatch.groupValues[1].lowercase() in OPAQUE_SCHEMES) {
                // javascript:, data: itp. — bez hosta, ale chcemy je rozpoznać.
                return ParsedUrl(
                    scheme = schemeMatch.groupValues[1].lowercase(),
                    userInfo = null,
                    rawHost = "",
                    port = null,
                    path = text.substring(schemeMatch.value.length),
                    query = null,
                    fragment = null,
                )
            } else {
                scheme = "https"
                rest = text.removePrefix("//")
            }

            val authorityEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
            val authority = rest.substring(0, authorityEnd)
            var tail = rest.substring(authorityEnd)

            val at = authority.lastIndexOf('@')
            val userInfo = if (at >= 0) authority.substring(0, at) else null
            val hostPort = if (at >= 0) authority.substring(at + 1) else authority

            val host: String
            val port: Int?
            if (hostPort.startsWith("[")) {
                val close = hostPort.indexOf(']')
                if (close < 0) return null
                host = hostPort.substring(0, close + 1)
                port = hostPort.substring(close + 1).removePrefix(":").toIntOrNull()
            } else {
                val colon = hostPort.lastIndexOf(':')
                if (colon >= 0) {
                    host = hostPort.substring(0, colon)
                    val portText = hostPort.substring(colon + 1)
                    port = if (portText.isEmpty()) null else portText.toIntOrNull() ?: return null
                } else {
                    host = hostPort
                    port = null
                }
            }
            val cleanHost = host.trimEnd('.').lowercase()
            if (cleanHost.isEmpty() || cleanHost.startsWith('.') || ".." in cleanHost) return null
            // Bez schematu wymagamy kropki, żeby "hasło" nie zostało uznane za host.
            if (schemeMatch == null && '.' !in cleanHost) return null

            var fragment: String? = null
            val hash = tail.indexOf('#')
            if (hash >= 0) {
                fragment = tail.substring(hash + 1)
                tail = tail.substring(0, hash)
            }
            var query: String? = null
            val q = tail.indexOf('?')
            if (q >= 0) {
                query = tail.substring(q + 1)
                tail = tail.substring(0, q)
            }

            return ParsedUrl(
                scheme = scheme,
                userInfo = userInfo?.takeIf { it.isNotEmpty() },
                rawHost = cleanHost,
                port = port,
                path = tail.ifEmpty { "/" },
                query = query,
                fragment = fragment,
            )
        }

        internal val OPAQUE_SCHEMES = setOf("javascript", "data", "vbscript", "file", "intent", "content")
    }
}
