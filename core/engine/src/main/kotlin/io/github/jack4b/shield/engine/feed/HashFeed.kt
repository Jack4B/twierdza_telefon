package io.github.jack4b.shield.engine.feed

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** Skrót SHA-256 złośliwego pliku (małe litery, 64 znaki) + nazwa rodziny, jeśli znana. */
data class HashEntry(val sha256: String, val family: String?)

/**
 * Bazy skrótów złośliwych plików (jak sygnatury .hsb ClamAV w Hypatii):
 * - MalwareBazaar (`get_file_type` / `get_recent`): `{"data":[{"sha256_hash":"…","signature":"SpyNote"}]}`
 * - ThreatFox (`get_iocs`): wskaźniki `ioc_type = sha256_hash`, rodzina w `malware_printable`.
 */
object HashFeedParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val SHA256 = Regex("^[0-9a-f]{64}$")

    fun malwareBazaar(text: String): List<HashEntry> = objects(text).mapNotNull { o ->
        entry(o.string("sha256_hash"), o.string("signature"))
    }.distinctBy { it.sha256 }.toList()

    fun threatFox(text: String): List<HashEntry> = objects(text)
        .filter { it.string("ioc_type") == "sha256_hash" }
        .mapNotNull { o -> entry(o.string("ioc"), o.string("malware_printable")) }
        .distinctBy { it.sha256 }
        .toList()

    private fun entry(hash: String?, family: String?): HashEntry? {
        val h = hash?.trim()?.lowercase()?.takeIf { SHA256.matches(it) } ?: return null
        return HashEntry(h, family?.takeIf { it.isNotBlank() && it != "null" && !it.startsWith("Unknown", ignoreCase = true) })
    }

    private fun objects(text: String): Sequence<JsonObject> {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return emptySequence()
        val data = root["data"] as? JsonArray ?: return emptySequence()
        return data.asSequence().mapNotNull { runCatching { it.jsonObject }.getOrNull() }
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
