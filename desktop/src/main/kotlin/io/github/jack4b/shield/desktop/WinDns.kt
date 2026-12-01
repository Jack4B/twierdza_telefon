package io.github.jack4b.shield.desktop

import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Windows: kierowanie DNS systemu na Tarczę (127.0.0.1 / ::1) i z powrotem. Zmiana adresów DNS kart sieciowych
 * wymaga uprawnień administratora — PowerShell uruchamiany jest przez UAC (`Start-Process -Verb RunAs`), raz na
 * włączenie i raz na wyłączenie. Wyłączenie przywraca DNS z DHCP (`-ResetServerAddresses`).
 */
object WinDns {
    val isWindows: Boolean = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    private fun run(vararg cmd: String, timeoutSec: Long = 60): Pair<Int, String> = runCatching {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) p.destroy()
        p.exitValue() to out
    }.getOrElse { -1 to (it.message ?: "") }

    private fun encoded(script: String) = Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))

    /** Skrypt z uprawnieniami administratora (okno UAC). Zwraca true, gdy użytkownik zgodził się i skrypt się wykonał. */
    private fun elevated(script: String): Boolean {
        val inner = "-NoProfile -ExecutionPolicy Bypass -EncodedCommand ${encoded(script)}"
        val outer = "try { \$p = Start-Process powershell -Verb RunAs -WindowStyle Hidden -Wait -PassThru -ArgumentList '$inner'; exit \$p.ExitCode } catch { exit 1223 }"
        return run("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", outer, timeoutSec = 120).first == 0
    }

    private const val ADAPTERS = "Get-NetAdapter | Where-Object { \$_.Status -eq 'Up' -and \$_.InterfaceDescription -notmatch 'Loopback' }"

    /** Kieruje DNS wszystkich aktywnych kart sieciowych na Tarczę. */
    fun enable(): Boolean = isWindows && elevated(
        "$ADAPTERS | ForEach-Object { Set-DnsClientServerAddress -InterfaceIndex \$_.ifIndex -ServerAddresses ('127.0.0.1','::1') }; Clear-DnsClientCache; exit 0",
    )

    /** Przywraca DNS z DHCP (stan sprzed Tarczy dla typowej sieci domowej). */
    fun disable(): Boolean = isWindows && elevated(
        "Get-NetAdapter | ForEach-Object { Set-DnsClientServerAddress -InterfaceIndex \$_.ifIndex -ResetServerAddresses }; Clear-DnsClientCache; exit 0",
    )

    /** Czy któraś aktywna karta używa Tarczy jako DNS (bez uprawnień administratora). */
    fun systemUsesTarcza(): Boolean {
        if (!isWindows) return false
        val (code, out) = run(
            "powershell", "-NoProfile", "-Command",
            "$ADAPTERS | ForEach-Object { (Get-DnsClientServerAddress -InterfaceIndex \$_.ifIndex).ServerAddresses } | Select-Object -Unique",
        )
        return code == 0 && out.lines().any { it.trim() == "127.0.0.1" || it.trim() == "::1" }
    }

    // ---------------- autostart (HKCU\…\Run — bez uprawnień administratora) ----------------
    private const val RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run"

    private val exePath: String? get() = System.getProperty("jpackage.app-path")

    fun autostartEnabled(): Boolean = isWindows && run("reg", "query", RUN_KEY, "/v", "Tarcza").first == 0

    fun setAutostart(on: Boolean): Boolean {
        if (!isWindows) return false
        val exe = exePath ?: return false
        return if (on) run("reg", "add", RUN_KEY, "/v", "Tarcza", "/t", "REG_SZ", "/d", "\"$exe\" --minimized", "/f").first == 0
        else run("reg", "delete", RUN_KEY, "/v", "Tarcza", "/f").first == 0
    }
}
