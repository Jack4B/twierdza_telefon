package io.github.jack4b.shield.data.services

import java.io.IOException

/** Kategorie zgłoszenia — nazwy zgodne z API PhoneBlock (`Rating`). */
enum class SpamCategory(val apiName: String, val label: String) {
    FRAUD("G_FRAUD", "Oszustwo / wyłudzenie"),
    ADVERTISING("E_ADVERTISING", "Reklama, telemarketing"),
    PING("C_PING", "Głuchy telefon / wangiri"),
    POLL("D_POLL", "Ankieta"),
    GAMBLE("F_GAMBLE", "Hazard"),
    OTHER("B_MISSED", "Inny niechciany"),
}

sealed interface ReportResult {
    data object Sent : ReportResult
    data object MissingKey : ReportResult
    data object InvalidKey : ReportResult
    data class Failure(val message: String) : ReportResult
}

/**
 * Zgłoszenie numeru do PhoneBlock (`POST /phoneblock/api/rate`, klucz w nagłówku Authorization).
 * Wysyłany jest tylko zgłaszany numer i kategoria — wyłącznie po świadomym tapnięciu użytkownika.
 * Z kodu źródłowego haumacher/phoneblock: `RateServlet` + `RateRequest {phone, rating, comment}`.
 */
class PhoneBlockReporter(
    private val transport: suspend (url: String, headers: Map<String, String>, body: String) -> HttpResponse = { url, headers, body ->
        Http.request(url, method = "POST", headers = headers, body = body)
    },
) {
    suspend fun report(apiKey: String?, number: String, category: SpamCategory): ReportResult {
        val key = apiKey?.trim()?.takeIf { it.isNotEmpty() } ?: return ReportResult.MissingKey
        val response = try {
            transport(
                URL,
                mapOf("Authorization" to "Bearer $key", "Content-Type" to "application/json", "Accept" to "application/json"),
                body(number, category),
            )
        } catch (e: IOException) {
            return ReportResult.Failure(e.message ?: "Brak połączenia")
        }
        return when (response.code) {
            in 200..299 -> ReportResult.Sent
            401, 403 -> ReportResult.InvalidKey
            else -> ReportResult.Failure("PhoneBlock odpowiedział: HTTP ${response.code}")
        }
    }

    companion object {
        const val URL = "https://phoneblock.net/phoneblock/api/rate"

        /** Numer w formacie międzynarodowym (+48…) — serwer nie musi zgadywać kraju. */
        fun body(number: String, category: SpamCategory): String {
            val phone = number.filter { it.isDigit() || it == '+' }
            return """{"phone":"$phone","rating":"${category.apiName}","comment":""}"""
        }
    }
}
