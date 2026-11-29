package io.github.jack4b.shield.data.services

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.security.MessageDigest

sealed interface PhoneBlockCheck {
    /** Numer jest w bazie: liczba głosów (po wygaszaniu), ocena (np. G_FRAUD) i czy jest na białej liście. */
    data class Listed(val votes: Int, val rating: String?, val whitelisted: Boolean) : PhoneBlockCheck
    data object NotListed : PhoneBlockCheck
    data object MissingKey : PhoneBlockCheck
    data object InvalidKey : PhoneBlockCheck
    data class Failure(val message: String) : PhoneBlockCheck
}

/**
 * Anonimowe sprawdzenie numeru w PhoneBlock (k-anonimowość, `GET /phoneblock/api/check-prefix?sha1=`):
 * wysyłane są **tylko pierwsze 4 znaki szesnastkowe** (16 bitów) skrótu SHA-1 numeru w formie `+48…` —
 * serwer zwraca wszystkie numery z tego „kubełka” (tysiące możliwych numerów), a Tarcza sama sprawdza,
 * czy jest wśród nich ten numer. Serwer nie wie, o który numer chodzi. Z kodu źródłowego PhoneBlock
 * (`PrefixCheckServlet`, `PhoneHash`, `PrefixCheckResult`/`PhoneInfo` w api.proto). Tylko na żądanie.
 */
class PhoneBlockLookup(
    private val transport: suspend (url: String, headers: Map<String, String>) -> HttpResponse = { url, headers ->
        Http.request(url, headers = headers)
    },
) {
    suspend fun check(apiKey: String?, number: String): PhoneBlockCheck {
        val key = apiKey?.trim()?.takeIf { it.isNotEmpty() } ?: return PhoneBlockCheck.MissingKey
        if (!number.startsWith("+")) return PhoneBlockCheck.NotListed
        val response = try {
            transport("$URL?sha1=${prefix(number)}", mapOf("Authorization" to "Bearer $key", "Accept" to "application/json"))
        } catch (e: IOException) {
            return PhoneBlockCheck.Failure(e.message ?: io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.err_no_connection))
        }
        return when (response.code) {
            200 -> parse(response.body, number)
            401, 403 -> PhoneBlockCheck.InvalidKey
            else -> PhoneBlockCheck.Failure(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.err_http, response.code))
        }
    }

    companion object {
        const val URL = "https://phoneblock.net/phoneblock/api/check-prefix"
        const val PREFIX_HEX = 4
        private val json = Json { ignoreUnknownKeys = true }

        /** Pierwsze [PREFIX_HEX] znaki SHA-1 numeru w formie międzynarodowej (`+48600123456`). */
        fun prefix(number: String): String =
            MessageDigest.getInstance("SHA-1").digest(number.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }.take(PREFIX_HEX)

        fun parse(body: String, number: String): PhoneBlockCheck = runCatching {
            val numbers = json.parseToJsonElement(body).jsonObject["numbers"]?.jsonArray.orEmpty()
            val mine = numbers.map { it.jsonObject }.firstOrNull { it["phone"]?.jsonPrimitive?.contentOrNull == number }
                ?: return@runCatching PhoneBlockCheck.NotListed
            PhoneBlockCheck.Listed(
                votes = mine["votes"]?.jsonPrimitive?.intOrNull ?: 0,
                rating = mine["rating"]?.jsonPrimitive?.contentOrNull,
                whitelisted = mine["whiteListed"]?.jsonPrimitive?.booleanOrNull == true,
            )
        }.getOrElse { PhoneBlockCheck.Failure(it.message ?: "JSON") }
    }
}
