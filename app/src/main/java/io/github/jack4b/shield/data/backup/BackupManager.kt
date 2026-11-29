package io.github.jack4b.shield.data.backup

import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.messages.MessageRuleType
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.services.ExternalService
import org.json.JSONArray
import org.json.JSONObject

/** Podgląd kopii przed przywróceniem. */
data class BackupPreview(
    val createdAt: Long,
    val appVersion: String,
    val callRules: Int,
    val messageRules: Int,
    val settings: Int,
    val adblockSettings: Int,
    internal val json: JSONObject,
    /** Liczba kluczy API w kopii (tylko w kopii zaszyfrowanej hasłem). */
    val apiKeys: Int = 0,
    val encrypted: Boolean = false,
)

data class RestoreResult(val rulesAdded: Int, val rulesExisting: Int, val keysRestored: Int = 0)

/**
 * Kopia zapasowa Tarczy do pliku (JSON): reguły połączeń i wiadomości, wszystkie ustawienia,
 * bloker reklam (listy, własne domeny, aplikacje, harmonogram, tryb rodzinny).
 * Bez hasła: zwykły JSON BEZ kluczy API. Z hasłem: cała kopia zaszyfrowana ([BackupCrypto]) i z kluczami API.
 * Nigdy: historia i pobrane bazy (pobiorą się ponownie).
 */
class BackupManager(
    private val settings: SettingsRepository,
    private val adblock: AdblockRepository,
    private val calls: CallShieldRepository,
    private val messages: MessageShieldRepository,
    private val appVersion: String,
    private val keys: ApiKeyStore? = null,
    private val iterations: Int = BackupCrypto.ITERATIONS,
) {
    /** [password] = null → kopia jawna bez kluczy API; z hasłem → zaszyfrowana, z kluczami. */
    suspend fun export(password: CharArray? = null, now: Long = System.currentTimeMillis()): String {
        val plain = exportJson(now, includeKeys = password != null)
        return if (password == null) plain.toString(2) else BackupCrypto.encrypt(plain.toString(), password, iterations)
    }

    private suspend fun exportJson(now: Long, includeKeys: Boolean): JSONObject {
        val callRules = JSONArray()
        calls.currentRules().forEach { r -> callRules.put(JSONObject().put("list", r.list.name).put("kind", r.kind.name).put("value", r.value)) }
        val messageRules = JSONArray()
        val rs = messages.ruleSet()
        rs.keywords.forEach { messageRules.put(JSONObject().put("type", MessageRuleType.KEYWORD.name).put("value", it)) }
        rs.trustedSenders.forEach { messageRules.put(JSONObject().put("type", MessageRuleType.TRUSTED_SENDER.name).put("value", it)) }
        return JSONObject()
            .put("format", FORMAT)
            .put("version", 1)
            .put("createdAt", now)
            .put("appVersion", appVersion)
            .put("callRules", callRules)
            .put("messageRules", messageRules)
            .put("settings", settings.exportPrefs())
            .put("adblock", adblock.exportPrefs())
            .also { j ->
                if (includeKeys && keys != null) {
                    val k = JSONObject()
                    ExternalService.entries.forEach { svc -> keys.get(svc)?.let { k.put(svc.id, it) } }
                    if (k.length() > 0) j.put("apiKeys", k)
                }
            }
    }

    /** Rzuca [PasswordRequiredException], gdy kopia jest zaszyfrowana, a hasła brak; [WrongPasswordException] przy złym haśle. */
    fun preview(text: String, password: CharArray? = null): BackupPreview {
        val encrypted = BackupCrypto.isEncrypted(text)
        if (encrypted && password == null) throw PasswordRequiredException()
        val plain = if (encrypted) BackupCrypto.decrypt(text, password!!) else text
        val json = runCatching { JSONObject(plain) }.getOrElse { throw IllegalArgumentException(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.bk_not_backup)) }
        require(json.optString("format") == FORMAT) { io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.bk_not_backup) }
        require(json.optInt("version") in 1..1) { io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.bk_newer) }
        return BackupPreview(
            createdAt = json.optLong("createdAt"),
            appVersion = json.optString("appVersion"),
            callRules = json.optJSONArray("callRules")?.length() ?: 0,
            messageRules = json.optJSONArray("messageRules")?.length() ?: 0,
            settings = json.optJSONObject("settings")?.length() ?: 0,
            adblockSettings = json.optJSONObject("adblock")?.length() ?: 0,
            json = json,
            apiKeys = json.optJSONObject("apiKeys")?.length() ?: 0,
            encrypted = encrypted,
        )
    }

    /** Ustawienia są zastępowane, reguły dopisywane (bez duplikatów). */
    suspend fun restore(p: BackupPreview): RestoreResult {
        val j = p.json
        j.optJSONObject("settings")?.let { settings.importPrefs(it) }
        j.optJSONObject("adblock")?.let { adblock.importPrefs(it) }
        var added = 0
        var existing = 0
        j.optJSONArray("callRules")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val list = runCatching { RuleList.valueOf(o.getString("list")) }.getOrNull() ?: continue
                val kind = runCatching { RuleKind.valueOf(o.getString("kind")) }.getOrNull() ?: continue
                if (calls.addRule(list, kind, o.getString("value")) != null) added++ else existing++
            }
        }
        j.optJSONArray("messageRules")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val type = runCatching { MessageRuleType.valueOf(o.getString("type")) }.getOrNull() ?: continue
                if (messages.addRule(type, o.getString("value")) != null) added++ else existing++
            }
        }
        var restoredKeys = 0
        if (keys != null) {
            j.optJSONObject("apiKeys")?.let { k ->
                k.keys().forEach { id ->
                    val svc = ExternalService.fromId(id) ?: return@forEach
                    val value = k.optString(id).trim()
                    if (value.isNotEmpty()) { keys.put(svc, value); restoredKeys++ }
                }
            }
        }
        return RestoreResult(added, existing, restoredKeys)
    }

    companion object {
        const val FORMAT = "tarcza-backup"
    }
}
