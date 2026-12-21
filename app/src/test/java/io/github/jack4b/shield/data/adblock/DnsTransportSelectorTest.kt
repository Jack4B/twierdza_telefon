package io.github.jack4b.shield.data.adblock

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsTransportSelectorTest {
    private var now = 0L
    private var encryptedUp = true
    private var dohCalls = 0
    private var plainCalls = 0
    private val links = mutableListOf<DnsLink>()
    private val encrypted = byteArrayOf(1)
    private val plain = byteArrayOf(2)
    private val query = byteArrayOf(9)

    private val selector = DnsTransportSelector(
        dot = { _, _ -> encrypted.takeIf { encryptedUp } },
        doh = { _, _ -> dohCalls++; encrypted.takeIf { encryptedUp } },
        plain = { plainCalls++; plain },
        onLink = { links += it },
        clock = { now },
    )

    private fun ask(strict: Boolean = false, doh: String? = "https://dns.quad9.net/dns-query", dot: String? = null) =
        selector.forward(query, dot, doh, strict)

    @Test
    fun `dzialajacy serwer - tylko szyfrowane zapytania, bez zmiany stanu`() {
        assertArrayEquals(encrypted, ask())
        assertArrayEquals(encrypted, ask(doh = null, dot = "dns.quad9.net"))
        assertEquals(0, plainCalls)
        assertTrue(links.isEmpty())
    }

    @Test
    fun `awaria - zwykly DNS na 30 s, stan widoczny, potem powrot`() {
        encryptedUp = false
        assertArrayEquals(plain, ask())
        now += 10_000
        assertArrayEquals(plain, ask())
        assertEquals(1, dohCalls) // przez 30 s nie odpytujemy niedziałającego serwera
        assertEquals(listOf(DnsLink.PLAIN_FALLBACK), links)
        encryptedUp = true
        now += DnsTransportSelector.FALLBACK_MS
        assertArrayEquals(encrypted, ask())
        assertEquals(listOf(DnsLink.PLAIN_FALLBACK, DnsLink.AS_CONFIGURED), links)
    }

    @Test
    fun `tylko szyfrowany - nigdy nie wysyla zwyklego DNS i szybko ponawia`() {
        encryptedUp = false
        assertNull(ask(strict = true))
        now += 500
        assertNull(ask(strict = true))
        assertEquals(1, dohCalls)
        now += DnsTransportSelector.STRICT_RETRY_MS
        encryptedUp = true
        assertArrayEquals(encrypted, ask(strict = true))
        assertEquals(0, plainCalls)
        assertEquals(listOf(DnsLink.ENCRYPTED_DOWN, DnsLink.AS_CONFIGURED), links)
    }

    @Test
    fun `wybrany DNS bez szyfrowania nie jest awaria, a zmiana sieci ponawia od razu`() {
        assertArrayEquals(plain, ask(doh = null, strict = true))
        assertTrue(links.isEmpty())
        encryptedUp = false
        ask()
        encryptedUp = true
        selector.reset()
        assertArrayEquals(encrypted, ask())
        assertEquals(DnsLink.AS_CONFIGURED, links.last())
    }
}
