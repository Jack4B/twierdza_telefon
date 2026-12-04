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
        val baseReason = CallTexts.reason(context.resources, decision.reason, decision.rule?.kind, decision.rule?.value, decision.reputation?.source)
        val reason = listOfNotNull(decision.reputation?.category?.takeIf(String::isNotBlank), baseReason).joinToString(" · ")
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

    /**
     * „Kto dzwoni”: nieznany numer, który Tarcza przepuściła — identyfikacja offline (rodzaj, region/kraj,
     * pula UKE) oraz wynik z polskich baz / PhoneBlock, z akcjami Zablokuj / Zaufaj.
     */
    fun notifyCallerId(
        number: String,
        info: io.github.jack4b.shield.engine.call.NumberInfo,
        reputation: io.github.jack4b.shield.engine.call.ReputationVerdict?,
        commentSnippet: String? = null,
    ) {
        if (!canNotify()) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CALLER_ID_CHANNEL, context.getString(R.string.ch_caller_id), NotificationManager.IMPORTANCE_HIGH).apply {
                description = context.getString(R.string.ch_caller_id_desc)
                setSound(null, null) // telefon i tak dzwoni
                enableVibration(false)
                setShowBadge(false)
            },
        )
        val r = context.resources
        val id = CALLER_ID_BASE + Math.floorMod(number.hashCode(), 1000)
        val details = listOfNotNull(
            reputation?.category?.takeIf(String::isNotBlank),
            CallTexts.info(r, info),
            reputation?.takeIf { it.votes > 0 }?.let { r.getQuantityString(R.plurals.cm_votes, it.votes, it.votes, it.source) },
            commentSnippet?.takeIf(String::isNotBlank)?.let { "„$it”" },
        ).joinToString(" · ")
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_CALLS, true)
                .putExtra(MainActivity.EXTRA_CALL_NUMBER, number)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(action: String, code: Int) = PendingIntent.getBroadcast(
            context, id * 4 + code,
            Intent(context, CallActionReceiver::class.java)
                .setAction(action)
                .putExtra(CallActionReceiver.EXTRA_NUMBER, number)
                .putExtra(CallActionReceiver.EXTRA_NOTIFICATION_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val warn = info.kind == io.github.jack4b.shield.engine.call.NumberInfo.Kind.PREMIUM ||
            info.voipPool ||
            (reputation?.votes ?: 0) > 0 ||
            reputation?.spam == true
        val builder = NotificationCompat.Builder(context, CALLER_ID_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(r.getString(if (warn) R.string.cid_title_warn else R.string.cid_title, CallTexts.number(r, number)))
            .setContentText(details)
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(3 * 60 * 60 * 1000L)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, r.getString(R.string.cm_block), action(CallActionReceiver.ACTION_BLOCK, 1))
            .addAction(0, r.getString(R.string.cm_trust), action(CallActionReceiver.ACTION_UNBLOCK, 2))
            .addAction(0, r.getString(R.string.cid_details), open)
        @Suppress("MissingPermission") // sprawdzone w canNotify()
        NotificationManagerCompat.from(context).notify(id, builder.build())
    }

    fun cancel(notificationId: Int) = NotificationManagerCompat.from(context).cancel(notificationId)

    private companion object {
        const val CHANNEL_ID = "screened_calls"
        const val NOTIFICATION_BASE = 1000
        const val CALLER_ID_CHANNEL = "caller_id"
        const val CALLER_ID_BASE = 30_000
    }
}
