package io.github.jack4b.shield.desktop

import io.github.jack4b.shield.engine.link.Domains
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.link.ParsedUrl
import io.github.jack4b.shield.engine.scan.FileReputation
import io.github.jack4b.shield.engine.scan.FileSource
import io.github.jack4b.shield.engine.scan.SourceLevel
import io.github.jack4b.shield.engine.scan.SourceResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.Base64

/** Sprawdzanie online po skrócie SHA-256 (nigdy sam plik) — te same serwisy i parsery co w telefonie. */
object Online {
    private data class Resp(val code: Int, val body: String)

    private fun get(url: String, headers: Map<String, String> = emptyMap()): Resp {
        val c = URI(url).toURL().openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 15_000
            c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", "Tarcza (FOSS, Windows)")
            c.setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            Resp(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
        } finally {
            c.disconnect()
        }
    }

    /**
     * Rozwija skrócony link, pytając wyłącznie serwisy skracające o nagłówek Location (jak `Unshortener` w telefonie).
     * Nigdy nie łączy się ze stroną docelową — ta może rejestrować, że link „zadziałał”.
     */
    suspend fun unshorten(url: String, location: (String) -> String? = ::redirect): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            var current = url
            repeat(5) {
                val p = ParsedUrl.parse(current) ?: error("Niepoprawny adres")
                if (!LinkAnalyzer.isShortener(Domains.registrableDomain(p.hostKey))) return@runCatching current
                val next = location(p.toUrlString()) ?: if (current != url) return@runCatching current else error("Serwis nie podał adresu docelowego")
                current = URI(p.toUrlString()).resolve(next).toString()
            }
            current
        }
    }

    private fun redirect(url: String): String? {
        // Część skracaczy nie obsługuje HEAD — wtedy GET, też bez podążania za przekierowaniem.
        for (method in listOf("HEAD", "GET")) {
            val c = URI(url).toURL().openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.instanceFollowRedirects = false
                c.connectTimeout = 10_000
                c.readTimeout = 10_000
                c.setRequestProperty("User-Agent", "Tarcza (FOSS, Windows)")
                val code = c.responseCode
                if (code in 300..399) return c.getHeaderField("Location")?.takeIf { it.isNotBlank() }
                if (code !in setOf(400, 403, 405, 501)) return null
            } finally {
                c.disconnect()
            }
        }
        return null
    }

    fun sha256(file: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                d.update(buf, 0, n)
            }
        }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    private fun error(source: FileSource, code: Int) = SourceResult(
        source, SourceLevel.ERROR,
        when (code) { 401, 403 -> "Klucz odrzucony"; 429 -> "Limit zapytań — spróbuj później"; else -> "Błąd HTTP $code" },
    )

    /** Liczba źródeł, które zostaną zapytane (CIRCL zawsze, reszta gdy jest klucz; Koodous tylko dla APK, działa też bez klucza). */
    fun sourceCount(store: Store, isApk: Boolean) =
        1 + listOf("virustotal", "kaspersky_opentip").count { store.apiKey(it) != null } + if (isApk) 1 else 0

    suspend fun checkFile(sha: String, isApk: Boolean, store: Store): List<SourceResult> = withContext(Dispatchers.IO) {
        coroutineScope {
            val jobs = buildList {
                store.apiKey("virustotal")?.let { key ->
                    add(async {
                        runCatching {
                            val r = get("https://www.virustotal.com/api/v3/files/$sha", mapOf("x-apikey" to key))
                            when (r.code) { 200 -> FileReputation.parseVirusTotal(r.body, sha); 404 -> SourceResult(FileSource.VIRUSTOTAL, SourceLevel.UNKNOWN); else -> error(FileSource.VIRUSTOTAL, r.code) }
                        }.getOrElse { SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR, it.message) }
                    })
                }
                store.apiKey("kaspersky_opentip")?.let { key ->
                    add(async {
                        runCatching {
                            val r = get("https://opentip.kaspersky.com/api/v1/search/hash?request=$sha", mapOf("x-api-key" to key))
                            when (r.code) { 200 -> FileReputation.parseOpenTip(r.body, sha); 404 -> SourceResult(FileSource.OPENTIP, SourceLevel.UNKNOWN); else -> error(FileSource.OPENTIP, r.code) }
                        }.getOrElse { SourceResult(FileSource.OPENTIP, SourceLevel.ERROR, it.message) }
                    })
                }
                if (isApk) add(async {
                    runCatching {
                        val headers = store.apiKey("koodous")?.let { mapOf("Authorization" to "Token $it") }.orEmpty()
                        val r = get("https://developer.koodous.com/apks/$sha/", headers)
                        when (r.code) { 200 -> FileReputation.parseKoodous(r.body, sha); 404 -> SourceResult(FileSource.KOODOUS, SourceLevel.UNKNOWN); else -> error(FileSource.KOODOUS, r.code) }
                    }.getOrElse { SourceResult(FileSource.KOODOUS, SourceLevel.ERROR, it.message) }
                })
                add(async {
                    runCatching {
                        val r = get("https://hashlookup.circl.lu/lookup/sha256/$sha")
                        when (r.code) { 200 -> FileReputation.parseCircl(r.body); 404 -> SourceResult(FileSource.CIRCL, SourceLevel.UNKNOWN); else -> error(FileSource.CIRCL, r.code) }
                    }.getOrElse { SourceResult(FileSource.CIRCL, SourceLevel.ERROR, it.message) }
                })
            }
            jobs.awaitAll()
        }
    }

    /** Link w VirusTotal (adres już bez trackerów). */
    suspend fun checkUrl(url: String, store: Store): SourceResult? = withContext(Dispatchers.IO) {
        val key = store.apiKey("virustotal") ?: return@withContext null
        val id = Base64.getUrlEncoder().withoutPadding().encodeToString(url.toByteArray())
        runCatching {
            val r = get("https://www.virustotal.com/api/v3/urls/$id", mapOf("x-apikey" to key))
            when (r.code) {
                200 -> FileReputation.parseVirusTotal(r.body, id).copy(reportUrl = "https://www.virustotal.com/gui/url/$id")
                404 -> SourceResult(FileSource.VIRUSTOTAL, SourceLevel.UNKNOWN)
                else -> error(FileSource.VIRUSTOTAL, r.code)
            }
        }.getOrElse { SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR, it.message) }
    }
}
