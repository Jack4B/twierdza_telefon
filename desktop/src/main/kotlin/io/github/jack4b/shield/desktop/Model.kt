package io.github.jack4b.shield.desktop

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.jack4b.shield.engine.dns.DnsLink
import io.github.jack4b.shield.engine.link.CompositeDomainReputation
import io.github.jack4b.shield.engine.link.DomainReputation
import io.github.jack4b.shield.engine.link.InMemoryDomainReputation
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.link.ReputationHit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.DateTimeFormatter

/** Ekrany paska bocznego — te same nazwy co dolny pasek telefonu (bez Połączeń, z osobnym Sprawdź). */
enum class Screen(val label: String, val icon: ImageVector) {
    START("Start", Icons.Rounded.SpaceDashboard),
    EVENTS("Zdarzenia", Icons.AutoMirrored.Rounded.List),
    NETWORK("Sieć", Icons.AutoMirrored.Rounded.ShowChart),
    CHECK("Sprawdź", Icons.Rounded.Search),
    PROTECTION("Ochrona", Icons.Rounded.Shield),
}

/** Podstrony Ochrony (jak `SettingsSection` w telefonie). */
enum class Page(val title: String) {
    TROUBLE("Coś nie działa?"),
    SCAM("Podejrzewam oszustwo"),
    DIAGNOSTICS("Test działania"),
    WEB("Filtrowanie stron (HTTPS)"),
    REMOTE("Strażnik zdalnego pulpitu"),
    PROGRAMS("Programy bez filtra"),
    SERVICES("Serwisy zewnętrzne"),
    LINK_RULES("Reguły linków"),
    MESSAGE_RULES("Reguły wiadomości"),
    DNS("Serwer DNS"),
    BACKUP("Kopia zapasowa"),
    UPDATES("Aktualizacje"),
    ABOUT("O aplikacji"),
}

/** Co przekazać do ekranu Sprawdź z pola na Starcie (jak `QuickInput` w telefonie). */
sealed interface CheckRequest {
    data class Link(val text: String) : CheckRequest
    data class Phone(val text: String) : CheckRequest
    data class Message(val text: String) : CheckRequest
    data class FileCheck(val file: File) : CheckRequest
    data class Password(val text: String = "") : CheckRequest
    data object Image : CheckRequest
}

/** Moduł ochrony na Windows — segmenty paska stanu na Starcie. */
data class Module(val title: String, val status: Status, val line: String)

/** Stan aplikacji współdzielony przez ekrany. */
class AppModel(val store: Store, val blocker: Blocker, val scope: CoroutineScope, val web: WebShield = WebShield(store, blocker)) {
    init {
        C.palette = DesktopPalette.fromStored(store.str("settings", "palette"))
    }

    var screen by mutableStateOf(Screen.START)
    var page by mutableStateOf<Page?>(null)
    var networkTab by mutableIntStateOf(0)
    var eventsFilter by mutableIntStateOf(0)
    var check by mutableStateOf<CheckRequest?>(null)
    var protectionOn by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var explainHost by mutableStateOf<String?>(null)
    var autostart by mutableStateOf(false)
    var diagnostics by mutableStateOf<List<CheckResult>?>(null)
    var diagnosticsRunning by mutableStateOf(false)

    // Sprawdzanie zrzutu ekranu
    var shot by mutableStateOf<ShotState?>(null)

    fun checkImage(image: java.awt.image.BufferedImage) {
        check = CheckRequest.Image
        go(Screen.CHECK)
        val started = ShotState(image, busy = true)
        shot = started
        io {
            val done = Shot.check(this, image)
            // W międzyczasie mógł zostać wklejony następny zrzut.
            if (shot === started) shot = done
        }
    }

    fun checkImageFile(file: File) {
        Shot.load(file)?.let(::checkImage) ?: run { message = "Nie udało się otworzyć obrazu. Zapisz go jako PNG lub JPG." }
    }

    /** Obraz ze schowka → sprawdzenie; false = w schowku nie ma obrazu. */
    fun pasteImage(): Boolean = Clipboard.image()?.let { checkImage(it); true } ?: false

    // „Coś nie działa?” i „Podejrzewam oszustwo”
    var problem by mutableStateOf<Problem?>(null)
    var trouble by mutableStateOf<TroubleState?>(null)
    var troubleLoading by mutableStateOf(false)
    var scamCase by mutableStateOf<ScamCase?>(null)

    /** Tunel VPN, który pyta własny DNS i omija filtr (null = nie ma takiego). */
    var tunnelBypass by mutableStateOf<String?>(null)

    fun openProblem(p: Problem?) {
        trouble = null
        problem = p
        openPage(Page.TROUBLE)
    }

    fun loadTrouble() {
        if (troubleLoading) return
        troubleLoading = true
        io {
            trouble = runCatching { TroubleState.read(this) }.getOrNull()
            troubleLoading = false
        }
    }

    /** Po naprawie: ustalenia na otwartej stronie „Coś nie działa?” od nowa. */
    private fun refreshTrouble() {
        if (page == Page.TROUBLE && problem != null) trouble = runCatching { TroubleState.read(this) }.getOrNull()
    }

    fun tunnelDnsLine(tunnels: List<AdapterDns>) = WinDns.tunnelDnsLine(tunnels, blocker.boundV4 ?: "127.0.0.1", blocker.boundV6)

    /** Po zmianie sieci: świeże połączenie z serwerem DNS i sprawdzenie, czy VPN nie omija Tarczy. */
    fun onNetworkChanged(changed: Boolean, tunnelUp: Boolean) {
        if (changed) blocker.networkChanged()
        tunnelBypass = if (tunnelUp && protectionOn) WinDns.adapters().firstOrNull { it.tunnelBypasses }?.name else null
    }

    // Strażnik zdalnego pulpitu
    private val remoteGuard = RemoteGuard().also { g -> blocker.onHost = { g.onHost(it, System.currentTimeMillis()) } }
    var remoteActive by mutableStateOf<ActiveRemote?>(null)
    var remoteWarning by mutableStateOf<RemoteWarning?>(null)
    var remoteEndFailed by mutableStateOf(false)
    val remoteGuardOn: Boolean get() = store.bool("remote", "enabled") ?: true

    fun remoteIgnored(): Set<String> = store.ss("remote", "ignored") ?: emptySet()

    fun setRemoteGuard(on: Boolean) {
        store.setBool("remote", "enabled", on)
        if (!on) { remoteActive = null; remoteWarning = null }
        changed()
    }

    fun setRemoteIgnored(tool: String, ignore: Boolean) {
        store.setSs("remote", "ignored", if (ignore) remoteIgnored() + tool else remoteIgnored() - tool)
        changed()
    }

    /** Jeden przebieg (co 2 s): działające programy i tytuły okien, wyłącznie w pamięci. */
    fun remoteTick(procs: List<Proc>, windows: () -> List<Win>, now: Long = System.currentTimeMillis()) {
        if (!remoteGuardOn) return
        val wins = windows()
        val active = RemoteTools.active(procs, wins)
        remoteActive = active.firstOrNull()
        val counted = active.map { it.name } - remoteIgnored()
        remoteGuard.step(now, counted, if (counted.isEmpty()) emptyList() else RemoteTools.browserTitles(procs, wins))?.let {
            remoteEndFailed = false
            remoteWarning = it
        }
    }

    fun previewRemoteWarning() {
        remoteEndFailed = false
        remoteWarning = RemoteWarning("AnyDesk", "mBank (przykład)", example = true)
    }

    /**
     * Zamyka zdalny pulpit na kliknięcie. Sukces dopiero wtedy, gdy nie został żaden proces programu: usługa działająca
     * w tle mogłaby dalej pokazywać ekran, a Tarcza bez uprawnień administratora jej nie zamknie.
     */
    fun endRemote(procs: () -> List<Proc> = WinProcesses::list, kill: (Set<Long>) -> Unit = WinProcesses::kill) {
        val warning = remoteWarning
        if (warning?.example == true) { remoteWarning = null; return }
        val name = warning?.tool ?: remoteActive?.name ?: return
        val known = remoteActive?.takeIf { it.name == name }?.pids.orEmpty()
        fun left() = procs().filter { RemoteTools.byExe(it.exe)?.name == name || it.pid in known }.map { it.pid }.toSet()
        io {
            kill(left())
            kotlinx.coroutines.delay(1_500)
            remoteEndFailed = left().isNotEmpty()
            if (!remoteEndFailed) {
                remoteActive = null
                remoteWarning = null
                changed("$name zamknięty")
            } else if (remoteWarning == null) {
                changed("Część programu $name nadal działa w tle. Wyjmij kabel sieciowy albo wyłącz Wi-Fi.")
            }
        }
    }

    // Programy bez filtra
    val programs = Programs(store, blocker).also { p ->
        web.freeClient = { port -> p.running && p.isFree(TcpOwners.pidOf(port, web.state.value.port)) }
    }
    var runningPrograms by mutableStateOf<List<RunningProgram>?>(null)
    var pickedProgram by mutableStateOf<RunningProgram?>(null)
    var programsBusy by mutableStateOf(false)
    var dnsLogOn by mutableStateOf<Boolean?>(null)

    /** Zapora Windows dla każdego programu z listy (klucz: nazwa pliku). */
    var lan by mutableStateOf<Map<String, LanAccess>>(emptyMap())

    /** Zrzuty ekranów pokazują przykładowe programy zamiast tych z komputera. */
    internal var loadablePrograms = true

    fun loadPrograms() {
        if (!loadablePrograms) return
        io {
            val procs = WinProcesses.list()
            programs.onProcesses(procs)
            runningPrograms = ProgramPicker.running(procs)
            if (WinDns.isWindows) readProgramState()
            changed()
        }
    }

    private fun readProgramState() {
        dnsLogOn = DnsLog.enabled()
        lan = programs.list().associate { it.exe to LanFirewall.check(it.path) }
    }

    /** Skrypty administratora w jednym oknie Windows; wynik zawsze sprawdzany odczytem, nie kodem wyjścia. */
    private fun programsJob(block: () -> String) {
        if (programsBusy) return
        programsBusy = true
        io {
            val msg = runCatching(block).getOrElse { it.message ?: "Nie udało się" }
            if (WinDns.isWindows) readProgramState()
            programsBusy = false
            changed(msg)
        }
    }

    fun addProgram(p: FreeProgram, allowLan: Boolean) = programsJob {
        programs.add(p)
        pickedProgram = null
        val needLog = !DnsLog.enabled()
        val scripts = listOfNotNull(DnsLog.script(true).takeIf { needLog }, if (allowLan && p.path != null) LanFirewall.allowScript(p) else null)
        if (scripts.isNotEmpty() && WinDns.isWindows) WinDns.elevated(scripts.joinToString("; "))
        programs.onProcesses(WinProcesses.list())
        val logOk = DnsLog.enabled()
        if (needLog && logOk) programs.ownsLog = true
        val lanOk = !allowLan || LanFirewall.check(p.path) == LanAccess.ALLOWED
        when {
            !WinDns.isWindows || (logOk && lanOk) -> "${p.name}: dodano do programów bez filtra"
            else -> "${p.name}: dodano, ale bez zgody administratora część zmian się nie udała. Zobacz wiersze przy programie."
        }
    }

    fun removeProgram(exe: String) = programsJob {
        val name = programs.list().firstOrNull { it.exe.equals(exe, true) }?.name ?: FreeProgram.displayName(exe)
        programs.remove(exe)
        val dropLog = programs.list().isEmpty() && programs.ownsLog && DnsLog.enabled()
        val scripts = listOfNotNull(LanFirewall.removeScript(exe).takeIf { LanFirewall.hasOwnRule(exe) }, DnsLog.script(false).takeIf { dropLog })
        if (scripts.isNotEmpty()) WinDns.elevated(scripts.joinToString("; "))
        if (dropLog && !DnsLog.enabled()) programs.ownsLog = false
        if (LanFirewall.hasOwnRule(exe)) "$name znowu jest filtrowany, ale bez zgody administratora reguła „Tarcza: $name w sieci lokalnej” została w Zaporze Windows."
        else "$name znowu jest filtrowany"
    }

    fun allowLan(p: FreeProgram) = programsJob {
        WinDns.elevated(LanFirewall.allowScript(p))
        if (LanFirewall.check(p.path) == LanAccess.ALLOWED) "Zapora Windows przepuszcza teraz ${p.name} w Twojej sieci" else "Zapora bez zmian. Potwierdź okno administratora."
    }

    fun enableDnsLog() = programsJob {
        WinDns.elevated(DnsLog.script(true))
        if (DnsLog.enabled()) { programs.ownsLog = true; "Dziennik zapytań DNS włączony" } else "Nie włączono. Potwierdź okno administratora."
    }

    // Aktualizacje (wyłącznie na żądanie użytkownika)
    var updateChecking by mutableStateOf(false)
    var updateRelease by mutableStateOf<DesktopUpdater.ReleaseInfo?>(null)
    var updateChecked by mutableStateOf(false)
    var updateDownloading by mutableStateOf(false)
    var updateProgress by mutableStateOf(0f)
    var updateDownloaded by mutableStateOf<DesktopUpdater.DownloadedMsi?>(null)
    var updateError by mutableStateOf<String?>(null)

    fun setPalette(p: DesktopPalette) {
        C.palette = p
        store.setStr("settings", "palette", p.name)
        changed("Paleta kolorów: ${p.label}")
    }

    fun checkUpdates() {
        if (updateChecking || updateDownloading) return
        updateChecking = true
        updateError = null
        updateDownloaded = null
        scope.launch {
            DesktopUpdater.checkLatest().fold(
                onSuccess = { rel ->
                    updateRelease = rel
                    updateChecked = true
                },
                onFailure = { e ->
                    updateError = e.message ?: "Nie udało się połączyć z GitHubem"
                },
            )
            updateChecking = false
        }
    }

    fun downloadUpdate() {
        val rel = updateRelease ?: return
        if (updateDownloading) return
        updateDownloading = true
        updateProgress = 0f
        updateError = null
        scope.launch {
            DesktopUpdater.downloadAndVerify(rel) { p -> updateProgress = p }.fold(
                onSuccess = { dl ->
                    updateDownloaded = dl
                    message = "Pobrano i zweryfikowano instalator Tarcza ${rel.version}"
                },
                onFailure = { e ->
                    updateError = e.message ?: "Błąd pobierania instalatora"
                },
            )
            updateDownloading = false
        }
    }

    fun launchDownloadedUpdate() {
        val dl = updateDownloaded ?: return
        DesktopUpdater.launchInstaller(dl.file).fold(
            onSuccess = { message = "Uruchomiono instalator Tarczy — dokończ aktualizację w oknie Windows." },
            onFailure = { e -> updateError = e.message ?: "Nie udało się uruchomić instalatora" },
        )
    }

    fun runDiagnostics() {
        if (diagnosticsRunning) return
        diagnosticsRunning = true
        io {
            diagnostics = runCatching { Diagnostics.run(this) }.getOrElse { listOf(CheckResult("Test działania", CheckState.FAIL, it.message ?: it.toString())) }
            diagnosticsRunning = false
        }
    }

    fun applyFix(f: Fix) {
        when (f) {
            Fix.ENABLE -> { setProtection(true); return }
            Fix.DISABLE -> { setProtection(false); return }
            Fix.OPEN_WEB -> { openPage(Page.WEB); return }
            Fix.PROGRAMS -> { openPage(Page.PROGRAMS); return }
            else -> {}
        }
        if (page == Page.TROUBLE) {
            troubleLoading = true
            io {
                val msg = runCatching { Diagnostics.fix(this, f) }.getOrElse { it.message ?: "Nie udało się" }
                changed(msg)
                refreshTrouble()
                troubleLoading = false
            }
            return
        }
        diagnosticsRunning = true
        io {
            val msg = runCatching { Diagnostics.fix(this, f) }.getOrElse { it.message ?: "Nie udało się" }
            diagnosticsRunning = false
            changed(msg)
            runDiagnostics()
        }
    }

    /** Zmiana konfiguracji (listy, reguły, klucze) → ekrany czytają ją od nowa. */
    var revision by mutableIntStateOf(0)
        private set

    fun changed(msg: String? = null) {
        revision++
        msg?.let { message = it }
    }

    fun go(s: Screen) {
        screen = s
        page = null
    }

    fun openPage(p: Page) {
        screen = Screen.PROTECTION
        page = p
    }

    fun io(block: suspend () -> Unit) = scope.launch { withContext(Dispatchers.IO) { block() } }

    /** Włącza / wyłącza ochronę: serwer DNS + DNS Windows (UAC). Stan = to, co faktycznie ustawione w Windows. */
    fun setProtection(on: Boolean) {
        if (busy) return
        busy = true
        io {
            if (on) {
                blocker.start()
                val st = blocker.state.value
                when {
                    // Dotąd błąd startu serwera (np. zajęty port 53) był niewidoczny — przełącznik po cichu wracał.
                    !st.running -> message = st.error ?: "Serwer DNS Tarczy nie wystartował"
                    WinDns.enable(blocker.boundV4 ?: "127.0.0.1", blocker.boundV6) -> {
                        protectionOn = true
                        WinDns.flush()
                        // Po restarcie komputera Windows nadal pyta Tarczę — Tarcza musi wtedy wstać sama.
                        if (!WinDns.autostartEnabled()) WinDns.setAutostart(true)
                        // Od razu sprawdź, czy zapytania Windows naprawdę docierają.
                        val before = blocker.testHits.get()
                        WinDns.resolve("e${System.currentTimeMillis() % 1_000_000}.${Blocker.TEST_DOMAIN}")
                        if (blocker.testHits.get() > before) {
                            message = "Ochrona włączona — Windows pyta teraz Tarczę o każdą domenę"
                        } else {
                            message = "DNS ustawiony, ale zapytania Windows nie docierają do Tarczy — zobacz Test działania"
                            diagnostics = null
                            page = Page.DIAGNOSTICS
                            screen = Screen.PROTECTION
                        }
                    }
                    WinDns.isWindows -> {
                        blocker.stop()
                        message = "Nie zmieniono DNS Windows — potwierdź okno administratora (szczegóły: Ochrona → Test działania)"
                    }
                    else -> protectionOn = true
                }
            } else {
                if (!WinDns.systemUsesTarcza() || WinDns.disable()) {
                    blocker.stop()
                    protectionOn = false
                    message = "Ochrona wyłączona — DNS Windows przywrócony"
                } else {
                    message = "Nie przywrócono DNS — potwierdź okno administratora"
                }
            }
            autostart = WinDns.autostartEnabled()
            busy = false
            refreshTrouble()
        }
    }

    var webBusy by mutableStateOf(false)

    /**
     * Filtrowanie HTTPS: certyfikat (nowy przy zmianie listy stron) → zgoda Windows na certyfikat → serwer → PAC.
     * Cudze ustawienia proxy (firma, inny program) nie są ruszane.
     */
    fun setWeb(on: Boolean) {
        if (webBusy) return
        webBusy = true
        io {
            message = runCatching { if (on) enableWeb() else disableWeb() }.getOrElse { it.message ?: "Błąd filtrowania stron" }
            webBusy = false
            refreshTrouble()
            revision++
        }
    }

    private fun enableWeb(): String {
        WinWeb.foreignProxy()?.let { return "Nie włączono: $it. Tarcza nie zmienia cudzych ustawień proxy." }
        val errors = web.refresh(all = false)
        val sites = web.sites()
        if (web.ca.needsNew(sites)) web.ca.generate(sites)
        val thumb = web.ca.thumbprint()
        if (WinDns.isWindows && !WinWeb.certInstalled(thumb)) {
            if (!WinWeb.installCert(web.ca.derFile(), thumb)) return "Nie dodano certyfikatu — w oknie Windows wybierz „Tak”."
            WinWeb.removeCerts(exceptThumbprint = thumb)
        }
        if (!web.start()) return web.state.value.error ?: "Serwer filtrowania nie wystartował"
        if (WinDns.isWindows && !WinWeb.setPac(web.pacUrl)) return "Nie ustawiono proxy w Windows"
        web.setEnabled(true)
        val test = web.selfTest()
        return when {
            test.isFailure -> "Filtrowanie włączone, ale test nie przeszedł: ${test.exceptionOrNull()?.message}"
            errors.isNotEmpty() -> "Filtrowanie włączone. Nie pobrano: ${errors.joinToString()}"
            else -> "Filtrowanie stron włączone — odśwież stronę (Ctrl+F5)"
        }
    }

    private fun disableWeb(): String {
        WinWeb.clearPac()
        web.stop()
        web.setEnabled(false)
        return "Filtrowanie stron wyłączone"
    }

    /** Zmiana listy stron = nowy certyfikat ograniczony do nowej listy (Windows pyta ponownie). */
    fun setWebSites(sites: Set<String>) {
        web.setSites(sites)
        if (web.enabled()) setWeb(true) else revision++
    }

    /** Wyłącza filtrowanie i usuwa certyfikat z Windows i z dysku. */
    fun removeWebCert() {
        if (webBusy) return
        webBusy = true
        io {
            disableWeb()
            WinWeb.removeCerts()
            web.ca.delete()
            message = "Certyfikat Tarczy usunięty z Windows i z dysku"
            webBusy = false
            revision++
        }
    }

    fun pause(minutes: Int) {
        blocker.pause(minutes)
        changed(when { minutes <= 0 -> "Blokowanie wznowione"; minutes < 60 -> "Blokowanie wstrzymane na $minutes min"; else -> "Blokowanie wstrzymane na ${minutes / 60} godz." })
    }

    fun allow(host: String) {
        blocker.setUserRule(host, block = false)
        changed("Zezwolono: $host")
    }

    fun block(host: String) {
        blocker.setUserRule(host, block = true)
        changed("Zablokowano: $host")
    }

    // ---------------------------------------------------------------- moduły (4 segmenty jak w telefonie)

    fun modules(): List<Module> {
        val on = blocker.enabledLists()
        val sec = blocker.allLists().filter { it.group == Blocker.SECURITY && it.id in on }
        val secReady = sec.count { blocker.listFile(it.id).exists() }
        val ads = blocker.allLists().filter { it.group != Blocker.SECURITY && it.id in on }
        val paused = blocker.paused
        return listOf(
            Module(
                "Bloker reklam",
                when { !protectionOn -> Status.OFF; paused || tunnelBypass != null -> Status.WARN; else -> Status.ON },
                when {
                    !protectionOn -> "wyłączony"
                    tunnelBypass != null -> "omijany przez VPN $tunnelBypass"
                    paused -> "wstrzymany do ${pausedUntilText()}"
                    else -> "${ads.size} list · ${fmt(blocker.state.value.todayBlocked)} dziś"
                },
            ),
            Module(
                "Bazy zagrożeń",
                when { sec.isEmpty() -> Status.OFF; secReady < sec.size || !protectionOn -> Status.WARN; else -> Status.ON },
                when {
                    sec.isEmpty() -> "wyłączone"
                    secReady < sec.size -> "pobrane $secReady z ${sec.size}"
                    else -> sec.joinToString(" · ") { it.name.substringBefore(" —").substringBefore(" (") }
                },
            ),
            Module(
                "Szyfrowany DNS",
                when { !protectionOn -> Status.OFF; blocker.state.value.dnsLink == DnsLink.AS_CONFIGURED -> Status.ON; else -> Status.WARN },
                when {
                    !protectionOn -> "wyłączony"
                    blocker.state.value.dnsLink == DnsLink.PLAIN_FALLBACK -> "chwilowo bez szyfrowania"
                    blocker.state.value.dnsLink == DnsLink.ENCRYPTED_DOWN -> "serwer nie odpowiada"
                    else -> "${blocker.upstream().label.substringBefore(" (")} · DoH"
                },
            ),
            Module(
                "Filtrowanie stron",
                when { !web.enabled() -> Status.OFF; web.state.value.running -> Status.ON; else -> Status.WARN },
                when {
                    !web.enabled() -> "wyłączone — reklamy z domen stron zostają"
                    !web.state.value.running -> "serwer nie działa"
                    else -> "${web.sites().size} stron · ${fmt(web.state.value.blockedToday)} dziś"
                },
            ),
            Module(
                "Ochrona DNS",
                when {
                    !protectionOn -> Status.OFF
                    blocker.cnameUncloaking() && blocker.dnsRebinding() -> Status.ON
                    blocker.cnameUncloaking() || blocker.dnsRebinding() -> Status.WARN
                    else -> Status.OFF
                },
                "CNAME ${if (blocker.cnameUncloaking()) "WŁ." else "WYŁ."} · Rebinding ${if (blocker.dnsRebinding()) "WŁ." else "WYŁ."}",
            ),
            Module("Start z Windows", if (autostart) Status.ON else Status.OFF, if (autostart) "w zasobniku po zalogowaniu" else "wyłączony"),
            Module(
                "Zdalny pulpit",
                // Działający zdalny pulpit ma osobny kafelek na Starcie; sam strażnik jest wtedy sprawny.
                if (remoteGuardOn) Status.ON else Status.OFF,
                when { !remoteGuardOn -> "wyłączony"; remoteActive != null -> "teraz działa ${remoteActive?.name}"; else -> "ostrzega przy stronie banku" },
            ),
        )
    }

    fun pausedUntilText(): String = java.time.Instant.ofEpochMilli(blocker.pausedUntil()).atZone(java.time.ZoneId.systemDefault())
        .toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))

    // ---------------------------------------------------------------- Sprawdź link: reguły użytkownika + bazy bezpieczeństwa blokera

    fun linkAnalyzer(): LinkAnalyzer = LinkAnalyzer(
        CompositeDomainReputation(
            listOf(
                InMemoryDomainReputation(
                    blocked = store.domains(false).associateWith { "Twoja reguła" },
                    trusted = store.domains(true).associateWith { "Twoja reguła" },
                ),
                DomainReputation { host, _ -> blocker.securitySource(host)?.let { ReputationHit.Blocked(it) } },
            ),
        ),
    )

    companion object {
        const val NO_IMAGE = "W schowku nie ma obrazu. Zrób zrzut: Win + Shift + S."
    }
}
