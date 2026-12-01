package io.github.jack4b.shield.desktop

import io.github.jack4b.shield.engine.dns.DnsQuery
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BlockerTest {
    private fun query(name: String, type: Int = DnsQuery.TYPE_A): ByteArray {
        val labels = name.split('.').flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() }
        return byteArrayOf(0x12, 0x34, 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0) +
            labels.toByteArray() + byteArrayOf(0, (type ushr 8).toByte(), type.toByte(), 0, 1)
    }

    private fun blocker(): Blocker {
        val dir = Files.createTempDirectory("tarcza").toFile()
        val store = Store(File(dir, "tarcza.json"))
        val b = Blocker(store, File(dir, "lists"), port = 0)
        store.setSs("adblock", "lists", setOf("majkiit_ads"))
        b.listFile("majkiit_ads").apply { parentFile.mkdirs() }.writeText("0.0.0.0 ads.example.pl\n||tracker.example.com^\n")
        b.rebuild()
        return b
    }

    @Test
    fun `domena z listy i subdomena dostaja 0_0_0_0`() {
        val b = blocker()
        for (host in listOf("ads.example.pl", "x.tracker.example.com")) {
            val r = b.answer(query(host))!!
            assertTrue(r[2].toInt() and 0x80 != 0, "odpowiedź")
            assertContentEquals(ByteArray(4), r.copyOfRange(r.size - 4, r.size), host)
        }
        assertEquals(2, b.state.value.todayBlocked)
        assertEquals("ads.example.pl", b.state.value.log.last().host)
    }

    @Test
    fun `kanarek Firefoksa NXDOMAIN, regula zezwol i NXDOMAIN z ustawien`() {
        val b = blocker()
        assertEquals(3, b.answer(query(Blocker.FIREFOX_CANARY))!![3].toInt() and 0x0F)
        b.setNxdomain(true)
        assertEquals(3, b.answer(query("ads.example.pl"))!![3].toInt() and 0x0F)
        b.setUserRule("ads.example.pl", block = false)
        assertEquals(1, b.state.value.todayBlocked, "kanarek Firefoksa nie liczy się jako blokada")
        b.answer(query("ads.example.pl"))
        assertEquals(1, b.state.value.todayBlocked, "zezwolona domena idzie do serwera nadrzędnego")
        b.setUserRule("moja-blokada.pl", block = true)
        b.answer(query("www.moja-blokada.pl"))
        assertEquals(2, b.state.value.todayBlocked)
        assertEquals(1, b.state.value.todayRules)
        assertEquals(BlockKind.RULE, b.state.value.log.first().kind)
    }

    @Test
    fun `serwer DNS odpowiada przez UDP`() {
        val b = blocker()
        b.start()
        try {
            assertTrue(b.state.value.running, b.state.value.error ?: "")
        } finally {
            b.stop()
        }
    }
}
