package io.github.jack4b.shield.feature.settings

import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.ui.components.fits
import androidx.compose.foundation.layout.BoxWithConstraints
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.BuildConfig
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.KeyRequirement
import io.github.jack4b.shield.data.services.ServiceArea
import io.github.jack4b.shield.data.services.ServiceKind
import io.github.jack4b.shield.data.settings.ThemeMode
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.ui.components.TopLevelScaffold
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

@Composable
fun SettingsScreen(
    onOpenService: (ExternalService) -> Unit,
    onOpenCallShield: () -> Unit,
    onOpenMessageShield: () -> Unit,
    onOpenScanner: () -> Unit = {},
    onOpenLinks: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenAdblock: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
) {
    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SettingsContent(
        state = state,
        onOpenService = onOpenService,
        onOpenCallShield = onOpenCallShield,
        onOpenMessageShield = onOpenMessageShield,
        onOpenScanner = onOpenScanner,
        onOpenLinks = onOpenLinks,
        onOpenDiagnostics = onOpenDiagnostics,
        onOpenAdblock = onOpenAdblock,
        onOpenNotifications = onOpenNotifications,
        autoRefresh = { AutoRefreshCardConnected(state.settings) },
        backup = { BackupSection() },
        onThemeMode = viewModel::setThemeMode,
        onDynamicColor = viewModel::setDynamicColor,
        onLinkShield = viewModel::setLinkShieldEnabled,
    )
}

@Composable
fun SettingsContent(
    state: SettingsUiState,
    onOpenService: (ExternalService) -> Unit,
    onOpenCallShield: () -> Unit = {},
    onOpenMessageShield: () -> Unit = {},
    onOpenScanner: () -> Unit = {},
    onOpenLinks: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenAdblock: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    autoRefresh: (@Composable () -> Unit)? = null,
    backup: (@Composable () -> Unit)? = null,
    onThemeMode: (ThemeMode) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onLinkShield: (Boolean) -> Unit,
) {
    val settings = state.settings
    TopLevelScaffold(title = "Ustawienia") { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item { SectionHeader("Ochrona") }
            item {
                SettingsCard {
                    ListRow(
                        title = "Test działania",
                        subtitle = "Sprawdza każdy moduł na tym telefonie i prowadzi do naprawy",
                        leading = { IconBubble(Icons.Rounded.TaskAlt, size = 40) },
                        modifier = Modifier.clickable(onClick = onOpenDiagnostics),
                    )
                    ListRow(
                        title = "Linki",
                        subtitle = "Otwórz za pomocą, Udostępnij, domyślna przeglądarka (jak URLCheck)",
                        leading = { IconBubble(Icons.Rounded.Link, size = 40) },
                        trailing = { Switch(settings.linkShieldEnabled, onCheckedChange = onLinkShield) },
                        modifier = Modifier.clickable(onClick = onOpenLinks),
                    )
                    Divider()
                    ListRow(
                        title = "Połączenia",
                        subtitle = "Filtrowanie, wyjątki, akcja dla spamu, powiadomienia",
                        leading = { IconBubble(Icons.Rounded.Call, size = 40) },
                        modifier = Modifier.clickable(onClick = onOpenCallShield),
                    )
                    Divider()
                    ListRow(
                        title = "Wiadomości",
                        subtitle = "Ostrzeżenia o oszustwach w SMS-ach i komunikatorach",
                        leading = { IconBubble(Icons.Rounded.Sms, size = 40) },
                        modifier = Modifier.clickable(onClick = onOpenMessageShield),
                    )
                    ListRow(
                        title = "Bloker reklam",
                        subtitle = "Reklamy, trackery i strony oszustów w każdej aplikacji (VPN tylko dla DNS)",
                        leading = { IconBubble(Icons.Rounded.Block, size = 40) },
                        modifier = Modifier.clickable(onClick = onOpenAdblock),
                    )
                    ListRow(
                        title = "Skaner",
                        subtitle = "Aplikacje, pliki i nowe instalacje — znane złośliwe oprogramowanie, offline",
                        leading = { IconBubble(Icons.Rounded.BugReport, size = 40) },
                        modifier = Modifier.clickable(onClick = onOpenScanner),
                    )
                }
            }

            item { SectionHeader("Serwisy zewnętrzne") }
            item {
                Text(
                    "Wszystkie opcjonalne. Bez Twojej akcji Tarcza nie wysyła niczego. Klucze API są szyfrowane i zostają na tym telefonie.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                )
            }
            autoRefresh?.let { slot -> item(key = "auto_refresh") { slot() } }
            ServiceKind.entries.forEach { kind ->
                val services = ExternalService.entries.filter { it.kind == kind }.sortedBy { !it.implemented }
                item(key = "kind_${kind.name}") {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs), modifier = Modifier.padding(top = Spacing.s)) {
                        Text(kind.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = Spacing.xs))
                        Text(
                            kind.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = Spacing.xs),
                        )
                    }
                }
                item(key = "list_${kind.name}") {
                  BoxWithConstraints {
                    // Wąski ekran / duża czcionka: status pod nazwą, żeby nazwy serwisów nie łamały się w środku słowa.
                    val wide = fits(maxWidth, 380.dp)
                    SettingsCard {
                        services.forEachIndexed { index, service ->
                            if (index > 0) Divider()
                            val status = serviceStatus(
                                service,
                                service in state.savedKeys,
                                service in settings.serviceConsent,
                                state.feedEntries[service],
                            )
                            ListRow(
                                title = service.displayName,
                                subtitle = serviceSubtitle(service, state.feedEntries[service]),
                                leading = { IconBubble(service.icon(), size = 40) },
                                trailing = if (wide) ({ StatusBadge(status) }) else null,
                                supporting = if (wide) null else ({ StatusBadge(status, Modifier.padding(top = Spacing.xs)) }),
                                modifier = Modifier.clickable { onOpenService(service) },
                            )
                        }
                    }
                  }
                }
            }

            item {
                SettingsCard {
                    ListRow(
                        title = "Powiadomienia",
                        subtitle = "Co Tarcza pokazuje: połączenia, aplikacje, bloker, podsumowanie tygodnia",
                        leading = { IconBubble(Icons.Rounded.Notifications, size = 40) },
                        modifier = Modifier.clickable(onClick = onOpenNotifications),
                    )
                }
            }

            item { SectionHeader("Wygląd") }
            item {
                SettingsCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text("Motyw", style = MaterialTheme.typography.titleMedium)
                        val modes = listOf(ThemeMode.DARK to "Ciemny", ThemeMode.SYSTEM to "Systemowy", ThemeMode.LIGHT to "Jasny")
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            modes.forEachIndexed { i, (mode, label) ->
                                SegmentedButton(
                                    selected = settings.themeMode == mode,
                                    onClick = { onThemeMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                                ) { Text(label) }
                            }
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Divider()
                        ListRow(
                            title = "Kolory z tapety",
                            subtitle = "Material You. Kolory statusów zostają stałe.",
                            leading = { IconBubble(Icons.Rounded.Palette, size = 40) },
                            trailing = { Switch(settings.dynamicColor, onCheckedChange = onDynamicColor) },
                            modifier = Modifier.clickable { onDynamicColor(!settings.dynamicColor) },
                        )
                    }
                }
            }

            backup?.let { slot ->
                item { SectionHeader("Kopia zapasowa") }
                item { slot() }
            }

            item { SectionHeader("Prywatność") }
            item {
                SettingsCard {
                    ListRow(
                        title = "Zero telemetrii",
                        subtitle = "Brak konta, reklam i analityki. Historia i reguły zostają na urządzeniu.",
                        leading = { IconBubble(Icons.Rounded.CloudOff, size = 40) },
                        trailing = null,
                    )
                    Divider()
                    ListRow(
                        title = "Bez kopii zapasowej w chmurze",
                        subtitle = "Dane aplikacji są wyłączone z backupu Google i transferu między urządzeniami.",
                        leading = { IconBubble(Icons.Rounded.Lock, size = 40) },
                        trailing = null,
                    )
                }
            }

            item { SectionHeader("O aplikacji") }
            item {
                SettingsCard {
                    ListRow(
                        title = "Tarcza ${BuildConfig.VERSION_NAME}",
                        subtitle = "Wolne oprogramowanie · licencja GPL-3.0-or-later",
                        leading = { IconBubble(Icons.Rounded.Shield, size = 40) },
                        trailing = null,
                    )
                    Divider()
                    ListRow(
                        title = "Kod źródłowy",
                        subtitle = "github.com/jack4b/twierdza_telefon",
                        leading = { IconBubble(Icons.Rounded.Code, size = 40) },
                        trailing = null,
                    )
                }
            }
            item { Text("", modifier = Modifier.padding(bottom = Spacing.xl)) }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) = GroupCard(content = content)

@Composable
private fun Divider() = Unit

fun ExternalService.icon(): ImageVector = when {
    area == ServiceArea.CALLS -> Icons.Rounded.Call
    area == ServiceArea.IP -> Icons.Rounded.Dns
    kind == ServiceKind.FEED -> Icons.Rounded.RssFeed
    else -> Icons.Rounded.Cloud
}

private fun serviceSubtitle(service: ExternalService, feedEntries: Int?): String {
    val key = when (service.keyRequirement) {
        KeyRequirement.REQUIRED -> "darmowy klucz API"
        KeyRequirement.OPTIONAL -> "klucz opcjonalny"
        KeyRequirement.NONE -> "bez klucza"
    }
    val size = feedEntries?.let { " · ${"%,d".format(it).replace(',', ' ')} wpisów" }.orEmpty()
    return "${service.area.label} · $key$size"
}

/** Status serwisu — wspólny dla listy i ekranu szczegółów. */
@Composable
fun serviceStatus(service: ExternalService, hasKey: Boolean, consent: Boolean, feedEntries: Int? = null): StatusVisual {
    val s = ShieldTheme.status
    return when {
        service.feed && service.implemented && !(service.keyRequirement == KeyRequirement.REQUIRED && !hasKey) && feedEntries == null ->
            StatusVisual("Nie pobrano", Icons.Rounded.Download, s.unknown)
        !service.implemented && hasKey -> StatusVisual("Klucz zapisany", Icons.Rounded.Key, s.unknown)
        !service.implemented -> StatusVisual("Wkrótce", Icons.Rounded.TipsAndUpdates, s.unknown)
        service.keyRequirement == KeyRequirement.REQUIRED && !hasKey -> StatusVisual("Brak klucza", Icons.Rounded.Key, s.unknown)
        consent -> StatusVisual("Aktywny", Icons.Rounded.Cloud, s.safe)
        else -> StatusVisual("Wyłączony", Icons.Rounded.CloudOff, s.suspicious)
    }
}
