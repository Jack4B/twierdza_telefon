package io.github.jack4b.shield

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
import io.github.jack4b.shield.ui.navigation.AdblockLogRoute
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
        val settingsFlow = appContainer.settingsRepository.settings

        setContent {
            val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
            ShieldTheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor) {
                ShieldNavHost(
                    pendingRoute = pendingRoute,
                    onPendingRouteHandled = { pendingRoute = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent?.getStringExtra(EXTRA_OPEN_SERVICE)?.let { pendingRoute = ServiceRoute(it) }
        if (intent?.getBooleanExtra(EXTRA_OPEN_HISTORY, false) == true) pendingRoute = HistoryRoute
        if (intent?.getBooleanExtra(EXTRA_OPEN_SERVICES, false) == true) pendingRoute = SettingsRoute
        if (intent?.getBooleanExtra(EXTRA_OPEN_SCANNER, false) == true) pendingRoute = ScanRoute
        if (intent?.getBooleanExtra(EXTRA_OPEN_ADBLOCK, false) == true) pendingRoute = AdblockRoute
        if (intent?.getBooleanExtra(EXTRA_OPEN_ADBLOCK_LOG, false) == true) pendingRoute = AdblockLogRoute
    }

    /** Bloker był włączony (np. przed restartem telefonu), zgoda na VPN nadal jest — uruchom ponownie. */
    private fun resumeAdblockIfNeeded() {
        val c = appContainer
        if (c.adblockRuntime.state.value.status != io.github.jack4b.shield.data.adblock.VpnStatus.OFF) return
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
    }
}
