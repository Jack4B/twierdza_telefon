package io.github.jack4b.shield.data.backup

import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class PasswordRequiredException : IllegalArgumentException(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.bk_password_required))
class WrongPasswordException : IllegalArgumentException(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.bk_wrong_password))

/**
 * Szyfrowanie kopii hasłem: PBKDF2-HMAC-SHA256 (losowa sól 16 B) → klucz AES-256, AES-GCM (losowy IV 12 B,
 * znacznik 128 bit — wykrywa złe hasło i każdą zmianę pliku). Nagłówek (format, parametry) jest danymi
 * uwierzytelnionymi (AAD). Hasło nie jest nigdzie zapisywane — bez niego kopii nie da się odczytać.
 */
object BackupCrypto {
    const val FORMAT = "tarcza-backup-encrypted"
    const val ITERATIONS = 310_000
    private const val AAD = "$FORMAT/1"

    fun isEncrypted(text: String): Boolean =
        runCatching { JSONObject(text).optString("format") == FORMAT }.getOrDefault(false)

    fun encrypt(plain: String, password: CharArray, iterations: Int = ITERATIONS, random: SecureRandom = SecureRandom()): String {
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, iv))
        cipher.updateAAD(AAD.toByteArray())
        val data = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return JSONObject()
            .put("format", FORMAT)
            .put("version", 1)
            .put("kdf", "PBKDF2WithHmacSHA256")
            .put("iterations", iterations)
            .put("cipher", "AES-256-GCM")
            .put("salt", b64(salt))
            .put("iv", b64(iv))
            .put("data", b64(data))
            .toString(2)
    }

    fun decrypt(text: String, password: CharArray): String {
        val j = JSONObject(text)
        require(j.optString("format") == FORMAT) { io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.bk_not_encrypted) }
        require(j.optInt("version") == 1) { io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.bk_newer) }
        val iterations = j.getInt("iterations")
        require(iterations in 10_000..10_000_000) { io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.bk_damaged) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(password, unb64(j.getString("salt")), iterations), GCMParameterSpec(128, unb64(j.getString("iv"))))
        cipher.updateAAD(AAD.toByteArray())
        return try {
            cipher.doFinal(unb64(j.getString("data"))).toString(Charsets.UTF_8)
        } catch (_: AEADBadTagException) {
            throw WrongPasswordException()
        }
    }

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
    private fun unb64(s: String) = Base64.getDecoder().decode(s)
}
