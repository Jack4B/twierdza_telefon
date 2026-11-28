package io.github.jack4b.shield.feature.diagnostics

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.AppContainer
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.data.scan.MalwareScanner
import io.github.jack4b.shield.data.scan.ScanTarget
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.IncomingCall
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import io.github.jack4b.shield.engine.link.FindingCode
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.feature.calls.CallScreeningRole
import io.github.jack4b.shield.feature.links.BrowserList
import io.github.jack4b.shield.feature.messages.NotificationAccess
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.TimeUnit

enum class CheckState { OK, WARN, FAIL, INFO, RUNNING }

enum class CheckGroup(val label: String) {
    LINKS("Linki"),
    CALLS("Połączenia"),
    MESSAGES("Wiadomości"),
    SCANNER("Skaner"),
    ADBLOCK("Bloker reklam"),
}

/** Akcja naprawy — wykonywana przez ekran (uprawnienia, okna systemowe, nawigacja). */
enum class Fix(val label: String) {
    TRY_LINK("Wypróbuj"),
    DOWNLOAD_CERT("Pobierz CERT Polska"),
    LINK_SETTINGS("Ustawienia linków"),
    DEFAULT_BROWSER("Ustaw"),
    CALL_ROLE("Nadaj rolę"),
    OPEN_CALLS("Otwórz"),
    NOTIFICATIONS("Zezwól"),
    NOTIFICATION_ACCESS("Otwórz ustawienia"),
    NOTIFICATION_SETTINGS("Ustawienia powiadomień"),
    REBIND("Połącz ponownie"),
    RUN_MESSAGE_TEST("Uruchom test"),
    BATTERY("Zezwól"),
    DOWNLOAD_SIGNATURES("Pobierz bazę"),
    SAVE_TEST_FILE("Zapisz plik testowy"),
    ENABLE_SCAN_NEW("Włącz"),
    OPEN_ADBLOCK("Otwórz bloker"),
    NETWORK_SETTINGS("Ustawienia sieci"),
}

enum class CheckId(val group: CheckGroup, val title: String) {
    LINK_ENGINE(CheckGroup.LINKS, "Rozpoznawanie oszustw w linkach"),
    LINK_FEEDS(CheckGroup.LINKS, "Bazy niebezpiecznych stron"),
    LINK_HANDLER(CheckGroup.LINKS, "Tarcza w „Otwórz za pomocą”"),
    LINK_BROWSER(CheckGroup.LINKS, "Sprawdzanie każdego kliknięcia"),
    CALL_ROLE(CheckGroup.CALLS, "Rola filtra połączeń"),
    CALL_ENGINE(CheckGroup.CALLS, "Reguły blokowania"),
    CALL_REPUTATION(CheckGroup.CALLS, "Baza numerów spamu"),
    NOTIFICATIONS(CheckGroup.CALLS, "Powiadomienia Tarczy"),
    MESSAGE_ACCESS(CheckGroup.MESSAGES, "Dostęp do powiadomień"),
    MESSAGE_SERVICE(CheckGroup.MESSAGES, "Usługa nasłuchu"),
    MESSAGE_E2E(CheckGroup.MESSAGES, "Test na żywo: SMS z oszustwem"),
    BATTERY(CheckGroup.MESSAGES, "Działanie w tle"),
    SCAN_SIGNATURES(CheckGroup.SCANNER, "Baza sygnatur"),
    SCAN_DETECTION(CheckGroup.SCANNER, "Wykrywanie pliku testowego"),
    SCAN_NEW_APPS(CheckGroup.SCANNER, "Skan nowych aplikacji"),
    ADBLOCK_VPN(CheckGroup.ADBLOCK, "VPN blokera"),
    ADBLOCK_FILTER(CheckGroup.ADBLOCK, "Filtr reklam"),
    ADBLOCK_PRIVATE_DNS(CheckGroup.ADBLOCK, "Prywatny DNS"),
}

data class CheckResult(val state: CheckState, val detail: String, val fix: Fix? = null)

data class DiagnosticsUiState(
    val results: Map<CheckId, CheckResult> = emptyMap(),
    val running: Boolean = false,
    val lastRun: Long? = null,
) {
    val problems: Int get() = results.values.count { it.state == CheckState.FAIL }
    val warnings: Int get() = results.values.count { it.state == CheckState.WARN }
}

class DiagnosticsViewModel(private val app: Application, private val c: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(DiagnosticsUiState())
    val uiState: StateFlow<DiagnosticsUiState> = _state.asStateFlow()

    init {
        runAll()
    }

    /** Wszystkie testy, w tym test na żywo powiadomieniem (ok. 1–2 s). */
    fun runAll() {
        if (_state.value.running) return
        viewModelScope.launch {
            _state.update { it.copy(running = true) }
            refreshQuick()
            runMessageTestInternal()
            _state.update { it.copy(running = false, lastRun = System.currentTimeMillis()) }
        }
    }

    /** Szybkie odczyty stanu — po powrocie z ustawień systemu. */
    fun refresh() {
        viewModelScope.launch { refreshQuick() }
    }

    private fun set(id: CheckId, result: CheckResult) = _state.update { it.copy(results = it.results + (id to result)) }

    private suspend fun refreshQuick() {
        checkLinks()
        checkCalls()
        checkMessagesStatic()
        checkScanner()
        checkAdblock()
    }

    // ---------- Bloker reklam ----------

    private suspend fun checkAdblock() {
        val vpn = c.adblockRuntime.state.value
        val settings = c.adblockRepository.current()
        val today = c.adblockRuntime.today.value
        val on = vpn.status == io.github.jack4b.shield.data.adblock.VpnStatus.ON
        set(
            CheckId.ADBLOCK_VPN,
            when {
                on && settings.isPaused() -> CheckResult(CheckState.WARN, "Wstrzymany — reklamy chwilowo nie są blokowane.", Fix.OPEN_ADBLOCK)
                on -> CheckResult(CheckState.OK, "Działa. Dziś zablokowano ${fmt(today.blockedSum)} z ${fmt(today.totalSum)} zapytań.")
                vpn.status == io.github.jack4b.shield.data.adblock.VpnStatus.ERROR -> CheckResult(CheckState.FAIL, vpn.error ?: "Nie udało się uruchomić VPN.", Fix.OPEN_ADBLOCK)
                settings.enabled -> CheckResult(CheckState.WARN, "Włączony w ustawieniach, ale VPN nie działa (inny VPN?).", Fix.OPEN_ADBLOCK)
                else -> CheckResult(CheckState.INFO, "Opcjonalnie: blokuje reklamy, trackery i strony oszustów w każdej aplikacji.", Fix.OPEN_ADBLOCK)
            },
        )
        if (!on) {
            set(CheckId.ADBLOCK_FILTER, CheckResult(CheckState.INFO, "Działa, gdy bloker jest włączony."))
            set(CheckId.ADBLOCK_PRIVATE_DNS, CheckResult(CheckState.INFO, "Sprawdzane, gdy bloker jest włączony."))
            return
        }
        val filter = c.adblockRepository.filter
        val probe = filter.decide("doubleclick.net")
        set(
            CheckId.ADBLOCK_FILTER,
            when {
                filter.blockedCount == 0 -> CheckResult(CheckState.FAIL, "Brak pobranych list — nic nie jest blokowane.", Fix.OPEN_ADBLOCK)
                probe.verdict == io.github.jack4b.shield.engine.dns.DnsVerdict.BLOCK ->
                    CheckResult(CheckState.OK, "${fmt(filter.blockedCount)} domen na listach. Próbna domena reklamowa (doubleclick.net) zablokowana.")
                else -> CheckResult(CheckState.WARN, "${fmt(filter.blockedCount)} domen, ale próbna domena reklamowa nie jest blokowana (${probe.reason.ifBlank { "brak na listach" }}).", Fix.OPEN_ADBLOCK)
            },
        )
        set(
            CheckId.ADBLOCK_PRIVATE_DNS,
            if (vpn.privateDnsBypass) {
                CheckResult(CheckState.FAIL, "Prywatny DNS z wpisanym serwerem omija bloker. Ustaw „Automatycznie” lub „Wyłączony”.", Fix.NETWORK_SETTINGS)
            } else {
                CheckResult(CheckState.OK, "Nie omija blokera.")
            },
        )
    }

    // ---------- Linki ----------

    private suspend fun checkLinks() {
        val settings = c.settingsRepository.settings.first()
        val (scam, safe) = withContext(Dispatchers.Default) {
            c.linkAnalyzer.analyze(SystemChecks.TEST_LINK) to c.linkAnalyzer.analyze("https://www.gov.pl/")
        }
        set(
            CheckId.LINK_ENGINE,
            if (scam?.verdict == Verdict.DANGEROUS || scam?.verdict == Verdict.SUSPICIOUS) {
                if (safe?.verdict == Verdict.SAFE) {
                    CheckResult(CheckState.OK, "Testowy link „dopłaty do paczki” rozpoznany, gov.pl przepuszczony. Wypróbuj arkusz.", Fix.TRY_LINK)
                } else {
                    CheckResult(CheckState.WARN, "Bezpieczny adres oceniony jako ${safe?.verdict} — sprawdź własne reguły.", Fix.TRY_LINK)
                }
            } else {
                CheckResult(CheckState.FAIL, "Testowy link oszustwa nie został rozpoznany.", Fix.TRY_LINK)
            },
        )

        val status = c.feedRepository.status.first()
        val linkFeeds = FeedSource.LINK_SOURCES.mapNotNull { status[it] }.filter { it.entryCount > 0 }
        val total = linkFeeds.sumOf { it.entryCount }
        set(
            CheckId.LINK_FEEDS,
            if (linkFeeds.isEmpty()) {
                CheckResult(CheckState.WARN, "Brak pobranych baz. CERT Polska (bez klucza) to najważniejsza lista dla Polski.", Fix.DOWNLOAD_CERT)
            } else {
                val sample = c.feedRepository.sampleBlockedHost()
                val names = linkFeeds.joinToString { it.source.service.displayName }
                val oldest = linkFeeds.minOf { it.updatedAt }
                val stale = System.currentTimeMillis() - oldest > TimeUnit.DAYS.toMillis(3)
                if (sample == null) {
                    CheckResult(CheckState.WARN, "Bazy pobrane ($names), ale wyłączone w Serwisach zewnętrznych.", Fix.DOWNLOAD_CERT)
                } else {
                    val report = withContext(Dispatchers.Default) { c.linkAnalyzer.analyze("https://${sample.second}/") }
                    val blocked = report?.findings?.any { it.code == FindingCode.BLOCKLISTED } == true
                    when {
                        !blocked -> CheckResult(CheckState.FAIL, "Wpis z bazy (${sample.second}) nie został zablokowany.", Fix.DOWNLOAD_CERT)
                        stale -> CheckResult(CheckState.WARN, "${fmt(total)} adresów ($names) działa, ale baza ma ponad 3 dni — odśwież.", Fix.DOWNLOAD_CERT)
                        else -> CheckResult(CheckState.OK, "${fmt(total)} adresów ($names). Próbny wpis zablokowany.")
                    }
                }
            },
        )

        val visible = SystemChecks.linkHandlerVisible(app)
        set(
            CheckId.LINK_HANDLER,
            when {
                !settings.linkShieldEnabled -> CheckResult(CheckState.FAIL, "Link Shield wyłączony — Tarczy nie ma w „Otwórz za pomocą” i „Udostępnij”.", Fix.LINK_SETTINGS)
                !visible -> CheckResult(CheckState.WARN, "System nie pokazuje Tarczy przy linkach. Wyłącz i włącz Link Shield.", Fix.LINK_SETTINGS)
                else -> CheckResult(CheckState.OK, "Dostępna w „Otwórz za pomocą”, „Udostępnij” i menu zaznaczenia tekstu.")
            },
        )
        set(
            CheckId.LINK_BROWSER,
            if (SystemChecks.isDefaultBrowser(app)) {
                val target = settings.targetBrowser?.let { BrowserList.label(app, it) } ?: "wybór przy otwieraniu"
                CheckResult(CheckState.OK, "Tarcza jest domyślną przeglądarką — sprawdza każdy kliknięty link (jak URLCheck). Dalej: $target.", Fix.LINK_SETTINGS)
            } else {
                CheckResult(
                    CheckState.INFO,
                    "Opcjonalnie: ustaw Tarczę jako domyślną przeglądarkę, a sprawdzi każdy link przed otwarciem — zastępuje URLCheck.",
                    Fix.DEFAULT_BROWSER,
                )
            },
        )
    }

    // ---------- Połączenia ----------

    private suspend fun checkCalls() {
        val settings = c.settingsRepository.settings.first()
        val roleHeld = CallScreeningRole.isHeld(app)
        set(
            CheckId.CALL_ROLE,
            when {
                !CallScreeningRole.isAvailable(app) -> CheckResult(CheckState.INFO, "Ten telefon nie udostępnia roli filtrowania połączeń.")
                !roleHeld -> CheckResult(CheckState.FAIL, "Bez roli Android nie pokazuje Tarczy przychodzących połączeń.", Fix.CALL_ROLE)
                !settings.callPolicy.enabled -> CheckResult(CheckState.WARN, "Rola nadana, ale moduł Połączenia jest wyłączony.", Fix.OPEN_CALLS)
                else -> CheckResult(CheckState.OK, "Android przekazuje Tarczy każde przychodzące połączenie spoza kontaktów.")
            },
        )

        // Symulacja: testowa blokada prefiksu + Twoje reguły i ustawienia → decyzja silnika.
        val rules = c.callShieldRepository.currentRules()
        val testRule = CallRule(list = RuleList.BLOCK, kind = RuleKind.PREFIX, value = TEST_PREFIX)
        val decision = withContext(Dispatchers.Default) {
            c.callScreeningEngine.evaluate(IncomingCall(TEST_NUMBER), rules + testRule, settings.callPolicy.copy(enabled = true))
        }
        val userBlocks = rules.count { it.list == RuleList.BLOCK }
        set(
            CheckId.CALL_ENGINE,
            if (decision.isBlocked) {
                CheckResult(CheckState.OK, "Symulowane połączenie z $TEST_NUMBER zostałoby zatrzymane (${decision.decision.label()}). Twoich blokad: $userBlocks.")
            } else {
                CheckResult(CheckState.WARN, "Symulowane połączenie przeszło (${decision.reason}) — sprawdź listę zaufanych.", Fix.OPEN_CALLS)
            },
        )

        val phoneBlock = c.feedRepository.status.first()[FeedSource.PHONEBLOCK]?.entryCount ?: 0
        set(
            CheckId.CALL_REPUTATION,
            if (phoneBlock > 0) {
                CheckResult(CheckState.OK, "PhoneBlock: ${fmt(phoneBlock)} numerów, sprawdzanych na telefonie.")
            } else {
                CheckResult(CheckState.INFO, "Opcjonalnie: PhoneBlock (darmowe konto) — tysiące numerów spamu, sprawdzane offline.")
            },
        )

        set(
            CheckId.NOTIFICATIONS,
            if (SystemChecks.notificationsAllowed(app)) {
                CheckResult(CheckState.OK, "Zobaczysz zablokowane połączenia, ostrzeżenia o wiadomościach i wykryte aplikacje.")
            } else {
                CheckResult(CheckState.FAIL, "Bez powiadomień nie zobaczysz ostrzeżeń ani przycisku „Odblokuj”.", Fix.NOTIFICATIONS)
            },
        )
    }

    // ---------- Wiadomości ----------

    private suspend fun checkMessagesStatic() {
        val settings = c.settingsRepository.settings.first()
        val granted = NotificationAccess.isGranted(app)
        set(
            CheckId.MESSAGE_ACCESS,
            when {
                !granted -> CheckResult(CheckState.FAIL, "Tarcza nie widzi SMS-ów ani wiadomości z komunikatorów.", Fix.NOTIFICATION_ACCESS)
                !settings.messageShieldEnabled -> CheckResult(CheckState.WARN, "Dostęp jest, ale moduł Wiadomości jest wyłączony.", Fix.NOTIFICATION_ACCESS)
                else -> CheckResult(CheckState.OK, "Tarcza czyta powiadomienia z aplikacji SMS i komunikatorów (tylko na telefonie).")
            },
        )
        val connected = c.selfTest.listenerConnected.value
        set(
            CheckId.MESSAGE_SERVICE,
            when {
                !granted -> CheckResult(CheckState.INFO, "Najpierw nadaj dostęp do powiadomień.")
                connected -> CheckResult(CheckState.OK, "Usługa działa i czeka na wiadomości.")
                else -> CheckResult(CheckState.WARN, "System odłączył usługę (oszczędzanie baterii?). Połącz ponownie.", Fix.REBIND)
            },
        )
        set(
            CheckId.BATTERY,
            if (SystemChecks.ignoringBatteryOptimizations(app)) {
                CheckResult(CheckState.OK, "Tarcza może działać w tle — ostrzeżenia nie będą opóźniane.")
            } else {
                CheckResult(
                    CheckState.WARN,
                    "Realme, Oppo, Xiaomi i inne mogą usypiać Tarczę. Zezwól na działanie w tle (Tarcza nie zużywa baterii, czeka na zdarzenia).",
                    Fix.BATTERY,
                )
            },
        )
        if (CheckId.MESSAGE_E2E !in _state.value.results) {
            set(CheckId.MESSAGE_E2E, CheckResult(CheckState.INFO, "Tarcza wyśle sobie testowe powiadomienie i sprawdzi, czy je oceni.", Fix.RUN_MESSAGE_TEST))
        }
    }

    fun runMessageTest() {
        viewModelScope.launch { runMessageTestInternal() }
    }

    private suspend fun runMessageTestInternal() {
        if (!NotificationAccess.isGranted(app)) {
            set(CheckId.MESSAGE_E2E, CheckResult(CheckState.FAIL, "Najpierw nadaj dostęp do powiadomień.", Fix.NOTIFICATION_ACCESS))
            return
        }
        if (!SystemChecks.notificationsAllowed(app)) {
            set(CheckId.MESSAGE_E2E, CheckResult(CheckState.FAIL, "Tarcza potrzebuje zgody na powiadomienia, żeby wysłać testowe.", Fix.NOTIFICATIONS))
            return
        }
        if (SystemChecks.selfTestChannelBlocked(app)) {
            set(CheckId.MESSAGE_E2E, CheckResult(CheckState.FAIL, "Kanał „Test działania” jest wyłączony w powiadomieniach Tarczy — włącz go.", Fix.NOTIFICATION_SETTINGS))
            return
        }
        set(CheckId.MESSAGE_E2E, CheckResult(CheckState.RUNNING, "Wysyłam testowe powiadomienie…"))
        val live = coroutineScope {
            val awaiting = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeoutOrNull(LIVE_TIMEOUT_MS) { c.selfTest.messageResults.first() }
            }
            SystemChecks.postSelfTest(app)
            awaiting.await()
        }
        // Zdarzenie nie dotarło: czy usługa w ogóle WIDZI powiadomienie (lista aktywnych)?
        val probe = c.selfTest.probe
        val polled = if (live == null) withContext(Dispatchers.Default) { probe?.findSelfTest() } else null
        SystemChecks.cancelSelfTest(app)
        val got = live ?: polled
        val report = got?.report
        set(
            CheckId.MESSAGE_E2E,
            when {
                got == null && probe == null -> CheckResult(
                    CheckState.FAIL,
                    "Usługa powiadomień nie działa. Połącz ponownie — a jeśli nie pomoże: Dostęp do powiadomień → Tarcza → wyłącz i włącz.",
                    Fix.REBIND,
                )
                got == null -> CheckResult(
                    CheckState.FAIL,
                    "System nie przekazał Tarczy testowego powiadomienia. Sprawdź: Dostęp do powiadomień → Tarcza → dozwolone typy powiadomień " +
                        "(zaznacz wszystkie), potem Połącz ponownie.",
                    Fix.NOTIFICATION_ACCESS,
                )
                !got.live -> CheckResult(
                    CheckState.WARN,
                    "Tarcza widzi powiadomienia, ale system nie przekazuje nowych na bieżąco — ostrzeżenia mogą się spóźniać. " +
                        "Połącz ponownie; jeśli nie pomoże: Dostęp do powiadomień → Tarcza → wyłącz i włącz.",
                    Fix.REBIND,
                )
                report == null -> CheckResult(
                    CheckState.WARN,
                    "Powiadomienie dotarło, ale system ukrył jego treść przed Tarczą (Android 15+ robi tak z treścią uznaną za wrażliwą).",
                    Fix.RUN_MESSAGE_TEST,
                )
                report.isFlagged -> CheckResult(
                    CheckState.OK,
                    "Odebrane i ocenione: ${if (report.verdict == Verdict.DANGEROUS) "niebezpieczna" else "podejrzana"} " +
                        "(${report.score} pkt). Prawdziwy SMS tego typu da ostrzeżenie.",
                    Fix.RUN_MESSAGE_TEST,
                )
                else -> CheckResult(CheckState.WARN, "Odebrane, ale nieoznaczone — sprawdź zaufanych nadawców.", Fix.RUN_MESSAGE_TEST)
            },
        )
    }

    /** Prawdziwe ponowne połączenie usługi, potem powtórka testu. */
    fun reconnectListener() {
        viewModelScope.launch {
            val probe = c.selfTest.probe
            if (probe != null) probe.reconnect() else SystemChecks.requestListenerRebind(app)
            kotlinx.coroutines.delay(2_500)
            refreshQuick()
            runMessageTestInternal()
        }
    }

    // ---------- Skaner ----------

    private suspend fun checkScanner() {
        val settings = c.settingsRepository.settings.first()
        val signatures = c.feedRepository.malwareHashCount.first()
        set(
            CheckId.SCAN_SIGNATURES,
            if (signatures > 0) {
                CheckResult(CheckState.OK, "${fmt(signatures)} sygnatur złośliwych plików (MalwareBazaar, ThreatFox).")
            } else {
                CheckResult(CheckState.WARN, "Brak bazy — skaner rozpozna tylko plik testowy. Pobierz MalwareBazaar (klucz abuse.ch).", Fix.DOWNLOAD_SIGNATURES)
            },
        )

        val detection = withContext(Dispatchers.IO) {
            val file = File(app.cacheDir, "tarcza-test.txt")
            runCatching {
                file.writeText(MalwareScanner.TEST_CONTENT)
                c.malwareScanner.scanSingle(ScanTarget.Document(file.name, Uri.fromFile(file), file.length()))
            }.getOrNull().also { file.delete() }
        }
        set(
            CheckId.SCAN_DETECTION,
            if (detection?.source == MalwareScanner.TEST_SOURCE) {
                CheckResult(CheckState.OK, "Skaner wykrył niegroźny plik testowy (jak EICAR). Zapisz go w Pobranych i przeskanuj folder, by sprawdzić całą ścieżkę.", Fix.SAVE_TEST_FILE)
            } else {
                CheckResult(CheckState.FAIL, "Plik testowy nie został wykryty.", Fix.SAVE_TEST_FILE)
            },
        )

        set(
            CheckId.SCAN_NEW_APPS,
            when {
                !settings.scanNewApps -> CheckResult(CheckState.WARN, "Nowe aplikacje nie są sprawdzane automatycznie.", Fix.ENABLE_SCAN_NEW)
                c.selfTest.listenerConnected.value -> CheckResult(CheckState.OK, "Każda instalacja i aktualizacja jest sprawdzana od razu (offline).")
                else -> CheckResult(CheckState.INFO, "Nowe aplikacje są sprawdzane przy uruchomieniu Tarczy. Natychmiast — gdy działa Message Shield.")
            },
        )
    }

    fun enableScanNewApps() {
        viewModelScope.launch {
            c.settingsRepository.setScanNewApps(true)
            refreshQuick()
        }
    }

    private fun fmt(n: Int) = "%,d".format(n).replace(',', '\u00A0')

    private fun io.github.jack4b.shield.engine.call.Decision.label() = when (this) {
        io.github.jack4b.shield.engine.call.Decision.REJECT -> "odrzucone"
        io.github.jack4b.shield.engine.call.Decision.SILENCE -> "wyciszone"
        io.github.jack4b.shield.engine.call.Decision.ALLOW -> "przepuszczone"
    }

    companion object {
        const val TEST_NUMBER = "+48700100200"
        private const val TEST_PREFIX = "+48700"
        private const val LIVE_TIMEOUT_MS = 4_000L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ShieldApp
                DiagnosticsViewModel(app, app.container)
            }
        }

        /** Serwis do otwarcia przy naprawie. */
        fun serviceFor(fix: Fix): ExternalService? = when (fix) {
            Fix.DOWNLOAD_CERT -> ExternalService.CERT_POLSKA
            Fix.DOWNLOAD_SIGNATURES -> ExternalService.MALWAREBAZAAR
            else -> null
        }
    }
}
