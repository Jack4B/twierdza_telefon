package io.github.jack4b.shield.feature.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.widget.RemoteViews
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.engine.dns.DataSaved
import io.github.jack4b.shield.feature.adblock.AdblockActionReceiver
import io.github.jack4b.shield.feature.adblock.ShieldVpnService
import io.github.jack4b.shield.feature.calls.CallScreeningRole
import io.github.jack4b.shield.feature.messages.NotificationAccess
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Widżet 2.0: stan ochrony, blokady + zaoszczędzony transfer, przycisk Tryb Bankowy 5 min i włącznik blokera. */
class ShieldWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = update(context)

    companion object {
        fun update(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, ShieldWidget::class.java))
            if (ids.isEmpty()) return
            val c = context.appContainer
            val vpn = c.adblockRuntime.state.value
            val status = vpn.status
            val vpnOn = status == VpnStatus.ON
            val standby = status == VpnStatus.STANDBY
            val banking = vpn.isBankingMode()
            val blocked = c.adblockRuntime.today.value.blockedSum
            val savedStr = DataSaved.formatBytes(DataSaved.estimateBytesForCount(blocked.toLong()))
            val modules = 1 + (if (CallScreeningRole.isHeld(context)) 1 else 0) + (if (NotificationAccess.isGranted(context)) 1 else 0) + (if (vpnOn) 1 else 0)
            val views = RemoteViews(context.packageName, R.layout.widget_status)
            views.setTextViewText(R.id.widget_title, context.getString(if (modules >= 3) R.string.widget_protected else R.string.widget_partial))
            views.setTextViewText(
                R.id.widget_subtitle,
                when {
                    banking -> {
                        val until = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(vpn.bankingModeUntil))
                        context.getString(R.string.widget_banking_text, until)
                    }
                    standby -> context.getString(R.string.widget_standby_text)
                    vpnOn -> context.getString(R.string.widget_on_saved_text, "%,d".format(blocked).replace(',', '\u00A0'), savedStr)
                    else -> context.getString(R.string.widget_off_text, modules)
                },
            )
            views.setInt(
                R.id.widget_icon,
                "setColorFilter",
                when {
                    banking -> 0xFFF5B041.toInt()
                    modules >= 3 -> 0xFF63A0FF.toInt()
                    else -> 0xFFF2B84B.toInt()
                },
            )
            views.setTextViewText(R.id.widget_button, context.getString(if (vpnOn || standby) R.string.widget_btn_on else R.string.widget_btn_off))
            views.setTextViewText(R.id.widget_bank_button, context.getString(if (banking) R.string.widget_bank_resume else R.string.widget_bank_btn))

            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)

            val bankIntent = PendingIntent.getBroadcast(
                context,
                4,
                Intent(context, AdblockActionReceiver::class.java).setAction(
                    if (banking) AdblockActionReceiver.ACTION_RESUME_BANKING else AdblockActionReceiver.ACTION_START_BANKING,
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_bank_button, bankIntent)

            val toggle = when {
                vpnOn || standby -> PendingIntent.getBroadcast(
                    context, 1, Intent(context, AdblockActionReceiver::class.java).setAction(AdblockActionReceiver.ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
                )
                VpnService.prepare(context) == null -> PendingIntent.getForegroundService(
                    context, 2, Intent(context, ShieldVpnService::class.java), PendingIntent.FLAG_IMMUTABLE,
                )
                else -> PendingIntent.getActivity(
                    context, 3, io.github.jack4b.shield.feature.adblock.VpnResumeActivity.intent(context),
                    PendingIntent.FLAG_IMMUTABLE,
                )
            }
            views.setOnClickPendingIntent(R.id.widget_button, toggle)
            manager.updateAppWidget(ids, views)
        }
    }
}
