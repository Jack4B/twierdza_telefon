package io.github.jack4b.shield.data.links

import io.github.jack4b.shield.data.services.Http
import io.github.jack4b.shield.engine.link.Domains
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.link.ParsedUrl
import java.io.IOException

sealed interface UnshortenResult {
    /** [chain] = kolejne adresy (pierwszy to skrót, ostatni to cel). */
    data class Resolved(val chain: List<String>) : UnshortenResult {
        val target: String get() = chain.last()
    }
    data class Failed(val message: String) : UnshortenResult
}

/**
 * Rozwija skrócone linki, pytając WYŁĄCZNIE serwisy skracające (bit.ly, t.co…) o nagłówek Location.
 * Nigdy nie łączy się z docelową stroną — ta może być pułapką, która rejestruje, że link „zadziałał”.
 */
class Unshortener(private val isShortener: (String) -> Boolean = { LinkAnalyzer.isShortener(it) }) {

    suspend fun resolve(url: String): UnshortenResult {
        val chain = mutableListOf(url)
        var current = url
        repeat(MAX_HOPS) {
            val parsed = ParsedUrl.parse(current) ?: return UnshortenResult.Failed("Niepoprawny adres")
            if (!isShortener(Domains.registrableDomain(parsed.hostKey))) {
                return UnshortenResult.Resolved(chain)
            }
            val response = try {
                Http.request(parsed.toUrlString(), method = "HEAD", timeoutMs = 10_000).let { head ->
                    // Część skracaczy nie obsługuje HEAD — wtedy GET (i tak bez podążania za przekierowaniem).
                    if (head.code in setOf(400, 403, 405, 501)) Http.request(parsed.toUrlString(), timeoutMs = 10_000) else head
                }
            } catch (e: IOException) {
                return UnshortenResult.Failed(e.message ?: io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.err_no_connection))
            }
            val location = response.location
            if (response.code !in 300..399 || location.isNullOrBlank()) {
                return if (chain.size > 1) UnshortenResult.Resolved(chain) else UnshortenResult.Failed(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.us_no_target, response.code))
            }
            current = absolute(current, location)
            chain += current
        }
        return UnshortenResult.Resolved(chain)
    }

    private fun absolute(base: String, location: String): String =
        if (location.startsWith("http://") || location.startsWith("https://")) location
        else java.net.URI(base).resolve(location).toString()

    private companion object {
        const val MAX_HOPS = 5
    }
}
