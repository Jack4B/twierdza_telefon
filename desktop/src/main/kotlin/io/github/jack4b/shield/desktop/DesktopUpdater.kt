package io.github.jack4b.shield.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

/**
 * Aktualizator Tarczy dla Windows (wyłącznie na żądanie użytkownika — zero sprawdzania w tle).
 * Sprawdza wydania `windows-v*` na GitHub Releases, pobiera instalator `.msi`, weryfikuje sumę SHA-256
 * i uruchamia aktualizację na miejscu (`upgradeUuid` podmienia poprzednią wersję).
 */
object DesktopUpdater {
    private const val RELEASES_API = "https://api.github.com/repos/Jack4B/twierdza_telefon/releases?per_page=20"
    const val RELEASES_PAGE = "https://github.com/Jack4B/twierdza_telefon/releases"

    data class ReleaseInfo(
        val version: String,
        val tag: String,
        val htmlUrl: String,
        val notes: String,
        val msiName: String,
        val msiUrl: String,
        val msiSize: Long,
        val sha256Url: String?,
        val publishedAt: String,
    )

    data class DownloadedMsi(
        val file: File,
        val sha256: String,
        val shaVerified: Boolean,
    )

    /** Porównanie semantyczne (np. 1.6.0 > 1.4.1). */
    fun isNewer(remote: String, current: String): Boolean {
        val r = parseVersion(remote) ?: return false
        val c = parseVersion(current) ?: return false
        for (i in 0 until maxOf(r.size, c.size)) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    private fun parseVersion(raw: String): List<Int>? {
        val clean = raw.trim().removePrefix("windows-v").removePrefix("v").substringBefore('-')
        val parts = clean.split('.')
        if (parts.isEmpty()) return null
        return parts.map { it.toIntOrNull() ?: return null }
    }

    /** Wyciąga 64-znakową sumę SHA-256 z pliku `.sha256`. */
    fun parseSha256(text: String): String? =
        Regex("\\b([a-fA-F0-9]{64})\\b").find(text)?.groupValues?.get(1)?.lowercase()

    /** Sprawdza najnowsze wydanie `windows-v*` na GitHubie (wyłącznie na kliknięcie użytkownika). */
    suspend fun checkLatest(): Result<ReleaseInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val body = httpGetText(RELEASES_API)
            val arr = JSONArray(body)
            var best: ReleaseInfo? = null
            for (i in 0 until arr.length()) {
                val rel = arr.optJSONObject(i) ?: continue
                if (rel.optBoolean("draft") || rel.optBoolean("prerelease")) continue
                val tag = rel.optString("tag_name")
                if (!tag.startsWith("windows-v")) continue
                val version = tag.removePrefix("windows-v")
                if (parseVersion(version) == null) continue
                val assets = rel.optJSONArray("assets") ?: continue
                var msiName: String? = null
                var msiUrl: String? = null
                var msiSize = 0L
                var shaUrl: String? = null
                for (j in 0 until assets.length()) {
                    val a = assets.optJSONObject(j) ?: continue
                    val name = a.optString("name")
                    val url = a.optString("browser_download_url")
                    if (name.endsWith(".msi", ignoreCase = true) && url.startsWith("https://")) {
                        msiName = name
                        msiUrl = url
                        msiSize = a.optLong("size")
                    } else if (name.endsWith(".msi.sha256", ignoreCase = true) && url.startsWith("https://")) {
                        shaUrl = url
                    }
                }
                if (msiName != null && msiUrl != null) {
                    val info = ReleaseInfo(
                        version = version,
                        tag = tag,
                        htmlUrl = rel.optString("html_url").ifBlank { RELEASES_PAGE },
                        notes = rel.optString("body").trim(),
                        msiName = msiName,
                        msiUrl = msiUrl,
                        msiSize = msiSize,
                        sha256Url = shaUrl,
                        publishedAt = rel.optString("published_at").take(10),
                    )
                    if (best == null || isNewer(info.version, best.version)) best = info
                }
            }
            best
        }
    }

    /** Pobiera instalator `.msi`, liczy SHA-256 i weryfikuje względem pliku `.sha256` z wydania. */
    suspend fun downloadAndVerify(
        release: ReleaseInfo,
        onProgress: (Float) -> Unit,
    ): Result<DownloadedMsi> = withContext(Dispatchers.IO) {
        runCatching {
            val expectedSha = release.sha256Url?.let { url ->
                runCatching { parseSha256(httpGetText(url)) }.getOrNull()
            }
            val dir = File(System.getProperty("java.io.tmpdir"), "tarcza-update").apply { mkdirs() }
            val safeName = release.msiName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val target = File(dir, safeName)
            val part = File(dir, "$safeName.part")
            part.delete()

            val c = openConnection(release.msiUrl, accept = "application/octet-stream", readTimeout = 120_000)
            val digest = MessageDigest.getInstance("SHA-256")
            try {
                require(c.responseCode in 200..299) { "Błąd pobierania: HTTP ${c.responseCode}" }
                val total = c.contentLengthLong.takeIf { it > 0 } ?: release.msiSize.coerceAtLeast(1L)
                var read = 0L
                val buf = ByteArray(64 * 1024)
                c.inputStream.use { inp ->
                    part.outputStream().use { out ->
                        while (true) {
                            val n = inp.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            read += n
                            onProgress((read.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            } finally {
                c.disconnect()
            }

            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            if (expectedSha != null && actualSha != expectedSha) {
                part.delete()
                error("Niezgodna suma SHA-256 instalatora — plik został usunięty dla bezpieczeństwa.")
            }
            target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            DownloadedMsi(target, actualSha, shaVerified = expectedSha != null)
        }
    }

    /** Uruchamia systemowy instalator MSI na Windowsie (aktualizacja na miejscu). */
    fun launchInstaller(msi: File): Result<Unit> = runCatching {
        require(msi.isFile) { "Brak pliku instalatora" }
        if (WinDns.isWindows) {
            ProcessBuilder("msiexec", "/i", msi.absolutePath).start()
        } else {
            java.awt.Desktop.getDesktop().open(msi.parentFile)
        }
    }

    private fun httpGetText(url: String): String {
        val c = openConnection(url, accept = "application/vnd.github+json", readTimeout = 15_000)
        return try {
            require(c.responseCode in 200..299) { "GitHub HTTP ${c.responseCode}" }
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun openConnection(url: String, accept: String, readTimeout: Int): HttpURLConnection {
        var current = url
        repeat(5) {
            val c = URI(current).toURL().openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = readTimeout
            c.setRequestProperty("User-Agent", "Tarcza-Windows/$appVersion (FOSS)")
            c.setRequestProperty("Accept", accept)
            val code = c.responseCode
            if (code in 301..308) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                require(!loc.isNullOrBlank() && loc.startsWith("https://")) { "Nieprawidłowe przekierowanie" }
                current = loc
            } else {
                return c
            }
        }
        error("Zbyt wiele przekierowań")
    }
}
