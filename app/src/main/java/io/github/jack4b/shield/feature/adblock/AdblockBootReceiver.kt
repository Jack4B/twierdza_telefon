package io.github.jack4b.shield.feature.adblock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.jack4b.shield.appContainer
import kotlinx.coroutines.launch

/** Po restarcie telefonu i po aktualizacji Tarczy: bloker wraca sam, jeśli był włączony (i zgoda na VPN nadal jest). */
class AdblockBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val updated = intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        val c = context.appContainer
        val pending = goAsync()
        c.applicationScope.launch {
            try {
                // Autostart dotyczy restartu telefonu. Aktualizacja przerywa działający bloker, więc zawsze go przywraca.
                if (updated || c.adblockRepository.current().autostart) VpnKeeper.restoreIfStopped(context, byUser = true)
                if (updated) io.github.jack4b.shield.data.update.AutoUpdater.onUpdated(context)
            } finally {
                pending.finish()
            }
        }
    }
}
