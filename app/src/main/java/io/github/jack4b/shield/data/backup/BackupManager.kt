package io.github.jack4b.shield.data.backup

import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.messages.MessageRuleType
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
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
)

data class RestoreResult(val rulesAdded: Int, val rulesExisting: Int)

/**
 * Kopia zapasowa Tarczy do pliku (JSON): reguły połączeń i wiadomości, wszystkie ustawienia,
 * bloker reklam (listy, własne domeny, aplikacje, harmonogram, tryb rodzinny).
 * BEZ kluczy API (zostają zaszyfrowane na telefonie), historii i pobranych baz (pobiorą się ponownie).
 */
class BackupManager(
    private val settings: SettingsRepository,
    private val adblock: AdblockRepository,
    private val calls: CallShieldRepository,
    private val messages: MessageShieldRepository,
    private val appVersion: String,
) {
    suspend fun export(now: Long = System.currentTimeMillis()): String {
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
            .toString(2)
    }

    fun preview(text: String): BackupPreview {
        val json = runCatching { JSONObject(text) }.getOrElse { throw IllegalArgumentException("To nie jest plik kopii Tarczy") }
        require(json.optString("format") == FORMAT) { "To nie jest plik kopii Tarczy" }
        require(json.optInt("version") in 1..1) { "Kopia z nowszej wersji Tarczy — zaktualizuj aplikację" }
        return BackupPreview(
            createdAt = json.optLong("createdAt"),
            appVersion = json.optString("appVersion"),
            callRules = json.optJSONArray("callRules")?.length() ?: 0,
            messageRules = json.optJSONArray("messageRules")?.length() ?: 0,
            settings = json.optJSONObject("settings")?.length() ?: 0,
            adblockSettings = json.optJSONObject("adblock")?.length() ?: 0,
            json = json,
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
        return RestoreResult(added, existing)
    }

    companion object {
        const val FORMAT = "tarcza-backup"
    }
}
