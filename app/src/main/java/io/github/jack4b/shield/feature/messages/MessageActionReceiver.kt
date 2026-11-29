package io.github.jack4b.shield.feature.messages

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.messages.MessageRuleType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "To nie oszustwo" z powiadomienia — nadawca trafia do zaufanych, bez otwierania aplikacji. */
class MessageActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_TRUST_SENDER) return
        val sender = intent.getStringExtra(EXTRA_SENDER) ?: return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        val container = context.appContainer
        val pending = goAsync()
        container.applicationScope.launch {
            try {
                container.messageShieldRepository.addRule(MessageRuleType.TRUSTED_SENDER, sender)
                if (notificationId >= 0) container.messageNotifier.cancel(notificationId)
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, context.getString(io.github.jack4b.shield.R.string.msg_sender_trusted, sender), Toast.LENGTH_SHORT).show()
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_TRUST_SENDER = "io.github.jack4b.shield.action.TRUST_SENDER"
        const val EXTRA_SENDER = "sender"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }
}
