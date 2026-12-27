package io.github.jack4b.shield.data.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import io.github.jack4b.shield.data.services.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** Informacja o wydaniu Androida pobrana z GitHub Releases. */
data class AppRelease(
    val version: String,
    val tag: String,
    val apkUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val sha256Url: String?,
    val htmlUrl: String,
    val notes: String,
    val publishedAt: String?,
)

sealed interface UpdateCheckResult {
    data class Available(val release: AppRelease) : UpdateCheckResult
    data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

data class DownloadedApk(
    val file: File,
    val sha256Hex: String,
    /** `true` = zweryfikowano z `.sha256` wydania, `false` = brak pliku `.sha256` przy wydaniu. */
    val sha256Verified: Boolean,
    /** Czy pobrany APK ma ten sam certyfikat podpisu co zainstalowana Tarcza (null = nie udało się odczytać). */
    val signatureMatches: Boolean?,
)

sealed interface DownloadResult {
    data class Ready(val apk: DownloadedApk) : DownloadResult
    data class ChecksumMismatch(val expected: String, val actual: String) : DownloadResult
    data class Error(val message: String) : DownloadResult
}

/**
 * Mechanizm sprawdzania i instalacji aktualizacji z oficjalnego GitHub Releases (`Jack4B/twierdza_telefon`).
 * Działa na żądanie z Ustawień; w tle tylko wtedy, gdy użytkownik włączył aktualizacje w tle ([AutoUpdater]).
 * Weryfikuje sumę SHA-256 pobranego APK oraz zgodność certyfikatu podpisu przed uruchomieniem instalatora.
 */
object AppUpdater {
    const val REPO_URL = "https://github.com/Jack4B/twierdza_telefon"
    const val RELEASES_URL = "$REPO_URL/releases"
    const val RELEASES_API = "https://api.github.com/repos/Jack4B/twierdza_telefon/releases?per_page=10"
    /** Oficjalny odcisk SHA-256 certyfikatu wydań autora (ten sam co w przepisie F-Droid). */
    const val OFFICIAL_SIGNING_SHA256 = "167567d26fb8b276b131157d1adc97abbdc7ff3dee5b39f25e102d7d7cc895cb"

    private const val MAX_APK_BYTES = 80L * 1024 * 1024
    private val ANDROID_TAG = Regex("""^v(\d+(?:\.\d+)+)$""")
    private val SHA256_LINE = Regex("""\b([0-9a-fA-F]{64})\b""")
    private val json = Json { ignoreUnknownKeys = true }

    /** Porównuje wersje semantyczne (`1.10.0` > `1.9.0`, `1.5.0` == `v1.5.0`). */
    fun compareVersions(a: String, b: String): Int {
        val pa = parseParts(a)
        val pb = parseParts(b)
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun parseParts(v: String): List<Int> = v
        .trim()
        .removePrefix("v")
        .substringBefore('-')
        .split('.')
        .mapNotNull { it.toIntOrNull() }

    /**
     * Wybiera z odpowiedzi JSON GitHub Releases najnowsze opublikowane wydanie Androida
     * (ignoruje tagi `windows-v*`, szkice i prerelease).
     */
    fun parseLatestAndroidRelease(body: String): AppRelease? = runCatching {
        val releases = json.parseToJsonElement(body).jsonArray
        releases.mapNotNull { elem ->
            val obj = elem.jsonObject
            if (obj["draft"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
            if (obj["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
            val tag = obj["tag_name"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
            val match = ANDROID_TAG.matchEntire(tag) ?: return@mapNotNull null
            val version = match.groupValues[1]
            val assets = obj["assets"]?.jsonArray.orEmpty().map { it.jsonObject }
            val apk = assets.firstOrNull { a ->
                val name = a["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                name.endsWith(".apk", ignoreCase = true)
            } ?: return@mapNotNull null
            val apkName = apk["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val apkUrl = apk["browser_download_url"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            val apkSize = apk["size"]?.jsonPrimitive?.longOrNull ?: 0L
            val sha256Asset = assets.firstOrNull { a ->
                val name = a["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                name.equals("$apkName.sha256", ignoreCase = true) || name.endsWith(".apk.sha256", ignoreCase = true)
            }
            val sha256Url = sha256Asset?.get("browser_download_url")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.startsWith("https://") }
            val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
                ?: "$RELEASES_URL/tag/$tag"
            val notes = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val publishedAt = obj["published_at"]?.jsonPrimitive?.contentOrNull
            AppRelease(
                version = version,
                tag = tag,
                apkUrl = apkUrl,
                apkName = apkName,
                apkSizeBytes = apkSize,
                sha256Url = sha256Url,
                htmlUrl = htmlUrl,
                notes = notes,
                publishedAt = publishedAt,
            )
        }.maxWithOrNull { a, b -> compareVersions(a.version, b.version) }
    }.getOrNull()

    /** Wyciąga 64-znakowy heksadecymalny skrót SHA-256 z pliku `.sha256`. */
    fun parseSha256(text: String): String? = SHA256_LINE.find(text)?.groupValues?.get(1)?.lowercase()

    /** Sprawdza na żądanie, czy na GitHubie jest nowsze wydanie Androida niż [currentVersion]. */
    suspend fun check(
        currentVersion: String,
        requester: suspend (String) -> io.github.jack4b.shield.data.services.HttpResponse = { url ->
            Http.request(url, headers = mapOf("Accept" to "application/vnd.github+json"), timeoutMs = 12_000)
        },
    ): UpdateCheckResult {
        val response = try {
            requester(RELEASES_API)
        } catch (e: IOException) {
            return UpdateCheckResult.Error(e.message ?: "Brak połączenia")
        }
        if (response.code !in 200..299) {
            return UpdateCheckResult.Error("HTTP ${response.code}")
        }
        val latest = parseLatestAndroidRelease(response.body)
            ?: return UpdateCheckResult.UpToDate(currentVersion, currentVersion)
        return if (compareVersions(latest.version, currentVersion) > 0) {
            UpdateCheckResult.Available(latest)
        } else {
            UpdateCheckResult.UpToDate(currentVersion, latest.version)
        }
    }

    /**
     * Pobiera APK do `cacheDir/updates/`, liczy w locie SHA-256, porównuje z plikiem `.sha256`
     * wydania (jeśli istnieje) i sprawdza zgodność certyfikatu podpisu z zainstalowaną aplikacją.
     */
    suspend fun downloadAndVerify(
        context: Context,
        release: AppRelease,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): DownloadResult = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Posprzątaj stare pliki aktualizacji z poprzednich wersji
        dir.listFiles()?.forEach { old -> if (old.isFile) old.delete() }
        val safeName = release.apkName.filter { it.isLetterOrDigit() || it in "._-" }.ifEmpty { "tarcza-${release.version}.apk" }
        val target = File(dir, safeName)
        val tmp = File(dir, "$safeName.part")

        try {
            val expectedSha = release.sha256Url?.let { shaUrl ->
                runCatching { fetchTextWithRedirects(shaUrl) }.getOrNull()?.let(::parseSha256)
            }

            val actualSha = downloadFileWithRedirects(release.apkUrl, tmp, release.apkSizeBytes) { done, total ->
                onProgress(done, total)
            }

            if (expectedSha != null && !actualSha.equals(expectedSha, ignoreCase = true)) {
                tmp.delete()
                return@withContext DownloadResult.ChecksumMismatch(expectedSha, actualSha)
            }

            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }

            val sigMatches = verifyApkSignatureMatchesInstalled(context, target)
            DownloadResult.Ready(
                DownloadedApk(
                    file = target,
                    sha256Hex = actualSha,
                    sha256Verified = expectedSha != null,
                    signatureMatches = sigMatches,
                ),
            )
        } catch (e: Exception) {
            tmp.delete()
            target.delete()
            if (e is kotlinx.coroutines.CancellationException) throw e
            DownloadResult.Error(e.message ?: "Błąd pobierania")
        }
    }

    /** Czy system zezwala Tarczy na wywołanie instalatora pakietów. */
    fun canInstallPackages(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    /** Otwiera systemowe ustawienia zgody „Instalowanie nieznanych aplikacji” dla Tarczy. */
    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    /** Authority jedynego `FileProvider` zadeklarowanego w manifeście (`${applicationId}.files`). */
    fun fileProviderAuthority(packageName: String): String = "$packageName.files"

    /**
     * Buduje intencję instalacji zweryfikowanego APK przez `FileProvider` (`*.files`),
     * kierowaną bezpośrednio do systemowego instalatora pakietów (omija własny `ScanFileActivity`).
     */
    fun buildInstallIntent(context: Context, apkFile: File): Intent? {
        if (!apkFile.exists()) return null
        val uri = FileProvider.getUriForFile(context, fileProviderAuthority(context.packageName), apkFile)
        return buildInstallIntentForUri(context, uri)
    }

    internal fun buildInstallIntentForUri(context: Context, uri: Uri): Intent {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            clipData = ClipData.newRawUri(null, uri)
        }
        val targetPackage = resolveInstallerPackage(context, intent)
        if (targetPackage != null) {
            intent.setPackage(targetPackage)
        }
        return intent
    }

    /**
     * Wybiera pakiet systemowego instalatora Androida dla intencji instalacji APK,
     * zawsze wykluczając samą Tarczę (`ScanFileActivity`).
     */
    internal fun resolveInstallerPackage(context: Context, intent: Intent): String? {
        val pm = context.packageManager
        val handlers = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrDefault(emptyList())
            .mapNotNull { it.activityInfo }
            .filter { it.packageName != context.packageName && it.packageName != "android" }
            .distinctBy { it.packageName }

        if (handlers.isEmpty()) return null

        val isSystem: (ActivityInfo) -> Boolean = { ai ->
            ((ai.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) != 0
        }
        return handlers.firstOrNull { isSystem(it) && it.packageName.contains("packageinstaller", ignoreCase = true) }?.packageName
            ?: handlers.firstOrNull { isSystem(it) }?.packageName
            ?: handlers.first().packageName
    }

    /** Uruchamia systemowy instalator Androida dla zweryfikowanego pliku APK przez `FileProvider`. */
    fun launchInstaller(context: Context, apkFile: File): Boolean {
        val intent = runCatching { buildInstallIntent(context, apkFile) }.getOrNull() ?: return false
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /** Pakiet z pliku APK. Podpis tego samego autora nie wystarczy: wersja testowa Tarczy to osobna aplikacja. */
    fun packageOf(context: Context, apkFile: File): String? =
        runCatching { context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)?.packageName }.getOrNull()

    private fun verifyApkSignatureMatchesInstalled(context: Context, apkFile: File): Boolean? = runCatching {
        val pm = context.packageManager
        val installed = installedCertSha256(pm, context.packageName) ?: return@runCatching null
        val archive = archiveCertSha256(pm, apkFile.absolutePath) ?: return@runCatching null
        installed.any { it in archive }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun installedCertSha256(pm: PackageManager, pkg: String): Set<String>? {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        } else {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
        }
        val sigs = info.signingInfo?.apkContentsSigners ?: return null
        return sigs.map { sha256Hex(it.toByteArray()) }.toSet().takeIf { it.isNotEmpty() }
    }

    @Suppress("DEPRECATION")
    private fun archiveCertSha256(pm: PackageManager, path: String): Set<String>? {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        } else {
            pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
        } ?: return null
        val sigs = info.signingInfo?.apkContentsSigners ?: return null
        return sigs.map { sha256Hex(it.toByteArray()) }.toSet().takeIf { it.isNotEmpty() }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private suspend fun fetchTextWithRedirects(url: String): String? {
        var current = url
        repeat(4) {
            val r = Http.request(current, timeoutMs = 10_000)
            if (r.code in setOf(301, 302, 303, 307, 308) && !r.location.isNullOrBlank()) {
                if (!r.location.startsWith("https://")) return null
                current = r.location
            } else if (r.code in 200..299) {
                return r.body
            } else {
                return null
            }
        }
        return null
    }

    private suspend fun downloadFileWithRedirects(
        startUrl: String,
        dest: File,
        expectedBytes: Long,
        onProgress: (Long, Long) -> Unit,
    ): String {
        var current = startUrl
        repeat(5) {
            coroutineContext.ensureActive()
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Tarcza (FOSS)")
            }
            try {
                val code = conn.responseCode
                if (code in setOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location") ?: throw IOException("Brak adresu przekierowania")
                    if (!loc.startsWith("https://")) throw IOException("Odrzucono niezabezpieczone przekierowanie")
                    current = loc
                    return@repeat
                }
                if (code !in 200..299) throw IOException("HTTP $code")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: expectedBytes
                if (total > MAX_APK_BYTES) throw IOException("Plik jest zbyt duży")
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(dest).use { out ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            downloaded += n
                            if (downloaded > MAX_APK_BYTES) throw IOException("Plik przekracza limit rozmiaru")
                            digest.update(buf, 0, n)
                            out.write(buf, 0, n)
                            onProgress(downloaded, total)
                        }
                    }
                }
                return digest.digest().joinToString("") { "%02x".format(it) }
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("Zbyt wiele przekierowań")
    }
}
