package io.github.jack4b.shield.feature.security

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.TelephonyManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import io.github.jack4b.shield.R
import io.github.jack4b.shield.engine.security.HelplineRegion
import io.github.jack4b.shield.feature.links.UrlOpener
import io.github.jack4b.shield.ui.components.SegmentChoice
import io.github.jack4b.shield.ui.components.ShieldAlertDialog

/** Kraj dla numerów pomocy: wybrany ręcznie albo odgadnięty z sieci/SIM i języka. */
internal object HelpRegion {
    private fun prefs(context: Context) = context.getSharedPreferences("help_region", Context.MODE_PRIVATE)

    fun get(context: Context): HelplineRegion {
        prefs(context).getString("region", null)?.let { saved -> return if (saved == "UK") HelplineRegion.UK else HelplineRegion.PL }
        val tm = context.getSystemService(TelephonyManager::class.java)
        val iso = runCatching { tm?.networkCountryIso?.takeIf { it.isNotBlank() } ?: tm?.simCountryIso }.getOrNull()
        return ScamGuide.defaultRegion(iso, context.resources.configuration.locales[0].language)
    }

    fun set(context: Context, region: HelplineRegion) = prefs(context).edit { putString("region", region.name) }
}

/** Numer instytucji: krótkie numery do zgłoszeń (8080, 7726) przyjmują SMS-y, reszta to połączenie. */
internal fun contactHelpline(context: Context, number: String) {
    val digits = number.filter { it.isDigit() || it == '+' }
    if (digits == ScamGuide.SMS_PL || digits == ScamGuide.SMS_UK) return composeSms(context, digits, "")
    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Otwiera aplikację SMS z gotową treścią — wysłanie zawsze należy do użytkownika. */
internal fun composeSms(context: Context, number: String, body: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).putExtra("sms_body", body).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** Co zgłaszamy: SMS (z zapisaną treścią albo bez) lub adres strony. */
data class ScamReport(val text: String?, val url: String?, val sms: Boolean)

/** Zgłoszenie do CERT Polska / NCSC. Tarcza tylko otwiera SMS albo formularz i mówi wprost, co się stanie. */
@Composable
internal fun ReportScamDialog(report: ScamReport, onDismiss: () -> Unit, onOpenGuide: (() -> Unit)? = null) {
    val context = LocalContext.current
    var region by remember { mutableStateOf(HelpRegion.get(context)) }
    ReportScamContent(
        report = report,
        region = region,
        onRegion = { region = it; HelpRegion.set(context, it) },
        onSms = { composeSms(context, if (region == HelplineRegion.UK) ScamGuide.SMS_UK else ScamGuide.SMS_PL, report.text.orEmpty()); onDismiss() },
        onForm = {
            report.url?.let { UrlOpener.copy(context, it) }
            UrlOpener.open(context, if (region == HelplineRegion.UK) ScamGuide.FORM_UK else ScamGuide.FORM_PL)
            onDismiss()
        },
        onDismiss = onDismiss,
        onOpenGuide = onOpenGuide,
    )
}

@Composable
internal fun ReportScamContent(
    report: ScamReport,
    region: HelplineRegion,
    onRegion: (HelplineRegion) -> Unit = {},
    onSms: () -> Unit = {},
    onForm: () -> Unit = {},
    onDismiss: () -> Unit = {},
    onOpenGuide: (() -> Unit)? = null,
    inline: Boolean = false,
) {
    val uk = region == HelplineRegion.UK
    ShieldAlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Campaign, null) },
        title = { Text(stringResource(R.string.srep_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RegionChoice(region, onRegion)
                if (report.sms) {
                    Text(stringResource(if (uk) R.string.srep_sms_uk else R.string.srep_sms_pl), style = MaterialTheme.typography.bodyMedium)
                    if (!report.text.isNullOrBlank()) Text(stringResource(R.string.srep_sms_auto), style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(stringResource(if (uk) R.string.srep_web_uk else R.string.srep_web_pl), style = MaterialTheme.typography.bodyMedium)
                    report.url?.let { Text(it, style = io.github.jack4b.shield.ui.theme.MonoStyle, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
                }
                if (onOpenGuide != null) {
                    TextButton(onClick = { onDismiss(); onOpenGuide() }) { Text(stringResource(R.string.srep_guide)) }
                }
            }
        },
        confirmButton = {
            if (report.sms) {
                TextButton(onClick = onSms) { Text(stringResource(R.string.srep_open_sms, if (uk) ScamGuide.SMS_UK else ScamGuide.SMS_PL)) }
            } else {
                TextButton(onClick = onForm) { Text(stringResource(R.string.srep_open_form)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        inline = inline,
    )
}

@Composable
internal fun RegionChoice(region: HelplineRegion, onRegion: (HelplineRegion) -> Unit) {
    SegmentChoice(
        labels = listOf(stringResource(R.string.sg_region_pl), stringResource(R.string.sg_region_uk)),
        selected = if (region == HelplineRegion.UK) 1 else 0,
        onSelect = { onRegion(if (it == 1) HelplineRegion.UK else HelplineRegion.PL) },
        minWidth = 250.dp,
    )
}
