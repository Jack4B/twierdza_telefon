package io.github.jack4b.shield.desktop

import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Windows dla filtrowania HTTPS — bez uprawnień administratora:
 * - certyfikat lokalnego urzędu w magazynie **bieżącego użytkownika** (`certutil -user -addstore Root`; Windows sam
 *   pokazuje okno „Ostrzeżenie o zabezpieczeniach” i pyta o zgodę),
 * - plik PAC w ustawieniach proxy użytkownika (`AutoConfigURL` w HKCU) — Chrome, Edge i Firefox z „ustawieniami
 *   systemu” biorą go stąd. Tarcza nie nadpisuje cudzych ustawień proxy (np. firmowych).
 */
object WinWeb {
    private const val INET = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings"

    private fun run(vararg cmd: String, timeoutSec: Long = 120): Pair<Int, String> = runCatching {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) p.destroy()
        p.exitValue() to out
    }.getOrElse { -1 to (it.message ?: "") }

    private fun ps(script: String): Pair<Int, String> = WinDns.ps(script, timeoutSec = 60)

    // ---------------- certyfikat

    /** Czy certyfikat jest w magazynie zaufanych (użytkownika albo komputera) — dwa niezależne sprawdzenia. */
    fun certInstalled(thumbprint: String?): Boolean {
        if (thumbprint == null || !WinDns.isWindows) return false
        val viaPs = ps(
            "(Test-Path 'Cert:\\CurrentUser\\Root\\$thumbprint') -or (Test-Path 'Cert:\\LocalMachine\\Root\\$thumbprint')",
        ).second.lines().any { it.trim().equals("True", true) }
        return viaPs || run("certutil", "-user", "-store", "Root", thumbprint, timeoutSec = 30).first == 0
    }

    /** Dodaje certyfikat (Windows pyta użytkownika). true = dodany. */
    fun installCert(der: File, thumbprint: String?): Boolean {
        if (!WinDns.isWindows) return false
        run("certutil", "-user", "-addstore", "Root", der.absolutePath)
        return certInstalled(thumbprint)
    }

    /** Usuwa certyfikaty Tarczy z magazynu użytkownika (także stare, po zmianie listy stron). */
    fun removeCerts(exceptThumbprint: String? = null): Boolean {
        if (!WinDns.isWindows) return false
        val keep = exceptThumbprint?.let { " -and \$_.Thumbprint -ne '$it'" } ?: ""
        ps("Get-ChildItem Cert:\\CurrentUser\\Root | Where-Object { \$_.Subject -like '*O=Tarcza*'$keep } | ForEach-Object { certutil -user -delstore Root \$_.Thumbprint | Out-Null }")
        return true
    }

    // ---------------- proxy (PAC)

    data class ProxyState(val enabled: Boolean, val server: String?, val pac: String?)

    fun proxyState(): ProxyState {
        if (!WinDns.isWindows) return ProxyState(false, null, null)
        fun value(name: String) = run("reg", "query", INET, "/v", name).second.lines()
            .firstOrNull { it.trim().startsWith(name) }?.trim()?.split(Regex("\\s+"), limit = 3)?.getOrNull(2)
        return ProxyState(value("ProxyEnable")?.let { it == "0x1" } == true, value("ProxyServer"), value("AutoConfigURL"))
    }

    /** Czy ustawienia proxy należą do kogoś innego (firma, inny program) — wtedy Tarcza ich nie rusza. */
    fun foreignProxy(): String? {
        val s = proxyState()
        return when {
            s.enabled && s.server != null -> "Ustawiony serwer proxy: ${s.server}"
            s.pac != null && !s.pac.startsWith("http://127.0.0.1:") -> "Ustawiony skrypt proxy: ${s.pac}"
            else -> null
        }
    }

    fun pacConfigured(url: String) = proxyState().pac == url

    fun setPac(url: String): Boolean {
        if (!WinDns.isWindows) return false
        run("reg", "add", INET, "/v", "AutoConfigURL", "/t", "REG_SZ", "/d", url, "/f")
        refresh()
        return pacConfigured(url)
    }

    /** Usuwa tylko skrypt Tarczy (adres 127.0.0.1) — cudzego nie dotyka. */
    fun clearPac() {
        if (!WinDns.isWindows) return
        val pac = proxyState().pac ?: return
        if (pac.startsWith("http://127.0.0.1:") && "/proxy.pac" in pac) {
            run("reg", "delete", INET, "/v", "AutoConfigURL", "/f")
            refresh()
        }
    }

    /** Powiadamia WinINet o zmianie ustawień (przeglądarki biorą nowe od razu). */
    private fun refresh() {
        ps(
            "\$s = '[DllImport(\"wininet.dll\")] public static extern bool InternetSetOption(IntPtr h, int o, IntPtr b, int l);'; " +
                "\$t = Add-Type -MemberDefinition \$s -Name W -Namespace TarczaInet -PassThru; " +
                "\$t::InternetSetOption([IntPtr]::Zero, 39, [IntPtr]::Zero, 0) | Out-Null; \$t::InternetSetOption([IntPtr]::Zero, 37, [IntPtr]::Zero, 0) | Out-Null",
        )
    }

    // ---------------- Firefox (własny magazyn certyfikatów)

    /** Profile Firefoksa, które nie ufają certyfikatom z Windows (security.enterprise_roots.enabled = false). */
    fun firefoxProfilesWithoutWindowsRoots(): List<File> {
        val roaming = System.getenv("APPDATA") ?: return emptyList()
        return File(roaming, "Mozilla\\Firefox\\Profiles").listFiles()?.filter { p ->
            File(p, "prefs.js").exists() && listOf(File(p, "prefs.js"), File(p, "user.js")).none { f ->
                f.exists() && Regex("\"security\\.enterprise_roots\\.enabled\",\\s*true").containsMatchIn(f.readText())
            }
        }.orEmpty()
    }

    /** Firefox: ufaj certyfikatom z Windows (dopisuje jedną linię do user.js profilu). */
    fun firefoxTrustWindowsRoots(): Int = firefoxProfilesWithoutWindowsRoots().count { p ->
        runCatching { File(p, "user.js").appendText("\nuser_pref(\"security.enterprise_roots.enabled\", true); // Tarcza: filtrowanie stron\n") }.isSuccess
    }
}
