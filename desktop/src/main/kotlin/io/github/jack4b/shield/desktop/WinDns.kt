package io.github.jack4b.shield.desktop

import org.json.JSONObject
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit

/** DNS jednej karty sieciowej (rodzina: IPv4 / IPv6). */
data class AdapterDns(val name: String, val family: String, val servers: List<String>, val description: String = "") {
    /** Karta WireGuarda albo innego VPN-a na jego sterowniku („WireGuard Tunnel”, „ProtonVPN Tunnel”…). */
    val tunnel: Boolean get() = WinDns.isTunnel(description)

    /** Tunel z własnym DNS: Windows pyta jego serwer, więc filtr Tarczy nie działa. Liczy się pierwszy serwer z listy. */
    val tunnelBypasses: Boolean get() = tunnel && servers.isNotEmpty() && !WinDns.isTarczaAddress(servers.first())

    val usesTarcza: Boolean get() = servers.isNotEmpty() && servers.all { WinDns.isTarczaAddress(it) }
    val bypasses: Boolean get() = servers.any { !WinDns.isTarczaAddress(it) }
}

/** Ustawienie szyfrowanego DNS w przeglądarce — gdy włączone na stałe, przeglądarka omija Tarczę. */
data class BrowserDns(val browser: String, val mode: String, val provider: String?)

/**
 * Windows: kierowanie DNS systemu na Tarczę (adres pętli zwrotnej) i z powrotem. Zmiana adresów DNS kart sieciowych
 * wymaga uprawnień administratora — PowerShell uruchamiany jest przez UAC (`Start-Process -Verb RunAs`), raz na
 * włączenie i raz na wyłączenie. Wyłączenie przywraca DNS z DHCP (`-ResetServerAddresses`). Odczyty (Test działania)
 * działają bez administratora.
 */
object WinDns {
    val isWindows: Boolean = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    fun isTarczaAddress(a: String) = a.startsWith("127.") || a == "::1"

    /** Ten sam wzorzec w PowerShellu ([TUNNEL]) i w Kotlinie. */
    private const val TUNNEL = "WireGuard|Wintun| Tunnel$"
    private val tunnelRegex = Regex(TUNNEL, RegexOption.IGNORE_CASE)
    fun isTunnel(description: String) = tunnelRegex.containsMatchIn(description)

    /** Linia `DNS =` do konfiguracji tunelu: najpierw Tarcza, dalej dotychczasowe serwery (działają, gdy Tarcza jest wyłączona). */
    fun tunnelDnsLine(tunnel: List<AdapterDns>, v4: String = "127.0.0.1", v6: String? = "::1"): String {
        val old = tunnel.flatMap { it.servers }.filterNot { isTarczaAddress(it) }
        return "DNS = " + (listOf(v4) + listOfNotNull(v6?.takeIf { old.any { s -> ':' in s } }) + old).distinct().joinToString(", ")
    }

    internal fun run(vararg cmd: String, timeoutSec: Long = 60): Pair<Int, String> = runCatching {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader(Charsets.UTF_8).readText()
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) p.destroy()
        p.exitValue() to out
    }.getOrElse { -1 to (it.message ?: "") }

    private fun encoded(script: String) = Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))

    /**
     * PowerShell bez administratora; wynik tylko ze standardowego wyjścia. Strumień błędów jest odrzucany: PowerShell
     * w tle wypisuje tam komunikaty postępu w formacie CLIXML (np. przy pierwszym ładowaniu modułu certyfikatów) —
     * doklejone do wyniku zamieniały „True” w śmieci (zgłoszenie: certyfikat dodany, a Tarcza pisała, że go nie ma).
     */
    internal fun ps(script: String, timeoutSec: Long = 30): Pair<Int, String> = runCatching {
        val p = ProcessBuilder(
            "powershell", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-EncodedCommand",
            encoded("\$ProgressPreference = 'SilentlyContinue'; [Console]::OutputEncoding = [Text.Encoding]::UTF8; $script"),
        ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val out = p.inputStream.bufferedReader(Charsets.UTF_8).readText()
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) p.destroy()
        p.exitValue() to out
    }.getOrElse { -1 to (it.message ?: "") }

    /** Dziennik ostatniej zmiany DNS (skrypt z uprawnieniami administratora zapisuje tu błędy). */
    val logFile: File get() = File(System.getProperty("java.io.tmpdir"), "tarcza-dns.log")

    /** Skrypt z uprawnieniami administratora (okno UAC). Zwraca true, gdy użytkownik zgodził się i skrypt się wykonał. */
    internal fun elevated(script: String): Boolean {
        val log = logFile.absolutePath.replace("'", "''")
        val wrapped = "\$ErrorActionPreference = 'Continue'; & { $script } *>&1 | Out-File -Encoding utf8 -FilePath '$log'; exit 0"
        val inner = "-NoProfile -ExecutionPolicy Bypass -EncodedCommand ${encoded(wrapped)}"
        val outer = "try { \$p = Start-Process powershell -Verb RunAs -WindowStyle Hidden -Wait -PassThru -ArgumentList '$inner'; exit \$p.ExitCode } catch { exit 1223 }"
        return run("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", outer, timeoutSec = 120).first == 0
    }

    /**
     * Karty, które mają ustawienia DNS. Karta bez protokołu IP (np. podpięta do przełącznika Hyper-V) ich nie ma,
     * a pytanie o nią kończy się błędem (wykrył to test na Windows).
     */
    private const val WITH_DNS = "\$ix = @(Get-DnsClientServerAddress | ForEach-Object { \$_.InterfaceIndex }); Get-NetAdapter | Where-Object { \$ix -contains \$_.ifIndex }"

    /** Aktywne karty (bez pętli zwrotnej). */
    private const val ADAPTERS = "$WITH_DNS | Where-Object { \$_.Status -eq 'Up' -and \$_.InterfaceDescription -notmatch 'Loopback' }"

    /**
     * Karty tuneli (WireGuard) zostają nietknięte. Gdy WireGuard kieruje cały ruch przez serwer, przepuszcza port 53
     * tylko do adresów z `DNS =` w swojej konfiguracji — DNS karty ustawiony na 127.0.0.1 odciąłby wtedy internet.
     */
    private const val NOT_TUNNEL = "\$_.InterfaceDescription -notmatch '$TUNNEL'"

    /** Skrypty dla administratora — osobno, żeby test na Windows mógł je wykonać z `-WhatIf`. */
    internal fun enableScript(v4: String, v6: String?): String {
        val servers = listOfNotNull(v4, v6).joinToString(",") { "'$it'" }
        return "$ADAPTERS | Where-Object { $NOT_TUNNEL } | ForEach-Object { " +
            "Write-Output (\"karta: \" + \$_.Name); " +
            "Set-DnsClientServerAddress -InterfaceIndex \$_.ifIndex -ServerAddresses ($servers) }; " +
            "Clear-DnsClientCache; Get-DnsClientServerAddress | Format-Table -AutoSize | Out-String -Width 200"
    }

    /**
     * Tunel, któremu starsza wersja wpisała wyłącznie adres Tarczy, też wraca do swoich ustawień. Lista z własną
     * linią `DNS = 127.0.0.1, …` zostaje — jej dalsze serwery działają bez Tarczy.
     */
    internal fun disableScript(): String =
        "$WITH_DNS | Where-Object { $NOT_TUNNEL -or @((Get-DnsClientServerAddress -InterfaceIndex \$_.ifIndex).ServerAddresses | Where-Object { \$_ -notmatch '^(127\\.|::1$)' }).Count -eq 0 } | " +
            "ForEach-Object { Set-DnsClientServerAddress -InterfaceIndex \$_.ifIndex -ResetServerAddresses }; Clear-DnsClientCache"

    /** Kieruje DNS wszystkich aktywnych kart na Tarczę: IPv4 na [v4], IPv6 na [v6] (gdy brak — IPv6 też na [v4]). */
    fun enable(v4: String = "127.0.0.1", v6: String? = "::1"): Boolean = isWindows && elevated(enableScript(v4, v6)) && systemUsesTarcza()

    /** Przywraca DNS z DHCP (stan sprzed Tarczy dla typowej sieci domowej). */
    fun disable(): Boolean = isWindows && elevated(disableScript())

    /** DNS aktywnych kart (bez administratora). */
    fun adapters(): List<AdapterDns> {
        if (!isWindows) return emptyList()
        val (code, out) = ps(
            "$ADAPTERS | ForEach-Object { \$a = \$_; Get-DnsClientServerAddress -InterfaceIndex \$a.ifIndex | ForEach-Object { " +
                "\$a.Name + '|' + \$(if (\$_.AddressFamily -eq 2) { 'IPv4' } else { 'IPv6' }) + '|' + (\$_.ServerAddresses -join ',') + '|' + \$a.InterfaceDescription } }",
        )
        if (code != 0) return emptyList()
        return out.lines().mapNotNull { l ->
            val p = l.trim().split('|', limit = 4)
            if (p.size < 3) null else AdapterDns(p[0], p[1], p[2].split(',').map { it.trim() }.filter { it.isNotEmpty() }, p.getOrElse(3) { "" })
        }
    }

    /** Czy któraś aktywna karta używa Tarczy jako DNS (bez uprawnień administratora). */
    fun systemUsesTarcza(): Boolean = adapters().any { it.family == "IPv4" && it.usesTarcza }

    /** Zapytanie przez resolver Windows (tak jak przeglądarka) — zwraca adresy albo komunikat błędu. */
    fun resolve(name: String): String {
        if (!isWindows) return "nie Windows"
        val (_, out) = ps("try { (Resolve-DnsName -Name '$name' -Type A -DnsOnly -NoHostsFile -QuickTimeout -ErrorAction Stop | Where-Object { \$_.IPAddress }).IPAddress -join ',' } catch { 'BŁĄD: ' + \$_.Exception.Message }", 20)
        return out.trim()
    }

    fun flush() {
        if (isWindows) run("ipconfig", "/flushdns", timeoutSec = 15)
    }

    /** Proces, który trzyma port UDP (np. „svchost.exe (PID 3200)”), albo null. */
    fun portOwner(port: Int): String? {
        if (!isWindows) return null
        val (_, out) = ps(
            "Get-NetUDPEndpoint -LocalPort $port -ErrorAction SilentlyContinue | ForEach-Object { " +
                "\$p = Get-Process -Id \$_.OwningProcess -ErrorAction SilentlyContinue; " +
                "\$s = (Get-CimInstance Win32_Service -Filter \"ProcessId=\$(\$_.OwningProcess)\" -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Name) -join ','; " +
                "\$_.LocalAddress + ' ' + \$p.ProcessName + ' (PID ' + \$_.OwningProcess + \$(if (\$s) { ', usługa ' + \$s } else { '' }) + ')' } | Select-Object -Unique",
        )
        val own = ProcessHandle.current().pid()
        return out.lines().map { it.trim() }.filter { it.isNotEmpty() && "PID $own" !in it }.takeIf { it.isNotEmpty() }?.joinToString("; ")
    }

    /** Ustawienia „bezpiecznego DNS” w Chrome, Edge, Brave i Firefoksie (pliki profilu użytkownika). */
    fun browsers(): List<BrowserDns> {
        val local = System.getenv("LOCALAPPDATA") ?: return emptyList()
        val out = mutableListOf<BrowserDns>()
        listOf(
            "Chrome" to "Google\\Chrome\\User Data", "Edge" to "Microsoft\\Edge\\User Data",
            "Brave" to "BraveSoftware\\Brave-Browser\\User Data", "Opera" to "..\\Roaming\\Opera Software\\Opera Stable",
        ).forEach { (name, dir) ->
            val f = File(File(local, dir), "Local State")
            if (!f.exists()) return@forEach
            val doh = runCatching { JSONObject(f.readText()).optJSONObject("dns_over_https") }.getOrNull()
            out += BrowserDns(name, doh?.optString("mode")?.ifEmpty { null } ?: "automatic", doh?.optString("templates")?.ifEmpty { null })
        }
        System.getenv("APPDATA")?.let { roaming ->
            File(roaming, "Mozilla\\Firefox\\Profiles").listFiles()?.forEach { prof ->
                val prefs = File(prof, "prefs.js").takeIf { it.exists() }?.readText() ?: return@forEach
                val mode = Regex("\"network\\.trr\\.mode\",\\s*(\\d)").find(prefs)?.groupValues?.get(1)
                val uri = Regex("\"network\\.trr\\.uri\",\\s*\"([^\"]+)\"").find(prefs)?.groupValues?.get(1)
                out += BrowserDns("Firefox (${prof.name.substringAfter('.')})", when (mode) { "2" -> "automatic"; "3" -> "secure"; "5" -> "off"; else -> "default" }, uri)
            }
        }
        return out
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
