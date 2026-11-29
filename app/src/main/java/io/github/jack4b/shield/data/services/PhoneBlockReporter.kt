package io.github.jack4b.shield.data.services

import java.io.IOException

/** Kategorie zgłoszenia — nazwy zgodne z API PhoneBlock (`Rating`). */
enum class SpamCategory(val apiName: String, @androidx.annotation.StringRes val label: Int) {
    FRAUD("G_FRAUD", io.github.jack4b.shield.R.string.spam_fraud),
    ADVERTISING("E_ADVERTISING", io.github.jack4b.shield.R.string.spam_advertising),
    PING("C_PING", io.github.jack4b.shield.R.string.spam_ping),
    POLL("D_POLL", io.github.jack4b.shield.R.string.spam_poll),
    GAMBLE("F_GAMBLE", io.github.jack4b.shield.R.string.spam_gamble),
    OTHER("B_MISSED", io.github.jack4b.shield.R.string.spam_other),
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
            return ReportResult.Failure(e.message ?: io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.err_no_connection))
        }
        return when (response.code) {
            in 200..299 -> ReportResult.Sent
            401, 403 -> ReportResult.InvalidKey
            else -> ReportResult.Failure(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.err_http, response.code))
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
