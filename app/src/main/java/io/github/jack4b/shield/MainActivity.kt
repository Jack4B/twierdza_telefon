package io.github.jack4b.shield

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
import io.github.jack4b.shield.ui.navigation.ShieldNavHost
import io.github.jack4b.shield.ui.theme.ShieldTheme

class MainActivity : ComponentActivity() {

    private var pendingServiceId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        val settingsFlow = appContainer.settingsRepository.settings

        setContent {
            val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
            ShieldTheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor) {
                ShieldNavHost(
                    pendingServiceId = pendingServiceId,
                    onPendingServiceHandled = { pendingServiceId = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent?.getStringExtra(EXTRA_OPEN_SERVICE)?.let { pendingServiceId = it }
    }

    companion object {
        const val EXTRA_OPEN_SERVICE = "io.github.jack4b.shield.OPEN_SERVICE"
    }
}
