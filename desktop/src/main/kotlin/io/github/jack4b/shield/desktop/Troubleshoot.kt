package io.github.jack4b.shield.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.engine.dns.DnsLink
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Z czym przychodzi użytkownik — opis objawu, nie nazwa funkcji (jak `Problem` w telefonie). */
enum class Problem(val title: String, val subtitle: String, val icon: ImageVector) {
    SITE("Jedna strona nie działa", "Nie otwiera się albo brakuje przycisków, zdjęć lub filmu", Icons.Rounded.BrokenImage),
    PROGRAM("Jeden program nie działa", "LocalSend nie widzi telefonu, gra albo komunikator się nie łączy", Icons.Rounded.Apps),
    NO_INTERNET("Nic się nie otwiera", "Żadna strona, w żadnej przeglądarce", Icons.Rounded.WifiOff),
    ADS("Dalej widzę reklamy", "W przeglądarce albo w programie", Icons.Rounded.Campaign),
    CERT("Ostrzeżenie o certyfikacie", "„Połączenie nie jest prywatne” albo „Potencjalne zagrożenie”", Icons.Rounded.GppMaybe),
    VPN("Problem przy włączonym VPN", "WireGuard, Proton VPN i podobne", Icons.Rounded.VpnKey),
}

/** Ustalenie: [CAUSE] = to prawie na pewno to, [TRY] = warto sprawdzić, [INFO] = wyjaśnienie. */
data class Trouble(val kind: Kind, val title: String, val text: String, val fix: Fix? = null) {
    enum class Kind(val label: String, val status: Status) { CAUSE("przyczyna", Status.DANGER), TRY("sprawdź", Status.WARN), INFO("info", Status.OFF) }
}

/** Zdjęcie stanu w chwili otwarcia — [Troubleshooter] jest czystą funkcją, bez Windows i sieci (test). */
data class TroubleState(
    val protectionOn: Boolean,
    val running: Boolean = true,
    val error: String? = null,
    val pausedUntil: String? = null,
    val domains: Int = 1000,
    val dnsLink: DnsLink = DnsLink.AS_CONFIGURED,
    val webOn: Boolean = false,
    val webRunning: Boolean = false,
    val webSites: Int = 0,
    val certOk: Boolean = true,
    val firefoxMissesCert: Boolean = false,
    /** Przeglądarki ustawione na stałe na własny szyfrowany DNS. */
    val ownDnsBrowsers: List<String> = emptyList(),
    val blocksBrowserDoh: Boolean = true,
    /** Nazwa i linia `DNS =` tunelu, który pyta własny serwer. */
    val tunnel: Pair<String, String>? = null,
    /** Połączony VPN na sterowniku WireGuarda (także taki, który nie omija Tarczy). */
    val vpnUp: Boolean = false,
    val freePrograms: List<String> = emptyList(),
) {
    companion object {
        fun read(m: AppModel): TroubleState {
            val s = m.blocker.state.value
            val web = m.web.enabled()
            val adapters = WinDns.adapters()
            val tunnels = adapters.filter { it.tunnelBypasses }
            return TroubleState(
                protectionOn = m.protectionOn, running = s.running, error = s.error,
                pausedUntil = if (m.blocker.paused) m.pausedUntilText() else null,
                domains = s.domains, dnsLink = s.dnsLink,
                webOn = web, webRunning = m.web.state.value.running, webSites = m.web.sites().size,
                certOk = !web || !WinDns.isWindows || m.web.ca.thumbprint()?.let { WinWeb.certInstalled(it) } == true,
                firefoxMissesCert = web && WinWeb.firefoxProfilesWithoutWindowsRoots().isNotEmpty(),
                ownDnsBrowsers = WinDns.browsers().filter { it.mode == "secure" }.map { it.browser },
                blocksBrowserDoh = m.blocker.blockBrowserDoh(),
                tunnel = tunnels.firstOrNull()?.let { it.name to m.tunnelDnsLine(tunnels) },
                vpnUp = adapters.any { it.tunnel }, freePrograms = m.programs.list().map { it.name },
            )
        }
    }
}

object Troubleshooter {
    /** Najpierw pewne przyczyny, potem rzeczy do sprawdzenia, na końcu wyjaśnienia. */
    fun diagnose(p: Problem, s: TroubleState): List<Trouble> {
        val out = mutableListOf<Trouble>()
        fun cause(title: String, text: String, fix: Fix? = null) { out += Trouble(Trouble.Kind.CAUSE, title, text, fix) }
        fun tryIt(title: String, text: String, fix: Fix? = null) { out += Trouble(Trouble.Kind.TRY, title, text, fix) }
        fun info(title: String, text: String, fix: Fix? = null) { out += Trouble(Trouble.Kind.INFO, title, text, fix) }
        val on = s.protectionOn
        val active = on && s.pausedUntil == null

        fun serverDown() {
            if (on && !s.running) cause("Serwer DNS Tarczy nie działa", s.error ?: "Windows pyta Tarczę, a ona nie odpowiada.", Fix.START_SERVER)
        }
        fun encryptedDown() {
            if (on && s.dnsLink == DnsLink.ENCRYPTED_DOWN) {
                cause("Szyfrowany DNS nie odpowiada", "Masz włączone „Tylko szyfrowany DNS”, więc adresy stron nie są znajdowane. Zdarza się to w sieciach z logowaniem i w firmach.", Fix.STRICT_OFF)
            }
        }
        fun tunnel() = s.tunnel?.let { (name, line) ->
            cause("VPN „$name” omija Tarczę", tunnelHelp(line), Fix.VPN_DNS)
        }

        when (p) {
            Problem.SITE -> {
                serverDown()
                encryptedDown()
                when {
                    !on -> info("To nie Tarcza", "Ochrona jest wyłączona, więc niczego nie blokuje.")
                    !active -> info("Blokowanie jest wstrzymane", "Do ${s.pausedUntil} Tarcza przepuszcza wszystkie domeny. Jeśli strona dalej nie działa, przyczyna jest gdzie indziej.", Fix.RESUME)
                    else -> tryIt("Wstrzymaj i odśwież stronę", "Jeśli po wstrzymaniu strona działa, znajdź poniżej zablokowaną domenę i zezwól na nią.", Fix.PAUSE)
                }
                if (s.webOn) tryIt("Filtr stron mógł wyciąć za dużo", "Dodaj adres strony do wykluczeń. Reklamy z obcych domen dalej będą blokowane.", Fix.OPEN_WEB)
            }
            Problem.PROGRAM -> {
                serverDown()
                encryptedDown()
                if (active) {
                    tryIt("Dodaj go do programów bez filtra", "Tarcza przestanie mu blokować domeny" + (if (s.freePrograms.isEmpty()) "." else " (teraz na liście: ${s.freePrograms.joinToString(", ")})."), Fix.PROGRAMS)
                    tryIt("Sprawdź, czy to na pewno Tarcza", "Wstrzymaj blokowanie i uruchom program ponownie. Jeśli dalej nie działa, filtr nie jest przyczyną.", Fix.PAUSE)
                }
                tryIt("Program nie widzi innych urządzeń?", "LocalSend, drukarki i podobne łączą się bezpośrednio, bez pytania o domeny. Zwykle blokuje je Zapora Windows. Na tej samej stronie Tarcza pokaże, czy tak jest, i ją naprawi.", Fix.PROGRAMS)
                if (s.vpnUp) tryIt("Rozłącz na próbę VPN", "VPN, który kieruje cały ruch przez serwer, często odcina urządzenia w domowej sieci.")
                info("Sprawdź też telefon", "Oba urządzenia muszą być w tej samej sieci Wi-Fi, nie w sieci dla gości. Jeśli na telefonie działa Tarcza, ustaw LocalSend jako „Bez filtra”: Sieć → Aplikacje.")
            }
            Problem.NO_INTERNET -> {
                serverDown()
                encryptedDown()
                if (on) tryIt("Wyłącz ochronę na próbę", "Tarcza przywróci DNS Windows. Jeśli dalej nic się nie otwiera, przyczyną jest sieć: router, operator albo kabel.", Fix.DISABLE)
                else info("To nie Tarcza", "Ochrona jest wyłączona. Sprawdź router i kabel, a potem uruchom rozwiązywanie problemów z siecią w Windows.")
            }
            Problem.ADS -> {
                serverDown()
                when {
                    !on -> cause("Ochrona jest wyłączona", "Windows nie pyta Tarczy o domeny, więc reklamy przechodzą.", Fix.ENABLE)
                    !active -> cause("Blokowanie jest wstrzymane", "Tarcza przepuszcza wszystko do ${s.pausedUntil}.", Fix.RESUME)
                }
                if (s.domains <= 1) cause("Brak pobranych list", "Bez list Tarcza nie wie, co blokować.", Fix.DOWNLOAD)
                if (s.ownDnsBrowsers.isNotEmpty()) {
                    cause(
                        "${s.ownDnsBrowsers.joinToString(", ")}: własny DNS",
                        "Ta przeglądarka pyta swój serwer i omija Tarczę. W jej ustawieniach prywatności wyłącz „bezpieczny DNS” (w Firefoksie: DNS przez HTTPS).",
                    )
                } else if (!s.blocksBrowserDoh) {
                    cause("Przeglądarki mogą omijać Tarczę", "Blokada ich własnego szyfrowanego DNS jest wyłączona.", Fix.BLOCK_DOH)
                }
                tunnel()
                when {
                    !s.webOn -> tryIt("Włącz filtrowanie stron", "Portale takie jak wp.pl podają reklamy z tych samych adresów co artykuły. Usuwa je dopiero filtr stron.", Fix.OPEN_WEB)
                    !s.webRunning || !s.certOk -> cause("Filtr stron nie działa", "Serwer filtra albo jego certyfikat wymaga naprawy.", Fix.WEB)
                    else -> info("Filtr stron działa na wybranych stronach", "Obejmuje ${s.webSites} adresów. Jeśli reklamy są gdzie indziej, dodaj tę stronę do listy.", Fix.OPEN_WEB)
                }
                info("Reklamy w YouTube i w programach", "Przychodzą z tych samych serwerów co film, więc DNS ich nie odróżni. W przeglądarce pomaga dodatek uBlock Origin.")
            }
            Problem.CERT -> {
                if (s.webOn && !s.certOk) cause("Windows nie ufa certyfikatowi Tarczy", "Dlatego przeglądarka ostrzega na filtrowanych stronach.", Fix.WEB)
                if (s.webOn && s.firefoxMissesCert) cause("Firefox ma własną listę certyfikatów", "Trzeba mu pozwolić korzystać z listy Windows.", Fix.FIREFOX)
                info(
                    "Na innych stronach potraktuj ostrzeżenie poważnie",
                    (if (s.webOn) "Tarcza filtruje tylko wybrane strony, nigdy banki, pocztę ani logowanie. " else "Filtr stron jest wyłączony, więc to nie Tarcza. ") +
                        "Nie wpisuj tam hasła ani danych karty. Sprawdź też datę i godzinę komputera.",
                )
            }
            Problem.VPN -> {
                serverDown()
                encryptedDown()
                tunnel()
                if (s.tunnel == null) {
                    info(
                        "Nie widzę VPN-a, który omija Tarczę",
                        "Połącz VPN i sprawdź jeszcze raz. Niektóre programy mają własny bloker lub „ochronę DNS” — wyłącz ją w ich ustawieniach.",
                    )
                }
            }
        }
        return out.sortedBy { it.kind }
    }

    fun tunnelHelp(line: String) =
        "Windows pyta serwer DNS tunelu, więc reklamy i groźne strony nie są blokowane. W programie WireGuard wybierz tunel → Edytuj i zamień linię DNS na:\n$line\nZapisz i połącz ponownie. Ruch dalej idzie przez VPN."

    /** Zablokowane w ostatnich [minutes] minutach, każda domena raz, najnowsze na górze. Bez elementów stron (HTTPS). */
    fun recentBlocks(log: List<LogEntry>, now: LocalDateTime = LocalDateTime.now(), minutes: Long = 10): List<LogEntry> =
        log.filter { it.blocked && it.kind != BlockKind.WEB && Duration.between(LocalDateTime.of(it.date, it.time), now).toMinutes() < minutes }
            .distinctBy { it.host }
}

@Composable
fun TroublePage(m: AppModel) {
    val p = m.problem
    if (p == null) {
        Text("Co się dzieje?", style = MaterialTheme.typography.headlineSmall)
        GroupCard(rows = Problem.entries.map { x ->
            { ListRow(x.title, x.subtitle, x.icon, onClick = { m.openProblem(x) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.muted) } }
        })
        SelfTestHint(m)
        return
    }
    LaunchedEffect(p) { if (m.trouble == null) m.loadTrouble() }
    Text(p.title, style = MaterialTheme.typography.headlineSmall)
    if (m.troubleLoading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent, trackColor = C.line)
    m.trouble?.let { s ->
        GroupCard(
            rows = Troubleshooter.diagnose(p, s).map { t ->
                {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(92.dp)) { Badge(t.kind.label, t.kind.status.color, t.kind.status.container) }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(t.title, style = MaterialTheme.typography.titleMedium)
                            Text(t.text, color = C.textVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                        t.fix?.let { f -> TechButton(f.label, filled = t.kind == Trouble.Kind.CAUSE, enabled = !m.troubleLoading && !m.busy) { m.applyFix(f) } }
                    }
                }
            },
        )
    }
    if (p == Problem.SITE && m.protectionOn) RecentBlocks(m)
    SelfTestHint(m)
}

@Composable
private fun RecentBlocks(m: AppModel) {
    val s by m.blocker.state.collectAsState()
    val recent = Troubleshooter.recentBlocks(s.log).take(15)
    SectionHeader("zablokowane w ostatnich 10 minutach")
    if (recent.isEmpty()) {
        Tile { Text("Nic. Odśwież stronę, która nie działa, a zablokowane domeny pojawią się tutaj.", color = C.textVariant) }
        return
    }
    Text("Szukaj nazwy podobnej do strony, która nie działa. Reklam i trackerów (ads, analytics, pixel) nie odblokowuj.", color = C.textVariant)
    GroupCard(
        rows = recent.map { e ->
            {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(e.host, Modifier.weight(1f), style = T.mono, maxLines = 1)
                    val (label, color) = kindLabel(e.kind)
                    Text(label, style = T.label, color = color)
                    Text(e.time.format(DateTimeFormatter.ofPattern("HH:mm")), style = T.value, color = C.muted)
                    TechButton("Dlaczego?") { m.explainHost = e.host }
                    // Groźnej strony nie odblokowuje się jednym kliknięciem — najpierw „Dlaczego?”.
                    if (e.kind == BlockKind.AD) TechButton("Zezwól") { m.allow(e.host) }
                }
            }
        },
    )
}

@Composable
private fun SelfTestHint(m: AppModel) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text("Nic nie pasuje? Test działania sprawdzi wszystko po kolei.", Modifier.weight(1f), color = C.textVariant)
    TechButton("Test działania") { m.diagnostics = null; m.openPage(Page.DIAGNOSTICS) }
}
