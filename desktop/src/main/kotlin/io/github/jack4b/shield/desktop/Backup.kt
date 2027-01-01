package io.github.jack4b.shield.desktop

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPasswordException : Exception("Złe hasło albo uszkodzony plik")
class PasswordRequiredException : Exception("Kopia jest zaszyfrowana — podaj hasło")

/**
 * Szyfrowanie kopii — bajt w bajt jak `BackupCrypto` w aplikacji na Androida (PBKDF2-HMAC-SHA256 310 000 iteracji,
 * AES-256-GCM, nagłówek jako AAD), więc kopia z telefonu otwiera się na Windowsie i odwrotnie.
 */
object Crypto {
    const val FORMAT = "tarcza-backup-encrypted"
    private const val AAD = "$FORMAT/1"

    /** Rozpoznaje kopię zaszyfrowaną także wtedy, gdy plik ma śmieci na początku (BOM, spacje) — po treści. */
    fun isEncrypted(text: String) = clean(text).let { t ->
        runCatching { JSONObject(t).optString("format") == FORMAT }.getOrDefault(false) || "\"$FORMAT\"" in t
    }

    /** Tekst kopii bez znacznika BOM i białych znaków na brzegach (Notatnik zapisuje UTF-8 z BOM). */
    fun clean(text: String) = text.trimStart('\uFEFF', '\uFFFE').trim()

    /** Odczyt pliku kopii: UTF-8 (z BOM i bez), UTF-16 LE/BE z BOM. */
    fun readFile(f: File): String {
        val b = f.readBytes()
        val text = when {
            b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte() -> String(b, 2, b.size - 2, Charsets.UTF_16LE)
            b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte() -> String(b, 2, b.size - 2, Charsets.UTF_16BE)
            b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte() -> String(b, 3, b.size - 3, Charsets.UTF_8)
            else -> String(b, Charsets.UTF_8)
        }
        return clean(text)
    }

    fun encrypt(plain: String, password: CharArray, iterations: Int = 310_000): String {
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, iv))
        c.updateAAD(AAD.toByteArray())
        val data = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return JSONObject().put("format", FORMAT).put("version", 1).put("kdf", "PBKDF2WithHmacSHA256")
            .put("iterations", iterations).put("cipher", "AES-256-GCM")
            .put("salt", b64(salt)).put("iv", b64(iv)).put("data", b64(data)).toString(2)
    }

    fun decrypt(text: String, password: CharArray): String {
        val j = JSONObject(clean(text))
        val iterations = j.getInt("iterations")
        require(j.optInt("version") == 1 && iterations in 10_000..10_000_000) { "Nieobsługiwana albo uszkodzona kopia" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(password, unb64(j.getString("salt")), iterations), GCMParameterSpec(128, unb64(j.getString("iv"))))
        c.updateAAD(AAD.toByteArray())
        return try {
            c.doFinal(unb64(j.getString("data"))).toString(Charsets.UTF_8)
        } catch (_: AEADBadTagException) {
            throw WrongPasswordException()
        }
    }

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
    private fun unb64(s: String) = Base64.getDecoder().decode(s)
}

/**
 * Dane Tarczy na Windowsie = dokument w formacie kopii z telefonu (`tarcza-backup` v1), zapisany w profilu użytkownika
 * (`%APPDATA%\Tarcza\tarcza.json`). Reguły domen i słowa kluczowe są w tych samych polach co w telefonie, więc kopia
 * przechodzi w obie strony. Klucze API są w tym pliku jawnie (chroni je konto Windows); do kopii trafiają tylko
 * przy zapisie z hasłem — jak w telefonie.
 */
/**
 * Szyfrowanie kluczy API na dysku — odpowiednik Android Keystore w telefonie. Na Windows: DPAPI konta użytkownika
 * (`CryptProtectData`) — plik skopiowany na inny komputer albo czytany z innego konta nie odda kluczy. Poza Windows
 * (testy) — bez zmian.
 */
interface SecretProtector {
    fun protect(plain: ByteArray): ByteArray?
    fun unprotect(data: ByteArray): ByteArray?

    object Dpapi : SecretProtector {
        private val entropy = "Tarcza/api-keys/1".toByteArray()
        private val available = System.getProperty("os.name").orEmpty().startsWith("Windows", true)
        override fun protect(plain: ByteArray) = if (!available) null else runCatching { com.sun.jna.platform.win32.Crypt32Util.cryptProtectData(plain, entropy, 0, "Tarcza", null) }.getOrNull()
        override fun unprotect(data: ByteArray) = if (!available) null else runCatching { com.sun.jna.platform.win32.Crypt32Util.cryptUnprotectData(data, entropy, 0, null) }.getOrNull()
    }
}

class Store(private val file: File = defaultFile(), private val secrets: SecretProtector = SecretProtector.Dpapi) {
    var doc: JSONObject = load()
        private set

    /** Dokument pochodzi z kopii telefonu — wtedy zawiera pełne ustawienia i można je odesłać z powrotem. */
    val fromPhone: Boolean get() = doc.optJSONObject(META)?.optBoolean("fromPhone") == true

    private fun load(): JSONObject {
        val j = runCatching { JSONObject(file.readText()) }.getOrNull()?.takeIf { it.optString("format") == FORMAT } ?: return empty()
        // Klucze API zaszyfrowane DPAPI → do pamięci (jawnie tylko w pamięci, jak w telefonie po odszyfrowaniu z Keystore).
        j.optString(PROTECTED_KEYS).takeIf { it.isNotEmpty() }?.let { b64 ->
            j.remove(PROTECTED_KEYS)
            secrets.unprotect(java.util.Base64.getDecoder().decode(b64))?.let { j.put("apiKeys", JSONObject(String(it, Charsets.UTF_8))) }
        }
        return j
    }

    private fun empty() = JSONObject().put("format", FORMAT).put("version", 1)
        .put("callRules", JSONArray()).put("messageRules", JSONArray())

    fun save() {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        val out = JSONObject(doc.toString())
        // Na dysk klucze API tylko zaszyfrowane (DPAPI); gdy szyfrowanie niedostępne (poza Windows) — jak dotąd.
        out.optJSONObject("apiKeys")?.takeIf { it.length() > 0 }?.let { keys ->
            secrets.protect(keys.toString().toByteArray(Charsets.UTF_8))?.let { enc ->
                out.remove("apiKeys")
                out.put(PROTECTED_KEYS, java.util.Base64.getEncoder().encodeToString(enc))
            }
        }
        tmp.writeText(out.toString(2))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    // ---------- Reguły domen (ustawienia telefonu: link_trusted_domains / link_blocked_domains) ----------
    fun domains(trusted: Boolean): Set<String> = stringSet(if (trusted) TRUSTED else BLOCKED)

    fun setDomain(domain: String, trusted: Boolean) {
        setStringSet(if (trusted) TRUSTED else BLOCKED, domains(trusted) + domain)
        setStringSet(if (trusted) BLOCKED else TRUSTED, domains(!trusted) - domain)
        save()
    }

    fun removeDomain(domain: String) {
        setStringSet(TRUSTED, domains(true) - domain)
        setStringSet(BLOCKED, domains(false) - domain)
        save()
    }

    private fun stringSet(key: String): Set<String> = ss("settings", key) ?: emptySet()

    private fun setStringSet(key: String, value: Set<String>) = setSs("settings", key, value, persist = false)

    // ---------- Ustawienia w formacie PrefsJson telefonu: {"klucz": {"t": typ, "v": wartość}} ----------
    private fun entry(section: String, key: String): JSONObject? = doc.optJSONObject(section)?.optJSONObject(key)

    private fun put(section: String, key: String, type: String, value: Any, persist: Boolean = true) {
        val sec = doc.optJSONObject(section) ?: JSONObject().also { doc.put(section, it) }
        sec.put(key, JSONObject().put("t", type).put("v", value))
        if (persist) save()
    }

    fun ss(section: String, key: String): Set<String>? =
        entry(section, key)?.optJSONArray("v")?.let { v -> (0 until v.length()).map { v.getString(it) }.toSet() }
    fun setSs(section: String, key: String, value: Set<String>, persist: Boolean = true) = put(section, key, "ss", JSONArray(value.sorted()), persist)
    fun str(section: String, key: String): String? = entry(section, key)?.optString("v")?.takeIf { it.isNotEmpty() }
    fun setStr(section: String, key: String, value: String) = put(section, key, "s", value)
    fun bool(section: String, key: String): Boolean? = entry(section, key)?.takeIf { it.has("v") }?.optBoolean("v")
    fun setBool(section: String, key: String, value: Boolean) = put(section, key, "b", value)
    fun long(section: String, key: String): Long? = entry(section, key)?.takeIf { it.has("v") }?.optLong("v")
    fun setLong(section: String, key: String, value: Long) = put(section, key, "l", value)

    // ---------- Reguły wiadomości (messageRules: KEYWORD / TRUSTED_SENDER) ----------
    fun messageRules(type: String): List<String> {
        val arr = doc.optJSONArray("messageRules") ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }.filter { it.optString("type") == type }.map { it.optString("value") }
    }

    fun addMessageRule(type: String, value: String) {
        if (value.isBlank() || value in messageRules(type)) return
        (doc.optJSONArray("messageRules") ?: JSONArray().also { doc.put("messageRules", it) })
            .put(JSONObject().put("type", type).put("value", value.trim()))
        save()
    }

    fun removeMessageRule(type: String, value: String) {
        val arr = doc.optJSONArray("messageRules") ?: return
        val kept = JSONArray()
        (0 until arr.length()).map { arr.getJSONObject(it) }.filterNot { it.optString("type") == type && it.optString("value") == value }.forEach { kept.put(it) }
        doc.put("messageRules", kept)
        save()
    }

    // ---------- Klucze API (identyfikatory jak w telefonie: virustotal, kaspersky_opentip, koodous) ----------
    fun apiKey(id: String): String? = doc.optJSONObject("apiKeys")?.optString(id)?.takeIf { it.isNotBlank() }

    fun setApiKey(id: String, value: String) {
        val keys = doc.optJSONObject("apiKeys") ?: JSONObject().also { doc.put("apiKeys", it) }
        if (value.isBlank()) keys.remove(id) else keys.put(id, value.trim())
        save()
    }

    // ---------- Kopia zapasowa ----------
    data class Summary(val callRules: Int, val messageRules: Int, val settings: Int, val apiKeys: Int)

    fun summary(d: JSONObject = doc) = Summary(
        d.optJSONArray("callRules")?.length() ?: 0, d.optJSONArray("messageRules")?.length() ?: 0,
        d.optJSONObject("settings")?.length() ?: 0, d.optJSONObject("apiKeys")?.length() ?: 0,
    )

    /** Wczytuje kopię z telefonu (jawną albo szyfrowaną) i zastępuje nią dane na tym komputerze. */
    fun importBackup(text: String, password: CharArray?): Summary {
        val plain = if (Crypto.isEncrypted(text)) Crypto.decrypt(text, password ?: throw PasswordRequiredException()) else Crypto.clean(text)
        val j = runCatching { JSONObject(plain) }.getOrElse { throw IllegalArgumentException("To nie jest plik kopii Tarczy (nie da się odczytać JSON)") }
        require(j.optString("format") == FORMAT) { "To nie jest kopia Tarczy" }
        require(j.optInt("version") == 1) { "Kopia z nowszej wersji Tarczy" }
        // Klucze zapisane na tym komputerze zostają, gdy kopia ich nie ma (jawna kopia z telefonu nie zawiera kluczy).
        val oldKeys = doc.optJSONObject("apiKeys")
        if (j.optJSONObject("apiKeys") == null && oldKeys != null) j.put("apiKeys", oldKeys)
        // Ustawienia, których telefon nie ma, zostają z tego komputera.
        listOf(Programs.SECTION, "remote").forEach { s -> if (j.optJSONObject(s) == null) doc.optJSONObject(s)?.let { j.put(s, it) } }
        j.put(META, JSONObject().put("fromPhone", true))
        doc = j
        save()
        return summary()
    }

    /**
     * Kopia dla telefonu. Bez hasła — bez kluczy API (jak w telefonie). Gdy na tym komputerze nie wczytano kopii
     * z telefonu, ustawienia (`settings`, `adblock`) są pomijane, żeby przywrócenie nie wyczyściło ustawień telefonu —
     * telefon dopisze wtedy tylko reguły wiadomości i połączeń oraz klucze.
     */
    fun exportBackup(password: CharArray?, appVersion: String): String {
        val out = JSONObject(doc.toString())
        out.remove(META)
        out.put("createdAt", System.currentTimeMillis()).put("appVersion", "windows-$appVersion")
        if (!fromPhone) {
            out.remove("settings")
            out.remove("adblock")
        }
        if (password == null) {
            out.remove("apiKeys")
            return out.toString(2)
        }
        return Crypto.encrypt(out.toString(), password)
    }

    companion object {
        const val FORMAT = "tarcza-backup"
        private const val PROTECTED_KEYS = "_apiKeysDpapi"
        private const val META = "_desktop"
        private const val TRUSTED = "link_trusted_domains"
        private const val BLOCKED = "link_blocked_domains"

        fun defaultFile(): File {
            val appData = System.getenv("APPDATA")
            val dir = if (appData != null) File(appData, "Tarcza") else File(System.getProperty("user.home"), ".tarcza")
            return File(dir, "tarcza.json")
        }
    }
}
