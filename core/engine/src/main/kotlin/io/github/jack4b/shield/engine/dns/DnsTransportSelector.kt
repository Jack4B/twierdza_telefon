package io.github.jack4b.shield.engine.dns

/** Jak zapytania DNS wychodzą teraz z urządzenia (telefon i Windows). */
enum class DnsLink {
    /** Tak, jak ustawiono. */
    AS_CONFIGURED,

    /** Serwer szyfrowany nie odpowiada — zapytania idą chwilowo bez szyfrowania. */
    PLAIN_FALLBACK,

    /** Serwer szyfrowany nie odpowiada, a użytkownik wybrał „tylko szyfrowany” — nazwy stron nie są tłumaczone. */
    ENCRYPTED_DOWN,
}

/**
 * Wybór drogi zapytania DNS: szyfrowana (DoT / DoH), a przy błędzie zwykłe UDP na [FALLBACK_MS] —
 * albo, gdy [forward] dostaje `strict`, nigdy bez szyfrowania (szybkie ponowienie po [STRICT_RETRY_MS]).
 * Każda zmiana drogi trafia do [onLink], żeby aplikacja mogła ją pokazać.
 */
class DnsTransportSelector(
    private val dot: (host: String, payload: ByteArray) -> ByteArray?,
    private val doh: (url: String, payload: ByteArray) -> ByteArray?,
    private val plain: (payload: ByteArray) -> ByteArray?,
    private val onLink: (DnsLink) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Volatile private var failedAt = NEVER
    @Volatile private var link = DnsLink.AS_CONFIGURED

    fun forward(payload: ByteArray, dotHost: String?, dohUrl: String?, strict: Boolean): ByteArray? {
        if (dotHost == null && dohUrl == null) return plain(payload)
        val pause = if (strict) STRICT_RETRY_MS else FALLBACK_MS
        if (failedAt == NEVER || clock() - failedAt >= pause) {
            val answer = dotHost?.let { dot(it, payload) } ?: dohUrl?.let { doh(it, payload) }
            if (answer != null) {
                failedAt = NEVER
                publish(DnsLink.AS_CONFIGURED)
                return answer
            }
            failedAt = clock()
        }
        publish(if (strict) DnsLink.ENCRYPTED_DOWN else DnsLink.PLAIN_FALLBACK)
        return if (strict) null else plain(payload)
    }

    /** Zmiana sieci lub ustawień: od razu spróbuj znowu serwera szyfrowanego. */
    fun reset() {
        failedAt = NEVER
        publish(DnsLink.AS_CONFIGURED)
    }

    private fun publish(next: DnsLink) {
        if (link == next) return
        link = next
        onLink(next)
    }

    companion object {
        const val FALLBACK_MS = 30_000L
        const val STRICT_RETRY_MS = 2_000L
        private const val NEVER = Long.MIN_VALUE
    }
}
