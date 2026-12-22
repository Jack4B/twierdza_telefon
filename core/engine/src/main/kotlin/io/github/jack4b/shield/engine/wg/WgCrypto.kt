package io.github.jack4b.shield.engine.wg

import org.bouncycastle.crypto.digests.Blake2sDigest
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.math.ec.rfc7748.X25519
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Prymitywy kryptograficzne WireGuarda. Same szyfry pochodzą z bibliotek (systemowy ChaCha20-Poly1305,
 * BouncyCastle dla X25519 i BLAKE2s); tutaj są tylko złożenia opisane w specyfikacji protokołu.
 */
internal object WgCrypto {
    const val KEY = 32
    const val TAG = 16

    fun newPrivateKey(random: SecureRandom): ByteArray = ByteArray(KEY).also(random::nextBytes)

    fun publicKey(private: ByteArray): ByteArray = ByteArray(KEY).also { X25519.scalarMultBase(private, 0, it, 0) }

    /** Null, gdy wynik jest zerowy (punkt małego rzędu) — takiego klucza nie wolno użyć. */
    fun dh(private: ByteArray, public: ByteArray): ByteArray? {
        val out = ByteArray(KEY)
        return if (X25519.calculateAgreement(private, 0, public, 0, out, 0)) out else null
    }

    fun hash(vararg parts: ByteArray): ByteArray {
        val d = Blake2sDigest(256)
        parts.forEach { d.update(it, 0, it.size) }
        return ByteArray(32).also { d.doFinal(it, 0) }
    }

    /** MAC z protokołu: BLAKE2s z kluczem, wynik 16 bajtów. */
    fun mac(key: ByteArray, data: ByteArray, length: Int): ByteArray {
        val d = Blake2sDigest(key, 16, null, null)
        d.update(data, 0, length)
        return ByteArray(16).also { d.doFinal(it, 0) }
    }

    fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray {
        val h = HMac(Blake2sDigest(256))
        h.init(KeyParameter(key))
        parts.forEach { h.update(it, 0, it.size) }
        return ByteArray(32).also { h.doFinal(it, 0) }
    }

    /** HKDF z protokołu: [n] kolejnych kluczy po 32 bajty. */
    fun kdf(n: Int, key: ByteArray, input: ByteArray): List<ByteArray> {
        val prk = hmac(key, input)
        val out = ArrayList<ByteArray>(n)
        var prev = ByteArray(0)
        for (i in 1..n) {
            prev = hmac(prk, prev, byteArrayOf(i.toByte()))
            out += prev
        }
        return out
    }

    fun seal(key: ByteArray, counter: Long, plain: ByteArray, aad: ByteArray): ByteArray {
        val out = ByteArray(plain.size + TAG)
        Aead(key).seal(counter, plain, 0, plain.size, out, 0, aad)
        return out
    }

    fun open(key: ByteArray, counter: Long, data: ByteArray, off: Int, len: Int, aad: ByteArray): ByteArray? =
        Aead(key).open(counter, data, off, len, aad)

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = java.security.MessageDigest.isEqual(a, b)

    /** XChaCha20-Poly1305 (tylko odszyfrowanie) — używany wyłącznie dla „ciasteczka” przeciążonego serwera. */
    fun openX(key: ByteArray, nonce24: ByteArray, data: ByteArray, aad: ByteArray): ByteArray? {
        val iv = ByteArray(12)
        nonce24.copyInto(iv, 4, 16, 24)
        return bcOpen(hchacha20(key, nonce24), iv, data, 0, data.size, aad)
    }

    fun hchacha20(key: ByteArray, nonce: ByteArray): ByteArray {
        val s = IntArray(16)
        s[0] = 0x61707865; s[1] = 0x3320646e; s[2] = 0x79622d32; s[3] = 0x6b206574
        for (i in 0 until 8) s[4 + i] = le32(key, i * 4)
        for (i in 0 until 4) s[12 + i] = le32(nonce, i * 4)
        repeat(10) {
            quarter(s, 0, 4, 8, 12); quarter(s, 1, 5, 9, 13); quarter(s, 2, 6, 10, 14); quarter(s, 3, 7, 11, 15)
            quarter(s, 0, 5, 10, 15); quarter(s, 1, 6, 11, 12); quarter(s, 2, 7, 8, 13); quarter(s, 3, 4, 9, 14)
        }
        val out = ByteArray(32)
        for (i in 0 until 4) {
            putLe32(out, i * 4, s[i])
            putLe32(out, 16 + i * 4, s[12 + i])
        }
        return out
    }

    private fun quarter(s: IntArray, a: Int, b: Int, c: Int, d: Int) {
        s[a] += s[b]; s[d] = (s[d] xor s[a]).rotateLeft(16)
        s[c] += s[d]; s[b] = (s[b] xor s[c]).rotateLeft(12)
        s[a] += s[b]; s[d] = (s[d] xor s[a]).rotateLeft(8)
        s[c] += s[d]; s[b] = (s[b] xor s[c]).rotateLeft(7)
    }

    fun le32(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)

    fun putLe32(b: ByteArray, o: Int, v: Int) {
        for (i in 0 until 4) b[o + i] = (v ushr (8 * i)).toByte()
    }

    fun le64(b: ByteArray, o: Int): Long = (le32(b, o).toLong() and 0xFFFF_FFFFL) or (le32(b, o + 4).toLong() shl 32)

    fun putLe64(b: ByteArray, o: Int, v: Long) {
        for (i in 0 until 8) b[o + i] = (v ushr (8 * i)).toByte()
    }

    private fun bcOpen(key: ByteArray, iv: ByteArray, data: ByteArray, off: Int, len: Int, aad: ByteArray): ByteArray? {
        if (len < TAG) return null
        val c = ChaCha20Poly1305()
        c.init(false, AEADParameters(KeyParameter(key), TAG * 8, iv, aad))
        val out = ByteArray(len - TAG)
        return try {
            val n = c.processBytes(data, off, len, out, 0)
            c.doFinal(out, n)
            out
        } catch (_: Exception) {
            null
        }
    }

    /** ChaCha20-Poly1305 z licznikiem jako nonce (4 bajty zer + licznik LE). Bezpieczny dla wielu wątków. */
    class Aead(key: ByteArray) {
        private val raw = key.copyOf()
        private val spec = SecretKeySpec(raw, "ChaCha20")

        fun seal(counter: Long, input: ByteArray, off: Int, len: Int, out: ByteArray, outOff: Int, aad: ByteArray = EMPTY) {
            val iv = nonce(counter)
            val system = ciphers.get()
            if (system != null) {
                system.init(Cipher.ENCRYPT_MODE, spec, IvParameterSpec(iv))
                if (aad.isNotEmpty()) system.updateAAD(aad)
                system.doFinal(input, off, len, out, outOff)
            } else {
                val c = ChaCha20Poly1305()
                c.init(true, AEADParameters(KeyParameter(raw), TAG * 8, iv, aad))
                val n = c.processBytes(input, off, len, out, outOff)
                c.doFinal(out, outOff + n)
            }
        }

        fun open(counter: Long, data: ByteArray, off: Int, len: Int, aad: ByteArray = EMPTY): ByteArray? {
            if (len < TAG) return null
            val iv = nonce(counter)
            val system = ciphers.get() ?: return bcOpen(raw, iv, data, off, len, aad)
            try {
                system.init(Cipher.DECRYPT_MODE, spec, IvParameterSpec(iv))
            } catch (_: GeneralSecurityException) {
                // Java 17 nie pozwala użyć dwa razy tego samego licznika, nawet przy odczycie, więc podrobiony pakiet
                // zablokowałby prawdziwy z tym samym numerem. O powtórkach decyduje [ReplayWindow], nie szyfr.
                return bcOpen(raw, iv, data, off, len, aad)
            }
            return try {
                if (aad.isNotEmpty()) system.updateAAD(aad)
                system.doFinal(data, off, len)
            } catch (_: GeneralSecurityException) {
                null
            }
        }

        private fun nonce(counter: Long) = ByteArray(12).also { putLe64(it, 4, counter) }
    }

    private val EMPTY = ByteArray(0)

    /** Pierwsza nazwa działa w Javie, druga na Androidzie (Conscrypt). Podmieniane tylko w testach. */
    @Volatile internal var cipherNames = listOf("ChaCha20-Poly1305", "ChaCha20/Poly1305/NoPadding")

    /** Szyfr z systemu (Conscrypt na Androidzie jest kilkanaście razy szybszy niż BouncyCastle w Javie); nazwa zależy od wersji. */
    private val ciphers = object : ThreadLocal<Cipher?>() {
        override fun initialValue(): Cipher? =
            cipherNames.firstNotNullOfOrNull { name ->
                runCatching {
                    // Sprawdzenie na sucho: część wersji zna nazwę, ale odrzuca parametry.
                    Cipher.getInstance(name).also {
                        it.init(Cipher.ENCRYPT_MODE, SecretKeySpec(ByteArray(KEY), "ChaCha20"), IvParameterSpec(ByteArray(12)))
                        check(it.doFinal(ByteArray(1)).size == 1 + TAG)
                    }
                }.getOrNull()
            }
    }
}
