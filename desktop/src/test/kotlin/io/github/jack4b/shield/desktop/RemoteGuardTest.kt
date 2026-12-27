package io.github.jack4b.shield.desktop

import io.github.jack4b.shield.engine.dns.DnsQuery
import io.github.jack4b.shield.engine.security.BankSites
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Windows 3.7.0: strażnik zdalnego pulpitu. */
class RemoteGuardTest {
    private val min = 60_000L
    private val chrome = Proc(10, "chrome.exe")
    private val anydesk = Proc(20, "AnyDesk.exe")
    private val anydeskService = Proc(21, "AnyDesk.exe")

    private fun model(): AppModel {
        val dir: File = Files.createTempDirectory("tarcza").toFile()
        val store = Store(File(dir, "tarcza.json"))
        val b = Blocker(store, File(dir, "lists"), port = 0).apply { dohCall = { _, q -> DnsQuery.parse(q)!!.addressResponse(byteArrayOf(93, 1, 2, 3), null) } }
        return AppModel(store, b, CoroutineScope(Dispatchers.Unconfined), WebShield(store, b, File(dir, "web")))
    }

    @Test
    fun `sama usluga w tle to nie zdalny pulpit, liczy sie okno albo proces polaczenia`() {
        fun names(procs: List<Proc>, wins: List<Win>) = RemoteTools.active(procs, wins).map { it.name }
        assertEquals(emptyList(), names(listOf(chrome, anydeskService, Proc(1, "TeamViewer_Service.exe")), listOf(Win(10, "Onet"))))
        assertEquals(listOf("TeamViewer"), names(listOf(Proc(1, "TeamViewer_Service.exe"), Proc(2, "TeamViewer_Desktop.exe")), emptyList()))
        val a = RemoteTools.active(listOf(chrome, anydesk, anydeskService), listOf(Win(20, "AnyDesk"))).single()
        assertEquals(setOf(20L, 21L), a.pids)
        assertEquals(listOf("AnyDesk"), names(listOf(Proc(5, "AnyDesk-1234.exe")), listOf(Win(5, "AnyDesk"))))
    }

    @Test
    fun `plik ze zmieniona nazwa zdradza okno, a strona o AnyDesku i folder nie`() {
        val renamed = RemoteTools.active(listOf(Proc(7, "PomocBanku.exe")), listOf(Win(7, "AnyDesk"))).single()
        assertEquals(ActiveRemote("AnyDesk", setOf(7)), renamed)
        assertTrue(RemoteTools.active(listOf(chrome, Proc(8, "explorer.exe"), Proc(9, "notepad.exe")), listOf(Win(10, "AnyDesk"), Win(8, "AnyDesk"), Win(9, "AnyDesk.txt - Notatnik"))).isEmpty())
    }

    @Test
    fun `bank po adresie i po tytule karty`() {
        assertEquals("mBank", BankSites.byHost("online.mbank.pl.")?.name)
        assertEquals("PKO BP", BankSites.byHost("www.ipko.pl")?.name)
        assertEquals("Revolut", BankSites.byHost("app.revolut.com")?.name)
        // Przycisk płatności w sklepie i podobne nazwy to nie bank.
        listOf("merchant.revolut.com", "notmbank.pl", "mbank.pl.evil.com", "pl", "onet.pl").forEach { assertNull(BankSites.byHost(it), it) }
        assertEquals("ING", BankSites.byTitle("Moje ING - Google Chrome")?.name)
        assertEquals("PKO BP", BankSites.byTitle("iPKO — Mozilla Firefox")?.name)
        listOf("Trening siłowy - YouTube", "Booking.com", "How to bring it - doing things", "Peleton").forEach { assertNull(BankSites.byTitle(it), it) }
    }

    @Test
    fun `ostrzega raz na bank, dopoki program dziala`() {
        val g = RemoteGuard()
        assertNull(g.step(0, listOf("AnyDesk"), listOf("Onet")))
        assertNull(g.step(0, emptyList(), listOf("mBank")))
        assertEquals(RemoteWarning("AnyDesk", "mBank"), g.step(2_000, listOf("AnyDesk"), listOf("mBank")))
        assertNull(g.step(4_000, listOf("AnyDesk"), listOf("mBank")))
        assertEquals("Alior Bank", g.step(6_000, listOf("AnyDesk"), listOf("Alior Online"))?.bank)
        // Krótka przerwa to ta sama sesja, dłuższa: nowa.
        assertNull(g.step(6_000 + min / 2, listOf("AnyDesk"), listOf("mBank")))
        assertNull(g.step(6_000 + 2 * min, emptyList(), listOf("mBank")))
        assertNotNull(g.step(6_000 + 2 * min + 2_000, listOf("AnyDesk"), listOf("mBank")))
    }

    @Test
    fun `bank otwarty tuz przed polaczeniem tez sie liczy, a dawno temu juz nie`() {
        val g = RemoteGuard()
        g.onHost("online.mbank.pl", 0)
        assertEquals("mBank", g.step(4 * min, listOf("TeamViewer"), emptyList())?.bank)
        val late = RemoteGuard()
        late.onHost("online.mbank.pl", 0)
        assertNull(late.step(6 * min, listOf("TeamViewer"), emptyList()))
    }

    @Test
    fun `pytanie DNS o bank wystarcza, a wyjatek i wylaczenie sa respektowane`() {
        val m = model()
        val procs = listOf(chrome, anydesk)
        val wins = { listOf(Win(20, "AnyDesk"), Win(10, "Nowa karta")) }
        m.remoteTick(procs, wins)
        assertEquals("AnyDesk", m.remoteActive?.name)
        assertNull(m.remoteWarning)
        m.blocker.answer(Blocker.buildQuery("online.mbank.pl", DnsQuery.TYPE_A))
        m.setRemoteIgnored("AnyDesk", true)
        m.remoteTick(procs, wins)
        assertNull(m.remoteWarning)
        m.setRemoteIgnored("AnyDesk", false)
        m.setRemoteGuard(false)
        m.remoteTick(procs, wins)
        assertNull(m.remoteWarning)
        m.setRemoteGuard(true)
        m.remoteTick(procs, wins)
        assertEquals(RemoteWarning("AnyDesk", "mBank"), m.remoteWarning)
    }

    private fun waitFor(what: () -> Boolean) {
        repeat(100) { if (what()) return; Thread.sleep(50) }
        error("nie doczekano się")
    }

    @Test
    fun `zamkniecie to sukces dopiero wtedy, gdy nie zostal zaden proces`() {
        val m = model()
        var running = listOf(chrome, anydesk, anydeskService)
        fun warn() { m.remoteActive = ActiveRemote("AnyDesk", setOf(20)); m.remoteWarning = RemoteWarning("AnyDesk", "mBank"); m.remoteEndFailed = false }
        warn()
        m.endRemote({ running }) { pids -> assertEquals(setOf(20L, 21L), pids); running = listOf(chrome, anydeskService) }
        waitFor { m.remoteEndFailed }
        assertNotNull(m.remoteWarning)
        warn()
        m.endRemote({ running }) { running = listOf(chrome) }
        waitFor { m.remoteWarning == null }
        assertFalse(m.remoteEndFailed)
        // Przykład z ustawień niczego nie zamyka.
        m.previewRemoteWarning()
        m.endRemote({ running }) { error("przykład nie może zamykać programów") }
        assertNull(m.remoteWarning)
    }

    @Test
    fun `prawdziwy Windows pokazuje procesy, a listowanie okien dziala`() {
        val procs = WinProcesses.list()
        WinProcesses.windows()
        if (!WinDns.isWindows) { assertTrue(procs.isEmpty()); return }
        assertTrue(procs.any { it.pid == ProcessHandle.current().pid() && it.exe.lowercase().startsWith("java") }, procs.take(20).toString())
        assertEquals(CheckState.WARN, Diagnostics.remoteGuardCheck(model(), emptyList(), emptyList()).state)
    }
}
