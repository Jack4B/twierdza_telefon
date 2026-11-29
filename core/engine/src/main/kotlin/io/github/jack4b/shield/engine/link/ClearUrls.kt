package io.github.jack4b.shield.engine.link

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Reguły ClearURLs (github.com/ClearURLs/Rules, LGPL-3.0) — ~200 dostawców (Amazon, Google, Facebook,
 * AliExpress, Allegro…): które parametry zapytania to śledzenie i jak rozpakować przekierowania.
 * Używamy `rules` (parametry, bez rozróżniania wielkości liter), `exceptions` i `redirections`;
 * pomijamy `rawRules` (wycinanie fragmentów ścieżki) i `referralMarketing` (kody polecające — jak domyślnie ClearURLs).
 */
class ClearUrls(private val providers: List<Provider>) {

    class Provider(
        val name: String,
        val pattern: Regex,
        val params: List<Regex>,
        val exceptions: List<Regex>,
        val redirections: List<Regex>,
    )

    val size: Int get() = providers.size

    private fun applicable(url: String): List<Provider> =
        providers.filter { p -> p.pattern.containsMatchIn(url) && p.exceptions.none { it.containsMatchIn(url) } }

    /** Czy parametr [name] jest śledzący dla adresu [url] wg reguł dostawców. */
    fun isTrackingParam(url: String, name: String, matched: List<Provider> = applicable(url)): Boolean =
        matched.any { p -> p.params.any { it.matches(name) } }

    /** Nazwy parametrów do usunięcia z [names] dla [url]. */
    fun trackingParams(url: String, names: List<String>): Set<String> {
        val matched = applicable(url)
        if (matched.isEmpty()) return emptySet()
        return names.filter { isTrackingParam(url, it, matched) }.toSet()
    }

    /** Cel przekierowania (pierwsza grupa reguły `redirections`), już zdekodowany; null, gdy brak. */
    fun redirectTarget(url: String): String? {
        for (p in applicable(url)) {
            for (r in p.redirections) {
                val target = r.find(url)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: continue
                return runCatching { java.net.URLDecoder.decode(target, "UTF-8") }.getOrDefault(target)
            }
        }
        return null
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): ClearUrls {
            val root = json.parseToJsonElement(text).jsonObject["providers"]?.jsonObject ?: return ClearUrls(emptyList())
            fun JsonObject.strings(key: String) = this[key]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
            fun regex(p: String) = runCatching { Regex(p, RegexOption.IGNORE_CASE) }.getOrNull()
            val out = root.mapNotNull { (name, el) ->
                val p = el.jsonObject
                // Złe (niezgodne z java.util.regex) reguły pomijamy zamiast psuć całą listę.
                val pattern = p["urlPattern"]?.jsonPrimitive?.contentOrNull?.let(::regex) ?: return@mapNotNull null
                Provider(
                    name = name,
                    pattern = pattern,
                    params = p.strings("rules").mapNotNull(::regex),
                    exceptions = p.strings("exceptions").mapNotNull(::regex),
                    redirections = p.strings("redirections").mapNotNull(::regex),
                )
            }
            return ClearUrls(out)
        }

        /** Reguły dołączone do silnika; null, gdy brak zasobu. */
        val DEFAULT: ClearUrls? by lazy {
            ClearUrls::class.java.getResourceAsStream("/io/github/jack4b/shield/engine/clearurls.json")
                ?.bufferedReader()?.use { parse(it.readText()) }
        }
    }
}
