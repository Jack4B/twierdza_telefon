package io.github.jack4b.shield.feature.adblock

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.adblock.DnsLink
import io.github.jack4b.shield.data.adblock.DnsTransport
import io.github.jack4b.shield.data.adblock.DnsUpstream
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.SegmentChoice
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.TechType

/** Bloker → Serwer DNS: kto odpowiada na zapytania, jak szybko i czy po drodze są zaszyfrowane. */
@Composable
fun DnsServerScreen(onBack: () -> Unit) {
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val probe by vm.dnsProbe.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    AdblockMessages(vm, state.message, snackbar)
    // Przy wejściu tylko wybrany serwer — ten, którego telefon i tak już używa. Pozostałe dopiero po „Sprawdź”.
    val active = state.vpn.status == VpnStatus.ON
    LaunchedEffect(active, state.settings.upstream, state.settings.dnsTransport, state.settings.customDoh) {
        if (active && state.settings.isDnsEncryptedEffective) vm.probeDns(listOf(state.settings.upstream))
    }
    DnsServerContent(state, probe, rememberAdblockActions(vm, state), onProbe = { vm.probeDns(DnsUpstream.entries) }, onBack = onBack, snackbar = snackbar)
}

@Composable
fun DnsServerContent(
    state: AdblockUiState,
    probe: DnsProbe,
    actions: AdblockActions,
    onProbe: () -> Unit,
    onBack: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    advancedOpen: Boolean = false,
) {
    val s = ShieldTheme.status
    val settings = state.settings
    val encrypted = settings.isDnsEncryptedEffective
    val on = state.vpn.status == VpnStatus.ON
    val upstream = stringResource(settings.upstream.label)
    var advanced by rememberSaveable { mutableStateOf(advancedOpen) }

    AdblockSubpage(stringResource(R.string.blk_dns), onBack, snackbar) {
        if (on && state.vpn.dnsViaServer) {
            item { StatusCard(Icons.Rounded.Lock, s.safe, stringResource(R.string.wg_dns_title), stringResource(R.string.wg_dns_sub)) }
        }
        item {
            val down = on && encrypted && state.vpn.dnsLink == DnsLink.ENCRYPTED_DOWN
            val fallback = on && encrypted && state.vpn.dnsLink == DnsLink.PLAIN_FALLBACK
            val answer = when {
                probe.running && settings.upstream !in probe.results -> stringResource(R.string.dnss_checking)
                settings.upstream !in probe.results -> stringResource(R.string.dnss_not_checked, upstream)
                else -> probe.results[settings.upstream]?.let { stringResource(R.string.dnss_answers, upstream, it.toInt()) }
                    ?: stringResource(R.string.dnss_no_answer, upstream)
            }
            StatusCard(
                icon = when { down || fallback -> Icons.Rounded.Warning; encrypted -> Icons.Rounded.Lock; else -> Icons.Rounded.LockOpen },
                color = when { down -> s.danger; fallback || !encrypted -> s.suspicious; else -> s.safe },
                title = stringResource(
                    when { down -> R.string.dnss_down; fallback -> R.string.dnss_fallback; encrypted -> R.string.dnss_enc; else -> R.string.dnss_plain },
                ),
                subtitle = when {
                    down -> stringResource(R.string.dnss_down_sub)
                    fallback -> stringResource(R.string.dnss_fallback_sub)
                    encrypted -> answer
                    else -> stringResource(R.string.dnss_plain_sub)
                },
            ) {
                OutlinedButton(onClick = onProbe, enabled = !probe.running, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(if (probe.running) R.string.dnss_checking else R.string.action_check))
                }
                Text(stringResource(R.string.dnss_compare_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item { SectionHeader(stringResource(R.string.dnss_who)) }
        item {
            GroupCard(Modifier.selectableGroup()) {
                // Zalecany i szyfrowane najpierw, DNS operatora na końcu.
                (DnsUpstream.entries - DnsUpstream.SYSTEM + DnsUpstream.SYSTEM).forEach { u ->
                    val selected = settings.upstream == u
                    GroupItem(Modifier.selectable(selected = selected, role = Role.RadioButton) { actions.onUpstream(u) }.padding(horizontal = Spacing.l, vertical = Spacing.m)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                            RadioButton(selected = selected, onClick = null)
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(u.label), style = MaterialTheme.typography.titleSmall)
                                Text(stringResource(u.description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (u in probe.results) {
                                val ms = probe.results[u]
                                Text(
                                    ms?.let { stringResource(R.string.dnss_ms, it.toInt()) } ?: stringResource(R.string.dnss_ms_none),
                                    style = TechType.value,
                                    color = if (ms == null) s.danger.content else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        if (selected && u == DnsUpstream.CUSTOM) CustomDohField(settings.customDoh, actions.onCustomDoh)
                    }
                }
            }
        }

        if (settings.upstream != DnsUpstream.SYSTEM) {
            item { SectionHeader(stringResource(R.string.dnss_enc_label)) }
            item {
                val options = listOf(DnsTransport.DOH to R.string.dnss_doh, DnsTransport.DOT to R.string.dnss_dot, DnsTransport.UDP to R.string.dnss_none)
                val current = if (!settings.encryptedDns) DnsTransport.UDP else settings.dnsTransport
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    SegmentChoice(
                        labels = options.map { stringResource(it.second) },
                        selected = options.indexOfFirst { it.first == current },
                        onSelect = { actions.onDnsTransport(options[it].first) },
                        minWidth = 200.dp,
                        enabled = { options[it].first != DnsTransport.DOT || settings.upstream.dotHost != null },
                    )
                    Text(
                        stringResource(
                            when (current) {
                                DnsTransport.DOH -> R.string.dnss_doh_sub
                                DnsTransport.DOT -> R.string.dnss_dot_sub
                                DnsTransport.UDP -> R.string.dnss_none_sub
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.xs),
                    )
                }
            }
        }
        if (encrypted) {
            item {
                GroupCard {
                    SwitchRow(
                        title = stringResource(R.string.ab_strict_dns_title),
                        subtitle = stringResource(R.string.ab_strict_dns_desc),
                        checked = settings.strictEncryptedDns,
                        onCheckedChange = actions.onStrictDns,
                    )
                }
            }
        }
        item {
            GroupCard {
                ListRow(
                    title = stringResource(R.string.dnss_adv),
                    subtitle = stringResource(R.string.dnss_adv_sub),
                    trailing = { Icon(if (advanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null) },
                    modifier = Modifier.clickable { advanced = !advanced },
                )
                if (advanced) {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(stringResource(R.string.ab_48), style = MaterialTheme.typography.titleSmall)
                        val options = listOf(0 to R.string.ab_49, 60 to R.string.ab_cache_1m, 300 to R.string.ab_cache_5m)
                        SegmentChoice(
                            labels = options.map { stringResource(it.second) },
                            selected = options.indexOfFirst { it.first == settings.cacheSeconds }.takeIf { it >= 0 },
                            onSelect = { actions.onCacheSeconds(options[it].first) },
                            minWidth = 290.dp,
                        )
                    }
                    SwitchRow(stringResource(R.string.ab_46), settings.ipv6, actions.onIpv6, stringResource(R.string.ab_47))
                    SwitchRow(stringResource(R.string.ab_50), settings.nxdomain, actions.onNxdomain, stringResource(R.string.ab_51))
                }
            }
        }
    }
}
