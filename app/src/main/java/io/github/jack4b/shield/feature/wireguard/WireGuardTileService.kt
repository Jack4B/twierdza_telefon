package io.github.jack4b.shield.feature.wireguard

import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Kafelek w panelu szybkich ustawień: dotknięcie włącza lub wyłącza WireGuarda, przytrzymanie otwiera listę serwerów. */
class WireGuardTileService : TileService() {
    private val scope = MainScope()
    private var watch: Job? = null

    override fun onStartListening() {
        val c = applicationContext.appContainer
        watch?.cancel()
        watch = scope.launch {
            combine(c.wireGuardStore.settings, c.adblockRuntime.state) { s, vpn -> WgTile.of(s, WgQuick.of(s, vpn)) }.collect(::render)
        }
    }

    override fun onStopListening() {
        watch?.cancel()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        val c = applicationContext.appContainer
        scope.launch {
            val quick = WgQuick.of(c.wireGuardStore.settings.first(), c.adblockRuntime.state.value)
            when {
                quick == WgQuick.NO_SERVER -> open(MainActivity.wireGuardIntent(this@WireGuardTileService))
                // Wyłączenie odsłania prawdziwy adres IP, więc na zablokowanym telefonie najpierw odblokowanie.
                quick.running -> if (isSecure && isLocked) unlockAndRun { WireGuardControl.disconnect(applicationContext) } else WireGuardControl.disconnect(applicationContext)
                else -> WireGuardControl.connect(this@WireGuardTileService, open = ::open)
            }
        }
    }

    private fun render(t: WgTile) {
        qsTile?.apply {
            state = t.state
            label = getString(R.string.wg_title)
            subtitle = t.name ?: getString(t.text)
            updateTile()
        }
    }

    private fun open(intent: Intent) {
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 7, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        /** Systemowe pytanie „Dodać kafelek?”; [onResult] dostaje tekst do pokazania albo null, gdy nie ma nic do dodania. */
        @RequiresApi(33)
        fun requestAdd(context: Context, onResult: (Int?) -> Unit) {
            val manager = context.getSystemService(StatusBarManager::class.java) ?: return onResult(R.string.wg_tile_manual)
            runCatching {
                manager.requestAddTileService(
                    ComponentName(context, WireGuardTileService::class.java),
                    context.getString(R.string.wg_title),
                    Icon.createWithResource(context, R.drawable.ic_tile_vpn),
                    context.mainExecutor,
                ) { result ->
                    onResult(
                        when (result) {
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> R.string.wg_tile_added
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> R.string.wg_tile_already
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> null
                            else -> R.string.wg_tile_manual
                        },
                    )
                }
            }.onFailure { onResult(R.string.wg_tile_manual) }
        }
    }
}
