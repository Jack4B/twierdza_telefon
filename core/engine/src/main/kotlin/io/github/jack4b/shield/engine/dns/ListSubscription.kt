package io.github.jack4b.shield.engine.dns

import java.net.URLDecoder

/**
 * Adres listy filtrów wpisany przez użytkownika albo z przycisku „Subskrybuj” na stronie z listami.
 *
 * Obsługiwane formy:
 * - zwykły adres `https://…/lista.txt` (spacje w ścieżce → `%20`, np. listy DandelionSprout),
 * - `abp:subscribe?location=<adres>&title=<nazwa>` (Adblock Plus, uBlock Origin, AdGuard; też `abp://subscribe?…`),
 * - `https://subscribe.adblockplus.org/?location=…&title=…` (ta sama subskrypcja jako strona WWW).
 */
data class ListSubscription(val url: String, val title: String?) {
    val isHttps: Boolean get() = url.startsWith("https://", ignoreCase = true)

    companion object {
        private val SUBSCRIBE_PAGE = Regex("^https?://subscribe\\.adblockplus\\.org/?\\??", RegexOption.IGNORE_CASE)

        fun parse(input: String): ListSubscription? {
            val raw = input.trim()
            if (raw.isEmpty()) return null
            val query = when {
                raw.startsWith("abp:", ignoreCase = true) -> raw.substringAfter('?', "")
                SUBSCRIBE_PAGE.containsMatchIn(raw) -> raw.substringAfter('?', "")
                else -> null
            }
            if (query == null) {
                if (!raw.startsWith("http://", true) && !raw.startsWith("https://", true)) return null
                return ListSubscription(encodeSpaces(raw), null)
            }
            val params = query.split('&').mapNotNull { part ->
                val key = part.substringBefore('=', "").lowercase()
                if (key.isEmpty()) null else key to decode(part.substringAfter('='))
            }.toMap()
            val location = params["location"]?.trim()?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                ?: return null
            val title = params["title"]?.trim()?.takeIf { it.isNotEmpty() }?.take(80)
            return ListSubscription(encodeSpaces(location), title)
        }

        private fun decode(s: String): String = runCatching { URLDecoder.decode(s, Charsets.UTF_8) }.getOrDefault(s)

        private fun encodeSpaces(url: String) = url.trim().replace(" ", "%20")
    }
}
