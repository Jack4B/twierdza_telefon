package io.github.jack4b.shield.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.feature.calls.rememberCallShieldAccess
import io.github.jack4b.shield.feature.messages.rememberMessageAccess
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.ui.components.TopLevelScaffold
import io.github.jack4b.shield.ui.components.rememberClipboard
import io.github.jack4b.shield.ui.theme.MonoStyle
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

@Composable
fun HomeScreen(
    onCheckLink: (String) -> Unit,
    onOpenCallShield: () -> Unit,
    onOpenMessageShield: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenService: (ExternalService) -> Unit = {},
) {
    val viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val access = rememberCallShieldAccess(onRoleGranted = { viewModel.setCallShieldEnabled(true) })
    val messageAccess = rememberMessageAccess()
    HomeContent(
        state = state.copy(callRoleHeld = access.roleHeld, messageAccessGranted = messageAccess.granted),
        onCheckLink = onCheckLink,
        onLinkShieldToggle = viewModel::setLinkShieldEnabled,
        onCallShieldToggle = { enabled ->
            if (enabled && !access.roleHeld) access.requestRole() else viewModel.setCallShieldEnabled(enabled)
        },
        onSetupCallShield = access.requestRole,
        onOpenCallShield = onOpenCallShield,
        onMessageShieldToggle = { enabled ->
            if (enabled && !messageAccess.granted) messageAccess.openSettings() else viewModel.setMessageShieldEnabled(enabled)
        },
        onSetupMessageShield = messageAccess.openSettings,
        onOpenMessageShield = onOpenMessageShield,
        onOpenHistory = onOpenHistory,
        onOpenService = onOpenService,
    )
}

@Composable
fun HomeContent(
    state: HomeUiState,
    onCheckLink: (String) -> Unit,
    onLinkShieldToggle: (Boolean) -> Unit,
    onCallShieldToggle: (Boolean) -> Unit = {},
    onSetupCallShield: () -> Unit = {},
    onOpenCallShield: () -> Unit = {},
    onMessageShieldToggle: (Boolean) -> Unit = {},
    onSetupMessageShield: () -> Unit = {},
    onOpenMessageShield: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenService: (ExternalService) -> Unit = {},
) {
    TopLevelScaffold(title = "Tarcza") { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.cardGap),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item { StatusHero(state, onEnable = { onLinkShieldToggle(true) }, onOpenHistory = onOpenHistory) }
            item { QuickLinkCheck(onCheckLink) }
            if (state.feedEntries == 0) {
                item { BoostTip(onClick = { onOpenService(ExternalService.CERT_POLSKA) }) }
            }
            item { SectionHeader("Moduły ochrony") }
            item {
                ModuleCard(
                    icon = Icons.Rounded.Link,
                    title = "Linki",
                    description = "Sprawdzanie przez „Otwórz za pomocą”, „Udostępnij” i zaznaczenie tekstu." +
                        if (state.feedEntries > 0) " Baza phishingu: ${state.feedEntries} adresów." else "",
                    status = state.linkShield,
                    onToggle = onLinkShieldToggle,
                )
            }
            item {
                ModuleCard(
                    icon = Icons.Rounded.Call,
                    title = "Połączenia",
                    description = if (state.callShield == ModuleStatus.NEEDS_SETUP) {
                        "Blokowanie spamu przed pierwszym dzwonkiem. Wymaga jednej zgody systemu."
                    } else {
                        "Reguły, wyjątki dla kontaktów i powtórnych połączeń."
                    },
                    status = state.callShield,
                    onToggle = onCallShieldToggle,
                    onSetup = onSetupCallShield,
                    onClick = onOpenCallShield,
                )
            }
            item {
                ModuleCard(
                    icon = Icons.Rounded.Sms,
                    title = "Wiadomości",
                    description = if (state.messageShield == ModuleStatus.NEEDS_SETUP) {
                        "Ostrzeżenia o oszustwach w SMS-ach i komunikatorach. Wymaga dostępu do powiadomień."
                    } else {
                        "Analiza SMS-ów i komunikatorów na telefonie: linki, prośby o BLIK, dopłaty."
                    },
                    status = state.messageShield,
                    onToggle = onMessageShieldToggle,
                    onSetup = onSetupMessageShield,
                    onClick = onOpenMessageShield,
                )
            }
            item { HowToTip() }
        }
    }
}

@Composable
private fun StatusHero(state: HomeUiState, onEnable: () -> Unit, onOpenHistory: () -> Unit) {
    val active = state.activeCount > 0
    val color = if (active) ShieldTheme.status.safe else ShieldTheme.status.suspicious
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = color.container, contentColor = color.content),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xl),
            modifier = Modifier.padding(Spacing.xxl),
        ) {
            Icon(if (active) Icons.Rounded.Shield else Icons.Rounded.GppMaybe, null, Modifier.size(56.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    if (active) "Ochrona aktywna" else "Ochrona wyłączona",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    "Aktywne moduły: ${state.activeCount} z ${state.availableCount} dostępnych · działa offline",
                    style = MaterialTheme.typography.bodyMedium,
                )
                val today = listOfNotNull(
                    state.blockedToday.takeIf { it > 0 }?.let { "$it ${callsWord(it)}" },
                    state.flaggedToday.takeIf { it > 0 }?.let { "$it ${messagesWord(it)}" },
                )
                if (today.isNotEmpty()) {
                    // Zwykły klikalny tekst (nie TextButton) — przy dużej czcionce zawija się bez ucinania.
                    Text(
                        "Dziś zatrzymano: ${today.joinToString(", ")} →",
                        style = MaterialTheme.typography.labelLarge,
                        color = color.content,
                        modifier = Modifier
                            .padding(top = Spacing.xs)
                            .clip(MaterialTheme.shapes.small)
                            .clickable(onClick = onOpenHistory)
                            .padding(vertical = Spacing.xs),
                    )
                }
                if (!active) {
                    Button(onClick = onEnable, modifier = Modifier.padding(top = Spacing.s)) { Text("Włącz ochronę linków") }
                }
            }
        }
    }
}

@Composable
private fun QuickLinkCheck(onCheckLink: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val clipboard = rememberClipboard()
    val submit = { if (text.isNotBlank()) onCheckLink(text.trim()).also { text = "" } }

    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Text("Sprawdź link", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Wklej link lub treść SMS-a") },
                singleLine = true,
                textStyle = MonoStyle,
                trailingIcon = {
                    when {
                        text.isNotEmpty() -> IconButton(onClick = { text = "" }) { Icon(Icons.Rounded.Close, "Wyczyść") }
                        // Jedno dotknięcie: wklej ze schowka i od razu sprawdź.
                        clipboard.hasText -> IconButton(onClick = { clipboard.read()?.let(onCheckLink) }) {
                            Icon(Icons.Rounded.ContentPaste, "Sprawdź ze schowka")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            if (text.isBlank() && clipboard.hasText) {
                FilledTonalButton(
                    onClick = { clipboard.read()?.let(onCheckLink) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.ContentPaste, null, Modifier.size(18.dp))
                    Text("  Sprawdź ze schowka")
                }
            } else {
                Button(
                    onClick = submit,
                    enabled = text.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(18.dp))
                    Text("  Sprawdź")
                }
            }
        }
    }
}

@Composable
private fun ModuleCard(
    icon: ImageVector,
    title: String,
    description: String,
    status: ModuleStatus,
    onToggle: ((Boolean) -> Unit)? = null,
    onSetup: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val s = ShieldTheme.status
    val badge = when (status) {
        ModuleStatus.ACTIVE -> StatusVisual("Aktywny", Icons.Rounded.Shield, s.safe)
        ModuleStatus.OFF -> StatusVisual("Wyłączony", Icons.Rounded.GppMaybe, s.suspicious)
        ModuleStatus.NEEDS_SETUP -> StatusVisual("Nieaktywny", Icons.Rounded.GppMaybe, s.suspicious)
        ModuleStatus.COMING_SOON -> StatusVisual("Wkrótce", Icons.Rounded.TipsAndUpdates, s.unknown)
    }
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        // Układ odporny na dużą czcionkę: tytuł + plakietka w kolumnie, opis na pełną szerokość.
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                IconBubble(icon)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    StatusBadge(badge)
                }
                when {
                    status == ModuleStatus.NEEDS_SETUP && onSetup != null -> FilledTonalButton(onClick = onSetup) { Text("Włącz") }
                    onToggle != null && status != ModuleStatus.COMING_SOON ->
                        Switch(checked = status == ModuleStatus.ACTIVE, onCheckedChange = onToggle)
                }
            }
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Zachęta do pobrania polskiej listy ostrzeżeń — największy zysk ochrony jednym dotknięciem. */
@Composable
private fun BoostTip(onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(Spacing.l), horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Download, null)
            Column(Modifier.weight(1f)) {
                Text("Wzmocnij ochronę linków", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Pobierz listę ostrzeżeń CERT Polska — 130 tys. polskich stron wyłudzających dane, sprawdzanych offline. Bez klucza.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

private fun plural(n: Int, one: String, few: String, many: String): String = when {
    n == 1 -> one
    n % 10 in 2..4 && n % 100 !in 12..14 -> few
    else -> many
}

private fun callsWord(n: Int) = plural(n, "połączenie", "połączenia", "połączeń")

private fun messagesWord(n: Int) = plural(n, "wiadomość", "wiadomości", "wiadomości")

@Composable
private fun HowToTip() {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.s, bottom = Spacing.l),
    ) {
        Row(Modifier.padding(Spacing.l), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Icon(Icons.AutoMirrored.Rounded.Send, null)
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text("Najszybciej: prosto z SMS-a", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Przytrzymaj link → Udostępnij → Tarcza. Albo zaznacz tekst → „Sprawdź w Tarczy”. " +
                        "Wynik pojawi się od razu, bez wychodzenia z wiadomości.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
