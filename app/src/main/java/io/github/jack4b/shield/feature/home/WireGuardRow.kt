package io.github.jack4b.shield.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.wireguard.WireGuardSettings
import io.github.jack4b.shield.feature.wireguard.WgQuick
import io.github.jack4b.shield.ui.components.GlassCard
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

/** WireGuard na Starcie: zapisane serwery i to, co się teraz dzieje z połączeniem. */
data class WgHome(val settings: WireGuardSettings, val quick: WgQuick)

/**
 * Szybkie włączanie WireGuarda na Starcie, widoczne od pierwszego dodanego serwera. Przełącznik łączy i rozłącza;
 * dotknięcie nazwy rozwija listę serwerów, a wybór serwera od razu z nim łączy.
 */
@Composable
internal fun WireGuardRow(
    wg: WgHome,
    onToggle: (Boolean) -> Unit,
    onConnect: (String) -> Unit,
    onOpen: () -> Unit,
) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    val servers = wg.settings.servers
    val active = wg.settings.active
    // Bez wybranego serwera dotknięcie też musi dać wybór, nawet gdy na liście jest tylko jeden.
    val pick = servers.size > 1 || active == null
    val stateText = stringResource(
        when (wg.quick) {
            WgQuick.NO_SERVER -> R.string.wg_pick
            WgQuick.OFF -> R.string.wg_state_off
            WgQuick.STOPPED -> R.string.wg_state_stopped
            WgQuick.CONNECTING -> R.string.wg_state_connecting
            WgQuick.ON -> R.string.wg_state_on
            WgQuick.DOWN -> R.string.wg_state_down
        },
    )
    val stateColor = when (wg.quick) {
        WgQuick.ON -> s.safe.content
        WgQuick.DOWN -> s.danger.content
        WgQuick.CONNECTING, WgQuick.STOPPED -> s.suspicious.content
        else -> scheme.onSurfaceVariant
    }
    GlassCard(RoundedCornerShape(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clickable(role = Role.Button, onClickLabel = stringResource(if (pick) R.string.wg_pick else R.string.wg_open)) {
                            if (pick) menu = true else onOpen()
                        }
                        .padding(start = 16.dp, end = Spacing.s, top = 10.dp, bottom = 10.dp),
                ) {
                    Icon(Icons.Rounded.VpnKey, null, tint = if (wg.quick == WgQuick.ON) s.safe.content else scheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text(active?.name ?: stringResource(R.string.wg_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (active == null) stateText else stringResource(R.string.wg_home_state, stateText),
                            style = MaterialTheme.typography.bodySmall,
                            color = stateColor,
                        )
                    }
                    if (pick) Icon(Icons.Rounded.KeyboardArrowDown, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    WireGuardMenuItems(wg, onConnect = { menu = false; onConnect(it) }, onOpen = { menu = false; onOpen() })
                }
            }
            if (active != null) {
                val label = stringResource(R.string.och_toggle_cd, stringResource(R.string.wg_title))
                Switch(
                    checked = wg.quick.running,
                    onCheckedChange = onToggle,
                    modifier = Modifier.padding(end = 16.dp).semantics { contentDescription = label },
                )
            }
        }
    }
}

/** Zawartość rozwijanej listy, osobno, żeby dało się ją pokazać na zrzucie. */
@Composable
internal fun WireGuardMenuItems(wg: WgHome, onConnect: (String) -> Unit, onOpen: () -> Unit) {
    wg.settings.servers.forEach { server ->
        DropdownMenuItem(
            text = {
                Column(Modifier.padding(vertical = 6.dp)) {
                    Text(server.name)
                    Text(
                        stringResource(if (server.everything) R.string.wg_route_all else R.string.wg_route_some),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            onClick = { onConnect(server.id) },
            leadingIcon = {
                if (server.id == wg.settings.activeId) Icon(Icons.Rounded.Check, stringResource(R.string.wg_selected_cd))
            },
        )
    }
    HorizontalDivider()
    DropdownMenuItem(
        text = { Text(stringResource(R.string.wg_home_manage)) },
        onClick = onOpen,
        leadingIcon = { Icon(Icons.Rounded.Tune, null) },
    )
}
