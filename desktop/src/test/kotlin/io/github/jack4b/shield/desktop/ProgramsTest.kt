package io.github.jack4b.shield.desktop

import io.github.jack4b.shield.engine.dns.DnsQuery
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Windows 3.8.0: programy bez filtra i dostęp z domowej sieci. */
class ProgramsTest {
    private val dir: File = Files.createTempDirectory("tarcza").toFile()
    private val store = Store(File(dir, "tarcza.json"))
    private var upstream = byteArrayOf(93, 1, 2, 3)
    private val b = Blocker(store, File(dir, "lists"), port = 0).apply {
        dohCall = { _, q -> DnsQuery.parse(q)!!.addressResponse(upstream, null) }
        store.setSs("adblock", "lists", setOf("majkiit_ads", "cert_polska"))
        listFile("majkiit_ads").apply { parentFile.mkdirs() }.writeText("0.0.0.0 telemetry.gra.pl\n0.0.0.0 ads.example.pl\n0.0.0.0 zla-strona.top\n")
        listFile("cert_polska").writeText("zla-strona.top\n")
        rebuild()
    }
    private val programs = Programs(store, b)
    private val game = Proc(50, "Gra.exe")
    private var record = 100L

    private fun ask(host: String): String? = Blocker.firstA(b.answer(Blocker.buildQuery(host, DnsQuery.TYPE_A))!!)

    /** Program pyta o domenę: odpowiedź Tarczy, a chwilę później wpis w dzienniku Windows. */
    private fun asks(pid: Long, host: String): String? = ask(host).also { programs.onAsks(listOf(DnsAsk(++record, pid, host))) }

    private fun start() {
        programs.add(FreeProgram("gra.exe", "C:\\Gry\\gra.exe"))
        programs.onProcesses(listOf(game, Proc(60, "chrome.exe")))
        programs.onAsks(listOf(DnsAsk(record, 1, "cokolwiek.pl")))
    }

    @Test
    fun `zablokowana domena programu dziala od nastepnego pytania, tylko gdy program jest wlaczony`() {
        start()
        assertEquals("0.0.0.0", asks(50, "telemetry.gra.pl"))
        assertEquals("93.1.2.3", ask("telemetry.gra.pl"))
        assertEquals("Program bez filtra", b.state.value.log.first().reason)
        assertEquals(listOf("telemetry.gra.pl"), programs.domains("gra.exe"))
        programs.onProcesses(listOf(Proc(60, "chrome.exe")))
        assertEquals("0.0.0.0", ask("telemetry.gra.pl"))
        // Zapamiętane także po ponownym uruchomieniu Tarczy: program nie musi znowu czekać.
        val again = Programs(Store(File(dir, "tarcza.json")), b).apply { onProcesses(listOf(Proc(51, "GRA.EXE"))) }
        assertTrue(again.running)
        assertEquals("93.1.2.3", ask("telemetry.gra.pl"))
    }

    @Test
    fun `blokady innych programow zostaja`() {
        start()
        assertEquals("0.0.0.0", asks(60, "ads.example.pl"))
        assertEquals("0.0.0.0", ask("ads.example.pl"))
        // Domena, której nikt nie zablokował, nie jest zapamiętywana: lista nie jest historią programu.
        asks(50, "www.gra.pl")
        assertEquals(emptyList(), programs.domains("gra.exe"))
    }

    @Test
    fun `grozna strona i wlasna regula zostaja zablokowane`() {
        start()
        asks(50, "zla-strona.top")
        assertEquals("0.0.0.0", ask("zla-strona.top"))
        asks(50, "telemetry.gra.pl")
        b.setUserRule("gra.pl", block = true)
        assertEquals("0.0.0.0", ask("telemetry.gra.pl"))
        // Domena programu trafiła później na listę zagrożeń.
        b.setUserRule("gra.pl", block = null)
        assertEquals("93.1.2.3", ask("telemetry.gra.pl"))
        b.listFile("cert_polska").writeText("telemetry.gra.pl\n")
        b.rebuild()
        assertEquals("0.0.0.0", ask("telemetry.gra.pl"))
    }

    @Test
    fun `adres w sieci domowej tylko dla programu, nie dla przegladarki`() {
        start()
        programs.add(FreeProgram("chrome.exe", null))
        programs.onProcesses(listOf(game, Proc(60, "chrome.exe")))
        upstream = byteArrayOf(192.toByte(), 168.toByte(), 1, 20)
        asks(60, "serwer.multimedia.example")
        assertEquals(emptyList(), programs.domains("chrome.exe"))
        asks(50, "serwer.multimedia.example")
        assertEquals("192.168.1.20", ask("serwer.multimedia.example"))
    }

    @Test
    fun `stare wpisy dziennika i wyczyszczony dziennik nic nie odblokowuja`() {
        programs.add(FreeProgram("gra.exe", null))
        programs.onProcesses(listOf(game))
        ask("telemetry.gra.pl")
        assertEquals(0, programs.onAsks(listOf(DnsAsk(500, 50, "telemetry.gra.pl"))), "pierwszy odczyt tylko ustala miejsce")
        assertEquals(0, programs.onAsks(listOf(DnsAsk(3, 50, "telemetry.gra.pl"))), "numery od nowa")
        assertEquals(1, programs.onAsks(listOf(DnsAsk(4, 50, "telemetry.gra.pl"), DnsAsk(3, 50, "x.pl"))))
        programs.remove("gra.exe")
        assertEquals(emptyList(), programs.list())
        assertEquals("0.0.0.0", ask("telemetry.gra.pl"))
    }

    @Test
    fun `wpis dziennika Windows`() {
        val xml = "<Event xmlns='http://schemas.microsoft.com/win/2004/08/events/event'><System><Provider Name='Microsoft-Windows-DNS-Client'/><EventID>3006</EventID>" +
            "<EventRecordID>202</EventRecordID><Correlation/><Execution ProcessID='8220' ThreadID='12'/></System><EventData><Data Name='QueryName'>probe.example.com</Data><Data Name='QueryType'>1</Data></EventData></Event>"
        assertEquals(DnsAsk(202, 8220, "probe.example.com"), DnsLog.parse(xml))
        assertNull(DnsLog.parse("<Event/>"))
    }

    @Test
    fun `zapora - blokuj wygrywa, a zgoda musi obejmowac TCP i UDP w tej sieci`() {
        val private = 2
        val public = 4
        val all = 0x7FFFFFFF
        assertEquals(LanAccess.NOT_ALLOWED, LanFirewall.access(private, emptyList()))
        assertEquals(LanAccess.ALLOWED, LanFirewall.access(private, listOf(FwRule(true, all, 256))))
        assertEquals(LanAccess.ALLOWED, LanFirewall.access(private, listOf(FwRule(true, private, 6), FwRule(true, private, 17))))
        assertEquals(LanAccess.NOT_ALLOWED, LanFirewall.access(public, listOf(FwRule(true, private, 6), FwRule(true, private, 17))))
        assertEquals(LanAccess.NOT_ALLOWED, LanFirewall.access(private, listOf(FwRule(true, private, 6))))
        assertEquals(LanAccess.ASKED_AND_BLOCKED, LanFirewall.access(public, listOf(FwRule(true, all, 256), FwRule(false, public, 17))))
        assertEquals(LanAccess.ALLOWED, LanFirewall.parse("AKTYWNE 2\r\nREGULA 1 2147483647 256\r\n"))
        assertEquals(LanAccess.UNKNOWN, LanFirewall.parse(""))
    }

    @Test
    fun `nazwa pliku nie dopisze niczego do skryptu administratora`() {
        val evil = FreeProgram("x'; Remove-Item C:\\ #’.exe", "C:\\a’; calc; '\\x.exe")
        val script = LanFirewall.allowScript(evil) + LanFirewall.checkScript(evil.path!!) + LanFirewall.ruleName(evil.exe)
        listOf("calc", "Remove-Item", "’").forEach { assertFalse(it in script, it) }
        assertEquals("Localsend", FreeProgram("localsend_app.exe", null).name)
        assertEquals("LocalSend", FreeProgram("localsend_app.exe", "C:\\Program Files\\LocalSend\\localsend_app.exe").name)
    }

    @Test
    fun `filtr stron pomija program z listy, a innym dalej blokuje`() {
        val m = AppModel(store, b, CoroutineScope(Dispatchers.Unconfined), WebShield(store, b, File(dir, "web")))
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { target ->
            Thread { runCatching { while (true) target.accept().use { it.getOutputStream().write("hej".toByteArray()) } } }.apply { isDaemon = true }.start()
            assertTrue(m.web.start())
            b.setUserRule("localhost", block = true)
            fun connect(): String = Socket("127.0.0.1", m.web.state.value.port).use { s ->
                s.soTimeout = 5_000
                s.getOutputStream().write("CONNECT localhost:${target.localPort} HTTP/1.1\r\n\r\n".toByteArray())
                s.getInputStream().bufferedReader().readLine()
            }
            try {
                assertTrue("403" in connect())
                m.web.freeClient = { true }
                assertTrue("200" in connect())
            } finally {
                m.web.stop()
            }
        }
    }

    @Test
    fun `lista do wyboru bez czesci Windows i z programami z oknem na gorze`() {
        val paths = mapOf(1L to "C:\\Windows\\System32\\svchost.exe", 5L to "C:\\Windows\\System32\\svchost.exe", 6L to "C:\\Tools\\sync.exe", 7L to "C:\\LocalSend\\localsend_app.exe", 8L to "C:\\LocalSend\\localsend_app.exe")
        val out = ProgramPicker.running(
            listOf(Proc(5, "svchost.exe"), Proc(6, "sync.exe"), Proc(7, "localsend_app.exe"), Proc(8, "localsend_app.exe"), Proc(9, "chroniony.exe")),
            listOf(Win(8, "LocalSend")), listeners = setOf(7), path = paths::get,
        )
        assertEquals(listOf("localsend_app.exe", "sync.exe"), out.map { it.exe })
        assertTrue(out[0].window && out[0].listens)
        assertFalse(out[1].window || out[1].listens)
    }

    @Test
    fun `kopia z telefonu nie kasuje listy programow`() {
        programs.add(FreeProgram("gra.exe", null))
        store.importBackup("""{"format":"tarcza-backup","version":1,"callRules":[],"messageRules":[]}""", null)
        assertEquals(listOf("gra.exe"), programs.list().map { it.exe })
    }

    // ---- prawdziwy Windows (job wydania)

    @Test
    fun `tabela polaczen Windows zna wlasciciela`() {
        if (!WinDns.isWindows) return
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { srv ->
            Socket("127.0.0.1", srv.localPort).use { c ->
                assertEquals(ProcessHandle.current().pid(), TcpOwners.pidOf(c.localPort, srv.localPort))
            }
            assertFalse(ProcessHandle.current().pid() in TcpOwners.listeners(), "sama pętla zwrotna to nie sieć")
        }
        ServerSocket(0).use { any ->
            println("nasłuch ${any.localPort}: ${TcpOwners.listeners().size} procesów")
        }
        assertTrue(ProgramPicker.running().isNotEmpty())
    }

    /** Zmienia ustawienia maszyny, dlatego tylko w GitHub Actions; na końcu wszystko wraca. */
    @Test
    fun `dziennik DNS i zapora na prawdziwym Windows`() {
        if (!WinDns.isWindows || System.getenv("GITHUB_ACTIONS") != "true") return
        val was = DnsLog.enabled()
        val curl = File(System.getenv("SystemRoot"), "System32\\curl.exe").absolutePath
        try {
            assertEquals(0, WinDns.ps(DnsLog.script(true)).first)
            assertTrue(DnsLog.enabled())
            WinDns.resolve("start.example.com")
            Thread.sleep(1_500)
            val from = assertNotNull(DnsLog.read(-1).maxOfOrNull { it.record }, "dziennik pusty")
            val host = "tarcza${System.currentTimeMillis()}.example.com"
            val p = ProcessBuilder(curl, "-s", "-m", "5", "http://$host").start()
            val t0 = System.nanoTime()
            var hit: DnsAsk? = null
            while (hit == null && System.nanoTime() - t0 < 10_000_000_000L) {
                hit = DnsLog.read(from).firstOrNull { it.host == host }
                if (hit == null) Thread.sleep(100)
            }
            println("dziennik: ${hit} po ${(System.nanoTime() - t0) / 1_000_000} ms, curl ${p.pid()}")
            assertEquals(p.pid(), hit?.pid)
        } finally {
            if (!was) WinDns.ps(DnsLog.script(false))
        }
        assertEquals(was, DnsLog.enabled())

        // Reguła „blokuj”, jaką tworzy „Anuluj” w oknie zapory, i trzy rodzaje ścieżek: zwykła, z apostrofem, skrócona (8.3).
        val long = dir.toPath().toRealPath().toFile()
        val files = listOf(File(long, "program.exe"), File(long, "pro'gram testowy.exe"), File(dir, "pro'gram testowy.exe"))
        files.forEach { it.writeBytes(File(curl).readBytes()) }
        fun fw(script: String) = WinDns.ps("\$Error.Clear(); $script; 'BLEDY=' + \$Error.Count + ' ' + (\$Error -join ';')", 60).second
        val bad = files.mapNotNull { exe ->
            val p = FreeProgram(exe.name, exe.absolutePath)
            runCatching {
                assertEquals(LanAccess.NOT_ALLOWED, LanFirewall.check(p.path))
                // Ten sam skrypt z odwróconym działaniem = reguła „blokuj”.
                val block = LanFirewall.allowScript(p).replace("\$r.Action = 1", "\$r.Action = 0").replace(LanFirewall.ruleName(p.exe), "Tarcza-test")
                val made = fw(block)
                assertEquals(LanAccess.ASKED_AND_BLOCKED, LanFirewall.check(p.path), "blokada: $made")
                val out = fw(LanFirewall.allowScript(p))
                assertTrue("BLEDY=0" in out, out)
                assertEquals(LanAccess.ALLOWED, LanFirewall.check(p.path), out)
                assertTrue(LanFirewall.hasOwnRule(p.exe))
                val scope = WinDns.ps("(New-Object -ComObject HNetCfg.FwPolicy2).Rules | Where-Object { \$_.Name -eq '${LanFirewall.ruleName(p.exe)}' } | ForEach-Object { \$_.RemoteAddresses }").second
                assertEquals("LocalSubnet", scope.trim())
            }.exceptionOrNull().also {
                fw("${LanFirewall.removeScript(p.exe)}; \$fw.Rules.Remove('Tarcza-test')")
            }?.let { "${p.path}: ${it.message}" } ?: if (LanFirewall.hasOwnRule(p.exe)) "${p.path}: reguła została" else null
        }
        assertEquals(emptyList(), bad)
    }
}
