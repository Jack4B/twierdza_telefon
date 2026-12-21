package io.github.jack4b.shield.feature.adblock

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.adblock.NetworkProtections
import io.github.jack4b.shield.data.adblock.ProtectionLevel
import io.github.jack4b.shield.data.adblock.TrustedWifiEntry
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.SegmentChoice
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

/** Bloker → Ochrona sieci: poziom jednym tapnięciem albo dziewięć zabezpieczeń po kolei. */
@Composable
fun NetworkProtectionScreen(onBack: () -> Unit) {
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    AdblockMessages(vm, state.message, snackbar)
    NetworkProtectionContent(state, rememberAdblockActions(vm, state), onBack, snackbar)
}

@Composable
fun NetworkProtectionContent(
    state: AdblockUiState,
    actions: AdblockActions,
    onBack: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val settings = state.settings
    val protections = NetworkProtections.of(settings)
    val level = ProtectionLevel.of(settings)
    AdblockSubpage(stringResource(R.string.blk_protect), onBack, snackbar) {
        item {
            GroupCard {
                GroupItem(Modifier.padding(Spacing.l)) {
                    TechLabel(stringResource(R.string.prot_level))
                    SegmentChoice(
                        labels = ProtectionLevel.entries.map { stringResource(it.label()) },
                        selected = level?.ordinal,
                        onSelect = { i -> ProtectionLevel.entries[i].let { if (it != level) actions.onProtections(it.applied(settings.httpsFiltering)) } },
                    )
                    Text(
                        when (level) {
                            ProtectionLevel.BASIC -> stringResource(R.string.prot_basic_sub)
                            ProtectionLevel.RECOMMENDED -> stringResource(R.string.prot_recommended_sub)
                            ProtectionLevel.MAXIMUM -> stringResource(R.string.prot_max_sub)
                            null -> stringResource(R.string.prot_custom_sub, protections.active, protections.total)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item { SectionHeader(stringResource(R.string.prot_sec_scam)) }
        item {
            GroupCard {
                SwitchRow(stringResource(R.string.prot_feeds), settings.securityFeeds, actions.onSecurity, stringResource(R.string.prot_feeds_sub))
                SwitchRow(stringResource(R.string.prot_nrd), protections.freshDomains, actions.onNrdEnabled, stringResource(R.string.prot_nrd_sub))
                SwitchRow(stringResource(R.string.prot_anomaly), settings.anomalyGuard, actions.onAnomalyGuard, stringResource(R.string.prot_anomaly_sub))
            }
        }

        item { SectionHeader(stringResource(R.string.prot_sec_bypass)) }
        item {
            GroupCard {
                SwitchRow(stringResource(R.string.prot_cname), settings.cnameUncloaking, actions.onCnameUncloaking, stringResource(R.string.prot_cname_sub))
                SwitchRow(stringResource(R.string.prot_doh), settings.blockBrowserDoh, actions.onBlockBrowserDoh, stringResource(R.string.prot_doh_sub))
                // Wyłączenie zapory po cichu zatrzymałoby czyszczenie stron, więc wtedy przełącznik jest zablokowany i mówi dlaczego.
                val neededByHttps = settings.httpsFiltering && settings.fullFirewall
                SwitchRow(
                    title = stringResource(R.string.prot_fw),
                    checked = settings.fullFirewall,
                    onCheckedChange = actions.onFullFirewall,
                    subtitle = stringResource(if (neededByHttps) R.string.prot_fw_https else R.string.prot_fw_sub),
                    enabled = !neededByHttps,
                )
                if (settings.fullFirewall) {
                    SwitchRow(stringResource(R.string.ab_sni_title), settings.sniBlocking, actions.onSniBlocking, stringResource(R.string.ab_sni_desc))
                    SwitchRow(stringResource(R.string.ab_quic_title), settings.blockQuic, actions.onBlockQuic, stringResource(R.string.ab_quic_desc))
                }
            }
        }

        item { SectionHeader(stringResource(R.string.prot_sec_wifi)) }
        item {
            GroupCard {
                SwitchRow(stringResource(R.string.prot_wifi), settings.publicWifiGuard, actions.onPublicWifiGuard, stringResource(R.string.prot_wifi_sub))
                if (settings.publicWifiGuard) TrustedWifiSection(state, actions)
                SwitchRow(stringResource(R.string.prot_rebind), settings.dnsRebindingGuard, actions.onDnsRebindingGuard, stringResource(R.string.prot_rebind_sub))
                SwitchRow(stringResource(R.string.prot_newapps), settings.blockNewApps, actions.onBlockNewApps, stringResource(R.string.prot_newapps_sub))
            }
        }
    }
}

/** Zaufane sieci Wi-Fi: lista z edycją, „Zaufaj tej sieci” dla bieżącej i ręczne dodawanie. */
@Composable
private fun TrustedWifiSection(state: AdblockUiState, actions: AdblockActions) {
    val settings = state.settings
    val currentWifi = state.vpn.currentWifiId
    val entries = remember(settings.trustedWifiNetworks) { settings.trustedWifiEntries }
    var editing by remember { mutableStateOf<TrustedWifiEntry?>(null) }

    editing?.let { entry ->
        TrustedWifiDialog(
            initial = entry,
            onDismiss = { editing = null },
            onSave = { id, ssid, note, replaceRaw ->
                actions.onSaveTrustedWifi(id, ssid, note, replaceRaw)
                editing = null
            },
            onRemove = entry.raw.takeIf { it.isNotEmpty() }?.let { raw -> { actions.onRemoveTrustedWifi(raw); editing = null } },
        )
    }

    GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.wg_trusted_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(if (entries.isEmpty()) R.string.wg_trusted_empty else R.string.wg_trusted_sub),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        entries.forEach { entry ->
            val label = entry.displayLabel()
            val activeNow = currentWifi != null && entry.matches(currentWifi)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.fillMaxWidth().clickable { editing = entry },
            ) {
                Icon(Icons.Rounded.Wifi, null, Modifier.size(18.dp), tint = if (activeNow) ShieldTheme.status.safe.content else ShieldTheme.muted)
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.bodyMedium)
                    entry.technicalSubtitle()?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                IconButton(onClick = { actions.onRemoveTrustedWifi(entry.raw.ifEmpty { entry.id }) }) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.wg_remove_cd, label), Modifier.size(18.dp))
                }
            }
        }
        if (!currentWifi.isNullOrBlank() && !settings.isTrustedWifi(currentWifi)) {
            FilledTonalButton(
                onClick = {
                    val technicalOnly = currentWifi.startsWith("Wi-Fi ", ignoreCase = true)
                    editing = TrustedWifiEntry(id = currentWifi, ssid = if (technicalOnly) "" else currentWifi)
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.wg_trust_current, currentWifi)) }
        }
        OutlinedButton(onClick = { editing = TrustedWifiEntry(id = "") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
            Text(stringResource(R.string.wg_add_manual), modifier = Modifier.padding(start = Spacing.s))
        }
    }
}
