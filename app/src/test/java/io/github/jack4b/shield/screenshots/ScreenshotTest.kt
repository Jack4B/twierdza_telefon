package io.github.jack4b.shield.screenshots

import io.github.jack4b.shield.R
import io.github.jack4b.shield.feature.diagnostics.CheckId
import io.github.jack4b.shield.feature.diagnostics.CheckResult
import io.github.jack4b.shield.feature.diagnostics.CheckState
import io.github.jack4b.shield.feature.diagnostics.DiagnosticsContent
import io.github.jack4b.shield.feature.diagnostics.DiagnosticsUiState
import io.github.jack4b.shield.feature.diagnostics.Fix

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.jack4b.shield.data.calls.ScreenedCall
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.Decision
import io.github.jack4b.shield.engine.call.DecisionReason
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import io.github.jack4b.shield.feature.calls.CallAccessState
import io.github.jack4b.shield.feature.calls.CallShieldActions
import io.github.jack4b.shield.feature.calls.CallShieldContent
import io.github.jack4b.shield.feature.calls.CallShieldUiState
import io.github.jack4b.shield.feature.history.HistoryContent
import io.github.jack4b.shield.feature.history.HistoryItem
import io.github.jack4b.shield.feature.history.HistoryUiState
import io.github.jack4b.shield.feature.rules.AddRuleForm
import io.github.jack4b.shield.feature.rules.RulesContent
import io.github.jack4b.shield.feature.rules.RuleTarget
import io.github.jack4b.shield.feature.rules.RulesUiState
import io.github.jack4b.shield.data.messages.MessageRule
import io.github.jack4b.shield.data.messages.MessageRuleType
import io.github.jack4b.shield.data.messages.ScreenedMessage
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import io.github.jack4b.shield.engine.message.MessageSignal
import io.github.jack4b.shield.feature.history.HistoryFilter
import io.github.jack4b.shield.feature.history.MessageItem
import io.github.jack4b.shield.feature.history.LinkItem
import io.github.jack4b.shield.data.links.CheckedLink
import io.github.jack4b.shield.data.links.LinkOrigin
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.data.feeds.FeedStatus
import io.github.jack4b.shield.engine.link.FindingCode
import io.github.jack4b.shield.feature.messages.MessageShieldActions
import io.github.jack4b.shield.feature.messages.MessageShieldContent
import io.github.jack4b.shield.feature.messages.MessageShieldUiState
import io.github.jack4b.shield.data.services.VirusTotalResult
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.data.settings.ThemeMode
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.feature.home.HomeContent
import io.github.jack4b.shield.feature.home.HomeUiState
import io.github.jack4b.shield.feature.links.LinkActions
import io.github.jack4b.shield.feature.links.LinkReportCard
import io.github.jack4b.shield.feature.links.OnlineState
import io.github.jack4b.shield.feature.links.UnshortenState
import io.github.jack4b.shield.data.services.OnlineVerdict
import io.github.jack4b.shield.data.services.toVerdict
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import io.github.jack4b.shield.feature.settings.ServiceDetailActions
import io.github.jack4b.shield.feature.settings.ServiceDetailContent
import io.github.jack4b.shield.feature.settings.ServiceDetailUiState
import io.github.jack4b.shield.feature.settings.SettingsContent
import io.github.jack4b.shield.feature.settings.SettingsUiState
import io.github.jack4b.shield.ui.components.backdropSource
import io.github.jack4b.shield.ui.navigation.TopLevelDestination
import io.github.jack4b.shield.ui.navigation.NavLabel
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Zrzuty kluczowych ekranów (bez emulatora). Generowanie:
 *   ./gradlew :app:recordRoborazziDebug
 * Wynik: app/build/outputs/roborazzi/
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "pl-rPL-w411dp-h891dp-xxhdpi")
open class ScreenshotTest {

    /** Wariant zestawu (np. wąski ekran) — przedrostek nazw plików. */
    protected open val variant: String = ""

    /** Skala czcionki wariantu (1.0 = jak w ustawieniach testu). */
    protected open val fontScale: Float = 1f

    @get:Rule
    val compose = createComposeRule()

    private val analyzer = LinkAnalyzer()
    private val noActions = LinkActions()
    private val allOnline = listOf(ExternalService.VIRUSTOTAL, ExternalService.GOOGLE_SAFE_BROWSING)

    private fun capture(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            if (fontScale == 1f) {
                content()
            } else {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = fontScale), content = content)
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$variant$name.png")
        val issues = TextAudit.audit("$variant$name", compose)
        TextAudit.record(issues)
        val blocking = issues.filter { it.kind != "TRUNCATED" || it.text.length <= 20 }
        if (blocking.isNotEmpty()) {
            throw AssertionError("Problemy z tekstem na $variant$name:\n" + blocking.joinToString("\n") { "${it.kind}: ${it.text}" })
        }
    }

    @Test
    fun home_dark() = capture("01_home_dark") {
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.HOME) { HomeContent(HomeUiState(), {}, {}, animate = false) }
        }
    }

    @Test
    fun home_light() = capture("02_home_light") {
        ShieldTheme(ThemeMode.LIGHT) {
            WithBottomBar(TopLevelDestination.HOME) { HomeContent(HomeUiState(), {}, {}, animate = false) }
        }
    }

    @Test
    @Config(qualifiers = "+h1500dp")
    fun link_dangerous() = capture("03_link_dangerous") {
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                LinkReportCard(
                    report = analyzer.analyze("http://inpost-doplata.top/pl/paczka.apk")!!,
                    online = OnlineState.Done(
                        listOf(
                            VirusTotalResult.Found(9, 2, 55, 8, null, "").toVerdict(),
                            OnlineVerdict(ExternalService.GOOGLE_SAFE_BROWSING, OnlineVerdict.Level.MALICIOUS, "Google: niebezpieczna strona", "phishing / oszustwo"),
                        ),
                    ),
                    unshorten = null,
                    onlineServices = allOnline,
                    actions = noActions.copy(onClose = {}, onDomainRule = { _, _ -> }),
                )
            }
        }
    }

    @Test
    fun link_homograph() = capture("04_link_homograph") {
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                LinkReportCard(analyzer.analyze("https://xn--80ak6aa92e.com/login")!!, null, null, emptyList(), noActions)
            }
        }
    }

    @Test
    fun link_safe_trackers() = capture("05_link_safe") {
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                LinkReportCard(
                    analyzer.analyze("https://www.google.com/url?q=https%3A%2F%2Fallegro.pl%2Foferta%2Frower-123%3Futm_source%3Dsms%26fbclid%3DIwAR0x")!!,
                    null,
                    null,
                    allOnline,
                    noActions,
                )
            }
        }
    }

    private fun protectionUi(easy: Boolean) = io.github.jack4b.shield.feature.settings.ProtectionUi(
        settings = SettingsUiState(
            settings = AppSettings(uiMode = if (easy) io.github.jack4b.shield.data.settings.UiExperienceMode.EASY else io.github.jack4b.shield.data.settings.UiExperienceMode.EXPERT),
            savedKeys = setOf(ExternalService.VIRUSTOTAL),
        ),
        modules = HomeUiState(
            callRoleHeld = true, blockedToday = 2, messageAccessGranted = false,
            feedEntries = 324_311, signatures = 2_757, adblockOn = true, adblockBlockedToday = 1_284,
        ),
        toggles = io.github.jack4b.shield.feature.settings.SettingToggle.entries.associateWith { it.ordinal < 5 },
        pageCleaning = io.github.jack4b.shield.feature.settings.PageCleaning.NEEDS_SETUP,
        setup = if (easy) io.github.jack4b.shield.feature.setup.PhoneSetup() else transferUi(false).setup,
    )

    @Test
    @Config(qualifiers = "+h1900dp")
    fun settings() = capture("06_settings") {
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.SETTINGS) {
                io.github.jack4b.shield.feature.settings.ProtectionContent(protectionUi(easy = false), io.github.jack4b.shield.feature.settings.ProtectionActions())
            }
        }
    }

    @Test
    fun virustotal_enter_key() = capture("07_virustotal_enter_key") {
        ShieldTheme(ThemeMode.DARK) {
            ServiceDetailContent(
                state = ServiceDetailUiState(ExternalService.VIRUSTOTAL, keyInput = "3f9a1c0d7e", editing = true),
                actions = ServiceDetailActions(),
                onBack = {},
            )
        }
    }

    @Test
    fun virustotal_saved_key() = capture("08_virustotal_saved_key") {
        ShieldTheme(ThemeMode.DARK) {
            ServiceDetailContent(
                state = ServiceDetailUiState(ExternalService.VIRUSTOTAL, consent = true, maskedKey = "••••8b2e"),
                actions = ServiceDetailActions(),
                onBack = {},
            )
        }
    }

    @Test
    fun home_call_shield_active() = capture("09_home_calls_active") {
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.HOME) {
                HomeContent(HomeUiState(callRoleHeld = true, blockedToday = 3), {}, {}, animate = false)
            }
        }
    }

    @Test
    @Config(qualifiers = "+h2300dp")
    fun call_shield_settings() = capture("10_call_shield_settings") {
        ShieldTheme(ThemeMode.DARK) {
            CallShieldContent(
                state = CallShieldUiState(ruleCount = 4, blockedToday = 3),
                access = CallAccessState(roleHeld = true, contactsGranted = true, notificationsGranted = true),
                actions = CallShieldActions(),
                onBack = {},
            )
        }
    }

    @Test
    fun call_shield_setup() = capture("11_call_shield_setup") {
        ShieldTheme(ThemeMode.DARK) {
            CallShieldContent(CallShieldUiState(), CallAccessState(roleHeld = false), CallShieldActions(), onBack = {})
        }
    }

    @Test
    fun history() = capture("12_history") {
        val now = System.currentTimeMillis()
        fun call(id: Long, number: String?, decision: Decision, reason: DecisionReason, ago: Long, kind: RuleKind? = null, value: String? = null) =
            ScreenedCall(id, number, now - ago, decision, reason, kind, value, null)
        val items = listOf(
            HistoryItem(call(1, "+48221112233", Decision.REJECT, DecisionReason.BLOCK_RULE, 120_000, RuleKind.NUMBER, "+48221112233"), trusted = false, blockedExplicitly = true),
            HistoryItem(call(2, "+48801555666", Decision.REJECT, DecisionReason.BLOCK_RULE, 3_600_000, RuleKind.PREFIX, "+48801"), trusted = false, blockedExplicitly = false),
            HistoryItem(call(3, "+447700900123", Decision.SILENCE, DecisionReason.VERIFICATION_FAILED, 7_200_000), trusted = false, blockedExplicitly = false),
            HistoryItem(call(4, null, Decision.REJECT, DecisionReason.HIDDEN_NUMBER, 90_000_000), trusted = false, blockedExplicitly = false),
            HistoryItem(call(5, "+48600123456", Decision.SILENCE, DecisionReason.VERIFICATION_FAILED, 100_000_000), trusted = true, blockedExplicitly = false),
        )
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.HISTORY) { HistoryContent(HistoryUiState(loaded = true, entries = items, callCount = items.size)) }
        }
    }

    @Test
    fun rules() = capture("13_rules") {
        val rules = RulesUiState(
            loaded = true,
            blocked = listOf(
                CallRule(1, RuleList.BLOCK, RuleKind.PREFIX, "+48801"),
                CallRule(2, RuleList.BLOCK, RuleKind.PREFIX, "+4470"),
                CallRule(3, RuleList.BLOCK, RuleKind.NUMBER, "+48221112233"),
            ),
            allowed = listOf(CallRule(4, RuleList.ALLOW, RuleKind.NUMBER, "+48801000000")),
            keywords = listOf(MessageRule(5, MessageRuleType.KEYWORD, "fotowoltaika", 0)),
        )
        ShieldTheme(ThemeMode.DARK) { RulesContent(rules, onBack = {}) }
    }

    @Test
    fun add_rule_form() = capture("14_add_rule") {
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                AddRuleForm(
                    list = RuleList.BLOCK,
                    kind = RuleTarget.PREFIX,
                    input = "+44 70",
                    normalized = "+4470",
                    onList = {},
                    onKind = {},
                    onInput = {},
                    onSubmit = {},
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "+h1200dp")
    fun home_all_modules() = capture("15_home_all_modules") {
        ShieldTheme(ThemeMode.DARK) {
            HomeContent(HomeUiState(callRoleHeld = true, blockedToday = 2, messageAccessGranted = false, flaggedToday = 0), {}, {}, animate = false)
        }
    }

    @Test
    fun message_shield_setup() = capture("16_message_shield_setup") {
        ShieldTheme(ThemeMode.DARK) {
            MessageShieldContent(MessageShieldUiState(), accessGranted = false, actions = MessageShieldActions(), onBack = {})
        }
    }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun message_shield_tester() = capture("17_message_shield_tester") {
        val sms = "Twoja paczka InPost czeka. Dopłać 1,99 zł w ciągu 24h: http://inpost-doplata.top/p"
        val report = MessageAnalyzer().analyze(null, sms)
        ShieldTheme(ThemeMode.DARK) {
            MessageShieldContent(
                MessageShieldUiState(flaggedToday = 2, testInput = sms, testReport = report),
                accessGranted = true,
                actions = MessageShieldActions(),
                onBack = {},
            )
        }
    }

    @Test
    fun history_mixed() = capture("18_history_mixed") {
        val now = System.currentTimeMillis()
        val entries = listOf(
            MessageItem(
                ScreenedMessage(
                    1, "com.google.android.apps.messaging", "Wiadomości", "+48 512 345 678",
                    "Twoja paczka InPost czeka. Dopłać 1,99 zł w ciągu 24h: http://inpost-doplata.top/p",
                    now - 60_000, Verdict.DANGEROUS,
                    listOf(MessageSignal.DANGEROUS_LINK, MessageSignal.PAYMENT_REQUEST, MessageSignal.URGENCY),
                    "inpost-doplata.top", listOf("http://inpost-doplata.top/p"),
                ),
                senderTrusted = false,
            ),
            HistoryItem(
                ScreenedCall(2, "+48221112233", now - 600_000, Decision.REJECT, DecisionReason.BLOCK_RULE, RuleKind.NUMBER, "+48221112233", null),
                trusted = false,
                blockedExplicitly = true,
            ),
            MessageItem(
                ScreenedMessage(
                    3, "org.thoughtcrime.securesms", "Signal", "+48 600 111 222",
                    "Mamo, to mój nowy numer, zepsuł mi się telefon. Prześlij mi szybko kod BLIK",
                    now - 7_200_000, Verdict.DANGEROUS,
                    listOf(MessageSignal.CREDENTIALS_REQUEST, MessageSignal.FAMILY_NEW_NUMBER),
                    "kod blik", emptyList(),
                ),
                senderTrusted = false,
            ),
        )
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.HISTORY) {
                HistoryContent(HistoryUiState(true, HistoryFilter.ALL, entries, callCount = 1, messageCount = 2))
            }
        }
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun openphish_feed() = capture("19_openphish_feed") {
        ShieldTheme(ThemeMode.DARK) {
            ServiceDetailContent(
                state = ServiceDetailUiState(
                    ExternalService.OPENPHISH,
                    consent = true,
                    feedStatus = FeedStatus(FeedSource.OPENPHISH, System.currentTimeMillis() - 3_600_000, 300),
                ),
                actions = ServiceDetailActions(),
                onBack = {},
            )
        }
    }

    @Test
    fun urlhaus_needs_key() = capture("20_urlhaus_key") {
        ShieldTheme(ThemeMode.DARK) {
            ServiceDetailContent(ServiceDetailUiState(ExternalService.URLHAUS, editing = true), ServiceDetailActions(), onBack = {})
        }
    }

    @Test
    fun history_links() = capture("21_history_links") {
        val now = System.currentTimeMillis()
        val entries = listOf(
            LinkItem(CheckedLink(1, "https://f0undersfirm.com/home", "f0undersfirm.com", Verdict.DANGEROUS, FindingCode.BLOCKLISTED, "OpenPhish", LinkOrigin.SHARE, now - 30_000)),
            LinkItem(CheckedLink(2, "http://inpost-doplata.top/pl/p4cz", "inpost-doplata.top", Verdict.DANGEROUS, FindingCode.BRAND_IMPERSONATION, "inpost", LinkOrigin.APP, now - 3_600_000)),
            LinkItem(CheckedLink(3, "https://bit.ly/3xYz", "bit.ly", Verdict.SUSPICIOUS, FindingCode.URL_SHORTENER, "bit.ly", LinkOrigin.SHARE, now - 90_000_000)),
        )
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.HISTORY) {
                HistoryContent(HistoryUiState(true, HistoryFilter.LINKS, entries, callCount = 2, messageCount = 1, linkCount = 3))
            }
        }
    }

    @Test
    fun link_shortened() = capture("22_link_shortened") {
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                LinkReportCard(analyzer.analyze("https://bit.ly/3xYzAbc")!!, null, UnshortenState.Loading, allOnline.take(1), noActions)
            }
        }
    }

    // --- Duża czcionka systemowa (130%) — jak na telefonie użytkownika ---

    @Test
    @Config(qualifiers = "+h1300dp")
    fun home_large_font() = capture("23_home_large_font") {
        ShieldTheme(ThemeMode.DARK) {
            LargeFont {
                WithBottomBar(TopLevelDestination.HOME) {
                    HomeContent(HomeUiState(callRoleHeld = false, messageAccessGranted = true, blockedToday = 1), {}, {}, animate = false)
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun settings_large_font() = capture("24_settings_large_font") {
        ShieldTheme(ThemeMode.DARK) {
            LargeFont {
                SettingsContent(
                    state = SettingsUiState(
                        settings = AppSettings(serviceConsent = setOf(ExternalService.CERT_POLSKA, ExternalService.VIRUSTOTAL)),
                        savedKeys = setOf(ExternalService.VIRUSTOTAL, ExternalService.URLHAUS, ExternalService.THREATFOX),
                        feedEntries = mapOf(ExternalService.CERT_POLSKA to 127656),
                    ),
                    section = io.github.jack4b.shield.feature.settings.SettingsSection.SERVICES,
                    onOpenService = {},
                    onThemeMode = {},
                    onDynamicColor = {},
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun key_wizard() = capture("25_key_wizard") {
        ShieldTheme(ThemeMode.DARK) {
            ServiceDetailContent(ServiceDetailUiState(ExternalService.GOOGLE_SAFE_BROWSING, editing = true), ServiceDetailActions(), onBack = {})
        }
    }

    @Test
    fun threatfox_shared_key() = capture("26_threatfox_key") {
        ShieldTheme(ThemeMode.DARK) {
            ServiceDetailContent(
                ServiceDetailUiState(
                    ExternalService.THREATFOX,
                    consent = true,
                    maskedKey = "••••a1b2",
                    keyTest = io.github.jack4b.shield.feature.settings.KeyTestUi.Done(io.github.jack4b.shield.data.services.KeyTestResult.Valid),
                    feedStatus = FeedStatus(FeedSource.THREATFOX, System.currentTimeMillis(), 1237),
                ),
                ServiceDetailActions(),
                onBack = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun scanner_results() = capture("27_scanner_results") {
        val evil = io.github.jack4b.shield.data.scan.Detection(
            io.github.jack4b.shield.data.scan.ScanTarget.App("Poczta Polska Śledzenie", "com.pp.tracking.update", listOf("/x")),
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            "MALWAREBAZAAR",
            "SpyNote",
        )
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.scan.ScanContent(
                state = io.github.jack4b.shield.feature.scan.ScanUiState(
                    signatures = 1342,
                    progress = io.github.jack4b.shield.data.scan.ScanProgress.Done(143, 0, listOf(evil), 11_400),
                    scanKind = "aplikacji",
                    onlineSources = listOf("VirusTotal", "Kaspersky OpenTIP", "Koodous"),
                    online = mapOf("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855" to sampleReputation("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855")),
                ),
                actions = io.github.jack4b.shield.feature.scan.ScanActions(),
                onBack = {},
            )
        }
    }

    @Test
    fun watch_folder_choice() = capture("60_watch_folder") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.scan.WatchFolderDialog(onDownloads = {}, onOther = {}, onDismiss = {}, inline = true)
        }
    }

    @Test
    @Config(qualifiers = "+h2400dp")
    fun scanner_setup() = capture("28_scanner_setup") {
        ShieldTheme(ThemeMode.LIGHT) {
            io.github.jack4b.shield.feature.scan.ScanContent(
                state = io.github.jack4b.shield.feature.scan.ScanUiState(
                    signatures = 1342,
                    progress = io.github.jack4b.shield.data.scan.ScanProgress.Running(57, 143, "WhatsApp"),
                    scanKind = "aplikacji",
                    onlineSources = listOf("VirusTotal", "CIRCL hashlookup"),
                    autoFileCheck = true,
                ),
                actions = io.github.jack4b.shield.feature.scan.ScanActions(),
                onBack = {},
                watch = io.github.jack4b.shield.feature.scan.WatchState(
                    folder = "Download", lastCheck = 1_764_400_000_000, found = 0,
                    mode = io.github.jack4b.shield.data.scan.FolderWatcher.LiveMode.MEDIASTORE, fullAccess = false,
                ),
            )
        }
    }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun diagnostics() = capture("29_diagnostics") {
        ShieldTheme(ThemeMode.DARK) {
            DiagnosticsContent(state = sampleDiagnostics(), onBack = {}, onRunAll = {}, onFix = {})
        }
    }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun link_shield_settings() = capture("30_link_settings") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.links.LinkShieldContent(
                settings = io.github.jack4b.shield.data.settings.AppSettings(
                    autoOpenSafeLinks = true,
                    trustedDomains = setOf("mojbank-online.pl"),
                    blockedDomains = setOf("inpost-doplata.top", "promocje-sklep-tanio.shop"),
                ),
                addDomainOpen = true,
                inlineDialogs = true,
                isDefaultBrowser = true,
                browsers = listOf(
                    io.github.jack4b.shield.feature.links.BrowserApp("org.mozilla.firefox", "Firefox", null),
                    io.github.jack4b.shield.feature.links.BrowserApp("com.brave.browser", "Brave", null),
                ),
                onBack = {}, onEnabled = {}, onDefaultBrowser = {}, onAutoOpen = {}, onTargetBrowser = {}, onTry = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun scan_file_sheet() = capture("31_scan_file") {
        val apk = io.github.jack4b.shield.data.scan.ApkInfo(
            packageName = "pl.kurier.sledzenie",
            label = "Śledzenie przesyłki",
            versionName = "2.1",
            icon = null,
            risk = io.github.jack4b.shield.engine.scan.ApkRisk.analyze(
                listOf("android.permission.RECEIVE_SMS", "android.permission.SYSTEM_ALERT_WINDOW"),
                listOf("android.permission.BIND_ACCESSIBILITY_SERVICE"),
            ),
            installedLabel = null,
        )
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                io.github.jack4b.shield.feature.scan.FileReport(
                    inspection = io.github.jack4b.shield.data.scan.FileInspection(
                        "sledzenie.apk", 4_812_000, "9f2c4be1a07d63b5e8c1f0a4d2e7b9c3a1f5e6d7c8b9a0f1e2d3c4b5a6978877", null, apk,
                    ),
                    signatures = 2757, onlineSources = 3, report = null, checking = false, canUpload = false, uploadStage = -1,
                    onCheckOnline = {}, onUpload = {}, onAddServices = {}, onOpenUrl = {}, onCopy = {},
                )
            }
        }
    }

    /** 1.1.0: wynik z kilku źródeł + okno potwierdzenia wysłania pliku do VirusTotal. */
    @Test
    @Config(qualifiers = "+h1800dp")
    fun scan_file_reputation() = capture("61_scan_file_reputation") {
        val sha = "9f2c4be1a07d63b5e8c1f0a4d2e7b9c3a1f5e6d7c8b9a0f1e2d3c4b5a6978877"
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                io.github.jack4b.shield.feature.scan.FileReport(
                    inspection = io.github.jack4b.shield.data.scan.FileInspection("faktura_listopad.apk", 4_812_000, sha, null, null),
                    signatures = 2757, onlineSources = 4,
                    report = io.github.jack4b.shield.data.scan.FileReputationReport(
                        sha,
                        listOf(
                            io.github.jack4b.shield.engine.scan.SourceResult(io.github.jack4b.shield.engine.scan.FileSource.LOCAL, io.github.jack4b.shield.engine.scan.SourceLevel.UNKNOWN),
                            io.github.jack4b.shield.engine.scan.SourceResult(io.github.jack4b.shield.engine.scan.FileSource.VIRUSTOTAL, io.github.jack4b.shield.engine.scan.SourceLevel.UNKNOWN),
                            io.github.jack4b.shield.engine.scan.SourceResult(io.github.jack4b.shield.engine.scan.FileSource.OPENTIP, io.github.jack4b.shield.engine.scan.SourceLevel.UNKNOWN),
                            io.github.jack4b.shield.engine.scan.SourceResult(io.github.jack4b.shield.engine.scan.FileSource.CIRCL, io.github.jack4b.shield.engine.scan.SourceLevel.UNKNOWN),
                        ),
                        0L,
                    ),
                    checking = false, canUpload = true, uploadStage = -1,
                    onCheckOnline = {}, onUpload = {}, onAddServices = {}, onOpenUrl = {}, onCopy = {},
                    confirmUploadInline = true,
                )
            }
        }
    }

    private fun sampleReputation(sha: String) = io.github.jack4b.shield.data.scan.FileReputationReport(
        sha,
        listOf(
            io.github.jack4b.shield.engine.scan.SourceResult(io.github.jack4b.shield.engine.scan.FileSource.LOCAL, io.github.jack4b.shield.engine.scan.SourceLevel.MALICIOUS, "SpyNote · MalwareBazaar"),
            io.github.jack4b.shield.engine.scan.SourceResult(
                io.github.jack4b.shield.engine.scan.FileSource.VIRUSTOTAL, io.github.jack4b.shield.engine.scan.SourceLevel.MALICIOUS,
                "trojan.android/spynote", "https://www.virustotal.com/gui/file/$sha", detections = 31, engines = 66,
            ),
            io.github.jack4b.shield.engine.scan.SourceResult(io.github.jack4b.shield.engine.scan.FileSource.OPENTIP, io.github.jack4b.shield.engine.scan.SourceLevel.MALICIOUS, "HEUR:Backdoor.AndroidOS.SpyNote.c", "https://opentip.kaspersky.com/$sha/results"),
            io.github.jack4b.shield.engine.scan.SourceResult(io.github.jack4b.shield.engine.scan.FileSource.KOODOUS, io.github.jack4b.shield.engine.scan.SourceLevel.MALICIOUS, "rat, spyware", "https://koodous.com/apks/$sha"),
        ),
        0L,
    )

    @Test
    @Config(qualifiers = "+h1900dp")
    fun home_control_center() = capture("32_home_control_center") {
        ShieldTheme(ThemeMode.DARK) {
            HomeContent(
                HomeUiState(
                    linkShieldEnabled = true, callRoleHeld = true, messageAccessGranted = true,
                    blockedToday = 2, flaggedToday = 1, feedEntries = 324_311, signatures = 2_757,
                ),
                {}, {}, animate = false,
                live = { listOf(io.github.jack4b.shield.feature.home.LiveBlock(1, "app-measurement.com", "Gra Puzzle")) },
                stats = io.github.jack4b.shield.feature.home.HomeStats(
                            today = io.github.jack4b.shield.feature.home.StatSet(1_284, 2, 1, 3),
                            week = io.github.jack4b.shield.feature.home.StatSet(8_912, 9, 4, 11),
                            days = listOf(812, 1_020, 954, 1_310, 1_105, 1_093, 1_290),
                        ),
            )
        }
    }

    @Test
    @Config(qualifiers = "+h2000dp")
    fun adblock_on() = capture("33_adblock_on") {
        val now = System.currentTimeMillis()
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.adblock.AdblockContent(
                state = io.github.jack4b.shield.feature.adblock.AdblockUiState(
                    settings = io.github.jack4b.shield.data.adblock.AdblockSettings(
                        enabled = true, logEnabled = true,
                        upstream = io.github.jack4b.shield.data.adblock.DnsUpstream.CUSTOM, customDoh = "https://dns.nextdns.io/abc123",
                        userBlocked = setOf("tiktok.com"), userAllowed = setOf("pagead2.googlesyndication.com"),
                        excludedApps = setOf("pl.mbank"),
                        customLists = listOf(
                            io.github.jack4b.shield.data.adblock.FilterList(
                                "custom_1", "Moja lista z forum", "Twoja lista", "https://example.org/listy/moja-lista-reklam.txt", "—",
                                io.github.jack4b.shield.data.adblock.ListCategory.CUSTOM, custom = true,
                            ),
                        ),
                        lists = io.github.jack4b.shield.data.adblock.FilterCatalog.defaults + "custom_1",
                    ),
                    vpn = io.github.jack4b.shield.data.adblock.VpnState(
                        status = io.github.jack4b.shield.data.adblock.VpnStatus.ON, blocked = 1_284, total = 9_731, blockedDomains = 412_380,
                    ),
                    lists = mapOf(
                        "majkiit_ads" to io.github.jack4b.shield.data.adblock.ListStatus(42_531, now),
                        "majkiit_scam" to io.github.jack4b.shield.data.adblock.ListStatus(1_445, now),
                        "majkiit_abp" to io.github.jack4b.shield.data.adblock.ListStatus(297, now),
                        "kad_przekrety" to io.github.jack4b.shield.data.adblock.ListStatus(991, now),
                        "hagezi_light" to io.github.jack4b.shield.data.adblock.ListStatus(80_426, now),
                        "custom_1" to io.github.jack4b.shield.data.adblock.ListStatus(12_004, now),
                    ),
                    today = io.github.jack4b.shield.data.adblock.DayStats(
                        1, IntArray(24) { h -> if (h in 7..22) 200 + (h * 37 % 180) else 20 }, IntArray(24) { h -> if (h in 7..22) 40 + (h * 23 % 70) else 3 },
                    ),
                    log = listOf(
                        io.github.jack4b.shield.data.adblock.QueryLogEntry(now, "gemius.pl", true, "gemius.pl", "Onet"),
                        io.github.jack4b.shield.data.adblock.QueryLogEntry(now - 2_000, "www.allegro.pl", false, "", "Allegro"),
                        io.github.jack4b.shield.data.adblock.QueryLogEntry(now - 5_000, "inpost-doplata.top", true, "inpost-doplata.top", "Chrome"),
                    ),
                ),
                actions = io.github.jack4b.shield.feature.adblock.AdblockActions(),
                onBack = {},
            )
        }
    }

    @Test
    fun adblock_off() = capture("34_adblock_off") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.adblock.AdblockContent(
                state = io.github.jack4b.shield.feature.adblock.AdblockUiState(),
                actions = io.github.jack4b.shield.feature.adblock.AdblockActions(),
                onBack = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h2000dp")
    fun adblock_log() = capture("35_network_log") {
        val now = System.currentTimeMillis()
        val apps = listOf("Onet" to "pl.onet", "Chrome" to "com.android.chrome", "Gra Puzzle" to "com.puzzle", "Allegro" to "pl.allegro")
        val dup = io.github.jack4b.shield.data.adblock.QueryLogEntry(now, "gemius.pl", true, "", "Onet", "pl.onet")
        val log = listOf(dup, dup.copy(id = dup.id + 100_000)) + (0 until 24).map { i ->
            val (app, pkg) = apps[i % apps.size]
            io.github.jack4b.shield.data.adblock.QueryLogEntry(
                now - i * 4_000L, listOf("gemius.pl", "doubleclick.net", "ads.puzzle-games.com", "www.allegro.pl", "app-measurement.com", "onet.pl")[i % 6],
                i % 6 != 3 && i % 6 != 5, "", app, pkg,
            )
        }
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.NETWORK) {
                io.github.jack4b.shield.feature.network.NetworkContent(
                    data = io.github.jack4b.shield.feature.network.NetworkData(
                        state = io.github.jack4b.shield.feature.adblock.AdblockUiState(
                            settings = io.github.jack4b.shield.data.adblock.AdblockSettings(enabled = true, logEnabled = true),
                            log = log,
                        ),
                    ),
                    tab = io.github.jack4b.shield.feature.network.NetworkTab.LOG,
                    onTab = {},
                    actions = io.github.jack4b.shield.feature.network.NetworkActions(),
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun network_overview() = capture("36_network_overview") {
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.NETWORK) {
                io.github.jack4b.shield.feature.network.NetworkContent(
                    data = sampleNetwork(),
                    tab = io.github.jack4b.shield.feature.network.NetworkTab.OVERVIEW,
                    onTab = {},
                    actions = io.github.jack4b.shield.feature.network.NetworkActions(),
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "+h2250dp")
    fun network_app() = capture("48_network_app") {
        val data = sampleNetwork()
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.network.NetworkAppContent(
                packageName = "com.puzzle",
                app = null,
                appWeek = io.github.jack4b.shield.data.adblock.NetworkInsights.appWeek(data.week, "com.puzzle"),
                state = data.state.copy(
                    settings = data.state.settings.copy(
                        tempExcluded = mapOf("com.puzzle" to System.currentTimeMillis() + 10 * 60_000),
                        favoriteApps = setOf("com.puzzle"),
                        appAllowed = mapOf("com.puzzle" to setOf(io.github.jack4b.shield.data.adblock.NetworkInsights.appWeek(data.week, "com.puzzle")?.domains?.keys?.firstOrNull() ?: "x.example")),
                    ),
                ),
                appActions = io.github.jack4b.shield.feature.adblock.AppsActions(),
                logActions = io.github.jack4b.shield.feature.adblock.LogActions(),
                onBack = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun domain_info() = capture("58_domain_info") {
        val list = io.github.jack4b.shield.data.adblock.FilterCatalog.byId("majkiit_ads")!!
        ShieldTheme(ThemeMode.DARK) {
            androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow) {
                io.github.jack4b.shield.feature.network.DomainInfoContent(
                    target = io.github.jack4b.shield.feature.network.DomainTarget("pbs.twimg.com", "com.twitter.android", "X"),
                    explanation = io.github.jack4b.shield.data.adblock.BlockExplanation(
                        domain = "pbs.twimg.com",
                        sources = listOf(
                            io.github.jack4b.shield.data.adblock.BlockSource.List(list, "twimg.com"),
                            io.github.jack4b.shield.data.adblock.BlockSource.Security(io.github.jack4b.shield.data.feeds.FeedSource.entries.first(), "pbs.twimg.com"),
                            io.github.jack4b.shield.data.adblock.BlockSource.Family(io.github.jack4b.shield.data.adblock.ContentCategory.entries.first()),
                        ),
                    ),
                    actions = io.github.jack4b.shield.feature.network.DomainInfoActions(),
                )
            }
        }
    }

    @Test
    fun settings_appearance() = capture("59_settings_appearance") {
        ShieldTheme(ThemeMode.DARK) {
            SettingsContent(
                state = SettingsUiState(),
                section = io.github.jack4b.shield.feature.settings.SettingsSection.APPEARANCE,
                onOpenService = {}, onThemeMode = {}, onDynamicColor = {},
            )
        }
    }

    @Test
    fun open_with() = capture("49_open_with") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.links.OpenWithDialog(
                url = "https://www.instagram.com/karwat_fit_and_go_brodnica/",
                choices = listOf(
                    io.github.jack4b.shield.feature.links.OpenChoice("Instagram", "com.instagram.android", null, isApp = true),
                    io.github.jack4b.shield.feature.links.OpenChoice("Chrome", "com.android.chrome", null, isApp = false),
                    io.github.jack4b.shield.feature.links.OpenChoice("Firefox", "org.mozilla.firefox", null, isApp = false),
                ),
                offerRemember = true,
                onPick = { _, _ -> },
                onDismiss = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun network_domains() = capture("50_network_domains") {
        val base = sampleNetwork()
        val many = (1..30).associate { "tracker-$it.example.com" to 400 - it * 10 }
        val week = base.week.dropLast(1) + base.week.last().copy(domains = base.week.last().domains + many)
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.NETWORK) {
                io.github.jack4b.shield.feature.network.NetworkContent(
                    data = base.copy(week = week),
                    tab = io.github.jack4b.shield.feature.network.NetworkTab.DOMAINS,
                    onTab = {},
                    actions = io.github.jack4b.shield.feature.network.NetworkActions(),
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "+h1600dp")
    fun network_apps_trackers() = capture("51_network_apps_trackers") {
        val base = sampleNetwork()
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.NETWORK) {
                io.github.jack4b.shield.feature.network.NetworkContent(
                    data = base.copy(
                        state = base.state.copy(
                            settings = base.state.settings.copy(
                                favoriteApps = setOf("pl.onet", "com.puzzle"),
                                blockedApps = setOf("com.puzzle"),
                                schedules = listOf(
                                    io.github.jack4b.shield.data.adblock.ScheduleRule(
                                        "q", "Ciche godziny", emptySet(), emptySet(), io.github.jack4b.shield.data.adblock.ScheduleRule.ALL_DAYS,
                                        0, 24 * 60 - 1, allApps = true,
                                    ),
                                ),
                            ),
                        ),
                        week = base.week.dropLast(1) + base.week.last().copy(
                            apps = base.week.last().apps + ("?" to io.github.jack4b.shield.data.adblock.AppStat("Nieznana aplikacja", 12, mapOf("gemius.pl" to 12))),
                        ),
                        apps = listOf(
                            io.github.jack4b.shield.feature.adblock.AppEntry("pl.onet", "Onet", false, null),
                            io.github.jack4b.shield.feature.adblock.AppEntry("com.puzzle", "Gra Puzzle", false, null),
                            io.github.jack4b.shield.feature.adblock.AppEntry("pl.allegro", "Allegro", false, null),
                            io.github.jack4b.shield.feature.adblock.AppEntry("pl.mbank", "mBank", false, null),
                        ),
                    ),
                    tab = io.github.jack4b.shield.feature.network.NetworkTab.APPS,
                    onTab = {},
                    actions = io.github.jack4b.shield.feature.network.NetworkActions(),
                )
            }
        }
    }

    @Test
    fun backup_export() = capture("52_backup_export") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.settings.BackupExportDialog(keyCount = 2, onDismiss = {}, onConfirm = {}, inline = true)
        }
    }

    @Test
    fun backup_password() = capture("53_backup_password") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.settings.BackupPasswordDialog(error = "Złe hasło albo uszkodzony plik", busy = false, onDismiss = {}, onConfirm = {}, inline = true)
        }
    }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun home_full() = capture("55_home_full") {
        val now = System.currentTimeMillis()
        val state = HomeUiState(
            callRoleHeld = true, messageAccessGranted = true, blockedToday = 2, flaggedToday = 1,
            feedEntries = 324_512, signatures = 2_757, adblockOn = true, adblockBlockedToday = 1_310,
            recent = listOf(
                io.github.jack4b.shield.feature.home.RecentItem.Call(
                    io.github.jack4b.shield.data.calls.ScreenedCall(
                        1, "+48700100200", now - 600_000, io.github.jack4b.shield.engine.call.Decision.REJECT,
                        io.github.jack4b.shield.engine.call.DecisionReason.BLOCK_RULE, io.github.jack4b.shield.engine.call.RuleKind.PREFIX, "+48700", null,
                    ),
                ),
                io.github.jack4b.shield.feature.home.RecentItem.Message(
                    io.github.jack4b.shield.data.messages.ScreenedMessage(
                        2, "com.google.android.apps.messaging", "Wiadomości", "InPost", null, now - 3_600_000,
                        io.github.jack4b.shield.engine.link.Verdict.DANGEROUS,
                        listOf(io.github.jack4b.shield.engine.message.MessageSignal.PAYMENT_REQUEST), null, emptyList(),
                    ),
                ),
                io.github.jack4b.shield.feature.home.RecentItem.Link(
                    io.github.jack4b.shield.data.links.CheckedLink(
                        3, "https://inpost-doplata.top/x", "inpost-doplata.top", io.github.jack4b.shield.engine.link.Verdict.DANGEROUS,
                        io.github.jack4b.shield.engine.link.FindingCode.BLOCKLISTED, "CERT Polska", io.github.jack4b.shield.data.links.LinkOrigin.SHARE, now - 7_200_000,
                    ),
                ),
            ),
        )
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.HOME) {
                HomeContent(
                    state, {}, {}, animate = false,
                    live = { listOf(io.github.jack4b.shield.feature.home.LiveBlock(1, "app-measurement.com", "Gra Puzzle")) },
                    stats = io.github.jack4b.shield.feature.home.HomeStats(
                                today = io.github.jack4b.shield.feature.home.StatSet(1_284, 2, 1, 3),
                                week = io.github.jack4b.shield.feature.home.StatSet(8_912, 9, 4, 11),
                                days = listOf(812, 1_020, 954, 1_310, 1_105, 1_093, 1_290),
                            ),
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun call_guard() = capture("92_call_guard") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.guard.CallGuardSettings(
                io.github.jack4b.shield.feature.guard.GuardUi(enabled = true, role = true, usage = false, notifications = true, background = true),
                io.github.jack4b.shield.feature.guard.GuardActions(),
            )
        }
    }

    @Composable
    private fun GuardWarningScreen(ended: Boolean, target: io.github.jack4b.shield.engine.call.GuardTarget) {
        io.github.jack4b.shield.feature.guard.CallGuardContent(
            number = "+48221234567", app = "IKO (PKO BP)", target = target, ended = ended, demo = false,
            onHangUp = {}, onContinue = {}, onHelplines = {}, onGuide = {}, onBlock = {}, animate = false, family = mum,
        )
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun call_guard_warning() = capture("93_call_guard_warning") {
        ShieldTheme(ThemeMode.DARK) { GuardWarningScreen(false, io.github.jack4b.shield.engine.call.GuardTarget.BANK) }
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun call_guard_ended() = capture("94_call_guard_ended") {
        ShieldTheme(ThemeMode.LIGHT) { GuardWarningScreen(true, io.github.jack4b.shield.engine.call.GuardTarget.REMOTE) }
    }

    private val mum = io.github.jack4b.shield.data.family.Family(name = "Mama", number = "+48601222333", directCall = true, hasPassword = true)

    @Test
    @Config(qualifiers = "+h1400dp")
    fun family_empty() = capture("96_family_empty") {
        ShieldTheme(ThemeMode.DARK) { io.github.jack4b.shield.feature.family.FamilyContent(io.github.jack4b.shield.data.family.Family(), null, io.github.jack4b.shield.feature.family.FamilyActions()) }
    }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun family_set() = capture("97_family_set") {
        ShieldTheme(ThemeMode.LIGHT) { io.github.jack4b.shield.feature.family.FamilyContent(mum, null, io.github.jack4b.shield.feature.family.FamilyActions()) }
    }

    /** Góra Startu, gdy coś nie działa: brak roli filtra połączeń, wstrzymany bloker, wszystko wyłączone. */
    @Test
    @Config(qualifiers = "+h2600dp")
    fun home_problem() = capture("90_home_problem") {
        val ok = HomeUiState(callRoleHeld = true, messageAccessGranted = true, feedEntries = 1, signatures = 2_757, adblockOn = true)
        val stats = io.github.jack4b.shield.feature.home.HomeStats(
                today = io.github.jack4b.shield.feature.home.StatSet(1_284, 0, 1, 3),
                days = listOf(812, 1_020, 954, 1_310, 1_105, 1_093, 1_288),
            )
        ShieldTheme(ThemeMode.DARK) {
            androidx.compose.foundation.layout.Column {
                listOf(
                    ok.copy(callRoleHeld = false),
                    ok.copy(guardTip = true),
                    ok.copy(adblockPaused = true),
                    ok.copy(linkShieldEnabled = false, callRoleHeld = false, messageAccessGranted = false, signatures = 0, adblockOn = false),
                ).forEach { state ->
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) { HomeContent(state, {}, {}, animate = false, stats = stats) }
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun home_full_light() = capture("91_home_full_light") {
        val state = HomeUiState(callRoleHeld = true, messageAccessGranted = true, feedEntries = 1, signatures = 2_757, adblockOn = true)
        ShieldTheme(ThemeMode.LIGHT) {
            WithBottomBar(TopLevelDestination.HOME) {
                HomeContent(
                    state, {}, {}, animate = false,
                    stats = io.github.jack4b.shield.feature.home.HomeStats(
                        today = io.github.jack4b.shield.feature.home.StatSet(1_284, 0, 1, 3),
                        days = listOf(812, 1_020, 954, 1_310, 1_105, 1_093, 1_288),
                    ),
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun adblock_lists() = capture("54_adblock_lists") {
        val now = System.currentTimeMillis()
        val custom = io.github.jack4b.shield.data.adblock.FilterList(
            "custom_1", "Moja lista z forum", "Twoja lista", "https://example.org/listy/moja-lista.txt", "—",
            io.github.jack4b.shield.data.adblock.ListCategory.CUSTOM, custom = true,
        )
        val st = io.github.jack4b.shield.feature.adblock.AdblockUiState(
            settings = io.github.jack4b.shield.data.adblock.AdblockSettings(
                customLists = listOf(custom),
                lists = io.github.jack4b.shield.data.adblock.FilterCatalog.defaults + "custom_1",
                hiddenLists = setOf("peter_lowe"),
            ),
            lists = mapOf(
                "majkiit_ads" to io.github.jack4b.shield.data.adblock.ListStatus(42_531, now, 1_200_000),
                "majkiit_scam" to io.github.jack4b.shield.data.adblock.ListStatus(1_445, now, 40_000),
                "hagezi_light" to io.github.jack4b.shield.data.adblock.ListStatus(80_426, now, 2_100_000),
                "custom_1" to io.github.jack4b.shield.data.adblock.ListStatus(12_004, now, 300_000),
            ),
        )
        val check = io.github.jack4b.shield.feature.adblock.DomainCheck(
            "ad.doubleclick.net", blocked = true,
            lists = listOf(io.github.jack4b.shield.data.adblock.FilterCatalog.byId("hagezi_light")!! to "doubleclick.net"),
        )
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.adblock.AdblockListsContent(state = st, check = check, actions = io.github.jack4b.shield.feature.adblock.ListsActions(), onBack = {})
        }
    }

    private fun sampleNetwork(): io.github.jack4b.shield.feature.network.NetworkData {
        val today = java.time.LocalDate.now()
        val now = System.currentTimeMillis()
        fun apps(k: Int) = mapOf(
            "pl.onet" to io.github.jack4b.shield.data.adblock.AppStat("Onet", 412 - k * 20, mapOf("gemius.pl" to 120, "doubleclick.net" to 90, "adocean.pl" to 60, "googlesyndication.com" to 40)),
            "com.puzzle" to io.github.jack4b.shield.data.adblock.AppStat("Gra Puzzle", 288 - k * 30, mapOf("ads.mopub.com" to 150, "applovin.com" to 100, "unityads.unity3d.com" to 38)),
            "pl.allegro" to io.github.jack4b.shield.data.adblock.AppStat("Allegro", 54 + k, mapOf("app-measurement.com" to 54)),
        )
        val week = (6 downTo 0).map { back ->
            io.github.jack4b.shield.data.adblock.DayReport(
                today.minusDays(back.toLong()), 4_000 + back * 310, 900 + back * 70, apps(back),
                if (back == 0) mapOf("gemius.pl" to 412, "doubleclick.net" to 288, "app-measurement.com" to 154, "adocean.pl" to 97, "nowy-tracker-reklam.com" to 61, "ads.mopub.com" to 40, "applovin.com" to 33, "googlesyndication.com" to 21)
                else mapOf("gemius.pl" to 380, "doubleclick.net" to 250, "app-measurement.com" to 140, "adocean.pl" to 90),
            )
        }
        return io.github.jack4b.shield.feature.network.NetworkData(
            state = io.github.jack4b.shield.feature.adblock.AdblockUiState(
                settings = io.github.jack4b.shield.data.adblock.AdblockSettings(
                    enabled = true, logEnabled = true, userAllowed = setOf("app-measurement.com"),
                    blockedApps = setOf("com.puzzle"),
                ),
                vpn = io.github.jack4b.shield.data.adblock.VpnState(
                    status = io.github.jack4b.shield.data.adblock.VpnStatus.ON, blocked = 1_284, total = 9_731, blockedDomains = 412_380,
                ),
                today = io.github.jack4b.shield.data.adblock.DayStats(
                    1, IntArray(24) { h -> if (h in 7..22) 200 + (h * 37 % 180) else 20 }, IntArray(24) { h -> if (h in 7..22) 40 + (h * 23 % 70) else 3 },
                ),
                appsToday = apps(0),
                log = listOf(
                    io.github.jack4b.shield.data.adblock.QueryLogEntry(now, "ads.mopub.com", true, "", "Gra Puzzle", "com.puzzle"),
                    io.github.jack4b.shield.data.adblock.QueryLogEntry(now - 3_000, "api.puzzle-games.com", true, "", "Gra Puzzle", "com.puzzle"),
                ),
            ),
            week = week,
        )
    }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun adblock_family() = capture("37_adblock_family") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.adblock.AdblockFamilyContent(
                settings = io.github.jack4b.shield.data.adblock.AdblockSettings(
                    family = io.github.jack4b.shield.data.adblock.FamilySettings(enabled = true, pin = "s:h"),
                ),
                downloaded = io.github.jack4b.shield.data.adblock.ContentCategory.entries.toSet(),
                locked = true,
                actions = io.github.jack4b.shield.feature.adblock.FamilyActions(),
                onBack = {},
            )
        }
    }

    @Test
    fun adblock_schedule() = capture("38_adblock_schedule") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.adblock.AdblockScheduleContent(
                settings = io.github.jack4b.shield.data.adblock.AdblockSettings(
                    schedules = listOf(
                        io.github.jack4b.shield.data.adblock.ScheduleRule(
                            "a", "Praca", setOf(io.github.jack4b.shield.data.adblock.ContentCategory.SOCIAL), emptySet(),
                            io.github.jack4b.shield.data.adblock.ScheduleRule.WEEKDAYS, 9 * 60, 17 * 60,
                        ),
                        io.github.jack4b.shield.data.adblock.ScheduleRule(
                            "c", "Ciche godziny", emptySet(), emptySet(), io.github.jack4b.shield.data.adblock.ScheduleRule.ALL_DAYS, 22 * 60, 7 * 60, allApps = true,
                        ),
                        io.github.jack4b.shield.data.adblock.ScheduleRule(
                            "b", "Noc", setOf(io.github.jack4b.shield.data.adblock.ContentCategory.SOCIAL, io.github.jack4b.shield.data.adblock.ContentCategory.SHOPPING),
                            setOf("youtube.com"), io.github.jack4b.shield.data.adblock.ScheduleRule.ALL_DAYS, 22 * 60, 6 * 60, enabled = false,
                        ),
                    ),
                ),
                onBack = {}, onSave = {}, onDelete = {}, onToggle = { _, _ -> },
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun adblock_apps() = capture("39_network_apps") {
        val apps = listOf(
            io.github.jack4b.shield.feature.adblock.AppEntry("com.tiktok", "TikTok", false, null),
            io.github.jack4b.shield.feature.adblock.AppEntry("pl.mbank", "mBank", false, null),
            io.github.jack4b.shield.feature.adblock.AppEntry("com.puzzle", "Gra Puzzle", false, null),
            io.github.jack4b.shield.feature.adblock.AppEntry("pl.onet", "Onet", false, null),
        ) + (1..30).map { io.github.jack4b.shield.feature.adblock.AppEntry("com.app$it", "Aplikacja $it", false, null) }
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.NETWORK) {
                io.github.jack4b.shield.feature.network.NetworkContent(
                    data = io.github.jack4b.shield.feature.network.NetworkData(
                        state = io.github.jack4b.shield.feature.adblock.AdblockUiState(
                            settings = io.github.jack4b.shield.data.adblock.AdblockSettings(
                                blockedApps = setOf("com.tiktok", "com.puzzle"), excludedApps = setOf("pl.mbank"),
                                tempExcluded = mapOf("com.puzzle" to System.currentTimeMillis() + 10 * 60_000),
                            ),
                            appsToday = mapOf("pl.onet" to io.github.jack4b.shield.data.adblock.AppStat("Onet", 412, emptyMap())),
                        ),
                        apps = apps,
                    ),
                    tab = io.github.jack4b.shield.feature.network.NetworkTab.APPS,
                    onTab = {},
                    actions = io.github.jack4b.shield.feature.network.NetworkActions(
                        apps = io.github.jack4b.shield.feature.adblock.AppsActions(onOpenApp = {}),
                    ),
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun history_ads() = capture("40_history_ads") {
        val today = mapOf("gemius.pl" to 412, "doubleclick.net" to 288, "app-measurement.com" to 154, "adocean.pl" to 97, "googlesyndication.com" to 61, "ads.mopub.com" to 40)
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.HISTORY) {
                io.github.jack4b.shield.feature.history.HistoryContent(
                    state = io.github.jack4b.shield.feature.history.HistoryUiState(
                        loaded = true, filter = io.github.jack4b.shield.feature.history.HistoryFilter.ADS,
                        callCount = 3, messageCount = 1, linkCount = 2,
                        ads = io.github.jack4b.shield.feature.history.AdsHistory(
                            today = today, week = today.mapValues { it.value * 6 }, blockedToday = 1_052, adblockOn = true,
                            userAllowed = setOf("app-measurement.com"),
                        ),
                    ),
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun onboarding_0() = capture("41_onboarding_0") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.onboarding.OnboardingContent(
                io.github.jack4b.shield.feature.onboarding.OnboardingState(step = 0),
                io.github.jack4b.shield.feature.onboarding.OnboardingActions(),
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun onboarding_1() = capture("42_onboarding_1") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.onboarding.OnboardingContent(
                io.github.jack4b.shield.feature.onboarding.OnboardingState(step = 1, downloaded = 3),
                io.github.jack4b.shield.feature.onboarding.OnboardingActions(),
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun onboarding_2() = capture("43_onboarding_2") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.onboarding.OnboardingContent(
                io.github.jack4b.shield.feature.onboarding.OnboardingState(
                    step = 2,
                    mode = io.github.jack4b.shield.data.settings.UiExperienceMode.EXPERT,
                    callRole = true,
                    notifications = true,
                ),
                io.github.jack4b.shield.feature.onboarding.OnboardingActions(),
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun onboarding_3() = capture("44_onboarding_3") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.onboarding.OnboardingContent(
                io.github.jack4b.shield.feature.onboarding.OnboardingState(
                    step = 3,
                    mode = io.github.jack4b.shield.data.settings.UiExperienceMode.EXPERT,
                    callRole = true,
                    messageAccess = true,
                ),
                io.github.jack4b.shield.feature.onboarding.OnboardingActions(),
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1600dp")
    fun permission_audit() = capture("45_permission_audit") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.scan.PermissionAuditContent(
                audits = listOf(
                    io.github.jack4b.shield.data.scan.AppAudit(
                        "pl.kurier.sledzenie", "Śledzenie przesyłki",
                        io.github.jack4b.shield.engine.scan.ApkRisk.analyze(
                            listOf("android.permission.RECEIVE_SMS", "android.permission.SYSTEM_ALERT_WINDOW"), listOf("android.permission.BIND_ACCESSIBILITY_SERVICE"),
                        ),
                        setOf(io.github.jack4b.shield.engine.scan.ApkCapability.ACCESSIBILITY), sideloaded = true,
                    ),
                    io.github.jack4b.shield.data.scan.AppAudit(
                        "com.whatsapp", "WhatsApp",
                        io.github.jack4b.shield.engine.scan.ApkRisk.analyze(
                            listOf("android.permission.READ_CONTACTS", "android.permission.RECORD_AUDIO", "android.permission.CAMERA", "android.permission.ACCESS_FINE_LOCATION"), emptyList(),
                        ),
                        emptySet(), sideloaded = false,
                    ),
                ),
                actions = io.github.jack4b.shield.feature.scan.AuditActions(),
                onBack = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun notifications_settings() = capture("46_notifications") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.settings.NotificationsContent(
                settings = AppSettings(), adblock = io.github.jack4b.shield.data.adblock.AdblockSettings(),
                actions = io.github.jack4b.shield.feature.settings.NotificationActions(), onBack = {},
            )
        }
    }

    @Test
    fun qr_scan() = capture("47_qr") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.qr.QrScanContent(
                result = io.github.jack4b.shield.feature.qr.QrResult.Text("WIFI:S:Kawiarnia;T:WPA;P:kawa2026;;"),
                onBack = {}, onCamera = {}, onGallery = {}, onCopy = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1500dp")
    fun screenshot_check() = capture("98_screenshot_check") {
        val text = "Mamo, telefon mi się zepsuł, to mój nowy numer. Prześlij mi szybko kod BLIK na 500 zł, oddam wieczorem"
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.qr.QrScanContent(
                result = io.github.jack4b.shield.feature.qr.QrResult.Message(text, io.github.jack4b.shield.engine.message.MessageAnalyzer().analyze(null, text)),
                onBack = {}, onCamera = {}, onGallery = {}, onCopy = {}, onOpenFamily = {}, familyPassword = true,
            )
        }
    }

    private fun httpsScreen(bypassed: Boolean): @Composable () -> Unit = {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.adblock.HttpsShieldContent(
                settings = io.github.jack4b.shield.data.adblock.AdblockSettings(
                    enabled = true, fullFirewall = true, httpsFiltering = bypassed,
                    httpsBypassDomains = setOf("sklep-przyklad.pl"), httpsUserRules = setOf("wykop.pl##.pub-slot-wrapper"),
                ),
                vpn = if (bypassed) {
                    io.github.jack4b.shield.data.adblock.VpnState(
                        status = io.github.jack4b.shield.data.adblock.VpnStatus.ON, httpsActive = true,
                        httpsBlocked = 1_284, httpsPagesCleaned = 96, httpsParamsCleaned = 41, httpsRulesCount = 142_000,
                        httpsNetworkRules = 109_000, httpsCosmeticRules = 33_000, httpsProceduralRules = 412, httpsScriptletRules = 230,
                        httpsBypassedApps = setOf("org.mozilla.firefox"), httpsBypassedHosts = setOf("www.przypiety-certyfikat.pl"),
                    )
                } else {
                    io.github.jack4b.shield.data.adblock.VpnState()
                },
                caStatus = if (bypassed) {
                    io.github.jack4b.shield.data.adblock.HttpsCaStatus(
                        generated = true, installedInSystem = true, sitesCount = 24, sha256Short = "16:75:67:D2:6F:B8",
                        detectedBrowserEntries = listOf("com.android.chrome" to "Chrome", "org.mozilla.firefox" to "Firefox"),
                    )
                } else {
                    io.github.jack4b.shield.data.adblock.HttpsCaStatus()
                },
                listStatus = emptyMap(),
                onBack = {},
                actions = io.github.jack4b.shield.feature.adblock.HttpsShieldActions(),
            )
        }
    }

    @Test
    @Config(qualifiers = "+h4600dp")
    fun https_shield_bypassed() = capture("72_https_shield") { httpsScreen(bypassed = true)() }

    @Test
    @Config(qualifiers = "+h4600dp")
    fun https_shield_setup() = capture("73_https_shield_setup") { httpsScreen(bypassed = false)() }

    @Test
    @Config(qualifiers = "+h2000dp")
    fun adblock_dns_fallback() = capture("74_adblock_dns_fallback") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.adblock.AdblockContent(
                state = io.github.jack4b.shield.feature.adblock.AdblockUiState(
                    settings = io.github.jack4b.shield.data.adblock.AdblockSettings(
                        enabled = true, fullFirewall = true, httpsFiltering = true, strictEncryptedDns = true,
                    ),
                    vpn = io.github.jack4b.shield.data.adblock.VpnState(
                        status = io.github.jack4b.shield.data.adblock.VpnStatus.ON, blocked = 1_284, total = 9_731, blockedDomains = 412_380,
                        dnsLink = io.github.jack4b.shield.engine.dns.DnsLink.ENCRYPTED_DOWN, httpsActive = true, fullFirewallActive = true,
                    ),
                ),
                actions = io.github.jack4b.shield.feature.adblock.AdblockActions(),
                onBack = {},
            )
        }
    }

    private fun sampleDiagnostics(): DiagnosticsUiState {
        fun r(state: CheckState, text: String, fix: Fix? = null) = CheckResult(state, text, fix)
        return DiagnosticsUiState(
            results = mapOf(
                CheckId.LINK_ENGINE to r(CheckState.OK, "Testowy link „dopłaty do paczki” rozpoznany, gov.pl przepuszczony. Wypróbuj arkusz.", Fix.TRY_LINK),
                CheckId.LINK_FEEDS to r(CheckState.OK, "127 090 adresów (CERT Polska, OpenPhish). Próbny wpis zablokowany."),
                CheckId.LINK_HANDLER to r(CheckState.OK, "Dostępna w „Otwórz za pomocą”, „Udostępnij” i menu zaznaczenia tekstu."),
                CheckId.LINK_BROWSER to r(CheckState.INFO, "Opcjonalnie: ustaw Tarczę jako domyślną przeglądarkę, a sprawdzi każdy link przed otwarciem — zastępuje URLCheck.", Fix.DEFAULT_BROWSER),
                CheckId.CALL_ROLE to r(CheckState.OK, "Android przekazuje Tarczy każde przychodzące połączenie spoza kontaktów."),
                CheckId.CALL_ENGINE to r(CheckState.OK, "Symulowane połączenie z +48700100200 zostałoby zatrzymane (odrzucone). Twoich blokad: 3."),
                CheckId.CALL_REPUTATION to r(CheckState.INFO, "Opcjonalnie: PhoneBlock (darmowe konto) — tysiące numerów spamu, sprawdzane offline."),
                CheckId.NOTIFICATIONS to r(CheckState.OK, "Zobaczysz zablokowane połączenia, ostrzeżenia o wiadomościach i wykryte aplikacje."),
                CheckId.MESSAGE_ACCESS to r(CheckState.OK, "Tarcza czyta powiadomienia z aplikacji SMS i komunikatorów (tylko na telefonie)."),
                CheckId.MESSAGE_SERVICE to r(CheckState.OK, "Usługa działa i czeka na wiadomości."),
                CheckId.MESSAGE_E2E to r(CheckState.OK, "Odebrane i ocenione: niebezpieczna (14 pkt). Prawdziwy SMS tego typu da ostrzeżenie.", Fix.RUN_MESSAGE_TEST),
                CheckId.BATTERY to r(CheckState.WARN, "Do ustawienia: Bez oszczędzania baterii, Autostart. Telefon zamknął Tarczę 3 razy w ostatnich 7 dniach.", Fix.BATTERY),
                CheckId.SCAN_SIGNATURES to r(CheckState.OK, "2 757 sygnatur złośliwych plików (MalwareBazaar, ThreatFox)."),
                CheckId.SCAN_DETECTION to r(CheckState.OK, "Skaner wykrył niegroźny plik testowy (jak EICAR).", Fix.SAVE_TEST_FILE),
                CheckId.SCAN_NEW_APPS to r(CheckState.OK, "Każda instalacja i aktualizacja jest sprawdzana od razu (offline)."),
                CheckId.ADBLOCK_VPN to r(CheckState.OK, "Działa · dziś zatrzymane 1 284 z 9 731 zapytań."),
                CheckId.ADBLOCK_FILTER to r(CheckState.OK, "412 380 domen na listach, próbna reklama zablokowana."),
                CheckId.ADBLOCK_DOH to r(CheckState.FAIL, "dns.quad9.net nie odpowiada, a włączony jest „Tylko szyfrowany DNS” — strony się nie otworzą.", Fix.OPEN_ADBLOCK),
                CheckId.ADBLOCK_PRIVATE_DNS to r(CheckState.OK, "Prywatny DNS nie omija filtra."),
                CheckId.ADBLOCK_HTTPS to r(CheckState.WARN, "Nie działa w: Firefox — ta przeglądarka nie ufa certyfikatowi Tarczy.", Fix.OPEN_HTTPS),
            ),
        )
    }

    @Composable
    private fun LargeFont(content: @Composable () -> Unit) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f), content = content)
    }

    @Composable
    private fun WithBottomBar(selected: TopLevelDestination, content: @Composable () -> Unit) {
        val backdrop = io.github.jack4b.shield.ui.components.rememberBackdrop()
        CompositionLocalProvider(
            io.github.jack4b.shield.ui.components.LocalBarSpace provides io.github.jack4b.shield.ui.navigation.floatingBarSpace(),
        ) {
            androidx.compose.foundation.layout.Box {
                androidx.compose.foundation.layout.Box(Modifier.backdropSource(backdrop)) { content() }
                io.github.jack4b.shield.ui.navigation.ShieldBottomBar(
                    isSelected = { it == selected },
                    onSelect = {},
                    backdrop = backdrop,
                    modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter),
                )
            }
        }
    }

    private fun managerCallers(): List<io.github.jack4b.shield.feature.calls.Caller> {
        val now = System.currentTimeMillis()
        val engine = io.github.jack4b.shield.engine.call.CallScreeningEngine { n ->
            when (n) {
                "+48222333444" -> io.github.jack4b.shield.engine.call.ReputationVerdict("PhoneBlock", spam = true, votes = 12)
                "+48500600700" -> io.github.jack4b.shield.engine.call.ReputationVerdict("PhoneBlock", spam = false, votes = 2)
                else -> null
            }
        }
        val rules = listOf(
            io.github.jack4b.shield.engine.call.CallRule(1, io.github.jack4b.shield.engine.call.RuleList.BLOCK, io.github.jack4b.shield.engine.call.RuleKind.NUMBER, "+48801234567"),
            io.github.jack4b.shield.engine.call.CallRule(2, io.github.jack4b.shield.engine.call.RuleList.ALLOW, io.github.jack4b.shield.engine.call.RuleKind.NUMBER, "+48600100200"),
        )
        fun c(raw: String?, name: String?, ago: Long, type: io.github.jack4b.shield.data.calls.LogType) =
            io.github.jack4b.shield.data.calls.LoggedCall(raw, name, now - ago * 60_000, type)
        val log = listOf(
            c("222 333 444", null, 12, io.github.jack4b.shield.data.calls.LogType.MISSED), c("222333444", null, 200, io.github.jack4b.shield.data.calls.LogType.MISSED),
            c("+48 600 100 200", null, 45, io.github.jack4b.shield.data.calls.LogType.INCOMING),
            c("+2250712345678", null, 90, io.github.jack4b.shield.data.calls.LogType.REJECTED),
            c("500 600 700", null, 130, io.github.jack4b.shield.data.calls.LogType.INCOMING),
            c("601 222 333", "Mama", 180, io.github.jack4b.shield.data.calls.LogType.OUTGOING), c("601222333", "Mama", 1500, io.github.jack4b.shield.data.calls.LogType.INCOMING), c("601222333", "Mama", 2900, io.github.jack4b.shield.data.calls.LogType.MISSED),
            c("801 234 567", null, 1600, io.github.jack4b.shield.data.calls.LogType.BLOCKED),
            c("708 123 456", null, 1700, io.github.jack4b.shield.data.calls.LogType.MISSED),
            c("12 345 67 89", null, 1800, io.github.jack4b.shield.data.calls.LogType.INCOMING),
            c(null, null, 3000, io.github.jack4b.shield.data.calls.LogType.MISSED),
        )
        return io.github.jack4b.shield.feature.calls.CallManagerLogic.build(
            log, "48", rules, io.github.jack4b.shield.engine.call.CallPolicy(), engine,
            io.github.jack4b.shield.engine.call.NumberReputation { n -> if (n == "+48500600700") io.github.jack4b.shield.engine.call.ReputationVerdict("PhoneBlock", false, 2) else null },
        )
    }

    @Test
    @Config(qualifiers = "+h3400dp")
    fun call_manager() = capture("56_call_manager") {
        val callers = managerCallers()
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.CALLS) {
            io.github.jack4b.shield.feature.calls.CallManagerContent(
                state = io.github.jack4b.shield.feature.calls.CallManagerUiState(permission = true, loaded = true, callers = callers),
                shieldActive = true,
                actions = io.github.jack4b.shield.feature.calls.CallManagerActions(onCheck = { callers.first() }),
                initialInput = "222 333 444",
                initialExpanded = "+48222333444",
            )
            }
        }
    }

    @Test
    fun call_manager_no_permission() = capture("57_call_manager_permission") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.calls.CallManagerContent(
                state = io.github.jack4b.shield.feature.calls.CallManagerUiState(permission = false),
                shieldActive = false,
                actions = io.github.jack4b.shield.feature.calls.CallManagerActions(),
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun security_tools() = capture("58_security_tools") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.tools.SecurityToolsContent(
                onBack = {},
                passwordResult = io.github.jack4b.shield.data.security.PasswordCheckResult(
                    breachCount = 0,
                    strength = io.github.jack4b.shield.engine.security.HibpKAnonymity.PasswordStrength.STRONG,
                    prefixSent = "5BAA6",
                ),
            )
        }
    }

    @Test
    fun tracker_radar() = capture("59_tracker_radar") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.scan.TrackerRadarContent(
                results = listOf(
                    io.github.jack4b.shield.data.privacy.CachedTrackerResult(
                        packageName = "com.example.shop",
                        label = "Sklep Promocje",
                        lastUpdateTime = 1L,
                        trackerIds = listOf("appsflyer", "adjust", "meta_analytics", "google_admob", "bytedance_pangle", "braze"),
                        grade = io.github.jack4b.shield.engine.privacy.PrivacyGrade.E,
                        dexCount = 3,
                    ),
                    io.github.jack4b.shield.data.privacy.CachedTrackerResult(
                        packageName = "org.foss.notes",
                        label = "Notatki FOSS",
                        lastUpdateTime = 1L,
                        trackerIds = emptyList(),
                        grade = io.github.jack4b.shield.engine.privacy.PrivacyGrade.A,
                        dexCount = 1,
                    ),
                ),
                progress = io.github.jack4b.shield.data.privacy.TrackerScanProgress(),
                onRescan = {},
                onOpenApp = {},
                onBack = {},
            )
        }
    }

    @Test
    fun exif_strip() = capture("60_exif_strip") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.privacy.ExifStripContent(
                photos = listOf(
                    io.github.jack4b.shield.feature.privacy.CleanedPhoto(
                        uri = android.net.Uri.parse("content://example/clean.jpg"),
                        mimeType = "image/jpeg",
                        summary = io.github.jack4b.shield.engine.privacy.MetadataSummary(
                            format = io.github.jack4b.shield.engine.privacy.ImageFormat.JPEG,
                            hasGps = true,
                            gpsCoordinates = "52.22970, 21.01220",
                            cameraMake = "Google",
                            cameraModel = "Pixel 9",
                            dateTime = "2026:12:05 12:00:00",
                            removedSections = listOf("EXIF", "GPS", "XMP"),
                            bytesRemoved = 42_000,
                        ),
                    ),
                ),
                error = null,
                onShare = {},
                onClose = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun anti_trojan_audit() = capture("61_anti_trojan_audit") {
        val risk = io.github.jack4b.shield.engine.scan.ApkRisk.analyze(
            permissions = listOf("android.permission.SYSTEM_ALERT_WINDOW", "android.permission.RECEIVE_SMS"),
            componentPermissions = listOf("android.permission.BIND_ACCESSIBILITY_SERVICE"),
        )
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.scan.PermissionAuditContent(
                audits = listOf(
                    io.github.jack4b.shield.data.scan.AppAudit(
                        packageName = "com.anydesk.anydeskandroid",
                        label = "AnyDesk",
                        risk = io.github.jack4b.shield.engine.scan.ApkRisk.analyze(listOf("android.permission.SYSTEM_ALERT_WINDOW"), emptyList()),
                        active = emptySet(),
                        sideloaded = false,
                        overlayGranted = true,
                        hasLauncherIcon = true,
                        remoteTool = io.github.jack4b.shield.engine.security.RemoteAccessCatalog.match("com.anydesk.anydeskandroid"),
                    ),
                    io.github.jack4b.shield.data.scan.AppAudit(
                        packageName = "com.hidden.banker",
                        label = "System Update",
                        risk = risk,
                        active = setOf(io.github.jack4b.shield.engine.scan.ApkCapability.ACCESSIBILITY),
                        sideloaded = true,
                        overlayGranted = true,
                        hasLauncherIcon = false,
                    ),
                ),
                userCaCerts = listOf(
                    io.github.jack4b.shield.engine.security.UserCaCertificate("user:1", "CN=Custom MITM Proxy", "CN=Custom MITM Proxy", "AA:BB:CC:DD"),
                ),
                actions = io.github.jack4b.shield.feature.scan.AuditActions(),
                onBack = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1600dp")
    fun panic_mode() = capture("62_panic_mode") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.security.PanicContent(
                lockdownActive = false,
                summary = io.github.jack4b.shield.feature.security.PanicScanSummary(
                    loading = false,
                    remoteTools = listOf("AnyDesk"),
                    accessibilityApps = 1,
                    hiddenApps = 0,
                    userCaCount = 0,
                ),
                onBack = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1800dp")
    fun device_hardening() = capture("63_device_hardening") {
        val report = io.github.jack4b.shield.engine.security.DeviceHardening.evaluate(
            io.github.jack4b.shield.engine.security.DeviceHardeningInput(
                screenLockEnabled = true,
                adbEnabled = true,
                developerOptionsEnabled = true,
                workProfileCount = 1,
                remoteAccessApps = listOf("AnyDesk"),
            ),
        )
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.security.HardeningContent(
                report = report,
                onBack = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun home_easy() = capture("64_home_easy") {
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.HOME) {
                HomeContent(
                    HomeUiState(
                        uiMode = io.github.jack4b.shield.data.settings.UiExperienceMode.EASY,
                        callRoleHeld = true,
                        blockedToday = 3,
                        adblockOn = true,
                        adblockBlockedToday = 1_284,
                    ),
                    {},
                    {},
                    animate = false,
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun settings_easy() = capture("65_settings_easy") {
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.SETTINGS) {
                io.github.jack4b.shield.feature.settings.ProtectionContent(protectionUi(easy = true), io.github.jack4b.shield.feature.settings.ProtectionActions())
            }
        }
    }

    @Test
    @Config(qualifiers = "+h1800dp")
    fun help_easy() = capture("66_help_easy") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.help.HelpContent(
                uiMode = io.github.jack4b.shield.data.settings.UiExperienceMode.EASY,
                onToggleMode = {},
                onRestartOnboarding = {},
                onBack = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun onboarding_easy_ready() = capture("67_onboarding_easy_ready") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.onboarding.OnboardingContent(
                io.github.jack4b.shield.feature.onboarding.OnboardingState(
                    step = 2,
                    mode = io.github.jack4b.shield.data.settings.UiExperienceMode.EASY,
                    callRole = true,
                    adblock = true,
                ),
                io.github.jack4b.shield.feature.onboarding.OnboardingActions(),
            )
        }
    }

    @Test
    @Config(qualifiers = "+h2000dp")
    fun settings_appearance_custom() = capture("68_appearance_custom") {
        ShieldTheme(
            themeMode = ThemeMode.DARK,
            palette = io.github.jack4b.shield.data.settings.ThemePalette.CUSTOM,
            customAccentColor = 0xFFEC4899.toInt(),
            amoledBlack = true,
        ) {
            SettingsContent(
                section = io.github.jack4b.shield.feature.settings.SettingsSection.APPEARANCE,
                state = SettingsUiState(
                    settings = AppSettings(
                        themeMode = ThemeMode.DARK,
                        themePalette = io.github.jack4b.shield.data.settings.ThemePalette.CUSTOM,
                        customAccentColor = 0xFFEC4899.toInt(),
                        amoledBlack = true,
                        hideRecents = true,
                        appLockEnabled = true,
                    ),
                ),
                onOpenService = {},
                onThemeMode = {},
                onDynamicColor = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun quick_fix_30s() = capture("69_quick_fix") {
        val now = System.currentTimeMillis()
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                io.github.jack4b.shield.feature.network.QuickTroubleshooterContent(
                    log = listOf(
                        io.github.jack4b.shield.data.adblock.QueryLogEntry(now - 4_000, "consumer.huawei.com", true, "HaGeZi", "Chrome", "com.android.chrome"),
                        io.github.jack4b.shield.data.adblock.QueryLogEntry(now - 9_000, "metrics.huawei.com", true, "OEM Telemetry", "Chrome", "com.android.chrome"),
                        io.github.jack4b.shield.data.adblock.QueryLogEntry(now - 11_000, "metrics.huawei.com", true, "OEM Telemetry", "Chrome", "com.android.chrome"),
                        io.github.jack4b.shield.data.adblock.QueryLogEntry(now - 15_000, "logservice.hicloud.com", true, "EasyPrivacy", "AppGallery", "com.huawei.appmarket"),
                    ),
                    userAllowed = emptySet(),
                    onAllowDomain = {},
                    onAllowInApp = { _, _ -> },
                    onStartBankingMode = {},
                    onPause5m = {},
                    nowMs = now,
                )
            }
        }
    }

    @Test
    fun app_lock_overlay() = capture("70_app_lock") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.AppLockOverlay(onUnlock = {})
        }
    }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun hero_color_studio() = capture("71_hero_style") {
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                io.github.jack4b.shield.feature.home.HeroAppearanceContent(
                    heroTitleColor = 0xFFF8FAFC.toInt(),
                    heroRingColor = 0xFF10B981.toInt(),
                    onTitleColor = {},
                    onRingColor = {},
                    onResetAll = {},
                )
            }
        }
    }

    private fun blocker(vararg allowed: String = arrayOf("pagead2.googlesyndication.com")) = io.github.jack4b.shield.feature.adblock.AdblockUiState(
        settings = io.github.jack4b.shield.data.adblock.AdblockSettings(
            enabled = true, logEnabled = true, userAllowed = allowed.toSet(), userBlocked = setOf("tiktok.com"),
            appAllowed = mapOf("com.twitter.android" to setOf("twimg.com")),
        ),
        vpn = io.github.jack4b.shield.data.adblock.VpnState(status = io.github.jack4b.shield.data.adblock.VpnStatus.ON, blocked = 1_284, total = 9_731, blockedDomains = 412_380),
        recentBlocks = listOf(
            io.github.jack4b.shield.data.adblock.QueryLogEntry(NOW - 4_000, "consumer.huawei.com", true, "HaGeZi", "Chrome", "com.android.chrome"),
            io.github.jack4b.shield.data.adblock.QueryLogEntry(NOW - 9_000, "metrics.huawei.com", true, "OEM Telemetry", "Chrome", "com.android.chrome"),
        ),
    )

    @Test
    @Config(qualifiers = "+h1500dp")
    fun blocker_domains() = capture("75_blocker_domains") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.adblock.AdblockDomainsContent(
                ui = io.github.jack4b.shield.feature.adblock.DomainsUi(
                    settings = blocker("pagead2.googlesyndication.com", "statystyki-sklepu-internetowego.example.com").settings,
                    input = "gemius.pl",
                    query = io.github.jack4b.shield.feature.adblock.DomainQuery.Result(
                        io.github.jack4b.shield.data.adblock.BlockExplanation(
                            "gemius.pl",
                            listOf(io.github.jack4b.shield.data.adblock.BlockSource.List(io.github.jack4b.shield.data.adblock.FilterCatalog.builtin.first(), "gemius.pl")),
                        ),
                    ),
                    hitsToday = mapOf("pagead2.googlesyndication.com" to 34, "tiktok.com" to 7),
                    appLabels = mapOf("com.twitter.android" to "X"),
                    tab = 1,
                ),
                actions = io.github.jack4b.shield.feature.adblock.DomainsActions(),
                onBack = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h2000dp")
    fun blocker_protection() = capture("76_blocker_protection") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.adblock.NetworkProtectionContent(blocker(), io.github.jack4b.shield.feature.adblock.AdblockActions(), onBack = {})
        }
    }

    @Test
    @Config(qualifiers = "+h2200dp")
    fun blocker_dns() = capture("77_blocker_dns") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.adblock.DnsServerContent(
                blocker(),
                io.github.jack4b.shield.feature.adblock.DnsProbe(mapOf(io.github.jack4b.shield.data.adblock.DnsUpstream.QUAD9 to 24L, io.github.jack4b.shield.data.adblock.DnsUpstream.CLOUDFLARE to 18L, io.github.jack4b.shield.data.adblock.DnsUpstream.GOOGLE to null)),
                io.github.jack4b.shield.feature.adblock.AdblockActions(), onProbe = {}, onBack = {}, advancedOpen = true,
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1200dp")
    fun blocker_background() = capture("78_blocker_background") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.adblock.AdblockBackgroundContent(blocker(), io.github.jack4b.shield.feature.adblock.AdblockActions(), onBack = {})
        }
    }

    @Test
    fun banking_apps() = capture("79_banking_apps") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.network.BankingAppsContent(
                sampleNetwork().copy(apps = listOf(io.github.jack4b.shield.feature.adblock.AppEntry("pl.mbank", "mBank", false, null), io.github.jack4b.shield.feature.adblock.AppEntry("pl.pkobp.iko", "IKO", false, null))),
                io.github.jack4b.shield.feature.network.NetworkActions(), onBack = {},
            )
        }
    }

    @Test
    fun troubleshoot_question() = capture("80_troubleshoot") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.troubleshoot.TroubleshootContent(blocker(), null, io.github.jack4b.shield.feature.troubleshoot.TroubleshootActions(), onBack = {})
        }
    }

    @Test
    @Config(qualifiers = "+h1800dp")
    fun troubleshoot_app() = capture("81_troubleshoot_app") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.troubleshoot.TroubleshootContent(blocker(), io.github.jack4b.shield.feature.troubleshoot.Problem.APP, io.github.jack4b.shield.feature.troubleshoot.TroubleshootActions(), onBack = {}, nowMs = NOW)
        }
    }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun troubleshoot_ads() = capture("82_troubleshoot_ads") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.troubleshoot.TroubleshootContent(blocker(), io.github.jack4b.shield.feature.troubleshoot.Problem.ADS, io.github.jack4b.shield.feature.troubleshoot.TroubleshootActions(), onBack = {}, nowMs = NOW)
        }
    }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun privacy_report() = capture("83_privacy_report") {
        val data = sampleNetwork()
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.network.PrivacyReportContent(data.state, data.week, installed = null, actions = io.github.jack4b.shield.feature.network.ReportActions(), onBack = {})
        }
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun settings_search_empty() = capture("84_search") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.settings.SettingsSearchContent("", easy = false, values = emptyMap(), actions = io.github.jack4b.shield.feature.settings.SearchActions(), onBack = {})
        }
    }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun settings_search_results() = capture("85_search_results") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.settings.SettingsSearchContent(
                "bank", easy = false, values = io.github.jack4b.shield.feature.settings.SettingToggle.entries.associateWith { true }, actions = io.github.jack4b.shield.feature.settings.SearchActions(), onBack = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+h1500dp")
    fun scam_guide() = capture("86_scam_guide") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.security.ScamGuideContent(null, io.github.jack4b.shield.engine.security.HelplineRegion.PL, io.github.jack4b.shield.feature.security.ScamGuideActions(), onBack = {}, family = mum)
        }
    }

    @Test
    @Config(qualifiers = "+h2000dp")
    fun scam_guide_steps() = capture("87_scam_guide_id") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.security.ScamGuideContent(io.github.jack4b.shield.feature.security.ScamCase.ID, io.github.jack4b.shield.engine.security.HelplineRegion.PL, io.github.jack4b.shield.feature.security.ScamGuideActions(), onBack = {})
        }
    }

    @Test
    @Config(qualifiers = "+h2000dp")
    fun scam_guide_uk() = capture("88_scam_guide_uk") {
        ShieldTheme(ThemeMode.LIGHT) {
            io.github.jack4b.shield.feature.security.ScamGuideContent(io.github.jack4b.shield.feature.security.ScamCase.MONEY, io.github.jack4b.shield.engine.security.HelplineRegion.UK, io.github.jack4b.shield.feature.security.ScamGuideActions(), onBack = {})
        }
    }

    @Test
    fun report_scam() = capture("89_report_scam") {
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                io.github.jack4b.shield.feature.security.ReportScamContent(
                    io.github.jack4b.shield.feature.security.ScamReport("Doplac 1,20 zl do paczki: https://inpost-doplata.top/x", null, sms = true),
                    io.github.jack4b.shield.engine.security.HelplineRegion.PL, onOpenGuide = {}, inline = true,
                )
                io.github.jack4b.shield.feature.security.ReportScamContent(
                    io.github.jack4b.shield.feature.security.ScamReport(null, "https://inpost-doplata.top/x", sms = false),
                    io.github.jack4b.shield.engine.security.HelplineRegion.UK, inline = true,
                )
            }
        }
    }

    @Test
    fun settings_privacy() = capture("90_settings_privacy") {
        ShieldTheme(ThemeMode.DARK) {
            SettingsContent(state = SettingsUiState(), section = io.github.jack4b.shield.feature.settings.SettingsSection.PRIVACY)
        }
    }

    @Test
    fun settings_mode() = capture("91_settings_mode") {
        ShieldTheme(ThemeMode.DARK) {
            SettingsContent(state = SettingsUiState(), section = io.github.jack4b.shield.feature.settings.SettingsSection.MODE)
        }
    }

    // ---------- WireGuard ----------

    private val wgServers = listOf(
        io.github.jack4b.shield.data.wireguard.WgServer("a", "Mullvad Warszawa", "waw-wg-101.relays.mullvad.net:51820", everything = true),
        io.github.jack4b.shield.data.wireguard.WgServer("b", "Dom", "203.0.113.20:51820", everything = false),
    )

    private fun wgVpn(link: io.github.jack4b.shield.data.adblock.WgLink) = blocker().vpn.copy(
        wireGuard = io.github.jack4b.shield.data.adblock.WgStatus("Mullvad Warszawa", link, received = 1_288_490_188, sent = 96_468_992),
    )

    @Composable
    private fun WireGuard(wg: io.github.jack4b.shield.data.wireguard.WireGuardSettings, vpn: io.github.jack4b.shield.data.adblock.VpnState, error: io.github.jack4b.shield.feature.wireguard.WgAddError? = null) =
        io.github.jack4b.shield.feature.wireguard.WireGuardContent(
            wg, vpn, io.github.jack4b.shield.feature.wireguard.WireGuardActions(), httpsFiltering = true, error = error, lanSupported = true,
        )

    @Test
    @Config(qualifiers = "+h1200dp")
    fun wireguard_empty() = capture("100_wireguard_empty") {
        ShieldTheme(ThemeMode.DARK) {
            WireGuard(
                io.github.jack4b.shield.data.wireguard.WireGuardSettings(), blocker().vpn,
                io.github.jack4b.shield.feature.wireguard.WgAddError(R.string.wg_err_endpoint, "serwer.example.com"),
            )
        }
    }

    @Test
    @Config(qualifiers = "+h2200dp")
    fun wireguard_on() = capture("101_wireguard_on") {
        ShieldTheme(ThemeMode.DARK) {
            WireGuard(io.github.jack4b.shield.data.wireguard.WireGuardSettings(true, "a", wgServers), wgVpn(io.github.jack4b.shield.data.adblock.WgLink.CONNECTED))
        }
    }

    /** Górny kafelek w pozostałych stanach: serwer milczy, bloker wyłączony, serwer wyłączony, nic nie wybrano. */
    @Test
    @Config(qualifiers = "+h2400dp")
    fun wireguard_states() = capture("102_wireguard_states") {
        val on = io.github.jack4b.shield.data.wireguard.WireGuardSettings(true, "a", wgServers)
        ShieldTheme(ThemeMode.LIGHT) {
            Column {
                listOf(
                    on to wgVpn(io.github.jack4b.shield.data.adblock.WgLink.NO_ANSWER),
                    on.copy(activeId = "b") to blocker().vpn.copy(
                        wireGuard = io.github.jack4b.shield.data.adblock.WgStatus("Dom", io.github.jack4b.shield.data.adblock.WgLink.NO_ANSWER, everything = false, dns = false),
                    ),
                    on to io.github.jack4b.shield.data.adblock.VpnState(),
                    on.copy(enabled = false, activeId = "b") to blocker().vpn,
                    on.copy(enabled = false, activeId = null) to blocker().vpn,
                ).forEach { (wg, vpn) -> androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { WireGuard(wg, vpn) } }
            }
        }
    }

    @Test
    fun wireguard_paste() = capture("103_wireguard_paste") {
        ShieldTheme(ThemeMode.DARK) { Sheet { io.github.jack4b.shield.feature.wireguard.PasteDialog(inline = true, onDismiss = {}) { _, _ -> } } }
    }

    @Test
    @Config(qualifiers = "+h2200dp")
    fun wireguard_blocker() = capture("104_wireguard_blocker") {
        val st = blocker().let { it.copy(vpn = wgVpn(io.github.jack4b.shield.data.adblock.WgLink.NO_ANSWER), settings = it.settings.copy(httpsFiltering = true, fullFirewall = true)) }
        ShieldTheme(ThemeMode.DARK) { io.github.jack4b.shield.feature.adblock.AdblockContent(st, io.github.jack4b.shield.feature.adblock.AdblockActions(), onBack = {}) }
    }

    @Test
    @Config(qualifiers = "+h1400dp")
    fun wireguard_trouble() = capture("105_wireguard_trouble") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.troubleshoot.TroubleshootContent(
                blocker().copy(vpn = wgVpn(io.github.jack4b.shield.data.adblock.WgLink.NO_ANSWER)),
                io.github.jack4b.shield.feature.troubleshoot.Problem.NO_INTERNET, io.github.jack4b.shield.feature.troubleshoot.TroubleshootActions(), onBack = {}, nowMs = NOW,
            )
        }
    }

    @Test
    fun wireguard_home() = capture("106_wireguard_home") {
        val state = HomeUiState(callRoleHeld = true, messageAccessGranted = true, feedEntries = 1, signatures = 2_757, adblockOn = true, serverDown = true, wireGuard = wgHome(io.github.jack4b.shield.feature.wireguard.WgQuick.DOWN))
        ShieldTheme(ThemeMode.DARK) {
            HomeContent(state, {}, {}, animate = false, stats = io.github.jack4b.shield.feature.home.HomeStats(today = io.github.jack4b.shield.feature.home.StatSet(1_284, 0, 1, 3)))
        }
    }

    private fun wgHome(quick: io.github.jack4b.shield.feature.wireguard.WgQuick) =
        io.github.jack4b.shield.feature.home.WgHome(io.github.jack4b.shield.data.wireguard.WireGuardSettings(true, "a", wgServers), quick)

    /** Start z połączonym serwerem. */
    @Test
    fun wireguard_home_on() = capture("107_wireguard_home_on") {
        val state = HomeUiState(callRoleHeld = true, messageAccessGranted = true, feedEntries = 1, signatures = 2_757, adblockOn = true, wireGuard = wgHome(io.github.jack4b.shield.feature.wireguard.WgQuick.ON))
        ShieldTheme(ThemeMode.DARK) {
            HomeContent(state, {}, {}, animate = false, stats = io.github.jack4b.shield.feature.home.HomeStats(today = io.github.jack4b.shield.feature.home.StatSet(1_284, 0, 1, 3)))
        }
    }

    /** Wiersz WireGuarda na Starcie w każdym stanie i jego rozwijana lista. */
    @Test
    @Config(qualifiers = "+h1200dp")
    fun wireguard_quick() = capture("108_wireguard_quick") {
        ShieldTheme(ThemeMode.LIGHT) {
            Sheet {
                io.github.jack4b.shield.feature.wireguard.WgQuick.entries.forEach { q ->
                    val wg = wgHome(q).let { if (q == io.github.jack4b.shield.feature.wireguard.WgQuick.NO_SERVER) it.copy(settings = it.settings.copy(activeId = null)) else it }
                    io.github.jack4b.shield.feature.home.WireGuardRow(wg, {}, {}, {})
                }
                Column { io.github.jack4b.shield.feature.home.WireGuardMenuItems(wgHome(io.github.jack4b.shield.feature.wireguard.WgQuick.ON), {}, {}) }
            }
        }
    }

    private fun transferUi(done: Boolean): io.github.jack4b.shield.feature.setup.TransferUi {
        val lists = listOf("majkiit_ads", "hagezi_light", "easylist").mapNotNull(io.github.jack4b.shield.data.adblock.FilterCatalog::byId)
            .map { io.github.jack4b.shield.data.refresh.DownloadItem.Blocklist(it) }
        val feeds = listOf(io.github.jack4b.shield.data.feeds.FeedSource.CERT_POLSKA, io.github.jack4b.shield.data.feeds.FeedSource.HAGEZI)
            .map { io.github.jack4b.shield.data.refresh.DownloadItem.Feed(it) }
        val plan = io.github.jack4b.shield.data.refresh.DownloadPlan(
            items = if (done) emptyList() else feeds + lists,
            missingKeys = if (done) emptyList() else listOf(ExternalService.URLHAUS, ExternalService.PHONEBLOCK),
        )
        val maker = io.github.jack4b.shield.feature.setup.PhoneMaker.XIAOMI
        val keep = keepState(done)
        return io.github.jack4b.shield.feature.setup.TransferUi(
            setup = io.github.jack4b.shield.feature.setup.PhoneSetup(
                items = io.github.jack4b.shield.feature.setup.TransferSteps.of(
                    AppSettings(callGuard = true, callPolicy = io.github.jack4b.shield.engine.call.CallPolicy(contactsOnly = true)),
                    io.github.jack4b.shield.data.adblock.AdblockSettings(enabled = true, fullFirewall = true, httpsFiltering = true),
                    plan.missingKeys,
                    io.github.jack4b.shield.feature.setup.PhoneState(
                        notifications = true, callRole = true, contacts = true, messageAccess = done, blockerRunning = done, httpsCertificate = done,
                        usageAccess = done, keep = keep,
                    ),
                ),
                plan = plan,
                keep = keep,
            ),
            progress = if (done) io.github.jack4b.shield.data.refresh.DownloadProgress() else {
                io.github.jack4b.shield.data.refresh.DownloadProgress(running = true, done = 2, total = 5, current = setOf("HaGeZi TIF mini", "EasyList"))
            },
            maker = maker,
            restored = !done,
            easy = true,
            shizuku = if (done) io.github.jack4b.shield.data.shizuku.ShizukuStatus.NotInstalled else io.github.jack4b.shield.data.shizuku.ShizukuStatus.Ready(2000, false),
        )
    }

    private fun keepState(done: Boolean): io.github.jack4b.shield.feature.setup.KeepState {
        fun item(s: io.github.jack4b.shield.data.shizuku.SelfSetting, ok: Boolean?) = io.github.jack4b.shield.feature.setup.KeepItem(s, if (done) true else ok)
        return io.github.jack4b.shield.feature.setup.KeepState(
            items = listOf(
                item(io.github.jack4b.shield.data.shizuku.SelfSetting.BATTERY, false),
                item(io.github.jack4b.shield.data.shizuku.SelfSetting.BACKGROUND, true),
                item(io.github.jack4b.shield.data.shizuku.SelfSetting.UNUSED, false),
                item(io.github.jack4b.shield.data.shizuku.SelfSetting.AUTOSTART, null),
                item(io.github.jack4b.shield.data.shizuku.SelfSetting.POPUPS, false),
            ),
            kills = if (done) io.github.jack4b.shield.feature.setup.KillHistory() else io.github.jack4b.shield.feature.setup.KillHistory(3, 1_798_354_800_000),
            maker = io.github.jack4b.shield.feature.setup.PhoneMaker.XIAOMI,
        )
    }

    /** Test ustawień Xiaomi: czego brakuje, ile razy telefon zamknął Tarczę i naprawa przez Shizuku. */
    @Test
    @Config(qualifiers = "+h1700dp")
    fun keep_alive() = capture("113_keep_alive") {
        ShieldTheme(ThemeMode.DARK) {
            io.github.jack4b.shield.feature.setup.KeepAliveContent(keepState(false), io.github.jack4b.shield.data.shizuku.ShizukuStatus.Ready(2000, false), false, {}, {}, io.github.jack4b.shield.feature.setup.ShizukuCardActions())
        }
    }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun keep_alive_ok() = capture("114_keep_alive_ok") {
        ShieldTheme(ThemeMode.LIGHT) {
            io.github.jack4b.shield.feature.setup.KeepAliveContent(keepState(true), io.github.jack4b.shield.data.shizuku.ShizukuStatus.NotInstalled, false, {}, {}, io.github.jack4b.shield.feature.setup.ShizukuCardActions())
        }
    }

    /** Karta Shizuku w pozostałych stanach, instrukcja dla Xiaomi i lista zmian z okna potwierdzenia. */
    @Test
    @Config(qualifiers = "+h2400dp")
    fun shizuku_card() = capture("115_shizuku_card") {
        val x = io.github.jack4b.shield.feature.setup.PhoneMaker.XIAOMI
        val a = io.github.jack4b.shield.feature.setup.ShizukuCardActions()
        val all = io.github.jack4b.shield.data.shizuku.SelfSetting.entries.toList()
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                io.github.jack4b.shield.feature.setup.ShizukuCard(io.github.jack4b.shield.data.shizuku.ShizukuStatus.NotRunning, all, x, false, a, showGuide = true)
                io.github.jack4b.shield.feature.setup.ShizukuCard(io.github.jack4b.shield.data.shizuku.ShizukuStatus.NeedsPermission, all, x, false, a)
                io.github.jack4b.shield.feature.setup.ShizukuCard(io.github.jack4b.shield.data.shizuku.ShizukuStatus.Ready(0, true), all, x, true, a)
                io.github.jack4b.shield.feature.setup.ShizukuCard(io.github.jack4b.shield.data.shizuku.ShizukuStatus.Ready(0, true), emptyList(), x, false, a)
                io.github.jack4b.shield.feature.setup.ShizukuPlan(all)
            }
        }
    }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun advanced() = capture("116_advanced") {
        ShieldTheme(ThemeMode.DARK) { io.github.jack4b.shield.feature.settings.AdvancedContent(keys = 3, {}, {}) }
    }

    @Test
    fun auto_update() = capture("117_auto_update") {
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                io.github.jack4b.shield.feature.settings.AutoUpdateCard(on = false, silent = false, {}, {})
                io.github.jack4b.shield.feature.settings.AutoUpdateCard(on = true, silent = false, {}, {})
                io.github.jack4b.shield.feature.settings.AutoUpdateCard(on = true, silent = true, {}, {})
            }
        }
    }

    /** Po wczytaniu kopii na nowym Xiaomi: pobieranie w toku, większość zgód przed nami. */
    @Test
    @Config(qualifiers = "+h2200dp")
    fun transfer() = capture("109_transfer") {
        ShieldTheme(ThemeMode.DARK) { io.github.jack4b.shield.feature.setup.TransferContent(transferUi(false), {}, io.github.jack4b.shield.feature.setup.TransferActions()) }
    }

    @Test
    @Config(qualifiers = "+h2200dp")
    fun transfer_done() = capture("110_transfer_done") {
        ShieldTheme(ThemeMode.LIGHT) { io.github.jack4b.shield.feature.setup.TransferContent(transferUi(true), {}, io.github.jack4b.shield.feature.setup.TransferActions()) }
    }

    /** Karta „Pobierz wszystko”: brakujące pozycje, propozycja na pustym telefonie, błąd i pobieranie. */
    @Test
    @Config(qualifiers = "+h1300dp")
    fun download_card() = capture("111_download_card") {
        val plan = transferUi(false).setup.plan
        val idle = io.github.jack4b.shield.data.refresh.DownloadProgress()
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                io.github.jack4b.shield.feature.setup.DownloadCard(plan, idle, {})
                io.github.jack4b.shield.feature.setup.DownloadCard(plan.copy(items = plan.items.take(2), recommended = setOf(io.github.jack4b.shield.data.feeds.FeedSource.CERT_POLSKA)), idle, {})
                io.github.jack4b.shield.feature.setup.DownloadCard(plan, idle.copy(failed = listOf(io.github.jack4b.shield.data.refresh.DownloadFailure("CERT Polska", "HTTP 503"))), {})
            }
        }
    }

    /** Start po wczytaniu kopii, zanim telefon jest gotowy. */
    @Test
    fun transfer_home() = capture("112_transfer_home") {
        val state = HomeUiState(transfer = io.github.jack4b.shield.data.refresh.DownloadProgress(running = true, done = 5, total = 12))
        ShieldTheme(ThemeMode.DARK) { HomeContent(state, {}, {}, animate = false) }
    }

    private val NOW = System.currentTimeMillis()

    /** Imitacja arkusza "Otwórz za pomocą" nad inną aplikacją. */
    @Composable
    private fun Sheet(content: @Composable () -> Unit) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxSize()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.cardGap),
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(Spacing.screen),
            ) { content() }
        }
    }
}

/** Wąski ekran (powiększony rozmiar wyświetlania, np. Realme) — te same ekrany. */
@Config(application = Application::class, qualifiers = "pl-rPL-w360dp-h891dp-xxhdpi")
class NarrowScreenshotTest : ScreenshotTest() {
    override val variant = "narrow_"
}

/** Wąski ekran + czcionka 130%. */
@Config(application = Application::class, qualifiers = "pl-rPL-w360dp-h891dp-xxhdpi")
class NarrowLargeFontScreenshotTest : ScreenshotTest() {
    override val variant = "narrow_large_"
    override val fontScale = 1.3f
}

/** Angielski (domyślne zasoby), wąski ekran + czcionka 130% — najtrudniejszy przypadek dla drugiego języka. */
@Config(application = Application::class, qualifiers = "en-rUS-w360dp-h891dp-xxhdpi")
class EnglishScreenshotTest : ScreenshotTest() {
    override val variant = "en_narrow_large_"
    override val fontScale = 1.3f
}
