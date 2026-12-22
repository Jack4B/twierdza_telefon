package io.github.jack4b.shield.feature.security

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.family.Family
import io.github.jack4b.shield.engine.security.HelplineRegion
import io.github.jack4b.shield.feature.adblock.AdblockSubpage
import io.github.jack4b.shield.feature.family.FamilyRow
import io.github.jack4b.shield.feature.family.callFamily
import io.github.jack4b.shield.feature.links.UrlOpener
import io.github.jack4b.shield.feature.network.Hint
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.navigation.FamilyRoute
import io.github.jack4b.shield.ui.navigation.LinkCheckRoute
import io.github.jack4b.shield.ui.navigation.PanicRoute
import io.github.jack4b.shield.ui.navigation.PermissionAuditRoute
import io.github.jack4b.shield.ui.navigation.ScanRoute
import io.github.jack4b.shield.ui.navigation.SecurityToolsRoute
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

data class ScamGuideActions(
    val onCase: (ScamCase) -> Unit = {},
    val onRegion: (HelplineRegion) -> Unit = {},
    val onAction: (GuideAction) -> Unit = {},
    val onReportSms: () -> Unit = {},
    val onReportSite: () -> Unit = {},
    val onReportEmail: () -> Unit = {},
    val onCallFamily: () -> Unit = {},
    val onOpenFamily: () -> Unit = {},
)

/** „Podejrzewam oszustwo”: jedno pytanie i kroki po kolei, każdy z przyciskiem tam, gdzie da się coś zrobić od razu. */
@Composable
fun ScamGuideScreen(onBack: () -> Unit, onOpen: (Any) -> Unit) {
    val context = LocalContext.current
    val family by context.appContainer.familyStore.family.collectAsStateWithLifecycle(initialValue = Family())
    var case by rememberSaveable { mutableStateOf<ScamCase?>(null) }
    var region by rememberSaveable { mutableStateOf(HelpRegion.get(context)) }
    val uk = region == HelplineRegion.UK
    val site = { UrlOpener.open(context, if (uk) ScamGuide.FORM_UK else ScamGuide.FORM_PL) }
    BackHandler(enabled = case != null) { case = null }
    ScamGuideContent(
        case = case,
        region = region,
        family = family,
        onBack = { if (case != null) case = null else onBack() },
        actions = ScamGuideActions(
            onCase = { case = it },
            onRegion = { region = it; HelpRegion.set(context, it) },
            onAction = { a ->
                when (a) {
                    GuideAction.BANK_HELPLINES, GuideAction.TOOLS -> onOpen(SecurityToolsRoute)
                    GuideAction.CALL_159 -> contactHelpline(context, "159")
                    GuideAction.CALL_CARDS_PL -> contactHelpline(context, "+48828828828")
                    GuideAction.REPORT_FRAUD_UK -> UrlOpener.open(context, ScamGuide.FRAUD_UK)
                    GuideAction.BLOCK_PESEL -> UrlOpener.open(context, ScamGuide.PESEL)
                    GuideAction.CANCEL_ID -> UrlOpener.open(context, ScamGuide.ID_CARD)
                    GuideAction.PANIC -> onOpen(PanicRoute)
                    GuideAction.AUDIT -> onOpen(PermissionAuditRoute)
                    GuideAction.SCAN -> onOpen(ScanRoute)
                    GuideAction.CHECK_LINK -> onOpen(LinkCheckRoute())
                    GuideAction.REPORT_SITE -> site()
                }
            },
            onCallFamily = { callFamily(context, family) },
            onOpenFamily = { onOpen(FamilyRoute) },
            onReportSms = { composeSms(context, if (uk) ScamGuide.SMS_UK else ScamGuide.SMS_PL, "") },
            onReportSite = site,
            onReportEmail = {
                runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:report@phishing.gov.uk")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            },
        ),
    )
}

@Composable
fun ScamGuideContent(case: ScamCase?, region: HelplineRegion, actions: ScamGuideActions, onBack: () -> Unit, family: Family = Family()) {
    val uk = region == HelplineRegion.UK
    AdblockSubpage(stringResource(case?.title ?: R.string.sg_title), onBack) {
        item(key = "region") { RegionChoice(region, actions.onRegion) }
        if (case == null) {
            item(key = "q") { SectionHeader(stringResource(R.string.sg_q)) }
            item(key = "cases") {
                GroupCard {
                    ScamCase.entries.forEach { c -> GuideRow(c.icon(), c.title, c.sub) { actions.onCase(c) } }
                }
            }
            item(key = "family") { GroupCard { FamilyRow(family, actions.onCallFamily, actions.onOpenFamily) } }
            item(key = "rep_h") { SectionHeader(stringResource(R.string.sg_report)) }
            item(key = "rep") {
                GroupCard {
                    if (uk) {
                        GuideRow(Icons.AutoMirrored.Rounded.Send, R.string.sg_report_sms_uk, R.string.sg_report_sms_uk_s, actions.onReportSms)
                        GuideRow(Icons.Rounded.Language, R.string.sg_report_web_uk, R.string.sg_report_web_uk_s, actions.onReportSite)
                        GuideRow(Icons.Rounded.Mail, R.string.sg_report_mail_uk, R.string.sg_report_mail_uk_s, actions.onReportEmail)
                    } else {
                        GuideRow(Icons.AutoMirrored.Rounded.Send, R.string.sg_report_sms_pl, R.string.sg_report_sms_pl_s, actions.onReportSms)
                        GuideRow(Icons.Rounded.Language, R.string.sg_report_web_pl, R.string.sg_report_web_pl_s, actions.onReportSite)
                    }
                }
            }
            item(key = "offline") { Hint(stringResource(R.string.sg_offline)) }
        } else {
            item(key = "steps") {
                GroupCard {
                    ScamGuide.steps(case, region).forEachIndexed { i, step -> StepItem(i + 1, step, actions.onAction) }
                }
            }
        }
        item(key = "note") { Hint(stringResource(if (uk) R.string.sg_note_uk else R.string.sg_note_pl)) }
    }
}

@Composable
private fun GuideRow(icon: ImageVector, title: Int, sub: Int, onClick: () -> Unit) {
    ListRow(
        title = stringResource(title),
        subtitle = stringResource(sub),
        leading = { IconBubble(icon, size = 40) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** Krok z numerem; przycisk pierwszego jest wypełniony, bo to ta rzecz, która nie może czekać. */
@Composable
private fun StepItem(number: Int, step: GuideStep, onAction: (GuideAction) -> Unit) {
    val danger = ShieldTheme.status.danger
    val scheme = MaterialTheme.colorScheme
    GroupItem(Modifier.padding(Spacing.l)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (number == 1) danger.container else scheme.surfaceContainerHighest,
                contentColor = if (number == 1) danger.content else scheme.onSurfaceVariant,
                modifier = Modifier.size(30.dp),
            ) {
                Box(contentAlignment = Alignment.Center) { Text(number.toString(), style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(step.title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(step.text), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
        step.action?.let { a ->
            val m = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            if (number == 1) {
                Button(onClick = { onAction(a) }, shape = MaterialTheme.shapes.medium, modifier = m) { Text(stringResource(a.label)) }
            } else {
                OutlinedButton(onClick = { onAction(a) }, shape = MaterialTheme.shapes.medium, modifier = m) { Text(stringResource(a.label)) }
            }
        }
    }
}

private fun ScamCase.icon(): ImageVector = when (this) {
    ScamCase.MONEY -> Icons.Rounded.Payments
    ScamCase.CARD -> Icons.Rounded.CreditCard
    ScamCase.LOGIN -> Icons.Rounded.Password
    ScamCase.APP -> Icons.Rounded.InstallMobile
    ScamCase.ID -> Icons.Rounded.Badge
    ScamCase.LINK -> Icons.Rounded.Link
}
