package io.github.jack4b.shield.engine.dns

import java.net.URLDecoder

/**
 * Adres listy filtrów wpisany przez użytkownika albo z przycisku „Subskrybuj” na stronie z listami.
 *
 * Obsługiwane formy:
 * - zwykły adres `https://…/lista.txt` (spacje w ścieżce → `%20`, np. listy DandelionSprout),
 * - `abp:subscribe?location=<adres>&title=<nazwa>` (Adblock Plus, uBlock Origin, AdGuard; też `abp://subscribe?…`),
 * - `ubo:subscribe?location=…` (ta sama postać dla list tylko pod uBlock Origin, np. na majkiit.github.io),
 * - `https://subscribe.adblockplus.org/?location=…&title=…` (ta sama subskrypcja jako strona WWW).
 *
 * Kopie z CDN (jsDelivr, Statically, `github.com/…/raw/…`) są sprowadzane do `raw.githubusercontent.com` — ta sama
 * lista ma wtedy jeden adres (bez duplikatów, rozpoznanie listy wbudowanej) i jedno źródło aktualizacji.
 */
data class ListSubscription(val url: String, val title: String?) {
    val isHttps: Boolean get() = url.startsWith("https://", ignoreCase = true)

    companion object {
        private val SUBSCRIBE_PAGE = Regex("^https?://subscribe\\.adblockplus\\.org/?\\??", RegexOption.IGNORE_CASE)

        fun parse(input: String): ListSubscription? {
            val raw = input.trim()
            if (raw.isEmpty()) return null
            val query = when {
                raw.startsWith("abp:", ignoreCase = true) || raw.startsWith("ubo:", ignoreCase = true) -> raw.substringAfter('?', "")
                SUBSCRIBE_PAGE.containsMatchIn(raw) -> raw.substringAfter('?', "")
                else -> null
            }
            if (query == null) {
                if (!raw.startsWith("http://", true) && !raw.startsWith("https://", true)) return null
                return ListSubscription(canonical(encodeSpaces(raw)), null)
            }
            val params = query.split('&').mapNotNull { part ->
                val key = part.substringBefore('=', "").lowercase()
                if (key.isEmpty()) null else key to decode(part.substringAfter('='))
            }.toMap()
            val location = params["location"]?.trim()?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                ?: return null
            val title = params["title"]?.trim()?.takeIf { it.isNotEmpty() }?.take(80)
            return ListSubscription(canonical(encodeSpaces(location)), title)
        }

        private fun decode(s: String): String = runCatching { URLDecoder.decode(s, Charsets.UTF_8) }.getOrDefault(s)

        private fun encodeSpaces(url: String) = url.trim().replace(" ", "%20")

        private val MIRRORS = listOf(
            Regex("^https://cdn\\.jsdelivr\\.net/gh/([^/]+)/([^@/]+)@([^/]+)/(.+)$", RegexOption.IGNORE_CASE),
            Regex("^https://cdn\\.statically\\.io/gh/([^/]+)/([^/]+)/([^/]+)/(.+)$", RegexOption.IGNORE_CASE),
            Regex("^https://github\\.com/([^/]+)/([^/]+)/raw/([^/]+)/(.+)$", RegexOption.IGNORE_CASE),
        )

        /** Kopia z CDN → `raw.githubusercontent.com/<użytkownik>/<repo>/<gałąź>/<ścieżka>`; inne adresy bez zmian. */
        fun canonical(url: String): String {
            for (re in MIRRORS) {
                val m = re.find(url) ?: continue
                val (user, repo, branch, path) = m.destructured
                return "https://raw.githubusercontent.com/$user/$repo/$branch/$path"
            }
            return url
        }
    }
}
