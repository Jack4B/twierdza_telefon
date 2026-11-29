package io.github.jack4b.shield.data.scan

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.OpenableColumns
import io.github.jack4b.shield.engine.scan.ApkRisk
import io.github.jack4b.shield.engine.scan.ApkRiskReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.DigestInputStream
import java.security.MessageDigest

/** Informacje o pliku APK odczytane offline (bez instalowania). */
data class ApkInfo(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val icon: Drawable?,
    val risk: ApkRiskReport,
    /** Aplikacja o tej nazwie pakietu jest już zainstalowana (APK = aktualizacja). */
    val installedLabel: String?,
)

data class FileInspection(
    val name: String,
    val size: Long,
    val sha256: String,
    /** Źródło bazy (np. MalwareBazaar) i rodzina, gdy skrót jest na liście. */
    val malware: Pair<String, String?>?,
    val apk: ApkInfo?,
)

/** Skan pojedynczego pliku z "Udostępnij" / "Otwórz za pomocą": skrót SHA-256 + (dla APK) analiza uprawnień. */
class FileInspector(private val context: Context, private val scanner: MalwareScanner) {

    suspend fun inspect(uri: Uri): FileInspection = withContext(Dispatchers.IO) {
        val name = displayName(uri) ?: uri.lastPathSegment ?: "plik"
        val tmp = File(context.cacheDir, "inspect-${System.nanoTime()}.bin")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            context.contentResolver.openInputStream(uri)!!.use { input ->
                DigestInputStream(input, digest).use { din ->
                    tmp.outputStream().use { out ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            val n = din.read(buffer)
                            if (n < 0) break
                            size += n
                            check(size <= MalwareScanner.MAX_FILE_BYTES) { io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.fi_too_big) }
                            out.write(buffer, 0, n)
                        }
                    }
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            FileInspection(name, size, sha, scanner.lookup(sha), apkInfo(tmp))
        } finally {
            tmp.delete()
        }
    }

    private fun apkInfo(file: File): ApkInfo? {
        if (!looksLikeZip(file)) return null
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS
        @Suppress("DEPRECATION")
        val info: PackageInfo = pm.getPackageArchiveInfo(file.path, flags) ?: return null
        val app = info.applicationInfo
        val label = app?.let {
            it.sourceDir = file.path
            it.publicSourceDir = file.path
            runCatching { it.loadLabel(pm).toString() }.getOrNull()
        } ?: info.packageName
        val icon = app?.let { runCatching { it.loadIcon(pm) }.getOrNull() }
        val componentPermissions = info.services.orEmpty().mapNotNull { it.permission } +
            info.receivers.orEmpty().mapNotNull { it.permission }
        val installed = runCatching {
            pm.getApplicationInfo(info.packageName, 0).loadLabel(pm).toString()
        }.getOrNull()
        return ApkInfo(
            packageName = info.packageName,
            label = label,
            versionName = info.versionName,
            icon = icon,
            risk = ApkRisk.analyze(info.requestedPermissions.orEmpty().toList(), componentPermissions),
            installedLabel = installed,
        )
    }

    private fun looksLikeZip(file: File): Boolean = runCatching {
        file.inputStream().use { val b = ByteArray(2); it.read(b) == 2 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte() }
    }.getOrDefault(false)

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
