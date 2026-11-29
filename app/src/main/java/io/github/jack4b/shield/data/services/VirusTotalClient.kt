package io.github.jack4b.shield.data.services

import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.AppText

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.util.Base64
import javax.net.ssl.HttpsURLConnection

sealed interface VirusTotalResult {
    data class Found(
        val malicious: Int,
        val suspicious: Int,
        val harmless: Int,
        val undetected: Int,
        /** Unix epoch (s) ostatniej analizy. */
        val lastAnalysis: Long?,
        val reportUrl: String,
    ) : VirusTotalResult {
        val total: Int get() = malicious + suspicious + harmless + undetected
    }

    /** VirusTotal nie zna tego adresu. */
    data object NotFound : VirusTotalResult
    data object InvalidKey : VirusTotalResult
    data object RateLimited : VirusTotalResult
    data class Failure(val message: String) : VirusTotalResult
}

/**
 * Minimalny klient VirusTotal API v3 (bez dodatkowych bibliotek sieciowych).
 * Wywoływany WYŁĄCZNIE po akcji użytkownika — patrz LinkCheckViewModel.
 */
class VirusTotalClient {

    suspend fun lookupUrl(apiKey: String, url: String): VirusTotalResult = withContext(Dispatchers.IO) {
        val id = Base64.getUrlEncoder().withoutPadding().encodeToString(url.toByteArray(Charsets.UTF_8))
        val connection = URL("$API/urls/$id").openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.useCaches = false
            connection.setRequestProperty("x-apikey", apiKey)
            connection.setRequestProperty("Accept", "application/json")

            when (val code = connection.responseCode) {
                200 -> parse(connection.inputStream.bufferedReader().use { it.readText() })
                404 -> VirusTotalResult.NotFound
                401, 403 -> VirusTotalResult.InvalidKey
                429 -> VirusTotalResult.RateLimited
                else -> VirusTotalResult.Failure("HTTP $code")
            }
        } catch (e: IOException) {
            VirusTotalResult.Failure(e.message ?: AppText.get(R.string.err_network))
        } finally {
            connection.disconnect()
        }
    }

    /** Wyszukanie pliku po SHA-256 — wysyłany jest tylko skrót, nie plik. */
    suspend fun lookupFile(apiKey: String, sha256: String): VirusTotalResult = withContext(Dispatchers.IO) {
        val connection = URL("$API/files/$sha256").openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("x-apikey", apiKey)
            connection.setRequestProperty("Accept", "application/json")
            when (val code = connection.responseCode) {
                200 -> parse(connection.inputStream.bufferedReader().use { it.readText() }).let {
                    if (it is VirusTotalResult.Found) it.copy(reportUrl = "https://www.virustotal.com/gui/file/$sha256") else it
                }
                404 -> VirusTotalResult.NotFound
                401, 403 -> VirusTotalResult.InvalidKey
                429 -> VirusTotalResult.RateLimited
                else -> VirusTotalResult.Failure("HTTP $code")
            }
        } catch (e: IOException) {
            VirusTotalResult.Failure(e.message ?: AppText.get(R.string.err_network))
        } finally {
            connection.disconnect()
        }
    }

    internal fun parse(body: String): VirusTotalResult = try {
        val data = JSONObject(body).getJSONObject("data")
        val attributes = data.getJSONObject("attributes")
        val stats = attributes.getJSONObject("last_analysis_stats")
        VirusTotalResult.Found(
            malicious = stats.optInt("malicious"),
            suspicious = stats.optInt("suspicious"),
            harmless = stats.optInt("harmless"),
            undetected = stats.optInt("undetected"),
            lastAnalysis = attributes.optLong("last_analysis_date").takeIf { it > 0 },
            reportUrl = "https://www.virustotal.com/gui/url/${data.optString("id")}",
        )
    } catch (e: Exception) {
        VirusTotalResult.Failure(AppText.get(R.string.err_unexpected))
    }

    private companion object {
        const val API = "https://www.virustotal.com/api/v3"
        const val TIMEOUT_MS = 15_000
    }
}
