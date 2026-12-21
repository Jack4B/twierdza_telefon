package io.github.jack4b.shield.feature.network

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.feature.adblock.toEntry
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.apps.AppIcon
import io.github.jack4b.shield.engine.apps.BankingApps
import io.github.jack4b.shield.feature.adblock.AppMode
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

@StringRes
internal fun bankingCategoryLabel(category: BankingApps.Category): Int = when (category) {
    BankingApps.Category.BANK -> R.string.bank_cat_bank
    BankingApps.Category.EID_GOV -> R.string.bank_cat_eid
    BankingApps.Category.PAYMENTS -> R.string.bank_cat_payments
    BankingApps.Category.AUTH_2FA -> R.string.bank_cat_auth
}

private data class DetectedBankingApp(
    val packageName: String,
    val label: String,
    val match: BankingApps.Match,
)

/**
 * Karta „Banki, mObywatel i eID” (ekran Bloker → Banki, w trybie Łatwym też Sieć → Przegląd):
 * widoczny 1-tap przełącznik wbudowanego profilu zgodności (PL/UK/DE/DK/BE/EU),
 * lista wykrytych aplikacji na urządzeniu z przełącznikiem per aplikacja oraz jasna informacja
 * o aktywnej ochronie antyphishingowej (Link Shield, Message Shield, skaner APK).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BankingProfileCard(data: NetworkData, actions: NetworkActions, initiallyExpanded: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val status = ShieldTheme.status
    val settings = data.state.settings
    val enabled = settings.excludeBankingApps
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }

    val detected = remember(data.apps) {
        data.apps.orEmpty()
            .mapNotNull { app ->
                val m = BankingApps.match(app.packageName) ?: return@mapNotNull null
                DetectedBankingApp(app.packageName, app.label, m)
            }
            .sortedWith(compareBy<DetectedBankingApp> { it.match.category.ordinal }.thenBy { it.label.lowercase() })
    }

    val accent = if (enabled) status.safe.content else ShieldTheme.muted
    val border = if (enabled) status.safe.content.copy(alpha = 0.32f) else scheme.outlineVariant

    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        0f to (if (enabled) status.safe.container.copy(alpha = 0.28f) else scheme.surfaceContainer),
                        0.65f to scheme.surfaceContainer,
                        1f to scheme.primaryContainer.copy(alpha = if (enabled) 0.16f else 0.05f),
                    ),
                )
                .padding(horizontal = Spacing.l, vertical = 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconBubble(
                    Icons.Rounded.AccountBalance,
                    size = 42,
                    container = if (enabled) status.safe.container else scheme.surfaceContainerHighest,
                    content = if (enabled) status.safe.onContainer else scheme.onSurfaceVariant,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        TechLabel(stringResource(R.string.bank_card_kicker), color = accent)
                        Surface(
                            shape = CircleShape,
                            color = if (enabled) status.safe.container else scheme.surfaceContainerHighest,
                            contentColor = if (enabled) status.safe.onContainer else scheme.onSurfaceVariant,
                        ) {
                            Text(
                                stringResource(if (enabled) R.string.bank_card_status_on else R.string.bank_card_status_off),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.bank_card_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = actions.onExcludeBankingApps,
                )
            }

            val summary = if (detected.isNotEmpty()) {
                val preview = detected.take(4).joinToString(", ") { it.label } +
                    if (detected.size > 4) " +" + (detected.size - 4) else ""
                stringResource(R.string.bank_card_summary_detected, detected.size, preview)
            } else {
                stringResource(R.string.bank_card_summary_catalog, (BankingApps.CATALOG.size / 10) * 10)
            }
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.padding(top = 2.dp).size(18.dp),
                )
                Text(
                    stringResource(R.string.bank_card_protection_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }

            val vpnOn = data.state.vpn.status == io.github.jack4b.shield.data.adblock.VpnStatus.ON
            val bankingNow = data.state.vpn.isBankingMode()
            if (vpnOn || bankingNow) {
                androidx.compose.material3.FilledTonalButton(
                    onClick = if (bankingNow) actions.onResumeBankingMode else actions.onStartBankingMode,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(
                            if (bankingNow) R.string.vpn_resume_now else R.string.bank_mode_5m_btn,
                        ),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(vertical = Spacing.xs),
            ) {
                Text(
                    when {
                        expanded -> stringResource(R.string.bank_card_collapse)
                        detected.isNotEmpty() -> stringResource(R.string.bank_card_expand, detected.size)
                        else -> stringResource(R.string.bank_card_expand_info)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                )
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = scheme.primary,
                )
            }

            if (expanded) {
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
                Text(
                    stringResource(R.string.bank_card_regions),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
                if (detected.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        detected.forEach { app ->
                            val bypassing = modeOf(settings, app.packageName) == AppMode.BYPASS
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { actions.onOpenApp(app.packageName) }
                                    .padding(vertical = Spacing.xs)
                                    .semantics(mergeDescendants = true) {},
                            ) {
                                AppIcon(app.packageName, 32.dp)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        "${app.label} · ${app.match.region.name}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                    )
                                    Text(
                                        stringResource(
                                            if (bypassing) R.string.bank_card_app_bypass else R.string.bank_card_app_filtered,
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (bypassing) status.safe.content else scheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = bypassing,
                                    enabled = enabled,
                                    onCheckedChange = { bypass -> actions.onToggleBankingApp(app.packageName, bypass) },
                                )
                            }
                        }
                    }
                }
                Text(
                    stringResource(R.string.bank_card_uk_tip),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Bloker → Banki, mObywatel i eID: wykryte aplikacje i wyjątki dla każdej z nich. */
@Composable
fun BankingAppsScreen(onBack: () -> Unit, onOpenApp: (String) -> Unit) {
    val c = androidx.compose.ui.platform.LocalContext.current.appContainer
    val vm: io.github.jack4b.shield.feature.adblock.AdblockViewModel =
        androidx.lifecycle.viewmodel.compose.viewModel(factory = io.github.jack4b.shield.feature.adblock.AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val catalog by c.appCatalog.apps.collectAsStateWithLifecycle()
    val base = io.github.jack4b.shield.feature.adblock.rememberAdblockActions(vm, state)
    val (gate, pinDialog) = io.github.jack4b.shield.feature.adblock.rememberPinGate(state.settings.family)
    pinDialog()
    BankingAppsContent(
        data = NetworkData(state = state, apps = remember(catalog) { catalog?.map { it.toEntry() } }),
        actions = NetworkActions(
            onOpenApp = onOpenApp,
            onExcludeBankingApps = base.onExcludeBankingApps,
            onToggleBankingApp = { pkg, bypass ->
                if (bypass) gate.guard { vm.setBankingForceFiltered(pkg, false) } else vm.setBankingForceFiltered(pkg, true)
            },
            onStartBankingMode = base.onBankingMode,
            onResumeBankingMode = base.onResumeBankingMode,
        ),
        onBack = onBack,
    )
}

@Composable
internal fun BankingAppsContent(data: NetworkData, actions: NetworkActions, onBack: () -> Unit) {
    io.github.jack4b.shield.feature.adblock.AdblockSubpage(stringResource(R.string.blk_banks), onBack) {
        item { BankingProfileCard(data, actions, initiallyExpanded = true) }
    }
}
