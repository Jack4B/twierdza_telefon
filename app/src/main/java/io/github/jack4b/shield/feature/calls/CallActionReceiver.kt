package io.github.jack4b.shield.feature.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.engine.call.PhoneNumbers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Akcja "Odblokuj" z powiadomienia — bez otwierania aplikacji. */
class CallActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_UNBLOCK && intent.action != ACTION_BLOCK) return
        val number = intent.getStringExtra(EXTRA_NUMBER) ?: return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        val container = context.appContainer
        val pending = goAsync()
        container.applicationScope.launch {
            try {
                val text = if (intent.action == ACTION_BLOCK) {
                    container.callShieldRepository.blockNumber(number)
                    val settings = container.settingsRepository.settings.first()
                    val cached = container.callLookupService.cached(number)
                    container.callLookupService.recordConfirmedSpam(
                        number = number,
                        source = cached?.primarySource ?: "Lokalna blokada",
                        votes = cached?.totalReports?.coerceAtLeast(5) ?: 5,
                        category = cached?.primaryCategory,
                        comments = cached?.comments.orEmpty(),
                        autoReportPublic = settings.callPolicy.autoReportSpam,
                    )
                    context.getString(io.github.jack4b.shield.R.string.cm_blocked, PhoneNumbers.format(number))
                } else {
                    container.callShieldRepository.unblock(number)
                    context.getString(io.github.jack4b.shield.R.string.cm_trusted, PhoneNumbers.format(number))
                }
                if (notificationId >= 0) container.callNotifier.cancel(notificationId)
                withContext(Dispatchers.Main) { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_UNBLOCK = "io.github.jack4b.shield.action.UNBLOCK_NUMBER"
        const val ACTION_BLOCK = "io.github.jack4b.shield.action.BLOCK_NUMBER"
        const val EXTRA_NUMBER = "number"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }
}
