package io.github.jack4b.shield.engine.dns

/**
 * Zbiór domen z dopasowaniem sufiksów („reklamy.example.pl” trafia na „example.pl”).
 * Przechowuje tylko 64-bitowe skróty FNV-1a w posortowanej tablicy — ~8 B na domenę
 * (400 tys. domen ≈ 3 MB zamiast ~40 MB jako `HashSet<String>`). Kolizje: pomijalne (2^-64).
 */
class DomainSet private constructor(private val hashes: LongArray) {
    val size: Int get() = hashes.size

    /** Czy domena lub któraś z jej domen nadrzędnych (min. 2 etykiety) jest w zbiorze. */
    fun matches(host: String): Boolean = matchedSuffix(host) != null

    /** Najdłuższy pasujący sufiks (do dziennika: „zablokowane przez …”). */
    fun matchedSuffix(host: String): String? {
        if (hashes.isEmpty()) return null
        var h = host.trimEnd('.').lowercase()
        while (true) {
            if (hashes.binarySearch(hash(h)) >= 0) return h
            val dot = h.indexOf('.')
            if (dot < 0) return null
            h = h.substring(dot + 1)
            if ('.' !in h) {
                // Pojedyncza etykieta (TLD) — tylko gdy ktoś jawnie wpisał np. „zip”.
                return if (hashes.binarySearch(hash(h)) >= 0) h else null
            }
        }
    }

    class Builder {
        private var data = LongArray(1024)
        private var n = 0

        fun add(domain: String): Builder {
            if (n == data.size) data = data.copyOf(n * 2)
            data[n++] = hash(domain.trimEnd('.').lowercase())
            return this
        }

        fun addAll(domains: Iterable<String>): Builder = apply { domains.forEach(::add) }

        fun build(): DomainSet {
            val arr = data.copyOf(n)
            arr.sort()
            // Usuń duplikaty.
            var w = 0
            for (i in arr.indices) if (i == 0 || arr[i] != arr[i - 1]) arr[w++] = arr[i]
            return DomainSet(arr.copyOf(w))
        }
    }

    companion object {
        val EMPTY = DomainSet(LongArray(0))

        fun of(vararg domains: String) = Builder().addAll(domains.asList()).build()

        fun hash(s: String): Long {
            var h = -0x340d631b7bdddcdbL // FNV offset basis
            for (c in s) {
                h = h xor c.code.toLong()
                h *= 0x100000001b3L
            }
            return h
        }
    }
}

/** Wynik decyzji filtra DNS. */
enum class DnsVerdict { ALLOW, BLOCK }

data class DnsDecision(val verdict: DnsVerdict, val reason: String, val userAllowed: Boolean = false)

/**
 * Kolejność (pierwsza pasująca wygrywa): własne „zezwól” > własne „blokuj” > wyjątki list (@@) > listy.
 */
class DnsFilter(
    private val blocked: DomainSet = DomainSet.EMPTY,
    private val allowed: DomainSet = DomainSet.EMPTY,
    private val userBlocked: DomainSet = DomainSet.EMPTY,
    private val userAllowed: DomainSet = DomainSet.EMPTY,
) {
    val blockedCount: Int get() = blocked.size

    fun decide(host: String): DnsDecision {
        userAllowed.matchedSuffix(host)?.let { return DnsDecision(DnsVerdict.ALLOW, "Twoja lista dozwolonych ($it)", userAllowed = true) }
        userBlocked.matchedSuffix(host)?.let { return DnsDecision(DnsVerdict.BLOCK, "Twoja lista blokowanych ($it)") }
        allowed.matchedSuffix(host)?.let { return DnsDecision(DnsVerdict.ALLOW, "Wyjątek listy ($it)") }
        blocked.matchedSuffix(host)?.let { return DnsDecision(DnsVerdict.BLOCK, it) }
        return DnsDecision(DnsVerdict.ALLOW, "")
    }
}
