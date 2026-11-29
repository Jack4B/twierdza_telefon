package io.github.jack4b.shield.feature.calls

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.R
import io.github.jack4b.shield.engine.call.CallDecision

/** Ciche powiadomienie po zatrzymaniu połączenia, z akcją "Odblokuj" (1 tap z fałszywego alarmu). */
class CallNotifier(private val context: Context) {

    fun ensureChannel() {
        val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.ch_calls), NotificationManager.IMPORTANCE_LOW).apply {
            description = context.getString(R.string.ch_calls_desc)
            setShowBadge(true)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun canNotify(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun notifyScreened(entryId: Long, number: String?, decision: CallDecision) {
        if (!canNotify()) return
        ensureChannel()
        val notificationId = NOTIFICATION_BASE + (entryId % 10_000).toInt()
        val open = PendingIntent.getActivity(
            context,
            notificationId,
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_HISTORY, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val reason = CallTexts.reason(context.resources, decision.reason, decision.rule?.kind, decision.rule?.value, decision.reputation?.source)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle("${CallTexts.decision(context.resources, decision.decision)}: ${CallTexts.number(context.resources, number)}")
            .setContentText(reason)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (number != null) {
            val unblock = PendingIntent.getBroadcast(
                context,
                notificationId,
                Intent(context, CallActionReceiver::class.java)
                    .setAction(CallActionReceiver.ACTION_UNBLOCK)
                    .putExtra(CallActionReceiver.EXTRA_NUMBER, number)
                    .putExtra(CallActionReceiver.EXTRA_NOTIFICATION_ID, notificationId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, context.getString(R.string.action_unblock), unblock)
        }
        @Suppress("MissingPermission") // sprawdzone w canNotify()
        NotificationManagerCompat.from(context).notify(notificationId, builder.build())
    }

    fun cancel(notificationId: Int) = NotificationManagerCompat.from(context).cancel(notificationId)

    private companion object {
        const val CHANNEL_ID = "screened_calls"
        const val NOTIFICATION_BASE = 1000
    }
}
