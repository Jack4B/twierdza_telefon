package io.github.jack4b.shield.engine.web

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Prawdziwe listy (opcjonalnie): WEB_LISTS=<katalog z plikami .txt> ./gradlew :core:engine:test --tests '*WebFilterLiveTest*' */
class WebFilterLiveTest {
    @Test
    fun `prawdziwe listy`() {
        val dir = System.getenv("WEB_LISTS")?.let(::File) ?: return
        val t0 = System.nanoTime()
        val b = WebFilter.Builder()
        dir.listFiles { f -> f.name.endsWith(".txt") }!!.forEach { b.addList(it.readText()) }
        val f = b.build()
        val buildMs = (System.nanoTime() - t0) / 1_000_000
        val urls = listOf(
            "https://www.wp.pl/" to WebFilter.Type.DOCUMENT,
            "https://securepubads.g.doubleclick.net/tag/js/gpt.js" to WebFilter.Type.SCRIPT,
            "https://www.googletagmanager.com/gtm.js?id=GTM-X" to WebFilter.Type.SCRIPT,
            "https://www.wp.pl/staticad/x" to WebFilter.Type.XHR,
            "https://v.wpimg.pl/abc/reklamawp-1.jpg" to WebFilter.Type.IMAGE,
            "https://www.wp.pl/main.js" to WebFilter.Type.SCRIPT,
            "https://www.onet.pl/" to WebFilter.Type.DOCUMENT,
        )
        val t1 = System.nanoTime()
        val results = (1..1000).flatMap { urls }.map { (u, t) -> f.match(WebFilter.Request(u, t, "www.wp.pl")) }
        val perMatchUs = (System.nanoTime() - t1) / 1000.0 / results.size
        val css = f.cosmeticCss("www.wp.pl")
        println("sieciowe=${f.networkRules} kosmetyczne=${f.cosmeticRules} pominięte=${f.skipped} budowa=${buildMs}ms dopasowanie=${"%.1f".format(perMatchUs)}µs css(www.wp.pl)=${css.length / 1024}KB linii=${css.lines().size}")
        urls.forEach { (u, t) -> println("  $u -> ${f.match(WebFilter.Request(u, t, "www.wp.pl"))?.rule ?: "przepuść"}") }
        assertTrue(f.networkRules > 10_000)
        assertTrue(f.match(WebFilter.Request("https://www.wp.pl/main.js", WebFilter.Type.SCRIPT, "www.wp.pl")) == null)
    }
}
