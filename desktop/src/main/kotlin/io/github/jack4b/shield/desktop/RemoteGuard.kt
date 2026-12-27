package io.github.jack4b.shield.desktop

import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.Tlhelp32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.ptr.IntByReference
import io.github.jack4b.shield.engine.security.BankSites

/** Program do zdalnego pulpitu. [exes]: początki nazw plików; [session]: pliki działające tylko podczas połączenia. */
data class RemoteTool(val name: String, val exes: List<String>, val session: List<String> = emptyList())

data class Proc(val pid: Long, val exe: String)

/** Widoczne okno (także zminimalizowane). */
data class Win(val pid: Long, val title: String)

/** Zdalny pulpit działający na oczach użytkownika; [pids] = wszystkie procesy tego programu. */
data class ActiveRemote(val name: String, val pids: Set<Long>)

data class RemoteWarning(val tool: String, val bank: String, val example: Boolean = false)

object RemoteTools {
    val ALL = listOf(
        RemoteTool("AnyDesk", listOf("anydesk")),
        RemoteTool("TeamViewer", listOf("teamviewer"), session = listOf("teamviewer_desktop")),
        RemoteTool("Szybka pomoc Windows", listOf("quickassist.exe")),
        RemoteTool("Pomoc zdalna Windows", listOf("msra.exe")),
        RemoteTool("RustDesk", listOf("rustdesk")),
        RemoteTool("UltraViewer", listOf("ultraviewer")),
        RemoteTool("Supremo", listOf("supremo")),
        RemoteTool("HopToDesk", listOf("hoptodesk")),
        RemoteTool("Ammyy Admin", listOf("aa_v")),
        RemoteTool("LogMeIn Rescue", listOf("support-logmeinrescue", "lmi_rescue")),
        RemoteTool("ScreenConnect", listOf("screenconnect.")),
        RemoteTool("Zoho Assist", listOf("za_connect", "zohoassist")),
        RemoteTool("Splashtop", listOf("splashtop")),
        RemoteTool("AeroAdmin", listOf("aeroadmin")),
        RemoteTool("Iperius Remote", listOf("iperiusremote")),
        RemoteTool("ToDesk", listOf("todesk")),
        RemoteTool("AweSun", listOf("awesun", "aweray")),
        RemoteTool("DWService", listOf("dwagent")),
        RemoteTool("Getscreen", listOf("getscreen")),
        RemoteTool("Pulpit zdalny Chrome", listOf("remoting_desktop", "remoting_assistance_host"), session = listOf("remoting_desktop", "remoting_assistance_host")),
    )

    private val BROWSERS = listOf("chrome.exe", "msedge.exe", "firefox.exe", "opera.exe", "brave.exe", "vivaldi.exe", "chromium.exe", "librewolf.exe", "waterfox.exe", "zen.exe", "arc.exe", "duckduckgo.exe", "iexplore.exe")

    fun byExe(exe: String): RemoteTool? = exe.lowercase().let { e -> ALL.firstOrNull { t -> t.exes.any(e::startsWith) } }

    /**
     * Zainstalowany AnyDesk czy TeamViewer ma usługę działającą zawsze, więc sam proces nic nie znaczy.
     * Liczy się otwarte okno programu albo proces, który istnieje tylko podczas połączenia.
     */
    fun active(procs: List<Proc>, windows: List<Win>): List<ActiveRemote> {
        val exe = procs.associate { it.pid to it.exe.lowercase() }
        val found = LinkedHashSet<RemoteTool>()
        val renamed = HashMap<RemoteTool, Long>()
        procs.forEach { p -> byExe(p.exe)?.let { t -> if (t.session.any(p.exe.lowercase()::startsWith)) found += t } }
        windows.forEach { w ->
            val e = exe[w.pid] ?: return@forEach
            val tool = byExe(e)
            if (tool != null) {
                found += tool
            } else if (e != "explorer.exe" && e !in BROWSERS) {
                // Oszuści zmieniają nazwę pliku („PomocBanku.exe”), ale okno nadal nazywa się tak samo.
                ALL.firstOrNull { it.name.equals(w.title.trim(), ignoreCase = true) }?.let { found += it; renamed[it] = w.pid }
            }
        }
        return found.map { t -> ActiveRemote(t.name, procs.filter { byExe(it.exe) == t }.map { it.pid }.toSet() + listOfNotNull(renamed[t])) }
    }

    /** Tytuły kart widocznych w oknach przeglądarek. */
    fun browserTitles(procs: List<Proc>, windows: List<Win>): List<String> {
        val pids = procs.filter { it.exe.lowercase() in BROWSERS }.map { it.pid }.toSet()
        return windows.filter { it.pid in pids }.map { it.title }
    }
}

/**
 * Czysta logika strażnika: zdalny pulpit + strona banku = ostrzeżenie, raz na bank, dopóki program działa.
 * Bank rozpoznaje po pytaniach DNS (gdy ochrona jest włączona) i po tytule karty. Pamięta tylko ostatni bank, w pamięci RAM.
 */
class RemoteGuard {
    private var bank: String? = null
    private var bankAt = 0L
    private val lastSeen = HashMap<String, Long>()
    private val warned = HashSet<RemoteWarning>()

    @Synchronized
    fun onHost(host: String, now: Long) {
        BankSites.byHost(host)?.let { bank = it.name; bankAt = now }
    }

    @Synchronized
    fun step(now: Long, active: List<String>, titles: List<String>): RemoteWarning? {
        active.forEach { lastSeen[it] = now }
        lastSeen.entries.removeIf { (tool, at) -> (now - at > SESSION_GAP_MS).also { gone -> if (gone) warned.removeIf { it.tool == tool } } }
        val tool = active.firstOrNull() ?: return null
        val seen = titles.firstNotNullOfOrNull(BankSites::byTitle)?.name
            // Bank otwarty tuż przed połączeniem też się liczy: strona nadal może być zalogowana.
            ?: bank?.takeIf { now - bankAt <= RECENT_MS }
            ?: return null
        val w = RemoteWarning(tool, seen)
        return if (warned.add(w)) w else null
    }

    companion object {
        const val PERIOD_MS = 2_000L
        const val RECENT_MS = 5 * 60_000L

        /** Krótkie zniknięcie okna (ponowne połączenie) to nadal ta sama sesja. */
        const val SESSION_GAP_MS = 60_000L
    }
}

/** Procesy i okna Windows: tanie wywołania systemowe, bez uruchamiania programów i bez uprawnień administratora. */
object WinProcesses {
    fun list(): List<Proc> {
        if (!WinDns.isWindows) return emptyList()
        val k = Kernel32.INSTANCE
        val snap = k.CreateToolhelp32Snapshot(Tlhelp32.TH32CS_SNAPPROCESS, WinDef.DWORD(0))
        if (snap == null || snap == WinNT.INVALID_HANDLE_VALUE) return emptyList()
        try {
            val out = ArrayList<Proc>()
            val e = Tlhelp32.PROCESSENTRY32.ByReference()
            var more = k.Process32First(snap, e)
            while (more) {
                out += Proc(e.th32ProcessID.toLong(), com.sun.jna.Native.toString(e.szExeFile))
                more = k.Process32Next(snap, e)
            }
            return out
        } finally {
            k.CloseHandle(snap)
        }
    }

    fun windows(): List<Win> {
        if (!WinDns.isWindows) return emptyList()
        val u = User32.INSTANCE
        val out = ArrayList<Win>()
        val buf = CharArray(512)
        u.EnumWindows({ h, _ ->
            if (u.IsWindowVisible(h) && u.GetWindowText(h, buf, buf.size) > 0) {
                val pid = IntByReference()
                u.GetWindowThreadProcessId(h, pid)
                out += Win(pid.value.toLong(), com.sun.jna.Native.toString(buf))
            }
            true
        }, null)
        return out
    }

    /** Zamyka procesy programu. Uruchomionych jako administrator Tarcza zamknąć nie może, dlatego wynik sprawdza wywołujący. */
    fun kill(pids: Set<Long>) = pids.forEach { pid ->
        if (pid != ProcessHandle.current().pid()) runCatching { ProcessHandle.of(pid).ifPresent { it.destroyForcibly() } }
    }
}
