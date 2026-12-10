package io.github.jack4b.shield.engine.dns

/**
 * Listy filtrów w formatach używanych przez Pi-hole/AdGuard/uBlock — tylko to, co ma sens na poziomie DNS:
 * - hosts: `0.0.0.0 domena`, `127.0.0.1 domena`,
 * - gołe domeny i `*.domena`,
 * - dnsmasq: `address=/domena/`, `address=/domena/0.0.0.0`, `local=/domena/`, `server=/domena/` (bez serwera = blokada),
 * - AdGuard/ABP: `||domena^` (blokada), `@@||domena^` (wyjątek), z modyfikatorami
 *   obejmującymi całą domenę ($important, $all, $document, $third-party…).
 * Reguły kosmetyczne (`##`), ze ścieżką, wyrażenia regularne i `$domain=` są pomijane (liczone).
 */
object FilterListParser {
    /**
     * [cosmetic] — reguły ukrywające elementy stron (`##`), [pathRules] — reguły dla konkretnych plików / adresów / wyrażeń
     * (`||strona.pl/plik.js`, `/sciezka/`, `$domain=`). Obie grupy działają tylko we wtyczce przeglądarki (uBlock Origin),
     * nie w blokerze DNS — liczone osobno, żeby wyjaśnić użytkownikowi, czemu lista „nie ma domen”.
     */
    data class Result(val blocked: List<String>, val allowed: List<String>, val skipped: Int, val cosmetic: Int = 0, val pathRules: Int = 0)

    private val DOMAIN = Regex("^[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?(\\.[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?)+$")
    private val SINKS = setOf("0.0.0.0", "127.0.0.1", "::", "::1", "::0")
    private val SKIP_HOSTS = setOf("localhost", "localhost.localdomain", "local", "broadcasthost", "0.0.0.0", "ip6-localhost", "ip6-loopback")
    // Wyłącznie modyfikatory obejmujące CAŁĄ domenę niezależnie od kontekstu. Reguły $third-party, $first-party
    // i $popup zależą od kontekstu strony w przeglądarce — na poziomie DNS powodowały fałszywe blokady całych serwisów!
    private val WHOLE_DOMAIN_MODIFIERS = setOf("important", "all", "document", "doc")
    private val WS = Regex("\\s+")
    private val DNSMASQ = Regex("^(address|local|server)=/")
    /** Komentarz na końcu wiersza hosts: „0.0.0.0 x.pl # opis” — tylko po odstępie (bez niego `#` to reguła kosmetyczna). */
    private val INLINE_COMMENT = Regex("\\s+#.*$")

    fun parse(text: String): Result = parseLines(text.lineSequence())

    /** Strumieniowe parsowanie linii (oszczędza pamięć przy listach 10–20 MB, np. NRD/DGA). */
    fun parseLines(lines: Sequence<String>): Result {
        val blocked = ArrayList<String>()
        val allowed = ArrayList<String>()
        var skipped = 0
        var cosmetic = 0
        var pathRules = 0
        lines.forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line[0] == '!' || line[0] == '#' || line[0] == '[') return@forEach
            when {
                DNSMASQ.containsMatchIn(line) -> dnsmasq(line).let { if (it.isEmpty()) skipped++ else blocked.addAll(it) }
                line.startsWith("@@") -> if (line.startsWith("@@||")) abpDomain(line.substring(4))?.let(allowed::add) ?: skipped++ else skipped++
                line.startsWith("||") -> abpDomain(line.substring(2))?.let(blocked::add) ?: run { skipped++; pathRules++ }
                "##" in line || "#@#" in line || "#?#" in line || "#$#" in line -> { skipped++; cosmetic++ }
                else -> hostsOrPlain(line)?.let(blocked::add) ?: run {
                    skipped++
                    if ('#' in line.replace(INLINE_COMMENT, "")) cosmetic++
                    else if (line[0] == '/' || line[0] == '|' || line[0] == '*' || '$' in line || '/' in line) pathRules++
                }
            }
        }
        return Result(blocked, allowed, skipped, cosmetic, pathRules)
    }

    /** `example.com^` lub `example.com^$important` → `example.com`; inne formy → null. */
    private fun abpDomain(rule: String): String? {
        val caret = rule.indexOf('^')
        val body = if (caret >= 0) rule.substring(0, caret) else rule.substringBefore('$')
        if (caret >= 0) {
            val rest = rule.substring(caret + 1)
            if (rest.isNotEmpty()) {
                if (!rest.startsWith("$")) return null
                val modifiers = rest.substring(1).split(',').map { it.trim().lowercase() }
                if (!modifiers.all { it in WHOLE_DOMAIN_MODIFIERS }) return null
            }
        } else if ('$' in rule) {
            return null
        }
        return valid(body)
    }

    /** `address=/a.pl/b.pl/0.0.0.0` → [a.pl, b.pl]; `server=/a.pl/1.1.1.1` to przekierowanie, nie blokada → pusto. */
    private fun dnsmasq(line: String): List<String> {
        val parts = line.substringBefore('#').trim().substringAfter("=/").split('/')
        if (parts.size < 2) return emptyList()
        val target = parts.last().trim()
        if (line.startsWith("server=") && target.isNotEmpty()) return emptyList()
        if (line.startsWith("address=") && target.isNotEmpty() && target !in SINKS) return emptyList() // przekierowanie na inny adres
        return parts.dropLast(1).mapNotNull { valid(it) }
    }

    private fun hostsOrPlain(line: String): String? {
        val noComment = line.replace(INLINE_COMMENT, "").trim()
        if ('#' in noComment) return null // np. „strona.pl#.klasa” — literówka w regule kosmetycznej, nie domena
        val parts = noComment.split(WS)
        val candidate = when {
            parts.size >= 2 && parts[0] in SINKS -> parts[1]
            parts.size == 1 -> parts[0].removePrefix("*.")
            else -> return null
        }
        if (candidate.lowercase() in SKIP_HOSTS) return null
        return valid(candidate)
    }

    private fun valid(raw: String): String? {
        val d = raw.trim().trimEnd('.').lowercase().removePrefix("*.")
        return d.takeIf { it.length <= 253 && DOMAIN.matches(it) }
    }
}
