package io.github.jack4b.shield.feature.adblock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import io.github.jack4b.shield.appContainer
import kotlinx.coroutines.launch

/** Po restarcie telefonu: bloker wraca sam, jeśli był włączony (i zgoda na VPN nadal jest). */
class AdblockBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val c = context.appContainer
        val pending = goAsync()
        c.applicationScope.launch {
            try {
                val s = c.adblockRepository.current()
                if (s.enabled && s.autostart && VpnService.prepare(context) == null) {
                    runCatching { ShieldVpnService.start(context) }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
