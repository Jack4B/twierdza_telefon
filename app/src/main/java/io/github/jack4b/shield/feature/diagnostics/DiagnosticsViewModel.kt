package io.github.jack4b.shield.feature.diagnostics

import io.github.jack4b.shield.R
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

enum class CheckGroup(@androidx.annotation.StringRes val label: Int) {
    LINKS(R.string.module_links),
    CALLS(R.string.module_calls),
    MESSAGES(R.string.module_messages),
    SCANNER(R.string.module_scanner),
    ADBLOCK(R.string.module_adblock),
}

/** Akcja naprawy — wykonywana przez ekran (uprawnienia, okna systemowe, nawigacja). */
enum class Fix(@androidx.annotation.StringRes val label: Int) {
    TRY_LINK(R.string.fix_try_link),
    DOWNLOAD_CERT(R.string.fix_download_cert),
    LINK_SETTINGS(R.string.fix_link_settings),
    DEFAULT_BROWSER(R.string.fix_default_browser),
    CALL_ROLE(R.string.fix_call_role),
    OPEN_CALLS(R.string.fix_open_calls),
    OPEN_GUARD(R.string.fix_open_guard),
    NOTIFICATIONS(R.string.fix_notifications),
    NOTIFICATION_ACCESS(R.string.fix_notification_access),
    NOTIFICATION_SETTINGS(R.string.fix_notification_settings),
    REBIND(R.string.fix_rebind),
    RUN_MESSAGE_TEST(R.string.fix_run_message_test),
    BATTERY(R.string.fix_battery),
    DOWNLOAD_SIGNATURES(R.string.fix_download_signatures),
    SAVE_TEST_FILE(R.string.fix_save_test_file),
    ENABLE_SCAN_NEW(R.string.fix_enable_scan_new),
    OPEN_ADBLOCK(R.string.fix_open_adblock),
    OPEN_HTTPS(R.string.fix_open_https),
    OPEN_WIREGUARD(R.string.fix_open_wireguard),
    NETWORK_SETTINGS(R.string.fix_network_settings),
}

enum class CheckId(val group: CheckGroup, @androidx.annotation.StringRes val title: Int) {
    LINK_ENGINE(CheckGroup.LINKS, R.string.chk_link_engine),
    LINK_FEEDS(CheckGroup.LINKS, R.string.chk_link_feeds),
    LINK_HANDLER(CheckGroup.LINKS, R.string.chk_link_handler),
    LINK_BROWSER(CheckGroup.LINKS, R.string.chk_link_browser),
    CALL_ROLE(CheckGroup.CALLS, R.string.chk_call_role),
    CALL_ENGINE(CheckGroup.CALLS, R.string.chk_call_engine),
    CALL_REPUTATION(CheckGroup.CALLS, R.string.chk_call_reputation),
    NOTIFICATIONS(CheckGroup.CALLS, R.string.chk_notifications),
    CALL_GUARD(CheckGroup.CALLS, R.string.cg_title),
    MESSAGE_ACCESS(CheckGroup.MESSAGES, R.string.chk_message_access),
    MESSAGE_SERVICE(CheckGroup.MESSAGES, R.string.chk_message_service),
    MESSAGE_E2E(CheckGroup.MESSAGES, R.string.chk_message_e2e),
    BATTERY(CheckGroup.MESSAGES, R.string.chk_battery),
    SCREENSHOT_READ(CheckGroup.MESSAGES, R.string.chk_screenshot),
    SCAN_SIGNATURES(CheckGroup.SCANNER, R.string.chk_scan_signatures),
    SCAN_DETECTION(CheckGroup.SCANNER, R.string.chk_scan_detection),
    SCAN_NEW_APPS(CheckGroup.SCANNER, R.string.chk_scan_new_apps),
    ADBLOCK_VPN(CheckGroup.ADBLOCK, R.string.chk_adblock_vpn),
    ADBLOCK_FILTER(CheckGroup.ADBLOCK, R.string.chk_adblock_filter),
    ADBLOCK_DOH(CheckGroup.ADBLOCK, R.string.chk_adblock_doh),
    ADBLOCK_PRIVATE_DNS(CheckGroup.ADBLOCK, R.string.chk_adblock_private_dns),
    ADBLOCK_HTTPS(CheckGroup.ADBLOCK, R.string.https_title),
    WIREGUARD(CheckGroup.ADBLOCK, R.string.chk_wireguard),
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

    /** Certyfikat, działający filtr i próbne połączenie TLS przez Tarczę HTTPS (bez internetu). */
    private suspend fun checkHttps(settings: io.github.jack4b.shield.data.adblock.AdblockSettings, vpn: io.github.jack4b.shield.data.adblock.VpnState, on: Boolean) {
        val enabled = settings.httpsFiltering && settings.fullFirewall
        val ca = if (enabled) {
            withContext(Dispatchers.IO) { c.httpsShieldManager.refresh(settings.httpsSites, settings.httpsCaMode) }
        } else {
            io.github.jack4b.shield.data.adblock.HttpsCaStatus()
        }
        val tls = if (enabled && on && vpn.httpsActive && ca.installedInSystem) {
            withContext(Dispatchers.IO) {
                io.github.jack4b.shield.feature.adblock.ShieldVpnService.runHttpsSelfTest(c.httpsShieldManager.ca.sites().firstOrNull() ?: "wp.pl")
            }
        } else {
            null
        }
        val names = ca.detectedBrowserEntries.toMap()
        set(
            CheckId.ADBLOCK_HTTPS,
            when (httpsCheck(enabled, on, ca, vpn, tls?.isSuccess)) {
                HttpsCheck.OFF -> CheckResult(CheckState.INFO, app.getString(R.string.dgv_https_off), Fix.OPEN_HTTPS)
                HttpsCheck.BLOCKER_OFF -> CheckResult(CheckState.INFO, app.getString(R.string.dgv_6))
                HttpsCheck.PAUSED -> CheckResult(CheckState.INFO, app.getString(R.string.wg_https_paused), Fix.OPEN_WIREGUARD)
                HttpsCheck.NO_CA -> CheckResult(CheckState.FAIL, app.getString(R.string.dgv_https_no_ca), Fix.OPEN_HTTPS)
                HttpsCheck.NOT_INSTALLED -> CheckResult(CheckState.FAIL, app.getString(R.string.dgv_https_not_installed), Fix.OPEN_HTTPS)
                HttpsCheck.NOT_RUNNING -> CheckResult(CheckState.FAIL, app.getString(R.string.dgv_https_not_running), Fix.OPEN_HTTPS)
                HttpsCheck.TLS_ERROR ->
                    CheckResult(CheckState.FAIL, app.getString(R.string.dgv_https_tls_error, tls?.exceptionOrNull()?.message ?: "?"), Fix.OPEN_HTTPS)
                HttpsCheck.BROWSER_BYPASSED ->
                    CheckResult(CheckState.WARN, app.getString(R.string.dgv_https_bypassed, vpn.httpsBypassedApps.map { names[it] ?: it }.sorted().joinToString()), Fix.OPEN_HTTPS)
                HttpsCheck.REGENERATE -> CheckResult(CheckState.WARN, app.getString(R.string.https_step1_regen), Fix.OPEN_HTTPS)
                HttpsCheck.EXPIRING -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_https_expiring), Fix.OPEN_HTTPS)
                HttpsCheck.OK -> CheckResult(CheckState.OK, app.getString(R.string.dgv_https_ok))
            },
        )
    }

    private suspend fun checkAdblock() {
        val vpn = c.adblockRuntime.state.value
        val settings = c.adblockRepository.current()
        val today = c.adblockRuntime.today.value
        val on = vpn.status == io.github.jack4b.shield.data.adblock.VpnStatus.ON
        set(
            CheckId.ADBLOCK_VPN,
            when {
                on && settings.isPaused() -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_1), Fix.OPEN_ADBLOCK)
                on -> CheckResult(CheckState.OK, app.getString(R.string.dgv_blocker_ok, fmt(today.blockedSum), fmt(today.totalSum)))
                vpn.status == io.github.jack4b.shield.data.adblock.VpnStatus.ERROR -> CheckResult(CheckState.FAIL, vpn.error ?: app.getString(R.string.dgv_2), Fix.OPEN_ADBLOCK)
                settings.enabled -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_3), Fix.OPEN_ADBLOCK)
                else -> CheckResult(CheckState.INFO, app.getString(R.string.dgv_4), Fix.OPEN_ADBLOCK)
            },
        )
        checkHttps(settings, vpn, on)
        val wgOn = c.wireGuardStore.settings.first().on
        val wg = vpn.wireGuard
        set(
            CheckId.WIREGUARD,
            when {
                !wgOn -> CheckResult(CheckState.INFO, app.getString(R.string.dgv_wg_off))
                wg == null -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_wg_stopped), Fix.OPEN_WIREGUARD)
                wg.down -> CheckResult(CheckState.FAIL, app.getString(if (wg.stopsInternet) R.string.dgv_wg_down else R.string.wg_row_down_some, wg.name), Fix.OPEN_WIREGUARD)
                wg.link == io.github.jack4b.shield.data.adblock.WgLink.CONNECTED -> CheckResult(CheckState.OK, app.getString(R.string.dgv_wg_ok, wg.name))
                else -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_wg_wait, wg.name), Fix.OPEN_WIREGUARD)
            },
        )
        if (!on) {
            set(CheckId.ADBLOCK_FILTER, CheckResult(CheckState.INFO, app.getString(R.string.dgv_5)))
            set(CheckId.ADBLOCK_PRIVATE_DNS, CheckResult(CheckState.INFO, app.getString(R.string.dgv_6)))
            set(CheckId.ADBLOCK_DOH, CheckResult(CheckState.INFO, app.getString(R.string.dgv_6)))
            return
        }
        val filter = c.adblockRepository.filter
        val probe = filter.decide("doubleclick.net")
        set(
            CheckId.ADBLOCK_FILTER,
            when {
                filter.blockedCount == 0 -> CheckResult(CheckState.FAIL, app.getString(R.string.dgv_7), Fix.OPEN_ADBLOCK)
                probe.verdict == io.github.jack4b.shield.engine.dns.DnsVerdict.BLOCK ->
                    CheckResult(CheckState.OK, app.getString(R.string.dgv_filter_ok, fmt(filter.blockedCount)))
                else -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_filter_warn, fmt(filter.blockedCount), probe.reason.ifBlank { app.getString(R.string.dgv_not_on_lists) }), Fix.OPEN_ADBLOCK)
            },
        )
        val doh = settings.dohUrl
        val dot = settings.dotHost
        set(
            CheckId.ADBLOCK_DOH,
            if (vpn.dnsViaServer) {
                // Tarcza sama jest poza tunelem, więc próbne zapytanie poszłoby zwykłym łączem i nic by nie mówiło.
                CheckResult(if (vpn.serverDown) CheckState.INFO else CheckState.OK, app.getString(R.string.dgv_wg_dns_ok))
            } else if (doh == null && dot == null) {
                CheckResult(CheckState.WARN, app.getString(R.string.dgv_doh_off), Fix.OPEN_ADBLOCK)
            } else {
                val host = dot ?: runCatching { java.net.URL(doh).host }.getOrDefault(doh.orEmpty())
                val ms = withContext(Dispatchers.IO) {
                    if (dot != null) io.github.jack4b.shield.data.adblock.DotClient.probe(dot) else io.github.jack4b.shield.data.adblock.DohClient.probe(doh.orEmpty())
                }
                when {
                    ms != null -> CheckResult(CheckState.OK, app.getString(R.string.dgv_doh_ok, host, ms))
                    settings.strictEncryptedDns -> CheckResult(CheckState.FAIL, app.getString(R.string.dgv_doh_fail_strict, host), Fix.OPEN_ADBLOCK)
                    else -> CheckResult(CheckState.FAIL, app.getString(R.string.dgv_doh_fail, host), Fix.OPEN_ADBLOCK)
                }
            },
        )
        set(
            CheckId.ADBLOCK_PRIVATE_DNS,
            if (vpn.privateDnsBypass) {
                CheckResult(CheckState.FAIL, app.getString(R.string.dgv_8), Fix.NETWORK_SETTINGS)
            } else {
                CheckResult(CheckState.OK, app.getString(R.string.dgv_9))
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
                    CheckResult(CheckState.OK, app.getString(R.string.dgv_10), Fix.TRY_LINK)
                } else {
                    CheckResult(CheckState.WARN, app.getString(R.string.dgv_safe_misjudged, safe?.verdict.toString()), Fix.TRY_LINK)
                }
            } else {
                CheckResult(CheckState.FAIL, app.getString(R.string.dgv_11), Fix.TRY_LINK)
            },
        )

        val status = c.feedRepository.status.first()
        val linkFeeds = FeedSource.LINK_SOURCES.mapNotNull { status[it] }.filter { it.entryCount > 0 }
        val total = linkFeeds.sumOf { it.entryCount }
        set(
            CheckId.LINK_FEEDS,
            if (linkFeeds.isEmpty()) {
                CheckResult(CheckState.WARN, app.getString(R.string.dgv_12), Fix.DOWNLOAD_CERT)
            } else {
                val sample = c.feedRepository.sampleBlockedHost()
                val names = linkFeeds.joinToString { it.source.service.displayName }
                val oldest = linkFeeds.minOf { it.updatedAt }
                val stale = System.currentTimeMillis() - oldest > TimeUnit.DAYS.toMillis(3)
                if (sample == null) {
                    CheckResult(CheckState.WARN, app.getString(R.string.dgv_feeds_disabled, names), Fix.DOWNLOAD_CERT)
                } else {
                    val report = withContext(Dispatchers.Default) { c.linkAnalyzer.analyze("https://${sample.second}/") }
                    val blocked = report?.findings?.any { it.code == FindingCode.BLOCKLISTED } == true
                    when {
                        !blocked -> CheckResult(CheckState.FAIL, app.getString(R.string.dgv_feed_not_blocked, sample.second), Fix.DOWNLOAD_CERT)
                        stale -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_feeds_stale, fmt(total), names), Fix.DOWNLOAD_CERT)
                        else -> CheckResult(CheckState.OK, app.getString(R.string.dgv_feeds_ok, fmt(total), names))
                    }
                }
            },
        )

        val visible = SystemChecks.linkHandlerVisible(app)
        set(
            CheckId.LINK_HANDLER,
            when {
                !settings.linkShieldEnabled -> CheckResult(CheckState.FAIL, app.getString(R.string.dgv_13), Fix.LINK_SETTINGS)
                !visible -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_14), Fix.LINK_SETTINGS)
                else -> CheckResult(CheckState.OK, app.getString(R.string.dgv_15))
            },
        )
        set(
            CheckId.LINK_BROWSER,
            if (SystemChecks.isDefaultBrowser(app)) {
                val target = settings.targetBrowser?.let { BrowserList.label(app, it) } ?: app.getString(R.string.dgv_16)
                CheckResult(CheckState.OK, app.getString(R.string.dgv_browser_ok, target), Fix.LINK_SETTINGS)
            } else {
                CheckResult(
                    CheckState.INFO,
                    app.getString(R.string.dgv_17),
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
                !CallScreeningRole.isAvailable(app) -> CheckResult(CheckState.INFO, app.getString(R.string.dgv_18))
                !roleHeld -> CheckResult(CheckState.FAIL, app.getString(R.string.dgv_19), Fix.CALL_ROLE)
                !settings.callPolicy.enabled -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_20), Fix.OPEN_CALLS)
                else -> CheckResult(CheckState.OK, app.getString(R.string.dgv_21))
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
                CheckResult(CheckState.OK, app.getString(R.string.dgv_call_ok, TEST_NUMBER, decision.decision.label(), userBlocks))
            } else {
                CheckResult(CheckState.WARN, app.getString(R.string.dgv_call_warn, decision.reason.toString()), Fix.OPEN_CALLS)
            },
        )

        val phoneBlock = c.feedRepository.status.first()[FeedSource.PHONEBLOCK]?.entryCount ?: 0
        set(
            CheckId.CALL_REPUTATION,
            if (phoneBlock > 0) {
                CheckResult(CheckState.OK, app.getString(R.string.dgv_phoneblock_ok, fmt(phoneBlock)))
            } else {
                CheckResult(CheckState.INFO, app.getString(R.string.dgv_22))
            },
        )

        set(
            CheckId.NOTIFICATIONS,
            if (SystemChecks.notificationsAllowed(app)) {
                CheckResult(CheckState.OK, app.getString(R.string.dgv_23))
            } else {
                CheckResult(CheckState.FAIL, app.getString(R.string.dgv_24), Fix.NOTIFICATIONS)
            },
        )

        val background = c.adblockRuntime.state.value.status == io.github.jack4b.shield.data.adblock.VpnStatus.ON ||
            NotificationAccess.isGranted(app) || SystemChecks.ignoringBatteryOptimizations(app)
        set(
            CheckId.CALL_GUARD,
            when {
                !settings.callGuard -> CheckResult(CheckState.INFO, app.getString(R.string.dgv_guard_off), Fix.OPEN_GUARD)
                !roleHeld -> CheckResult(CheckState.FAIL, app.getString(R.string.dgv_19), Fix.CALL_ROLE)
                !io.github.jack4b.shield.feature.guard.GuardAccess.usage(app) ->
                    CheckResult(CheckState.FAIL, app.getString(R.string.dgv_guard_usage), Fix.OPEN_GUARD)
                !background -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_guard_bg), Fix.OPEN_GUARD)
                !io.github.jack4b.shield.feature.guard.GuardAccess.overlay(app) ->
                    CheckResult(CheckState.WARN, app.getString(R.string.dgv_guard_overlay), Fix.OPEN_GUARD)
                else -> CheckResult(CheckState.OK, app.getString(R.string.dgv_guard_ok))
            },
        )
    }

    // ---------- Wiadomości ----------

    /** Komplet ustawień, od których zależy życie w tle, plus to, czy telefon rzeczywiście zamykał Tarczę. */
    private fun keepAliveCheck(k: io.github.jack4b.shield.feature.setup.KeepState): CheckResult {
        fun names(l: List<io.github.jack4b.shield.feature.setup.KeepItem>) = l.joinToString(", ") { app.getString(it.setting.label) }
        val kills = k.kills?.count ?: 0
        val seen = if (kills > 0) " " + app.resources.getQuantityString(R.plurals.ka_kills_short, kills, kills) else ""
        return when {
            k.missing.isNotEmpty() -> CheckResult(CheckState.WARN, app.getString(R.string.ka_row_todo, names(k.missing)) + seen, Fix.BATTERY)
            k.unknown.isNotEmpty() -> CheckResult(CheckState.INFO, app.getString(R.string.ka_row_unknown, names(k.unknown)) + seen, Fix.BATTERY)
            else -> CheckResult(CheckState.OK, app.getString(R.string.dgv_31) + seen)
        }
    }

    private suspend fun checkMessagesStatic() {
        val settings = c.settingsRepository.settings.first()
        val granted = NotificationAccess.isGranted(app)
        set(
            CheckId.MESSAGE_ACCESS,
            when {
                !granted -> CheckResult(CheckState.FAIL, app.getString(R.string.dgv_25), Fix.NOTIFICATION_ACCESS)
                !settings.messageShieldEnabled -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_26), Fix.NOTIFICATION_ACCESS)
                else -> CheckResult(CheckState.OK, app.getString(R.string.dgv_27))
            },
        )
        val connected = c.selfTest.listenerConnected.value
        set(
            CheckId.MESSAGE_SERVICE,
            when {
                !granted -> CheckResult(CheckState.INFO, app.getString(R.string.dgv_28))
                connected -> CheckResult(CheckState.OK, app.getString(R.string.dgv_29))
                else -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_30), Fix.REBIND)
            },
        )
        set(
            CheckId.BATTERY,
            keepAliveCheck(io.github.jack4b.shield.feature.setup.KeepAlive.read(app, c.shizukuManager, popups = settings.callGuard)),
        )
        // Prawdziwy odczyt: Tarcza rysuje wiadomość na obrazku i sprawdza, czy odczyta ją i oceni jako groźną.
        set(CheckId.SCREENSHOT_READ, CheckResult(CheckState.RUNNING, app.getString(R.string.dgv_36)))
        val read = withContext(Dispatchers.Default) { ScreenshotSelfTest.run(c.textRecognizer) }
        set(
            CheckId.SCREENSHOT_READ,
            if (read) CheckResult(CheckState.OK, app.getString(R.string.dgv_shot_ok)) else CheckResult(CheckState.FAIL, app.getString(R.string.dgv_shot_fail)),
        )
        if (CheckId.MESSAGE_E2E !in _state.value.results) {
            set(CheckId.MESSAGE_E2E, CheckResult(CheckState.INFO, app.getString(R.string.dgv_33), Fix.RUN_MESSAGE_TEST))
        }
    }

    fun runMessageTest() {
        viewModelScope.launch { runMessageTestInternal() }
    }

    private suspend fun runMessageTestInternal() {
        if (!NotificationAccess.isGranted(app)) {
            set(CheckId.MESSAGE_E2E, CheckResult(CheckState.FAIL, app.getString(R.string.dgv_28), Fix.NOTIFICATION_ACCESS))
            return
        }
        if (!SystemChecks.notificationsAllowed(app)) {
            set(CheckId.MESSAGE_E2E, CheckResult(CheckState.FAIL, app.getString(R.string.dgv_34), Fix.NOTIFICATIONS))
            return
        }
        if (SystemChecks.selfTestChannelBlocked(app)) {
            set(CheckId.MESSAGE_E2E, CheckResult(CheckState.FAIL, app.getString(R.string.dgv_35), Fix.NOTIFICATION_SETTINGS))
            return
        }
        set(CheckId.MESSAGE_E2E, CheckResult(CheckState.RUNNING, app.getString(R.string.dgv_36)))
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
                    app.getString(R.string.dgv_37),
                    Fix.REBIND,
                )
                got == null -> CheckResult(
                    CheckState.FAIL,
                    app.getString(R.string.dgv_38) +
                        app.getString(R.string.dgv_39),
                    Fix.NOTIFICATION_ACCESS,
                )
                !got.live -> CheckResult(
                    CheckState.WARN,
                    app.getString(R.string.dgv_40) +
                        app.getString(R.string.dgv_41),
                    Fix.REBIND,
                )
                report == null -> CheckResult(
                    CheckState.WARN,
                    app.getString(R.string.dgv_42),
                    Fix.RUN_MESSAGE_TEST,
                )
                report.isFlagged -> CheckResult(
                    CheckState.OK,
                    app.getString(if (report.verdict == Verdict.DANGEROUS) R.string.dgv_msg_ok_dangerous else R.string.dgv_msg_ok_suspicious, report.score),
                    Fix.RUN_MESSAGE_TEST,
                )
                else -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_43), Fix.RUN_MESSAGE_TEST)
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
                CheckResult(CheckState.OK, app.getString(R.string.dgv_signatures_ok, fmt(signatures)))
            } else {
                CheckResult(CheckState.WARN, app.getString(R.string.dgv_44), Fix.DOWNLOAD_SIGNATURES)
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
                CheckResult(CheckState.OK, app.getString(R.string.dgv_45), Fix.SAVE_TEST_FILE)
            } else {
                CheckResult(CheckState.FAIL, app.getString(R.string.dgv_46), Fix.SAVE_TEST_FILE)
            },
        )

        set(
            CheckId.SCAN_NEW_APPS,
            when {
                !settings.scanNewApps -> CheckResult(CheckState.WARN, app.getString(R.string.dgv_47), Fix.ENABLE_SCAN_NEW)
                c.selfTest.listenerConnected.value -> CheckResult(CheckState.OK, app.getString(R.string.dgv_48))
                else -> CheckResult(CheckState.INFO, app.getString(R.string.dgv_49))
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
        io.github.jack4b.shield.engine.call.Decision.REJECT -> app.getString(R.string.ct_rejected).lowercase()
        io.github.jack4b.shield.engine.call.Decision.SILENCE -> app.getString(R.string.ct_silenced).lowercase()
        io.github.jack4b.shield.engine.call.Decision.ALLOW -> app.getString(R.string.ct_allowed).lowercase()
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
