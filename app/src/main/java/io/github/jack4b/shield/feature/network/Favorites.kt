package io.github.jack4b.shield.feature.network

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.feature.adblock.AppEntry
import io.github.jack4b.shield.feature.adblock.AppMode
import io.github.jack4b.shield.feature.adblock.AppsActions
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.segmentBackground
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

/**
 * Ulubione aplikacje (0.34): te, których ustawienia zmienia się najczęściej — internet tak/nie i filtr tak/nie
 * jednym dotknięciem, bez wchodzenia w szczegóły. Gwiazdka w szczegółach aplikacji dodaje / usuwa.
 */
@Composable
internal fun FavoritesCard(apps: List<AppEntry>, settings: AdblockSettings, actions: AppsActions, onOpenApp: (String) -> Unit) {
    GroupCard {
        apps.forEach { app -> androidx.compose.runtime.key(app.packageName) {
            val mode = modeOf(settings, app.packageName)
            val s = ShieldTheme.status
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier
                    .fillMaxWidth()
                    .segmentBackground()
                    .clickable { onOpenApp(app.packageName) }
                    .padding(horizontal = 14.dp, vertical = Spacing.s),
            ) {
                io.github.jack4b.shield.data.apps.AppIcon(app.packageName, 36.dp)
                Column(Modifier.weight(1f)) {
                    Text(app.label, style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(mode.label),
                        style = MaterialTheme.typography.bodySmall,
                        color = when (mode) {
                            AppMode.BLOCKED -> s.danger.content
                            AppMode.WIFI_ONLY -> MaterialTheme.colorScheme.primary
                            AppMode.BYPASS -> s.suspicious.content
                            AppMode.FILTERED -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                val internetOn = mode != AppMode.BLOCKED
                ToggleCell(
                    icon = if (internetOn) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                    label = stringResource(R.string.fav_internet),
                    on = internetOn,
                    onColor = MaterialTheme.colorScheme.primary,
                    offColor = s.danger.content,
                    onClick = { actions.onMode(app.packageName, if (internetOn) AppMode.BLOCKED else AppMode.FILTERED) },
                )
                // Bez internetu filtr nie ma znaczenia — przełącznik nieaktywny (najpierw przywróć internet).
                val filterOn = mode != AppMode.BYPASS
                ToggleCell(
                    enabled = mode != AppMode.BLOCKED,
                    icon = if (filterOn) Icons.Rounded.FilterAlt else Icons.Rounded.FilterAltOff,
                    label = stringResource(R.string.fav_filter),
                    on = filterOn,
                    onColor = MaterialTheme.colorScheme.primary,
                    offColor = s.suspicious.content,
                    onClick = { actions.onMode(app.packageName, if (filterOn) AppMode.BYPASS else AppMode.FILTERED) },
                )
            }
        } }
    }
}

/** Przełącznik z ikoną i podpisem (stan „wł./wył.” dla TalkBacka). */
@Composable
private fun ToggleCell(icon: ImageVector, label: String, on: Boolean, onColor: Color, offColor: Color, enabled: Boolean = true, onClick: () -> Unit) {
    val state = stringResource(if (on) R.string.fav_on else R.string.fav_off)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        color = if (on) MaterialTheme.colorScheme.surfaceContainerHighest else (if (offColor == ShieldTheme.status.danger.content) ShieldTheme.status.danger.container else ShieldTheme.status.suspicious.container),
        modifier = Modifier.semantics {
            role = Role.Switch
            stateDescription = state
        },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            modifier = Modifier
                .widthIn(min = 64.dp)
                .heightIn(min = 52.dp)
                .alpha(if (enabled) 1f else 0.4f)
                .padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = if (on) onColor else offColor)
            Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
        }
    }
}

/** Ulubione w kolejności alfabetycznej (tylko zainstalowane). */
internal fun favoriteEntries(apps: List<AppEntry>?, settings: AdblockSettings): List<AppEntry> =
    apps.orEmpty().filter { it.packageName in settings.favoriteApps }.sortedBy { it.label.lowercase() }

@Composable
internal fun FavoritesHint() {
    Box(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs)) {
        Text(stringResource(R.string.fav_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
