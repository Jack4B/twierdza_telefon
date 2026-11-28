package io.github.jack4b.shield.engine.dns

/**
 * Listy filtrów w formatach używanych przez Pi-hole/AdGuard/uBlock — tylko to, co ma sens na poziomie DNS:
 * - hosts: `0.0.0.0 domena`, `127.0.0.1 domena`,
 * - gołe domeny i `*.domena`,
 * - AdGuard/ABP: `||domena^` (blokada), `@@||domena^` (wyjątek), z modyfikatorami
 *   obejmującymi całą domenę ($important, $all, $document, $third-party…).
 * Reguły kosmetyczne (`##`), ze ścieżką, wyrażenia regularne i `$domain=` są pomijane (liczone).
 */
object FilterListParser {
    data class Result(val blocked: List<String>, val allowed: List<String>, val skipped: Int)

    private val DOMAIN = Regex("^[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?(\\.[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?)+$")
    private val SINKS = setOf("0.0.0.0", "127.0.0.1", "::", "::1", "::0")
    private val SKIP_HOSTS = setOf("localhost", "localhost.localdomain", "local", "broadcasthost", "0.0.0.0", "ip6-localhost", "ip6-loopback")
    private val WHOLE_DOMAIN_MODIFIERS = setOf("important", "all", "document", "doc", "third-party", "3p", "popup", "~third-party", "first-party", "1p")
    private val WS = Regex("\\s+")

    fun parse(text: String): Result {
        val blocked = ArrayList<String>()
        val allowed = ArrayList<String>()
        var skipped = 0
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line[0] == '!' || line[0] == '#' || line[0] == '[') return@forEach
            when {
                line.startsWith("@@||") -> abpDomain(line.substring(4))?.let(allowed::add) ?: skipped++
                line.startsWith("||") -> abpDomain(line.substring(2))?.let(blocked::add) ?: skipped++
                "##" in line || "#@#" in line || "#?#" in line || "#$#" in line -> skipped++
                else -> hostsOrPlain(line)?.let(blocked::add) ?: skipped++
            }
        }
        return Result(blocked, allowed, skipped)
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

    private fun hostsOrPlain(line: String): String? {
        val parts = line.substringBefore('#').trim().split(WS)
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
