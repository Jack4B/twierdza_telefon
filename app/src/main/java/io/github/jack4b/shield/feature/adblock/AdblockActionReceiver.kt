package io.github.jack4b.shield.feature.adblock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.engine.backup.ProtectionProfile
import kotlinx.coroutines.launch

/** Akcje z powiadomień blokera, zapory nowych aplikacji i Public Hotspot Guard. */
class AdblockActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = context.appContainer
        val pending = goAsync()
        c.applicationScope.launch {
            try {
                val locked = c.adblockRepository.current().family.locked
                val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
                when (intent.action) {
                    ACTION_PAUSE -> if (!locked) c.adblockRepository.pauseFor(5)
                    ACTION_RESUME -> c.adblockRepository.resume()
                    ACTION_STOP -> if (!locked) {
                        c.adblockRepository.setEnabled(false)
                        c.adblockRuntime.requestStop()
                        kotlinx.coroutines.delay(800)
                        runCatching { io.github.jack4b.shield.feature.widget.ShieldWidget.update(context) }
                    }
                    ACTION_ALLOW_NEW_APP -> if (!locked) {
                        intent.getStringExtra(EXTRA_PACKAGE)?.let { pkg ->
                            c.adblockRepository.setAppBlocked(pkg, false)
                            c.adblockRepository.setAppCellularBlocked(pkg, false)
                        }
                        if (notifId != 0) NotificationManagerCompat.from(context).cancel(notifId)
                    }
                    ACTION_WIFI_ONLY_NEW_APP -> if (!locked) {
                        intent.getStringExtra(EXTRA_PACKAGE)?.let { pkg ->
                            c.adblockRepository.setAppCellularBlocked(pkg, true)
                        }
                        if (notifId != 0) NotificationManagerCompat.from(context).cancel(notifId)
                    }
                    ACTION_ENABLE_TRAVEL_PROFILE -> {
                        c.profileManager.applyProfile(ProtectionProfile.TRAVEL)
                    }
                    ACTION_START_BANKING -> if (!locked) {
                        ShieldVpnService.startBankingMode(context.applicationContext, 5)
                        kotlinx.coroutines.delay(400)
                        runCatching { io.github.jack4b.shield.feature.widget.ShieldWidget.update(context) }
                    }
                    ACTION_RESUME_BANKING -> {
                        ShieldVpnService.resumeBankingMode(context.applicationContext)
                        kotlinx.coroutines.delay(400)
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
        const val ACTION_ALLOW_NEW_APP = "io.github.jack4b.shield.adblock.ALLOW_NEW_APP"
        const val ACTION_WIFI_ONLY_NEW_APP = "io.github.jack4b.shield.adblock.WIFI_ONLY_NEW_APP"
        const val ACTION_ENABLE_TRAVEL_PROFILE = "io.github.jack4b.shield.adblock.ENABLE_TRAVEL_PROFILE"
        const val ACTION_START_BANKING = "io.github.jack4b.shield.adblock.START_BANKING"
        const val ACTION_RESUME_BANKING = "io.github.jack4b.shield.adblock.RESUME_BANKING"
        const val EXTRA_PACKAGE = "package"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }
}
