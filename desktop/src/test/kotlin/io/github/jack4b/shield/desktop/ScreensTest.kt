package io.github.jack4b.shield.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import io.github.jack4b.shield.engine.dns.DnsQuery
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.nio.file.Files
import kotlin.test.Test

/** Każdy ekran składa się bez wyjątku; zrzuty (1180×840) w `desktop/build/screens` do przeglądu wyglądu. */
class ScreensTest {
    private fun query(name: String): ByteArray {
        val labels = name.split('.').flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() }
        return byteArrayOf(0x12, 0x34, 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0) + labels.toByteArray() + byteArrayOf(0, 0, DnsQuery.TYPE_A.toByte(), 0, 1)
    }

    private fun model(): AppModel {
        val dir = Files.createTempDirectory("tarcza").toFile()
        val store = Store(File(dir, "tarcza.json"))
        val b = Blocker(store, File(dir, "lists"), port = 0)
        store.setSs("adblock", "lists", setOf("majkiit_ads", "cert_polska", "hagezi_light"))
        b.listFile("majkiit_ads").apply { parentFile.mkdirs() }.writeText("0.0.0.0 ads.wp.pl\n0.0.0.0 doubleclick.net\n0.0.0.0 gemius.pl\n")
        b.listFile("hagezi_light").writeText("googlesyndication.com\nscorecardresearch.com\n")
        b.listFile("cert_polska").writeText("inpost-doplata.top\nolx-platnosc.shop\n")
        b.rebuild()
        b.setUserRule("tiktok.com", block = true)
        repeat(40) { b.answer(query("ads.wp.pl")) }
        repeat(25) { b.answer(query("securepubads.g.doubleclick.net")) }
        repeat(12) { b.answer(query("gemius.pl")) }
        repeat(8) { b.answer(query("pagead2.googlesyndication.com")) }
        repeat(2) { b.answer(query("inpost-doplata.top")) }
        b.answer(query("www.tiktok.com"))
        b.answer(query("sb.scorecardresearch.com"))
        store.setDomain("mbank.pl", true)
        store.addMessageRule("KEYWORD", "fotowoltaika")
        return AppModel(store, b, CoroutineScope(Dispatchers.Unconfined), WebShield(store, b, File(dir, "web"))).apply { protectionOn = true; autostart = true }
    }

    private fun shot(name: String, m: AppModel, height: Int = 840) {
        ImageComposeScene(1180, height, Density(1f)) { ShieldTheme { AppContent(m) } }.use { scene ->
            scene.render(0)
            scene.render(500_000_000)
            val img = scene.render(1_000_000_000)
            File("build/screens").mkdirs()
            File("build/screens/$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
    }

    private fun warning(name: String, failed: Boolean, height: Int) =
        ImageComposeScene(600, height, Density(1f)) { ShieldTheme { RemoteWarningContent(RemoteWarning("Pomoc zdalna Windows", "Bank Millennium"), failed, {}, {}, {}) } }.use { scene ->
            scene.render(0)
            File("build/screens/$name.png").writeBytes(scene.render(500_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }

    @Test
    fun `wszystkie ekrany`() {
        val m = model()
        shot("1-start", m)
        m.go(Screen.EVENTS); shot("2-zdarzenia", m)
        m.go(Screen.NETWORK); shot("3-siec", m)
        m.networkTab = 1; shot("3b-domeny", m)
        m.networkTab = 2; shot("3c-listy", m)
        m.networkTab = 3; shot("3d-reguly", m)
        m.check = CheckRequest.Link("http://inpost-doplata.top/pl/paczka.apk?utm_source=sms"); m.go(Screen.CHECK); shot("4-sprawdz-link", m)
        m.check = CheckRequest.Phone("+48 732 201 234"); m.go(Screen.CHECK); shot("4c-sprawdz-numer", m)
        m.check = CheckRequest.Message("Twoja paczka czeka. Dopłać 1,99 zł w ciągu 24h: http://inpost-doplata.top/pl"); m.go(Screen.CHECK); shot("4b-sprawdz-wiadomosc", m)
        m.check = CheckRequest.Password(); m.go(Screen.CHECK); shot("4d-sprawdz-haslo", m)
        m.go(Screen.PROTECTION); shot("5-ochrona", m)
        Page.entries.forEach { p -> m.openPage(p); shot("5-${p.name.lowercase()}", m) }
        m.trouble = TroubleState(protectionOn = true, webOn = false, tunnel = "dom" to "DNS = 127.0.0.1, 10.8.0.1"); m.problem = Problem.ADS; m.page = Page.TROUBLE; shot("7-reklamy", m)
        m.trouble = TroubleState(protectionOn = true, webOn = true); m.problem = Problem.SITE; shot("7b-strona", m)
        m.openPage(Page.SCAM); m.scamCase = ScamCase.REMOTE; shot("7c-zdalny-pulpit", m)
        m.scamCase = ScamCase.CARD; shot("7d-karta", m)
        m.check = CheckRequest.Link("https://bit.ly/3xYz"); m.go(Screen.CHECK); shot("7e-skrot", m)
        m.tunnelBypass = "dom"; m.go(Screen.START); shot("7f-start-vpn", m)
        m.tunnelBypass = null
        m.remoteActive = ActiveRemote("AnyDesk", setOf(1)); m.go(Screen.START); shot("9-start-zdalny", m)
        m.openPage(Page.REMOTE); shot("9b-straznik", m)
        m.go(Screen.PROTECTION); shot("9c-ochrona-zdalny", m)
        m.remoteActive = null
        // Programy bez filtra: pusta lista z wyborem, potwierdzenie i dwa dodane.
        m.runningPrograms = listOf(
            RunningProgram("localsend_app.exe", "C:\\Program Files\\LocalSend\\localsend_app.exe", window = true, listens = true),
            RunningProgram("Discord.exe", "C:\\Users\\Ja\\AppData\\Local\\Discord\\app-1.0\\Discord.exe", window = true),
            RunningProgram("syncthing.exe", "C:\\Tools\\syncthing.exe", window = false, listens = true),
        )
        m.openPage(Page.PROGRAMS); m.loadablePrograms = false; shot("10-programy", m)
        m.pickedProgram = m.runningPrograms!![0]; shot("10b-programy-dodaj", m)
        m.pickedProgram = RunningProgram("chrome.exe", "C:\\Program Files\\Google\\Chrome\\chrome.exe", window = true); shot("10c-programy-przegladarka", m)
        m.pickedProgram = null
        m.programs.add(FreeProgram("localsend_app.exe", "C:\\Programy\\LocalSend\\localsend_app.exe")); m.programs.add(FreeProgram("Discord.exe", "C:\\y"))
        m.store.setSs(Programs.SECTION, "domains", setOf("discord.exe\tsentry.io", "discord.exe\tads.wp.pl"))
        m.programs.onProcesses(listOf(Proc(9, "localsend_app.exe")))
        m.lan = mapOf("localsend_app.exe" to LanAccess.ASKED_AND_BLOCKED, "Discord.exe" to LanAccess.ALLOWED)
        m.dnsLogOn = false; shot("10d-programy-lista", m, 1300)
        m.trouble = TroubleState(protectionOn = true, vpnUp = true); m.problem = Problem.PROGRAM; m.page = Page.TROUBLE; shot("10e-program-nie-dziala", m)
        m.problem = null
        warning("9d-ostrzezenie", failed = false, height = 470)
        warning("9e-ostrzezenie-nadal", failed = true, height = 560)
        OcrTestDir.use()
        m.check = CheckRequest.Image; m.go(Screen.CHECK); shot("8-zrzut-pusty", m)
        m.shot = Shot.check(m, OcrTest.chat()); m.check = CheckRequest.Image; shot("8b-zrzut-rozmowa", m, 1300)
        m.shot = Shot.check(m, OcrTest.quishing()); m.check = CheckRequest.Image; shot("8c-zrzut-qr", m, 1300)
        m.shot = Shot.check(m, java.awt.image.BufferedImage(300, 200, java.awt.image.BufferedImage.TYPE_INT_RGB)); m.check = CheckRequest.Image; shot("8d-zrzut-nic", m)
        m.explainHost = "ads.wp.pl"; m.go(Screen.START); shot("6-dlaczego", m)
        m.explainHost = null
        m.protectionOn = false; shot("1b-start-wylaczona", m)
    }
}
