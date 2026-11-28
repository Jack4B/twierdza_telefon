package io.github.jack4b.shield.engine.feed

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** Numer z bazy spamu. `votes == 0` w aktualizacji przyrostowej = usuń z lokalnej listy. */
data class NumberEntry(val number: String, val votes: Int, val rating: String?)

data class NumberFeed(val entries: List<NumberEntry>, val version: Long?)

/**
 * Lista blokad PhoneBlock (`GET /api/blocklist`, JSON):
 * `{"numbers":[{"phone":"+49…","votes":4,"rating":"G_FRAUD"}],"version":123}`.
 */
object PhoneBlockParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(text: String): NumberFeed {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return NumberFeed(emptyList(), null)
        val version = (root["version"] as? JsonPrimitive)?.longOrNull
        val numbers = (root["numbers"] as? JsonArray).orEmpty().mapNotNull { element ->
            val o = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val phone = normalize((o["phone"] as? JsonPrimitive)?.contentOrNull) ?: return@mapNotNull null
            NumberEntry(
                number = phone,
                votes = (o["votes"] as? JsonPrimitive)?.intOrNull ?: 0,
                rating = (o["rating"] as? JsonPrimitive)?.contentOrNull,
            )
        }
        return NumberFeed(numbers.distinctBy { it.number }, version)
    }

    /** Tylko numery międzynarodowe (`+…` lub `00…`) — krajowych bez kontekstu nie da się jednoznacznie przypisać. */
    internal fun normalize(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        val digits = text.filter { it.isDigit() }
        return when {
            text.startsWith("+") && digits.length >= 6 -> "+$digits"
            text.startsWith("00") && digits.length >= 8 -> "+" + digits.drop(2)
            else -> null
        }
    }
}
