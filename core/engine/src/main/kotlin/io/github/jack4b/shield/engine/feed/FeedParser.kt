package io.github.jack4b.shield.engine.feed

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** Formaty obsługiwanych feedów. */
enum class FeedFormat {
    /** Jeden URL w linii, `#` = komentarz (OpenPhish, listy tekstowe). */
    PLAIN_URLS,

    /** Jedna domena w linii (CERT Polska — Lista ostrzeżeń). */
    PLAIN_DOMAINS,

    /** Plik hosts: `0.0.0.0 domena` (KADhosts); dopuszczalne też gołe domeny i komentarze `#` na końcu linii. */
    HOSTS,

    /** CSV URLhaus: linie `#` to komentarze, URL w jednym z pól w cudzysłowie. */
    URLHAUS_CSV,

    /** JSON z API URLhaus (`/v1/urls/recent/`): `{"urls":[{"url":"…"}, …]}`. */
    URLHAUS_JSON,

    /** JSON z API ThreatFox (`get_iocs`): `{"data":[{"ioc":"…","ioc_type":"url|domain|ip:port", …}]}`. */
    THREATFOX_JSON,

    /** Lista numerów PhoneBlock — parsowana przez [PhoneBlockParser], nie daje wpisów domen. */
    PHONEBLOCK_JSON,

    /** Skróty plików MalwareBazaar — parsowane przez [HashFeedParser], nie dają wpisów domen. */
    MALWAREBAZAAR_JSON,
}

object FeedParser {

    private val QUOTED_URL = Regex("\"(https?://[^\"]+)\"")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Zwraca wpisy indeksu (bez duplikatów). Wpisy niepoprawne są pomijane. */
    fun parse(format: FeedFormat, text: String): List<FeedEntry> = when (format) {
        FeedFormat.URLHAUS_JSON -> objects(text, "urls")
            .mapNotNull { it.string("url") }
            .mapNotNull { FeedEntries.fromUrl(it) }
            .distinct()
            .toList()

        FeedFormat.PHONEBLOCK_JSON, FeedFormat.MALWAREBAZAAR_JSON -> emptyList()

        FeedFormat.THREATFOX_JSON -> objects(text, "data")
            .mapNotNull(::threatFoxEntry)
            .distinct()
            .toList()

        else -> text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                when (format) {
                    FeedFormat.PLAIN_URLS ->
                        line.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                            ?.let { FeedEntries.fromUrl(it) }
                    FeedFormat.PLAIN_DOMAINS -> FeedEntries.fromDomain(line)
                    FeedFormat.HOSTS -> hostsDomain(line)?.let { FeedEntries.fromDomain(it) }
                    FeedFormat.URLHAUS_CSV -> (QUOTED_URL.find(line)?.groupValues?.get(1) ?: line.split(',').firstOrNull { it.startsWith("http") })
                        ?.let { FeedEntries.fromUrl(it) }
                    FeedFormat.URLHAUS_JSON, FeedFormat.THREATFOX_JSON -> null
                }
            }
            .distinct()
            .toList()
    }

    private val HOSTS_SINKS = setOf("0.0.0.0", "127.0.0.1", "::", "::1", "::0")
    private val HOSTS_SKIP = setOf("localhost", "localhost.localdomain", "local", "broadcasthost", "0.0.0.0", "ip6-localhost", "ip6-loopback")

    /** Domena z linii pliku hosts (`0.0.0.0 zly.pl # komentarz`) albo gołej domeny. */
    private fun hostsDomain(line: String): String? {
        val parts = line.substringBefore('#').trim().split(WHITESPACE).filter { it.isNotEmpty() }
        val domain = when {
            parts.isEmpty() -> return null
            parts.size >= 2 && parts[0] in HOSTS_SINKS -> parts[1]
            parts.size == 1 -> parts[0]
            else -> return null
        }
        return domain.takeUnless { it.lowercase() in HOSTS_SKIP }
    }

    private val WHITESPACE = Regex("\\s+")

    /**
     * ThreatFox: URL → jak zwykle; domena → cały host; `ip:port` → cały adres IP.
     * Strony przejęte (`is_compromised`), czyli prawdziwe serwisy, które ktoś zhakował, blokujemy tylko
     * na poziomie konkretnego adresu — nigdy całej domeny.
     */
    private fun threatFoxEntry(o: JsonObject): FeedEntry? {
        val ioc = o.string("ioc") ?: return null
        val compromised = (o["is_compromised"] as? JsonPrimitive)?.booleanOrNull == true
        return when (o.string("ioc_type")) {
            "url" -> FeedEntries.fromUrl(ioc)?.let { entry ->
                if (compromised && entry.path == null) {
                    val path = io.github.jack4b.shield.engine.link.ParsedUrl.parse(ioc)?.path?.trimEnd('/')
                    if (path.isNullOrEmpty()) null else entry.copy(path = path.lowercase())
                } else {
                    entry
                }
            }
            "domain" -> if (compromised) null else FeedEntries.fromDomain(ioc)
            "ip:port" -> FeedEntries.fromDomain(ioc.substringBeforeLast(':'))
            else -> null // hashe plików nas nie dotyczą
        }
    }

    private fun objects(text: String, arrayKey: String): Sequence<JsonObject> {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return emptySequence()
        val array = root[arrayKey] as? JsonArray ?: return emptySequence()
        return array.asSequence().mapNotNull { runCatching { it.jsonObject }.getOrNull() }
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    /** Zachowane dla zgodności testów: `\/` → `/`, `\uXXXX` → znak. */
    internal fun unescapeJson(value: String): String =
        runCatching { (json.parseToJsonElement("\"$value\"") as JsonPrimitive).content }.getOrDefault(value)
}
