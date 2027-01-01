package io.github.jack4b.shield.desktop

import io.github.jack4b.shield.engine.message.MessageAnalyzer
import io.github.jack4b.shield.engine.message.MessageSignal
import io.github.jack4b.shield.engine.message.ScreenshotText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.engine.dns.DnsQuery

enum class CheckState(val status: Status, val label: String) { PASS(Status.ON, "ok"), WARN(Status.WARN, "uwaga"), FAIL(Status.DANGER, "błąd"), INFO(Status.OFF, "info") }

/** Naprawa jednym kliknięciem (jak `Fix` w Teście działania telefonu). */
enum class Fix(val label: String) {
    ENABLE("Włącz ochronę"), START_SERVER("Uruchom serwer"), REAPPLY_DNS("Ustaw DNS ponownie"), FLUSH("Wyczyść pamięć DNS"),
    DOWNLOAD("Pobierz listy"), RESUME("Wznów"), BLOCK_DOH("Blokuj DoH przeglądarek"), AUTOSTART("Włącz autostart"),
    WEB("Napraw filtrowanie stron"), FIREFOX("Firefox: ufaj certyfikatom Windows"),
    PAUSE("Wstrzymaj na 5 min"), DISABLE("Wyłącz ochronę"), STRICT_OFF("Pozwól na zwykły DNS"), VPN_DNS("Kopiuj linię DNS"), OPEN_WEB("Filtrowanie stron"),
    PROGRAMS("Programy bez filtra"),
}

data class CheckResult(val title: String, val state: CheckState, val detail: String, val fix: Fix? = null)

/**
 * Test działania na Windows — sprawdza zachowanie, nie flagi: listy → serwer DNS Tarczy odpowiada (zapytanie wprost)
 * → karty sieciowe wskazują na Tarczę → **resolver Windows faktycznie pyta Tarczę** (unikalna domena testowa, licznik
 * trafień) → przeglądarki nie omijają Tarczy szyfrowanym DNS → serwer DoH odpowiada.
 */
object Diagnostics {
    /** Obrazek z wiadomością → odczyt → ta sama ocena co w Sprawdź → Zrzut (jak w telefonie). */
    internal fun screenshotCheck(): CheckResult = runCatching {
        val img = java.awt.image.BufferedImage(620, 150, java.awt.image.BufferedImage.TYPE_INT_RGB)
        img.createGraphics().run {
            setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            color = java.awt.Color.WHITE
            fillRect(0, 0, img.width, img.height)
            color = java.awt.Color.BLACK
            font = java.awt.Font("SansSerif", java.awt.Font.PLAIN, 22)
            listOf("Mamo, to mój nowy numer.", "Prześlij mi szybko", "kod BLIK na 500 zł").forEachIndexed { i, l -> drawString(l, 24, 42 + i * 36) }
            dispose()
        }
        val t0 = System.nanoTime()
        val signals = MessageAnalyzer().analyze(null, ScreenshotText.clean(Ocr.read(img))).findings.map { it.signal }
        val ms = (System.nanoTime() - t0) / 1_000_000
        if (MessageSignal.FAMILY_NEW_NUMBER in signals && MessageSignal.CREDENTIALS_REQUEST in signals) {
            CheckResult("Odczyt zrzutów ekranu", CheckState.PASS, "Tarcza odczytała obrazek testowy i rozpoznała w nim oszustwo ($ms ms, bez internetu).")
        } else {
            CheckResult("Odczyt zrzutów ekranu", CheckState.WARN, "Tekst z obrazka testowego został odczytany błędnie. Wiadomości lepiej wklejać jako tekst.")
        }
    }.getOrElse { CheckResult("Odczyt zrzutów ekranu", CheckState.WARN, "Odczyt nie działa: ${it.message}. Wiadomości można wklejać jako tekst.") }

    fun run(m: AppModel): List<CheckResult> {
        val b = m.blocker
        val s = b.state.value
        val out = mutableListOf<CheckResult>()

        // 1. listy
        out += if (s.domains > 1) CheckResult("Listy filtrów", CheckState.PASS, "${fmt(s.domains)} domen z ${b.enabledLists().count { b.listFile(it).exists() }} pobranych list")
        else CheckResult("Listy filtrów", CheckState.FAIL, "Żadna lista nie jest pobrana — nie ma czego blokować.", Fix.DOWNLOAD)

        // 2. serwer DNS Tarczy
        if (!s.running) {
            out += CheckResult("Serwer DNS Tarczy", CheckState.FAIL, s.error ?: "Serwer nie działa.", if (m.protectionOn) Fix.START_SERVER else Fix.ENABLE)
        } else {
            val t0 = System.nanoTime()
            val r = b.queryLocal("srv.${Blocker.TEST_DOMAIN}")
            val ms = (System.nanoTime() - t0) / 1_000_000
            out += if (r != null && Blocker.firstA(r) == "0.0.0.0") {
                CheckResult("Serwer DNS Tarczy", CheckState.PASS, "Słucha na ${b.boundV4}${b.boundV6?.let { " i $it" } ?: ""}, odpowiada w $ms ms.")
            } else {
                CheckResult("Serwer DNS Tarczy", CheckState.FAIL, "Nie odpowiada na ${b.boundV4}:53 — zapora albo inny program przejmuje zapytania.", Fix.START_SERVER)
            }
        }

        if (!WinDns.isWindows) {
            out += screenshotCheck()
            out += CheckResult("Windows", CheckState.INFO, "Pozostałe testy działają tylko na Windows.")
            return out
        }

        // 3. karty sieciowe
        val adapters = WinDns.adapters()
        val v4 = adapters.filter { it.family == "IPv4" }
        // Karty tuneli osobno: ich DNS ustawia program VPN przy każdym połączeniu, Tarcza ich nie rusza.
        val bypass = adapters.filter { it.bypasses && !it.tunnel }
        val tunnels = adapters.filter { it.tunnelBypasses }
        out += when {
            adapters.isEmpty() -> CheckResult("DNS kart sieciowych", CheckState.WARN, "Nie udało się odczytać ustawień kart (PowerShell).")
            v4.none { it.usesTarcza } -> CheckResult(
                "DNS kart sieciowych", CheckState.FAIL,
                "Żadna karta nie pyta Tarczy:\n" + adapters.joinToString("\n") { "${it.name} ${it.family}: ${it.servers.joinToString().ifEmpty { "automatycznie (DHCP)" }}" },
                if (m.protectionOn) Fix.REAPPLY_DNS else Fix.ENABLE,
            )
            bypass.isNotEmpty() -> CheckResult(
                "DNS kart sieciowych", CheckState.WARN,
                "Te karty pytają inny serwer i omijają Tarczę:\n" + bypass.joinToString("\n") { "${it.name} ${it.family}: ${it.servers.joinToString()}" },
                Fix.REAPPLY_DNS,
            )
            else -> CheckResult("DNS kart sieciowych", CheckState.PASS, adapters.filter { it.servers.isNotEmpty() }.joinToString("\n") { "${it.name} ${it.family}: ${it.servers.joinToString()}" })
        }

        if (m.protectionOn && tunnels.isNotEmpty()) {
            out += CheckResult(
                "VPN: ${tunnels.map { it.name }.distinct().joinToString()}", CheckState.FAIL,
                Troubleshooter.tunnelHelp(m.tunnelDnsLine(tunnels)), Fix.VPN_DNS,
            )
        }

        // 4. czy Windows naprawdę pyta Tarczę (unikalna nazwa — bez pamięci podręcznej)
        if (s.running) {
            val before = b.testHits.get()
            val name = "w${System.currentTimeMillis() % 1_000_000}.${Blocker.TEST_DOMAIN}"
            val answer = WinDns.resolve(name)
            val reached = b.testHits.get() > before
            out += when {
                reached && "0.0.0.0" in answer -> CheckResult("Windows pyta Tarczę", CheckState.PASS, "Zapytanie systemowe trafiło do Tarczy i zostało zablokowane — tak jak reklamy.")
                reached -> CheckResult("Windows pyta Tarczę", CheckState.WARN, "Zapytanie dotarło, ale Windows dostał inną odpowiedź ($answer) — inny serwer odpowiedział szybciej.", if (tunnels.isEmpty()) Fix.REAPPLY_DNS else null)
                else -> CheckResult(
                    "Windows pyta Tarczę", CheckState.FAIL,
                    "Zapytanie nie dotarło do Tarczy (odpowiedź: ${answer.ifEmpty { "brak" }}). Windows pyta inny serwer — np. VPN, druga karta albo zasady DNS.",
                    when { !m.protectionOn -> Fix.ENABLE; tunnels.isEmpty() -> Fix.REAPPLY_DNS; else -> null },
                )
            }
        }

        // 5. przeglądarki z własnym szyfrowanym DNS
        val browsers = WinDns.browsers()
        val secure = browsers.filter { it.mode == "secure" }
        val custom = browsers.filter { it.mode != "secure" && it.mode != "off" && it.provider != null }
        out += when {
            secure.isNotEmpty() -> CheckResult(
                "Szyfrowany DNS w przeglądarce", CheckState.FAIL,
                secure.joinToString("\n") { "${it.browser}: zawsze własny DNS (${it.provider ?: "?"}) — omija Tarczę." } +
                    "\nWyłącz: Ustawienia → Prywatność i bezpieczeństwo → Bezpieczeństwo → „Używaj bezpiecznego DNS” (Firefox: Prywatność → DNS przez HTTPS → Wyłączone).",
            )
            custom.isNotEmpty() && !b.blockBrowserDoh() -> CheckResult(
                "Szyfrowany DNS w przeglądarce", CheckState.WARN,
                custom.joinToString("\n") { "${it.browser}: ${it.provider}" } + "\nWłącz blokadę DoH przeglądarek — wrócą do DNS systemu.", Fix.BLOCK_DOH,
            )
            !b.blockBrowserDoh() -> CheckResult("Szyfrowany DNS w przeglądarce", CheckState.WARN, "Blokada DoH przeglądarek jest wyłączona — Chrome i Edge mogą omijać Tarczę.", Fix.BLOCK_DOH)
            else -> CheckResult(
                "Szyfrowany DNS w przeglądarce", CheckState.PASS,
                (if (browsers.isEmpty()) "Nie znaleziono ustawień przeglądarek." else browsers.joinToString(", ") { "${it.browser}: ${modeText(it.mode)}" }) +
                    (if (b.dohAttempts.get() > 0) "\nZablokowane próby DoH: ${b.dohAttempts.get()} (ostatnio ${b.lastDohHost}) — przeglądarka wraca do Tarczy." else ""),
            )
        }

        // 5b. filtrowanie stron (HTTPS)
        val w = m.web
        if (w.enabled()) {
            val thumb = w.ca.thumbprint()
            out += if (thumb != null && WinWeb.certInstalled(thumb)) {
                CheckResult("Certyfikat filtrowania stron", CheckState.PASS, "W magazynie Windows, tylko dla ${w.ca.sites().size} stron (ograniczenie nazw).")
            } else {
                CheckResult("Certyfikat filtrowania stron", CheckState.FAIL, "Windows nie ufa certyfikatowi Tarczy — przeglądarka pokaże błąd na filtrowanych stronach.", Fix.WEB)
            }
            out += when {
                WinWeb.pacConfigured(w.pacUrl) -> CheckResult("Proxy filtrowanych stron", CheckState.PASS, "Windows kieruje do Tarczy tylko ${w.sites().size} stron (${w.pacUrl}).")
                WinWeb.foreignProxy() != null -> CheckResult("Proxy filtrowanych stron", CheckState.FAIL, "${WinWeb.foreignProxy()} — Tarcza nie zmienia cudzych ustawień proxy.")
                else -> CheckResult("Proxy filtrowanych stron", CheckState.FAIL, "Skrypt proxy Tarczy nie jest ustawiony w Windows.", Fix.WEB)
            }
            val t = w.selfTest()
            out += if (t.isSuccess) CheckResult("Serwer filtrowania stron", CheckState.PASS, t.getOrThrow() + " · ${fmt(w.state.value.blockedToday)} elementów zablokowanych dziś")
            else CheckResult("Serwer filtrowania stron", CheckState.FAIL, t.exceptionOrNull()?.message ?: "Nie odpowiada", Fix.WEB)
            val ff = WinWeb.firefoxProfilesWithoutWindowsRoots()
            if (ff.isNotEmpty()) out += CheckResult("Firefox", CheckState.WARN, "Firefox ma własny magazyn certyfikatów — bez tej opcji pokaże błąd na filtrowanych stronach (${ff.size} profil).", Fix.FIREFOX)
        }

        // 6. serwer DoH
        if (s.running) {
            val up = b.upstreamTest()
            out += when {
                up == null -> CheckResult("Serwer DNS (${b.upstream().label})", CheckState.FAIL, if (b.strictDns()) "Szyfrowany DNS nie odpowiada, a „Tylko szyfrowany DNS” jest włączone — strony nie będą się otwierać." else "Nie odpowiada ani przez DoH, ani zwykłym DNS — strony nie będą się otwierać.", if (b.strictDns()) Fix.STRICT_OFF else null)
                !up.first -> CheckResult("Serwer DNS (${b.upstream().label})", CheckState.WARN, "Szyfrowany DNS nie odpowiada, więc Tarcza pyta zwykłym DNS (${up.second} ms). Operator i sieć Wi-Fi widzą nazwy odwiedzanych stron.")
                else -> CheckResult("Serwer DNS (${b.upstream().label})", CheckState.PASS, "Szyfrowany DNS odpowiada w ${up.second} ms.")
            }
        }

        // 6b. Ochrona CNAME Cloaking i DNS Rebinding
        out += if (b.cnameUncloaking() && b.dnsRebinding()) {
            CheckResult(
                "Ochrona CNAME i DNS Rebinding",
                CheckState.PASS,
                "Aktywna — ukryte trackery CNAME i próby przekierowania publicznych domen na lokalną sieć (router/IoT) są blokowane (zablokowano dziś: CNAME ${b.cnameHits.get()}, Rebinding ${b.rebindingHits.get()}).",
            )
        } else {
            CheckResult(
                "Ochrona CNAME i DNS Rebinding",
                CheckState.WARN,
                "Część zaawansowanej ochrony DNS jest wyłączona — włącz ją w Ochrona → Serwer DNS.",
            )
        }

        // 7. wstrzymanie, autostart i audyt zdalnego pulpitu (Anti-Vishing)
        if (m.protectionOn && b.paused) out += CheckResult("Wstrzymanie", CheckState.WARN, "Blokowanie wstrzymane do ${m.pausedUntilText()}.", Fix.RESUME)
        if (m.protectionOn && !WinDns.autostartEnabled()) out += CheckResult("Start z Windows", CheckState.WARN, "Po restarcie komputera Windows nadal pyta Tarczę — bez autostartu nie będzie internetu.", Fix.AUTOSTART)
        val remoteTools = detectRemoteDesktopTools()
        out += if (remoteTools.isNotEmpty()) {
            CheckResult(
                "Audyt zdalnego pulpitu (ochrona bankowa)",
                CheckState.INFO,
                "Wykryto na komputerze: ${remoteTools.joinToString(", ")}. Pamiętaj: pracownik banku, policji ani ZUS NIGDY nie prosi o uruchomienie zdalnego pulpitu ani podanie kodu BLIK.",
            )
        } else {
            CheckResult(
                "Audyt zdalnego pulpitu (ochrona bankowa)",
                CheckState.PASS,
                "Nie wykryto popularnych narzędzi zdalnego pulpitu (AnyDesk, TeamViewer, RustDesk).",
            )
        }
        out += remoteGuardCheck(m, WinProcesses.list(), WinProcesses.windows())
        out += screenshotCheck()
        return out
    }

    /** Strażnik widzi programy i okna Windows — bez tego nie ostrzeże. */
    internal fun remoteGuardCheck(m: AppModel, procs: List<Proc>, windows: List<Win>): CheckResult {
        val t = Page.REMOTE.title
        return when {
            !m.remoteGuardOn -> CheckResult(t, CheckState.INFO, "Wyłączony. Włączysz go w Ochronie.")
            procs.isEmpty() || windows.isEmpty() -> CheckResult(t, CheckState.WARN, "Windows nie pokazuje Tarczy działających programów, więc ostrzeżenie się nie pojawi.")
            else -> RemoteTools.active(procs, windows).firstOrNull()?.let { CheckResult(t, CheckState.WARN, "Teraz działa ${it.name}. Nie loguj się przy nim do banku.") }
                ?: CheckResult(t, CheckState.PASS, "Działa. Tarcza widzi ${procs.size} procesów, żaden zdalny pulpit nie jest otwarty.")
        }
    }

    /** Zainstalowane albo działające teraz (także przenośne, z folderu Pobrane) programy do zdalnego pulpitu. */
    fun detectRemoteDesktopTools(): List<String> {
        if (!WinDns.isWindows) return emptyList()
        val roots = listOfNotNull(
            System.getenv("ProgramFiles"),
            System.getenv("ProgramFiles(x86)"),
            System.getenv("LOCALAPPDATA"),
        ).map { java.io.File(it) }
        val installed = listOf(
            "AnyDesk" to listOf("AnyDesk/AnyDesk.exe", "AnyDesk/anydesk.exe"),
            "TeamViewer" to listOf("TeamViewer/TeamViewer.exe"),
            "RustDesk" to listOf("RustDesk/rustdesk.exe"),
            "UltraViewer" to listOf("UltraViewer/UltraViewer_Desktop.exe"),
            "Supremo" to listOf("Supremo/Supremo.exe"),
        )
        val found = installed.filter { (_, rels) -> roots.any { r -> rels.any { java.io.File(r, it).isFile } } }.map { it.first }
        val running = runCatching { WinProcesses.list().mapNotNull { RemoteTools.byExe(it.exe)?.name } }.getOrDefault(emptyList())
        return (found + running).distinct()
    }

    private fun modeText(mode: String) = when (mode) {
        "secure" -> "zawsze własny DNS"; "off" -> "wyłączony"; "automatic" -> "automatyczny"; else -> "domyślny"
    }

    /** Wykonuje naprawę; zwraca komunikat. */
    fun fix(m: AppModel, fix: Fix): String {
        val b = m.blocker
        return when (fix) {
            Fix.ENABLE -> { m.setProtection(true); "Włączam ochronę…" }
            Fix.START_SERVER -> { b.stop(); b.start(); b.state.value.error ?: "Serwer DNS uruchomiony na ${b.boundV4}" }
            Fix.REAPPLY_DNS -> if (WinDns.enable(b.boundV4 ?: "127.0.0.1", b.boundV6)) { WinDns.flush(); m.protectionOn = true; "DNS kart ustawiony na Tarczę" } else "Nie ustawiono — potwierdź okno administratora. Szczegóły: ${WinDns.logFile}"
            Fix.FLUSH -> { WinDns.flush(); "Pamięć DNS Windows wyczyszczona" }
            Fix.DOWNLOAD -> b.refresh(all = false).let { if (it.isEmpty()) "Listy pobrane" else it.joinToString("\n") }
            Fix.RESUME -> { b.pause(0); "Blokowanie wznowione" }
            Fix.BLOCK_DOH -> { b.setBlockBrowserDoh(true); "Blokada DoH przeglądarek włączona — uruchom przeglądarkę ponownie" }
            Fix.PAUSE -> { m.pause(5); "Blokowanie wstrzymane na 5 min — odśwież stronę" }
            Fix.DISABLE -> { m.setProtection(false); "Wyłączam ochronę…" }
            Fix.STRICT_OFF -> { b.setStrictDns(false); "Gdy szyfrowany DNS nie odpowie, Tarcza zapyta zwykłym" }
            Fix.VPN_DNS -> {
                Clipboard.copy(m.tunnelDnsLine(WinDns.adapters().filter { it.tunnel }))
                "Skopiowano linię DNS — wklej ją w konfiguracji tunelu"
            }
            Fix.OPEN_WEB, Fix.PROGRAMS -> ""
            Fix.WEB -> { m.setWeb(true); "Naprawiam filtrowanie stron…" }
            Fix.FIREFOX -> "Firefox: ustawione w ${WinWeb.firefoxTrustWindowsRoots()} profilu — uruchom Firefoksa ponownie"
            Fix.AUTOSTART -> { WinDns.setAutostart(true); m.autostart = WinDns.autostartEnabled(); "Autostart włączony" }
        }
    }
}

@Composable
fun DiagnosticsPage(m: AppModel) {
    LaunchedEffect(Unit) { if (m.diagnostics == null) m.runDiagnostics() }
    val results = m.diagnostics
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Sprawdza po kolei, czy zapytania DNS Windows naprawdę trafiają do Tarczy. Gdy coś nie działa — przycisk obok naprawia to jednym kliknięciem.",
            color = C.textVariant, modifier = Modifier.weight(1f),
        )
        VGap(12)
        TechButton("Uruchom ponownie", Icons.Rounded.Refresh, enabled = !m.diagnosticsRunning) { m.runDiagnostics() }
    }
    if (m.diagnosticsRunning) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent, trackColor = C.line)
    if (results != null) {
        val fails = results.count { it.state == CheckState.FAIL }
        val warns = results.count { it.state == CheckState.WARN }
        val st = when { fails > 0 -> Status.DANGER; warns > 0 -> Status.WARN; else -> Status.ON }
        Tile(border = st.color.copy(alpha = 0.5f), tint = st.color) {
            TechLabel("${st.glyph} wynik", color = st.color)
            Text(
                when { fails > 0 -> "Blokowanie nie działa — $fails do naprawy"; warns > 0 -> "Działa, $warns do poprawienia"; else -> "Wszystko działa" },
                style = MaterialTheme.typography.headlineSmall, color = st.color,
            )
        }
        GroupCard(
            rows = results.map { r ->
                {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.width(64.dp)) { Badge(r.state.label, r.state.status.color, r.state.status.container) }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(r.title, style = MaterialTheme.typography.titleSmall)
                            SelectionContainer { Text(r.detail, color = C.textVariant, style = MaterialTheme.typography.bodyMedium) }
                        }
                        r.fix?.let { f -> TechButton(f.label, filled = r.state == CheckState.FAIL, enabled = !m.diagnosticsRunning) { m.applyFix(f) } }
                    }
                }
            },
        )
        TechLabel("domena testowa: ${Blocker.TEST_DOMAIN} · dziennik zmiany dns: ${WinDns.logFile.absolutePath}")
    }
    @Suppress("unused") val q = DnsQuery.TYPE_A
}
