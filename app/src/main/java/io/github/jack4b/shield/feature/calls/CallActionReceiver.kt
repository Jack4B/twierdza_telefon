package io.github.jack4b.shield.feature.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.engine.call.PhoneNumbers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Akcja "Odblokuj" z powiadomienia — bez otwierania aplikacji. */
class CallActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_UNBLOCK) return
        val number = intent.getStringExtra(EXTRA_NUMBER) ?: return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        val container = context.appContainer
        val pending = goAsync()
        container.applicationScope.launch {
            try {
                container.callShieldRepository.unblock(number)
                if (notificationId >= 0) container.callNotifier.cancel(notificationId)
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "${PhoneNumbers.format(number)} dodany do zaufanych", Toast.LENGTH_SHORT).show()
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_UNBLOCK = "io.github.jack4b.shield.action.UNBLOCK_NUMBER"
        const val EXTRA_NUMBER = "number"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }
}
