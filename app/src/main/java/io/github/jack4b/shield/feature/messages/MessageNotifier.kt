package io.github.jack4b.shield.feature.messages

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
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageReport
import io.github.jack4b.shield.feature.links.LinkInterceptActivity

/** Ostrzeżenie o oznaczonej wiadomości — z akcjami "Sprawdź link" i "Ufaj nadawcy". */
class MessageNotifier(private val context: Context) {

    private fun ensureChannel() {
        val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.ch_messages), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = context.getString(R.string.ch_messages_desc)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun canNotify(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun warn(entryId: Long, report: MessageReport, appLabel: String?, familyPassword: Boolean = false) {
        if (!canNotify()) return
        ensureChannel()
        val id = NOTIFICATION_BASE + (entryId % 10_000).toInt()
        val primary = report.primaryFinding
        val from = report.sender ?: appLabel ?: context.getString(R.string.mn_unknown_sender)
        val reasons = report.findings.take(3).joinToString("\n") { "• " + MessageTexts.title(context.resources, it.signal) }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle("${MessageTexts.headline(context.resources, report.verdict)} · $from")
            .setContentText(primary?.let { MessageTexts.title(context.resources, it.signal) } ?: "")
            .setStyle(NotificationCompat.BigTextStyle().bigText(reasons + "\n\n" + context.getString(if (familyPassword && report.asksForFamilyPassword) R.string.mn_advice_family else R.string.mn_advice)))
            .setColor(if (report.verdict == Verdict.DANGEROUS) DANGER_COLOR else WARNING_COLOR)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    id,
                    Intent(context, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_OPEN_HISTORY, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )

        report.links.firstOrNull()?.let { link ->
            val check = Intent(context, LinkInterceptActivity::class.java)
                .setAction(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, link.originalUrl)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            builder.addAction(
                0,
                context.getString(R.string.hist_15),
                PendingIntent.getActivity(context, id, check, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
            )
        }
        report.sender?.let { sender ->
            val trust = Intent(context, MessageActionReceiver::class.java)
                .setAction(MessageActionReceiver.ACTION_TRUST_SENDER)
                .putExtra(MessageActionReceiver.EXTRA_SENDER, sender)
                .putExtra(MessageActionReceiver.EXTRA_NOTIFICATION_ID, id)
            builder.addAction(
                0,
                context.getString(R.string.ev_not_scam),
                PendingIntent.getBroadcast(context, id, trust, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
            )
        }
        @Suppress("MissingPermission") // sprawdzone w canNotify()
        NotificationManagerCompat.from(context).notify(id, builder.build())
    }

    fun cancel(id: Int) = NotificationManagerCompat.from(context).cancel(id)

    private companion object {
        const val CHANNEL_ID = "message_warnings"
        const val NOTIFICATION_BASE = 20_000
        const val DANGER_COLOR = 0xFFB3261E.toInt()
        const val WARNING_COLOR = 0xFF7A5900.toInt()
    }
}
