package io.github.jack4b.shield

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.ui.navigation.HistoryRoute
import io.github.jack4b.shield.ui.navigation.NetworkRoute
import io.github.jack4b.shield.ui.navigation.AdblockRoute
import io.github.jack4b.shield.ui.navigation.ScanRoute
import io.github.jack4b.shield.ui.navigation.ServiceRoute
import io.github.jack4b.shield.ui.navigation.SettingsRoute
import io.github.jack4b.shield.ui.navigation.ShieldNavHost
import io.github.jack4b.shield.ui.theme.ShieldTheme

class MainActivity : ComponentActivity() {

    private var pendingRoute by mutableStateOf<Any?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        resumeAdblockIfNeeded()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        AppShortcuts.publish(this)
        val settingsFlow = appContainer.settingsRepository.settings

        setContent {
            val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
            // null = ustawienia jeszcze się wczytują (bez mignięcia kreatora u obecnych użytkowników).
            val onboarded by remember { settingsFlow.map { it.onboardingDone } }.collectAsStateWithLifecycle(initialValue = null)
            val scope = rememberCoroutineScope()
            val restoreRequest = remember { mutableStateOf(false) }
            LaunchedEffect(onboarded) { if (onboarded == false) markOnboardedIfAlreadySetUp() }
            ShieldTheme(
                themeMode = settings.themeMode,
                palette = settings.themePalette,
                dynamicColor = settings.dynamicColor,
                customAccentColor = settings.customAccentColor,
                amoledBlack = settings.amoledBlack,
            ) {
                when (onboarded) {
                    null -> androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background),
                    )
                    false -> {
                        io.github.jack4b.shield.feature.onboarding.OnboardingScreen(
                            onDone = { mode, openTest, openHelp ->
                                scope.launch {
                                    appContainer.settingsRepository.setUiMode(mode)
                                    appContainer.settingsRepository.setOnboardingDone(true)
                                }
                                if (openTest) pendingRoute = io.github.jack4b.shield.ui.navigation.DiagnosticsRoute
                                else if (openHelp) pendingRoute = io.github.jack4b.shield.ui.navigation.HelpRoute
                            },
                            onRestore = { restoreRequest.value = true },
                        )
                        if (restoreRequest.value) {
                            // Przywrócenie kopii od razu z kreatora — w Ustawieniach (sekcja Kopia zapasowa).
                            LaunchedEffect(Unit) {
                                appContainer.settingsRepository.setUiMode(io.github.jack4b.shield.data.settings.UiExperienceMode.EXPERT)
                                appContainer.settingsRepository.setOnboardingDone(true)
                                pendingRoute = io.github.jack4b.shield.ui.navigation.SettingsSectionRoute("BACKUP")
                                restoreRequest.value = false
                            }
                        }
                    }
                    true -> ShieldNavHost(
                        pendingRoute = pendingRoute,
                        onPendingRouteHandled = { pendingRoute = null },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeAdblockIfNeeded()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent?.getStringExtra(EXTRA_OPEN_SERVICE)?.let { pendingRoute = ServiceRoute(it) }
        if (intent?.getBooleanExtra(EXTRA_OPEN_HISTORY, false) == true) pendingRoute = HistoryRoute
        if (intent?.getBooleanExtra(EXTRA_OPEN_SERVICES, false) == true) pendingRoute = io.github.jack4b.shield.ui.navigation.SettingsSectionRoute("SERVICES")
        if (intent?.getBooleanExtra(EXTRA_OPEN_SCANNER, false) == true) pendingRoute = ScanRoute
        if (intent?.getBooleanExtra(EXTRA_OPEN_ADBLOCK, false) == true) pendingRoute = AdblockRoute
        if (intent?.getBooleanExtra(EXTRA_OPEN_HOME, false) == true) pendingRoute = io.github.jack4b.shield.ui.navigation.HomeRoute
        if (intent?.getBooleanExtra(EXTRA_OPEN_ADBLOCK_LOG, false) == true) pendingRoute = NetworkRoute(3)
        if (intent?.getBooleanExtra(EXTRA_OPEN_CALLS, false) == true) {
            pendingRoute = io.github.jack4b.shield.ui.navigation.CallManagerRoute(
                focusInput = intent.getBooleanExtra(EXTRA_FOCUS_NUMBER, false),
                number = intent.getStringExtra(EXTRA_CALL_NUMBER),
            )
        }
        if (intent?.getBooleanExtra(EXTRA_OPEN_QR, false) == true) pendingRoute = io.github.jack4b.shield.ui.navigation.QrRoute
        if (intent?.getBooleanExtra(EXTRA_OPEN_AUDIT, false) == true) pendingRoute = io.github.jack4b.shield.ui.navigation.PermissionAuditRoute
        if (intent?.getBooleanExtra(EXTRA_OPEN_TOOLS, false) == true) pendingRoute = io.github.jack4b.shield.ui.navigation.SecurityToolsRoute
        // Przycisk „Subskrybuj” na stronie z listami filtrów (abp:/ubo:subscribe?location=…&title=…) → lista dodawana od razu (z „Cofnij”).
        intent?.data?.takeIf { it.scheme.equals("abp", ignoreCase = true) || it.scheme.equals("ubo", ignoreCase = true) }?.toString()
            ?.takeIf { io.github.jack4b.shield.engine.dns.ListSubscription.parse(it) != null }
            ?.let { pendingRoute = io.github.jack4b.shield.ui.navigation.AdblockListsRoute(subscribe = it) }
    }

    /** Obecni użytkownicy (sprzed kreatora): mają już bazy albo zgody — nie pokazuj kreatora. */
    private suspend fun markOnboardedIfAlreadySetUp() {
        val c = appContainer
        val hasFeeds = c.feedRepository.status.first().isNotEmpty()
        val hasRole = io.github.jack4b.shield.feature.calls.CallScreeningRole.isHeld(this)
        val hasAccess = io.github.jack4b.shield.feature.messages.NotificationAccess.isGranted(this)
        if (hasFeeds || hasRole || hasAccess) c.settingsRepository.setOnboardingDone(true)
    }

    /** Bloker był włączony (np. przed restartem telefonu albo innym VPN), zgoda na VPN nadal jest — uruchom ponownie. */
    private fun resumeAdblockIfNeeded() {
        val c = appContainer
        if (c.adblockRuntime.state.value.status != io.github.jack4b.shield.data.adblock.VpnStatus.OFF) return
        if (io.github.jack4b.shield.feature.adblock.ShieldVpnService.hasOtherVpn(this)) return
        c.applicationScope.launch {
            if (c.adblockRepository.current().enabled && android.net.VpnService.prepare(this@MainActivity) == null) {
                runCatching { io.github.jack4b.shield.feature.adblock.ShieldVpnService.start(this@MainActivity) }
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_SERVICE = "io.github.jack4b.shield.OPEN_SERVICE"
        const val EXTRA_OPEN_HISTORY = "io.github.jack4b.shield.OPEN_HISTORY"
        const val EXTRA_OPEN_SERVICES = "io.github.jack4b.shield.OPEN_SERVICES"
        const val EXTRA_OPEN_SCANNER = "io.github.jack4b.shield.OPEN_SCANNER"
        const val EXTRA_OPEN_ADBLOCK = "io.github.jack4b.shield.OPEN_ADBLOCK"
        const val EXTRA_OPEN_HOME = "io.github.jack4b.shield.OPEN_HOME"
        const val EXTRA_OPEN_ADBLOCK_LOG = "io.github.jack4b.shield.OPEN_ADBLOCK_LOG"
        const val EXTRA_OPEN_CALLS = "io.github.jack4b.shield.OPEN_CALLS"
        /** Numer do wpisania w polu Menedżera połączeń (z powiadomienia „Kto dzwoni”). */
        const val EXTRA_CALL_NUMBER = "io.github.jack4b.shield.CALL_NUMBER"
        const val EXTRA_FOCUS_NUMBER = "io.github.jack4b.shield.FOCUS_NUMBER"
        const val EXTRA_OPEN_QR = "io.github.jack4b.shield.OPEN_QR"
        const val EXTRA_OPEN_AUDIT = "io.github.jack4b.shield.OPEN_AUDIT"
        const val EXTRA_OPEN_TOOLS = "io.github.jack4b.shield.OPEN_TOOLS"
    }
}
