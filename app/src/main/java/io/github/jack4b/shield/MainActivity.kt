package io.github.jack4b.shield

import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.navigation.AdblockRoute
import io.github.jack4b.shield.ui.navigation.HistoryRoute
import io.github.jack4b.shield.ui.navigation.NetworkRoute
import io.github.jack4b.shield.ui.navigation.ScanRoute
import io.github.jack4b.shield.ui.navigation.ServiceRoute
import io.github.jack4b.shield.ui.navigation.ShieldNavHost
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var pendingRoute by mutableStateOf<Any?>(null)
    private var appUnlocked by mutableStateOf(false)
    private var lockPromptActive = false
    private var backgroundedAt = 0L

    private val confirmCredentialLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        lockPromptActive = false
        if (result.resultCode == RESULT_OK) {
            appUnlocked = true
        }
    }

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

            // Reaktywne FLAG_SECURE: ukrywa podgląd Tarczy w Ostatnich aplikacjach i blokuje zrzuty ekranu.
            LaunchedEffect(settings.hideRecents) {
                if (settings.hideRecents) {
                    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            // Sprawdź, czy wymagana jest blokada biometrią / PIN-em urządzenia.
            val km = remember { getSystemService(KeyguardManager::class.java) }
            val needsUnlock = settings.appLockEnabled && km?.isDeviceSecure == true && !appUnlocked
            LaunchedEffect(needsUnlock) {
                if (needsUnlock && !lockPromptActive) launchDeviceUnlock(km)
            }

            LaunchedEffect(onboarded) { if (onboarded == false) markOnboardedIfAlreadySetUp() }
            ShieldTheme(
                themeMode = settings.themeMode,
                palette = settings.themePalette,
                dynamicColor = settings.dynamicColor,
                customAccentColor = settings.customAccentColor,
                amoledBlack = settings.amoledBlack,
            ) {
                if (needsUnlock) {
                    AppLockOverlay(onUnlock = { launchDeviceUnlock(km) })
                } else {
                    when (onboarded) {
                        null -> Box(
                            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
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
    }

    override fun onStart() {
        super.onStart()
        // Jeśli aplikacja była w tle dłużej niż 30 s, ponownie zablokuj przy aktywnej blokadzie aplikacji.
        if (backgroundedAt > 0L && SystemClock.elapsedRealtime() - backgroundedAt > 30_000L && !lockPromptActive) {
            appUnlocked = false
        }
    }

    override fun onStop() {
        super.onStop()
        if (!lockPromptActive) {
            backgroundedAt = SystemClock.elapsedRealtime()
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

    @Suppress("DEPRECATION")
    private fun launchDeviceUnlock(km: KeyguardManager?) {
        if (km == null || !km.isDeviceSecure) {
            appUnlocked = true
            return
        }
        val intent = km.createConfirmDeviceCredentialIntent(
            getString(R.string.lock_title),
            getString(R.string.lock_sub),
        )
        if (intent == null) {
            appUnlocked = true
            return
        }
        lockPromptActive = true
        runCatching { confirmCredentialLauncher.launch(intent) }.onFailure { lockPromptActive = false }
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
        if (intent?.getBooleanExtra(EXTRA_OPEN_PANIC, false) == true) pendingRoute = io.github.jack4b.shield.ui.navigation.PanicRoute
        if (intent?.getBooleanExtra(EXTRA_OPEN_GUIDE, false) == true) pendingRoute = io.github.jack4b.shield.ui.navigation.ScamGuideRoute
        if (intent?.getBooleanExtra(EXTRA_OPEN_TOOLS, false) == true) pendingRoute = io.github.jack4b.shield.ui.navigation.SecurityToolsRoute
        if (intent?.getBooleanExtra(EXTRA_OPEN_WIREGUARD, false) == true) pendingRoute = io.github.jack4b.shield.ui.navigation.WireGuardRoute
        // Przytrzymanie kafelka w panelu szybkich ustawień: WireGuard → serwery, pozostałe → Bloker.
        if (intent?.action == android.service.quicksettings.TileService.ACTION_QS_TILE_PREFERENCES) {
            val tile = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_COMPONENT_NAME, android.content.ComponentName::class.java)
            pendingRoute = if (tile?.className == io.github.jack4b.shield.feature.wireguard.WireGuardTileService::class.java.name) {
                io.github.jack4b.shield.ui.navigation.WireGuardRoute
            } else {
                AdblockRoute
            }
        }
        if (intent?.getBooleanExtra(EXTRA_START_BANKING, false) == true) {
            io.github.jack4b.shield.feature.adblock.ShieldVpnService.startBankingMode(applicationContext, 5)
            Toast.makeText(this, getString(R.string.sc_banking_started_toast), Toast.LENGTH_SHORT).show()
            pendingRoute = io.github.jack4b.shield.ui.navigation.HomeRoute
        }
        if (intent?.getBooleanExtra(EXTRA_WIPE_CLIPBOARD, false) == true) {
            val cm = getSystemService(ClipboardManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { cm?.clearPrimaryClip() }
            } else {
                runCatching { cm?.setPrimaryClip(ClipData.newPlainText("", "")) }
            }
            Toast.makeText(this, getString(R.string.sc_clipboard_wiped_toast), Toast.LENGTH_SHORT).show()
            pendingRoute = io.github.jack4b.shield.ui.navigation.HomeRoute
        }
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
        const val EXTRA_OPEN_ADBLOCK_LOG = "io.github.jack4b.shield.OPEN_ADBLOCK_LOG"
        const val EXTRA_OPEN_HOME = "io.github.jack4b.shield.OPEN_HOME"
        const val EXTRA_OPEN_CALLS = "io.github.jack4b.shield.OPEN_CALLS"
        const val EXTRA_FOCUS_NUMBER = "io.github.jack4b.shield.FOCUS_NUMBER"
        const val EXTRA_CALL_NUMBER = "io.github.jack4b.shield.CALL_NUMBER"
        const val EXTRA_OPEN_QR = "io.github.jack4b.shield.OPEN_QR"
        const val EXTRA_OPEN_AUDIT = "io.github.jack4b.shield.OPEN_AUDIT"
        const val EXTRA_OPEN_PANIC = "io.github.jack4b.shield.OPEN_PANIC"
        const val EXTRA_OPEN_GUIDE = "io.github.jack4b.shield.OPEN_GUIDE"
        const val EXTRA_OPEN_TOOLS = "io.github.jack4b.shield.OPEN_TOOLS"
        const val EXTRA_OPEN_WIREGUARD = "io.github.jack4b.shield.OPEN_WIREGUARD"
        const val EXTRA_START_BANKING = "io.github.jack4b.shield.START_BANKING"
        const val EXTRA_WIPE_CLIPBOARD = "io.github.jack4b.shield.WIPE_CLIPBOARD"

        fun wireGuardIntent(context: android.content.Context): Intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_WIREGUARD, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}

@Composable
internal fun AppLockOverlay(onUnlock: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize().background(scheme.background).padding(Spacing.xl),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            IconBubble(Icons.Rounded.Lock, container = scheme.primaryContainer, content = scheme.primary, size = 64)
            Text(stringResource(R.string.lock_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.lock_sub),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onUnlock,
                modifier = Modifier.padding(top = Spacing.s).heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(18.dp).padding(end = 6.dp))
                Text(stringResource(R.string.lock_btn))
            }
        }
    }
}
