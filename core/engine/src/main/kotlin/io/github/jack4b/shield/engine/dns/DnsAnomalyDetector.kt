package io.github.jack4b.shield.engine.dns

import kotlin.math.ln

/** Ostrzeżenie o anomalii DNS — nagły skok losowych zapytań (DGA / C2 malware) z jednej aplikacji. */
data class DnsAnomalyAlert(
    val packageName: String,
    val appLabel: String,
    val uniqueSuspiciousCount: Int,
    val sampleDomain: String,
    val timestamp: Long,
)

/**
 * 100% offline detektor anomalii DNS (DGA / beacon malware):
 * liczy entropię Shannona etykiet domen w przesuwnym oknie 60 s.
 * Jeśli pojedyncza aplikacja odpyta ≥ 12 różnych wysokonetropijnych (losowych) domen
 * w ciągu minuty, podnosi alarm (z limitem 1 alert na aplikację co 15 minut).
 */
class DnsAnomalyDetector(
    private val windowMs: Long = 60_000L,
    private val threshold: Int = 12,
    private val cooldownMs: Long = 15 * 60_000L,
) {
    private data class Event(val domain: String, val ts: Long)

    private val perApp = HashMap<String, ArrayDeque<Event>>()
    private val lastAlert = HashMap<String, Long>()

    @Synchronized
    fun record(packageName: String, appLabel: String, domain: String, nowMs: Long = System.currentTimeMillis()): DnsAnomalyAlert? {
        if (packageName.isBlank() || packageName == "?") return null
        if (!isHighEntropyDgaLike(domain)) return null

        val queue = perApp.getOrPut(packageName) { ArrayDeque() }
        val cutoff = nowMs - windowMs
        while (queue.isNotEmpty() && queue.first().ts < cutoff) {
            queue.removeFirst()
        }
        queue.addLast(Event(domain, nowMs))

        val uniqueCount = queue.asSequence().map { it.domain }.distinct().count()
        if (uniqueCount < threshold) return null

        val prev = lastAlert[packageName] ?: 0L
        if (nowMs - prev < cooldownMs) return null
        lastAlert[packageName] = nowMs
        return DnsAnomalyAlert(
            packageName = packageName,
            appLabel = appLabel,
            uniqueSuspiciousCount = uniqueCount,
            sampleDomain = domain,
            timestamp = nowMs,
        )
    }

    @Synchronized
    fun clear() {
        perApp.clear()
        lastAlert.clear()
    }

    companion object {
        /** Czy domena wygląda jak losowa nazwa DGA (długa etykieta rejestrowalna o wysokiej entropii + cyfry/brak samogłosek). */
        fun isHighEntropyDgaLike(domain: String): Boolean {
            val clean = domain.trim().trimEnd('.').lowercase()
            val parts = clean.split('.')
            if (parts.size < 2) return false
            // Pomijamy typowe CDN / reverse DNS / znane infrastrukturalne sufiksy
            if (clean.endsWith(".in-addr.arpa") || clean.endsWith(".ip6.arpa") || clean.endsWith(".local")) return false
            val sld = parts[parts.size - 2]
            if (sld.length < 13) return false
            // Wykluczamy normalne nazwy z myślnikami typu "very-long-readable-blog-post"
            if (sld.count { it == '-' } >= 3) return false
            val entropy = shannonEntropy(sld)
            val digits = sld.count { it.isDigit() }
            val vowels = sld.count { it in "aeiouy" }
            val vowelRatio = vowels.toDouble() / sld.length
            return entropy >= 3.55 && (digits >= 3 || vowelRatio < 0.18)
        }

        fun shannonEntropy(s: String): Double {
            if (s.isEmpty()) return 0.0
            val counts = IntArray(128)
            var len = 0
            for (c in s) {
                val code = c.code
                if (code < 128) {
                    counts[code]++
                    len++
                }
            }
            if (len == 0) return 0.0
            var h = 0.0
            val invLen = 1.0 / len
            for (cnt in counts) {
                if (cnt > 0) {
                    val p = cnt * invLen
                    h -= p * (ln(p) / LN2)
                }
            }
            return h
        }

        private val LN2 = ln(2.0)
    }
}
