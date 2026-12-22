package io.github.jack4b.shield.engine.wg

import org.conscrypt.Conscrypt
import java.security.Security
import javax.crypto.Cipher
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Telefon szyfruje przez Conscrypt, komputer przez Javę, a BouncyCastle jest zapasem. Każdy musi czytać pakiety pozostałych.
 * Szyfr jest pamiętany dla wątku, więc każdy wariant działa w nowym wątku.
 */
class WgCipherProvidersTest {
    private val android = "ChaCha20/Poly1305/NoPadding"

    private fun <T : Any> with(names: List<String>, block: () -> T): T {
        val before = WgCrypto.cipherNames
        WgCrypto.cipherNames = names
        var out: Result<T>? = null
        try {
            thread { out = runCatching(block) }.join()
        } finally {
            WgCrypto.cipherNames = before
        }
        return out!!.getOrThrow()
    }

    @Test
    fun `Conscrypt, Java i BouncyCastle daja ten sam wynik`() {
        val provider = Conscrypt.newProvider()
        Security.insertProviderAt(provider, 1)
        try {
            assertEquals(provider.name, Cipher.getInstance(android).provider.name)
            val key = Random(1).nextBytes(32)
            val variants = mapOf("Conscrypt" to listOf(android), "Java" to listOf("ChaCha20-Poly1305"), "BouncyCastle" to emptyList())
            for (size in listOf(0, 16, 1280, 1420)) {
                val plain = Random(size).nextBytes(size + 20)
                val aad = if (size == 16) Random(9).nextBytes(32) else ByteArray(0)
                val sealed = variants.mapValues { (_, names) ->
                    with(names) {
                        val aead = WgCrypto.Aead(key)
                        // Jak w tunelu: ten sam szyfr, kolejne liczniki, zapis w środek większego bufora.
                        repeat(5) { aead.seal(it.toLong(), plain, 4, size, ByteArray(size + 48), 16, aad) }
                        ByteArray(size + 48).also { aead.seal(77, plain, 4, size, it, 16, aad) }
                    }
                }
                sealed.forEach { (name, box) -> assertContentEquals(sealed.getValue("Java"), box, "$name, $size B") }
                variants.forEach { (name, names) ->
                    with(names) {
                        val aead = WgCrypto.Aead(key)
                        val box = sealed.getValue("Java")
                        assertContentEquals(plain.copyOfRange(4, 4 + size), assertNotNull(aead.open(77, box, 16, size + 16, aad), name))
                        assertNull(aead.open(78, box, 16, size + 16, aad), "$name: zły licznik")
                        val bad = box.copyOf().also { it[16 + size] = (it[16 + size] + 1).toByte() }
                        assertNull(aead.open(77, bad, 16, size + 16, aad), "$name: uszkodzony")
                        // Po odrzuconym pakiecie następny dobry nadal przechodzi.
                        assertNotNull(aead.open(77, box, 16, size + 16, aad), name)
                    }
                }
            }
        } finally {
            Security.removeProvider(provider.name)
        }
    }
}
