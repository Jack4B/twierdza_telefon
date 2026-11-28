package io.github.jack4b.shield.feature.adblock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.jack4b.shield.appContainer
import kotlinx.coroutines.launch

/** Akcje z powiadomienia blokera: wstrzymaj 5 min / wyłącz (bez uruchamiania usługi z tła). */
class AdblockActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = context.appContainer
        val pending = goAsync()
        c.applicationScope.launch {
            try {
                // Tryb rodzinny z PIN-em: akcje z powiadomienia nie działają (stare powiadomienie mogło zostać).
                if (c.adblockRepository.current().family.locked && intent.action != ACTION_RESUME) return@launch
                when (intent.action) {
                    ACTION_PAUSE -> c.adblockRepository.pauseFor(5)
                    ACTION_RESUME -> c.adblockRepository.resume()
                    ACTION_STOP -> {
                        c.adblockRepository.setEnabled(false)
                        c.adblockRuntime.requestStop()
                        kotlinx.coroutines.delay(800)
                        runCatching { io.github.jack4b.shield.feature.widget.ShieldWidget.update(context) }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE = "io.github.jack4b.shield.adblock.PAUSE"
        const val ACTION_RESUME = "io.github.jack4b.shield.adblock.RESUME"
        const val ACTION_STOP = "io.github.jack4b.shield.adblock.STOP_FROM_NOTIFICATION"
    }
}
