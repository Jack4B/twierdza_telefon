package io.github.jack4b.shield.desktop

import com.sun.jna.Memory
import com.sun.jna.platform.win32.IPHlpAPI
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinError
import com.sun.jna.platform.win32.Winevt
import com.sun.jna.platform.win32.Wevtapi
import com.sun.jna.ptr.IntByReference
import java.util.Base64

/** Program, którego Tarcza nie filtruje. Rozpoznawany po nazwie pliku: ścieżka zmienia się przy aktualizacjach. */
data class FreeProgram(val exe: String, val path: String?) {
    val name: String get() = displayName(exe, path)

    companion object {
        /** „localsend_app.exe” → „Localsend”, a z folderu o tej samej nazwie pisownia programu: „LocalSend”. */
        fun displayName(exe: String, path: String? = null): String {
            val base = exe.removeSuffix(".exe").removeSuffix(".EXE").removeSuffix("_app").replace('_', ' ').trim().ifEmpty { exe }
            return path?.split('\\')?.dropLast(1)?.lastOrNull { it.equals(base, true) && it != it.lowercase() } ?: base.replaceFirstChar { it.uppercase() }
        }
    }
}

/** Program działający teraz: do wyboru z listy. [listens]: czeka na połączenia z innych urządzeń (jak LocalSend). */
data class RunningProgram(val exe: String, val path: String?, val window: Boolean, val listens: Boolean = false) {
    val name: String get() = FreeProgram.displayName(exe, path)
}

/** Pytanie o domenę z dziennika Windows: który proces o co pytał. */
data class DnsAsk(val record: Long, val pid: Long, val host: String)

/**
 * „Programy bez filtra”. Serwer DNS nie wie, kto pyta: wszystkie zapytania wysyła mu usługa Windows. Nazwę procesu zna
 * tylko dziennik „DNS Client Events”, a wpis pojawia się po około sekundzie — za późno na decyzję o tym jednym pytaniu.
 * Dlatego Tarcza **zapamiętuje domeny**, o które pytał wybrany program i które zostały zablokowane, i przepuszcza je,
 * dopóki ten program działa. Groźne strony i własne reguły „blokuj” zostają zablokowane. Filtr stron (HTTPS) zna proces
 * od razu, z tabeli połączeń, więc tam program jest pomijany w całości.
 */
class Programs(private val store: Store, private val blocker: Blocker) {
    @Volatile private var pids: Map<Long, String> = emptyMap()
    private var lastRecord = -1L

    fun list(): List<FreeProgram> = (store.ss(SECTION, "list") ?: emptySet()).map { e -> FreeProgram(e.substringBefore('\t'), e.substringAfter('\t', "").ifEmpty { null }) }
        .sortedBy { it.name.lowercase() }

    fun add(p: FreeProgram) {
        store.setSs(SECTION, "list", (list().filterNot { it.exe.equals(p.exe, true) } + p).map { "${it.exe}\t${it.path.orEmpty()}" }.toSet())
    }

    fun remove(exe: String) {
        store.setSs(SECTION, "list", list().filterNot { it.exe.equals(exe, true) }.map { "${it.exe}\t${it.path.orEmpty()}" }.toSet())
        store.setSs(SECTION, "domains", entries().filterNot { it.first.equals(exe, true) }.map { "${it.first}\t${it.second}" }.toSet())
        publish()
    }

    /** Dziennik Windows włączyła Tarcza, więc wyłączy go przy usuwaniu ostatniego programu. */
    var ownsLog: Boolean
        get() = store.bool(SECTION, "owns_log") ?: false
        set(v) = store.setBool(SECTION, "owns_log", v)

    private fun entries(): List<Pair<String, String>> = (store.ss(SECTION, "domains") ?: emptySet()).map { it.substringBefore('\t') to it.substringAfter('\t', "") }.filter { it.second.isNotEmpty() }
    fun domains(exe: String): List<String> = entries().filter { it.first.equals(exe, true) }.map { it.second }.sorted()

    val running: Boolean get() = pids.isNotEmpty()
    fun isRunning(exe: String) = pids.values.any { it.equals(exe, true) }
    fun isFree(pid: Long?): Boolean = pid != null && pid in pids

    /** Co 2 s: które z wybranych programów działają. */
    fun onProcesses(procs: List<Proc>) {
        val chosen = list().map { it.exe.lowercase() }.toSet()
        val now = if (chosen.isEmpty()) emptyMap() else procs.filter { it.exe.lowercase() in chosen }.associate { it.pid to it.exe.lowercase() }
        if (now != pids) {
            pids = now
            publish()
        }
    }

    /** Domeny wybranych programów, które teraz działają → [Blocker.programHosts]. */
    private fun publish() {
        val live = pids.values.toSet()
        blocker.programHosts = if (live.isEmpty()) emptySet() else entries().filter { it.first.lowercase() in live }.map { it.second }.toSet()
    }

    /** Nowe wpisy dziennika (od najnowszych). Zapamiętuje tylko to, co było zablokowane jako reklama lub tracker. */
    fun onAsks(asks: List<DnsAsk>): Int {
        val newest = asks.maxOfOrNull { it.record } ?: return 0
        // Pierwszy odczyt po starcie (albo dziennik wyczyszczony) tylko ustala miejsce, od którego czytamy.
        val from = if (lastRecord < 0 || newest < lastRecord) newest else lastRecord
        lastRecord = newest
        val fresh = asks.filter { it.record > from }
        val known = entries().toMutableSet()
        val added = fresh.mapNotNull { a ->
            val exe = pids[a.pid] ?: return@mapNotNull null
            val host = a.host.lowercase().trimEnd('.')
            (exe to host).takeIf { it !in known && known.count { k -> k.first == exe } < MAX_DOMAINS && blocker.blockedForProgram(host, browser = exe in RemoteTools.BROWSERS) }?.also { known += it }
        }
        if (added.isNotEmpty()) {
            store.setSs(SECTION, "domains", known.map { "${it.first}\t${it.second}" }.toSet())
            publish()
        }
        return added.size
    }

    /** Jeden przebieg: czyta dziennik tylko wtedy, gdy któryś z wybranych programów działa. */
    fun tick(): Int = if (running) onAsks(DnsLog.read(lastRecord)) else 0

    companion object {
        const val SECTION = "programs"
        const val PERIOD_MS = 1_000L
        const val MAX_DOMAINS = 300
    }
}

/** Dziennik „DNS Client Events” (Podgląd zdarzeń). Włącza go administrator, czyta każdy zalogowany użytkownik. */
object DnsLog {
    const val CHANNEL = "Microsoft-Windows-DNS-Client/Operational"
    private const val KEY = "HKLM\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\WINEVT\\Channels\\$CHANNEL"

    fun enabled(): Boolean = WinDns.isWindows && WinDns.run("reg", "query", KEY, "/v", "Enabled", timeoutSec = 15).second.lines().any { it.trim().endsWith("0x1") }

    fun script(on: Boolean) = "wevtutil sl '$CHANNEL' /e:$on /q:true"

    private val record = Regex("<EventRecordID>(\\d+)")
    private val process = Regex("<Execution ProcessID=['\"](\\d+)")
    private val name = Regex("<Data Name=['\"]QueryName['\"]>([^<]+)")

    fun parse(xml: String): DnsAsk? {
        val r = record.find(xml)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        val p = process.find(xml)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        val h = name.find(xml)?.groupValues?.get(1) ?: return null
        return DnsAsk(r, p, h)
    }

    /** Pytania (zdarzenie 3006) nowsze niż [after], od najnowszego; przy [after] < 0 tylko najnowsze. */
    fun read(after: Long, max: Int = 400): List<DnsAsk> {
        if (!WinDns.isWindows) return emptyList()
        val api = Wevtapi.INSTANCE
        val q = api.EvtQuery(null, CHANNEL, "*[System[(EventID=3006)]]", Winevt.EVT_QUERY_FLAGS.EvtQueryChannelPath or Winevt.EVT_QUERY_FLAGS.EvtQueryReverseDirection) ?: return emptyList()
        val out = ArrayList<DnsAsk>()
        try {
            val batch = arrayOfNulls<Winevt.EVT_HANDLE>(32)
            val got = IntByReference()
            var go = true
            while (go && out.size < max && api.EvtNext(q, batch.size, batch, 1_000, 0, got)) {
                for (i in 0 until got.value) {
                    val h = batch[i] ?: continue
                    val ask = if (go) runCatching { parse(render(h)) }.getOrNull() else null
                    api.EvtClose(h)
                    if (ask != null) out += ask
                    if (ask != null && (after < 0 || ask.record <= after)) go = false
                }
            }
        } finally {
            api.EvtClose(q)
        }
        return out
    }

    private fun render(h: Winevt.EVT_HANDLE): String {
        val used = IntByReference()
        val props = IntByReference()
        var mem = Memory(4_096)
        if (!Wevtapi.INSTANCE.EvtRender(null, h, Winevt.EVT_RENDER_FLAGS.EvtRenderEventXml, mem.size().toInt(), mem, used, props)) {
            if (Kernel32.INSTANCE.GetLastError() != WinError.ERROR_INSUFFICIENT_BUFFER) return ""
            mem = Memory(used.value.toLong())
            if (!Wevtapi.INSTANCE.EvtRender(null, h, Winevt.EVT_RENDER_FLAGS.EvtRenderEventXml, mem.size().toInt(), mem, used, props)) return ""
        }
        return mem.getWideString(0)
    }
}

/** Tabela połączeń TCP Windows (bez administratora): do kogo należy połączenie i kto czeka na połączenia z sieci. */
object TcpOwners {
    data class Row(val state: Int, val localAddress: Int, val localPort: Int, val remotePort: Int, val pid: Long)

    private const val LISTEN = 2
    private const val LOOPBACK = 127 // pierwszy bajt adresu (kolejność sieciowa)

    fun rows(): List<Row> {
        if (!WinDns.isWindows) return emptyList()
        val size = IntByReference()
        val api = IPHlpAPI.INSTANCE
        api.GetExtendedTcpTable(null, size, false, IPHlpAPI.AF_INET, IPHlpAPI.TCP_TABLE_CLASS.TCP_TABLE_OWNER_PID_ALL, 0)
        repeat(3) {
            // Zapas: między odczytem rozmiaru i tabeli mogą przybyć połączenia.
            val mem = Memory(size.value + 2_048L)
            size.value = mem.size().toInt()
            if (api.GetExtendedTcpTable(mem, size, false, IPHlpAPI.AF_INET, IPHlpAPI.TCP_TABLE_CLASS.TCP_TABLE_OWNER_PID_ALL, 0) == WinError.NO_ERROR) {
                // MIB_TCPROW_OWNER_PID: stan, adres, port, adres zdalny, port zdalny, PID (po 4 bajty).
                return (0 until mem.getInt(0)).map { i ->
                    val at = 4L + i * 24L
                    Row(mem.getInt(at), mem.getInt(at + 4), port(mem.getInt(at + 8)), port(mem.getInt(at + 16)), mem.getInt(at + 20).toLong() and 0xFFFFFFFFL)
                }
            }
        }
        return emptyList()
    }

    /** Port jest zapisany w kolejności sieciowej w dwóch młodszych bajtach. */
    internal fun port(raw: Int) = ((raw and 0xFF) shl 8) or ((raw shr 8) and 0xFF)

    /** Proces po drugiej stronie połączenia z lokalnym serwerem Tarczy. */
    fun pidOf(clientPort: Int, serverPort: Int, rows: List<Row> = rows()): Long? =
        rows.firstOrNull { it.localPort == clientPort && it.remotePort == serverPort }?.pid

    fun listeners(rows: List<Row> = rows()): Set<Long> = rows.filter { it.state == LISTEN && (it.localAddress and 0xFF) != LOOPBACK }.map { it.pid }.toSet()
}

/** Działające programy użytkownika (bez części Windows i samej Tarczy), z oknem na początku. */
object ProgramPicker {
    fun running(procs: List<Proc> = WinProcesses.list(), windows: List<Win> = WinProcesses.windows(), listeners: Set<Long> = TcpOwners.listeners(), path: (Long) -> String? = ::pathOf): List<RunningProgram> {
        val withWindow = windows.map { it.pid }.toSet()
        val own = ProcessHandle.current().pid()
        return procs.filter { it.pid != own && it.pid > 4 }.mapNotNull { p -> path(p.pid)?.takeUnless(::isWindowsPart)?.let { Triple(p, it, p.pid in withWindow) } }
            .groupBy { it.first.exe.lowercase() }
            .map { (_, g) -> RunningProgram(g[0].first.exe, g[0].second, g.any { it.third }, g.any { it.first.pid in listeners }) }
            .sortedWith(compareByDescending<RunningProgram> { it.window }.thenByDescending { it.listens }.thenBy { it.name.lowercase() })
    }

    private fun isWindowsPart(path: String): Boolean = path.lowercase().let { p -> (System.getenv("SystemRoot") ?: "C:\\Windows").lowercase().let { p.startsWith("$it\\") } || p.endsWith("\\tarcza.exe") }

    private fun pathOf(pid: Long): String? = ProcessHandle.of(pid).flatMap { it.info().command() }.orElse(null)
}

/** Reguła Zapory Windows dla jednego programu (tylko połączenia przychodzące). */
data class FwRule(val allow: Boolean, val profiles: Int, val protocol: Int)

/** Co Zapora Windows robi z połączeniami z innych urządzeń do programu. */
enum class LanAccess { ALLOWED, ASKED_AND_BLOCKED, NOT_ALLOWED, UNKNOWN }

/**
 * Dostęp z sieci domowej. Zapora Windows blokuje połączenia przychodzące do programów bez zgody, a „Anuluj” w jej oknie
 * tworzy regułę „blokuj”, która wygrywa z każdym zezwoleniem. Tarcza niczego tu sama nie zmienia: pokazuje stan
 * i na kliknięcie (z oknem administratora) zezwala programowi na połączenia **tylko z tej samej sieci** (LocalSubnet).
 */
object LanFirewall {
    private const val TCP = 6
    private const val UDP = 17
    private const val ANY = 256

    /** Nazwa widoczna w Zaporze Windows; sama nazwa pliku bez znaków, które coś znaczą w skrypcie. */
    fun ruleName(exe: String) = "Tarcza: " + exe.lowercase().filter { it.isLetterOrDigit() || it in "._-" } + " w sieci lokalnej"

    /** Reguły dotyczą programu w aktywnym profilu sieci; „blokuj” zawsze wygrywa. */
    fun access(activeProfiles: Int, rules: List<FwRule>): LanAccess {
        val here = rules.filter { it.profiles and activeProfiles != 0 }
        fun covers(proto: Int) = here.any { it.allow && (it.protocol == proto || it.protocol == ANY) }
        return when {
            here.any { !it.allow } -> LanAccess.ASKED_AND_BLOCKED
            covers(TCP) && covers(UDP) -> LanAccess.ALLOWED
            else -> LanAccess.NOT_ALLOWED
        }
    }

    /** Ścieżka w Base64: nazwa pliku z apostrofem nie może dopisać niczego do skryptu administratora. */
    private fun literal(s: String) = "[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('${Base64.getEncoder().encodeToString(s.toByteArray())}'))"

    /** Zapora odrzuca ścieżki skrócone („C:\\Users\\JANKOW~1”), a reguły zapisuje i porównuje z pełną. */
    private fun fullPath(path: String): String = runCatching { java.nio.file.Path.of(path).toRealPath().toString() }.getOrDefault(path)

    private fun rulesOf(path: String) = "\$p = ${literal(fullPath(path))}; \$fw = New-Object -ComObject HNetCfg.FwPolicy2; " +
        "\$mine = @(\$fw.Rules | Where-Object { \$_.ApplicationName -and \$_.Direction -eq 1 -and \$_.Enabled -and [Environment]::ExpandEnvironmentVariables(\$_.ApplicationName) -eq \$p })"

    internal fun checkScript(path: String) = "${rulesOf(path)}; 'AKTYWNE ' + \$fw.CurrentProfileTypes; \$mine | ForEach-Object { 'REGULA ' + \$_.Action + ' ' + \$_.Profiles + ' ' + \$_.Protocol }"

    internal fun parse(out: String): LanAccess {
        val lines = out.lines().map { it.trim().split(' ') }
        val active = lines.firstOrNull { it[0] == "AKTYWNE" }?.getOrNull(1)?.toIntOrNull() ?: return LanAccess.UNKNOWN
        return access(active, lines.filter { it[0] == "REGULA" && it.size == 4 }.mapNotNull { l -> FwRule(l[1] == "1", l[2].toIntOrNull() ?: return@mapNotNull null, l[3].toIntOrNull() ?: return@mapNotNull null) })
    }

    fun check(path: String?): LanAccess = if (path == null || !WinDns.isWindows) LanAccess.UNKNOWN else parse(WinDns.ps(checkScript(path)).second)

    /**
     * Wyłącza (nie usuwa) reguły „blokuj” tego programu i dodaje zezwolenie dla urządzeń z tej samej sieci. Przez COM, jak
     * odczyt: moduł NetSecurity ładuje się wiele razy dłużej.
     */
    internal fun allowScript(p: FreeProgram): String {
        val path = requireNotNull(p.path)
        return "${rulesOf(path)}; \$mine | Where-Object { \$_.Action -eq 0 } | ForEach-Object { \$_.Enabled = \$false }; " +
            "${removeScript(p.exe)}; " +
            "\$r = New-Object -ComObject HNetCfg.FWRule; \$r.Name = '${ruleName(p.exe)}'; \$r.Description = 'Dodane w Tarczy: Programy bez filtra'; " +
            "\$r.ApplicationName = \$p; \$r.Direction = 1; \$r.Action = 1; \$r.Protocol = $ANY; \$r.RemoteAddresses = 'LocalSubnet'; \$r.Profiles = 0x7FFFFFFF; \$r.Enabled = \$true; " +
            "\$fw.Rules.Add(\$r)"
    }

    private fun own(exe: String) = "@(\$fw.Rules | Where-Object { \$_.Name -eq '${ruleName(exe)}' })"

    internal fun removeScript(exe: String) = "\$fw = New-Object -ComObject HNetCfg.FwPolicy2; ${own(exe)} | ForEach-Object { \$fw.Rules.Remove(\$_.Name) }"

    fun hasOwnRule(exe: String): Boolean = WinDns.isWindows &&
        WinDns.ps("\$fw = New-Object -ComObject HNetCfg.FwPolicy2; 'ILE ' + ${own(exe)}.Count").second.lines().any { it.trim().startsWith("ILE ") && it.trim() != "ILE 0" }
}
