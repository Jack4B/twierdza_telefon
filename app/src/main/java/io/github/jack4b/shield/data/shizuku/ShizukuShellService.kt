package io.github.jack4b.shield.data.shizuku

import android.os.ParcelFileDescriptor
import android.os.Process
import io.github.jack4b.shield.BuildConfig
import io.github.jack4b.shield.shizuku.IShizukuShellService
import kotlin.system.exitProcess

/**
 * Proces uprzywilejowany Shizuku UserService (uruchamiany przez Shizuku z UID 2000 ADB lub UID 0 root).
 * Wszystkie nazwy pakietów przechodzą ścisłą walidację znaków przed wywołaniem `cmd appops` / `am` / `pm`.
 */
class ShizukuShellService : IShizukuShellService.Stub() {

    override fun getUid(): Int = Process.myUid()

    override fun setBackgroundRestricted(packageName: String?, restricted: Boolean): Boolean {
        val pkg = validPackage(packageName) ?: return false
        val mode = if (restricted) "ignore" else "allow"
        val r1 = exec("cmd", "appops", "set", pkg, "RUN_ANY_IN_BACKGROUND", mode)
        val r2 = exec("cmd", "appops", "set", pkg, "RUN_IN_BACKGROUND", mode)
        if (restricted) {
            exec("am", "force-stop", pkg)
        }
        return r1 == 0 || r2 == 0
    }

    override fun setClipboardBlocked(packageName: String?, blocked: Boolean): Boolean {
        val pkg = validPackage(packageName) ?: return false
        val mode = if (blocked) "ignore" else "allow"
        return exec("cmd", "appops", "set", pkg, "READ_CLIPBOARD", mode) == 0
    }

    override fun setOverlayBlocked(packageName: String?, blocked: Boolean): Boolean {
        val pkg = validPackage(packageName) ?: return false
        val mode = if (blocked) "ignore" else "default"
        return exec("cmd", "appops", "set", pkg, "SYSTEM_ALERT_WINDOW", mode) == 0
    }

    override fun forceStopPackage(packageName: String?): Boolean {
        val pkg = validPackage(packageName) ?: return false
        return exec("am", "force-stop", pkg) == 0
    }

    override fun setSuspended(packageName: String?, suspended: Boolean): Boolean {
        val pkg = validPackage(packageName) ?: return false
        val sub = if (suspended) "suspend" else "unsuspend"
        return exec("pm", sub, "--user", "0", pkg) == 0
    }

    override fun getAppOpsSummary(packageName: String?): String {
        val pkg = validPackage(packageName) ?: return ""
        return execOutput("cmd", "appops", "get", pkg)
    }

    override fun applySelf(settings: Array<out String>?): Boolean {
        val chosen = settings.orEmpty().mapNotNull { name -> SelfSetting.entries.firstOrNull { it.name == name } }
        // Bez listy skrótów: jedno odrzucone polecenie nie może zatrzymać pozostałych.
        return chosen.flatMap { it.commands(BuildConfig.APPLICATION_ID) }.map { exec(*it.toTypedArray()) == 0 }.all { it }
    }

    override fun readSelfOp(op: Int): String =
        if (op in SelfSetting.READABLE_OPS) execOutput("cmd", "appops", "get", BuildConfig.APPLICATION_ID, op.toString()) else ""

    override fun installUpdate(apk: ParcelFileDescriptor?, size: Long, installer: String?): String {
        if (apk == null || size <= 0) return ""
        return runCatching {
            val cmd = buildList {
                addAll(listOf("cmd", "package", "install", "-r"))
                validPackage(installer)?.let { addAll(listOf("-i", it)) }
                addAll(listOf("-S", size.toString()))
            }
            val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
            ParcelFileDescriptor.AutoCloseInputStream(apk).use { input -> proc.outputStream.use { input.copyTo(it) } }
            val out = proc.inputStream.bufferedReader().use { it.readText() }
            proc.waitFor()
            out.take(500)
        }.getOrElse { it.message.orEmpty() }
    }

    override fun destroy() {
        exitProcess(0)
    }

    private fun validPackage(raw: String?): String? {
        val pkg = raw?.trim() ?: return null
        if (pkg.length !in 3..180 || '.' !in pkg) return null
        return if (pkg.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '_' }) pkg else null
    }

    private fun exec(vararg args: String): Int = runCatching {
        val proc = ProcessBuilder(*args).redirectErrorStream(true).start()
        proc.inputStream.bufferedReader().use { it.readText() }
        proc.waitFor()
    }.getOrDefault(-1)

    private fun execOutput(vararg args: String): String = runCatching {
        val proc = ProcessBuilder(*args).redirectErrorStream(true).start()
        val out = proc.inputStream.bufferedReader().use { it.readText() }
        proc.waitFor()
        out.take(8_192)
    }.getOrDefault("")
}
