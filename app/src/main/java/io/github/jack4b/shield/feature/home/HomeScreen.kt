package io.github.jack4b.shield.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.feature.calls.rememberCallShieldAccess
import io.github.jack4b.shield.feature.messages.rememberMessageAccess
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.rememberClipboard
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

@Composable
fun HomeScreen(
    onCheckLink: (String) -> Unit,
    onOpenCallShield: () -> Unit,
    onOpenMessageShield: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenService: (ExternalService) -> Unit = {},
    onOpenScanner: () -> Unit = {},
    onOpenLinks: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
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
        onOpenScanner = onOpenScanner,
        onOpenLinks = onOpenLinks,
        onOpenDiagnostics = onOpenDiagnostics,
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
    onOpenScanner: () -> Unit = {},
    onOpenLinks: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
) {
    Scaffold(contentWindowInsets = WindowInsets(0), topBar = { HomeTopBar() }) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.s, bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item { StatusHero(state, onEnable = { onLinkShieldToggle(true) }, onOpenHistory = onOpenHistory) }
            item { QuickLinkCheck(onCheckLink) }
            if (state.feedEntries == 0) {
                item { BoostTip(onClick = { onOpenService(ExternalService.CERT_POLSKA) }) }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    SectionHeader("Moduły ochrony", Modifier.padding(start = 0.dp))
                    GroupCard {
                        ModuleRow(
                            icon = Icons.Rounded.Link,
                            title = "Linki",
                            description = if (state.feedEntries > 0) {
                                "Offline + bazy phishingu: ${formatCount(state.feedEntries)} wpisów"
                            } else {
                                "Udostępnij, Otwórz za pomocą, zaznacz tekst"
                            },
                            status = state.linkShield,
                            onToggle = onLinkShieldToggle,
                            onClick = onOpenLinks,
                        )
                        ModuleRow(
                            icon = Icons.Rounded.Call,
                            title = "Połączenia",
                            description = if (state.callShield == ModuleStatus.NEEDS_SETUP) "Wymaga jednej zgody systemu" else "Reguły, kontakty, powtórne połączenia",
                            status = state.callShield,
                            onToggle = onCallShieldToggle,
                            onSetup = onSetupCallShield,
                            onClick = onOpenCallShield,
                        )
                        ModuleRow(
                            icon = Icons.Rounded.Sms,
                            title = "Wiadomości",
                            description = if (state.messageShield == ModuleStatus.NEEDS_SETUP) "Wymaga dostępu do powiadomień" else "SMS i komunikatory: linki, BLIK, dopłaty",
                            status = state.messageShield,
                            onToggle = onMessageShieldToggle,
                            onSetup = onSetupMessageShield,
                            onClick = onOpenMessageShield,
                        )
                        ModuleRow(
                            icon = Icons.Rounded.BugReport,
                            title = "Skaner",
                            description = if (state.signatures > 0) "Aplikacje i pliki · ${formatCount(state.signatures)} sygnatur" else "Pobierz bazę sygnatur (jak Hypatia)",
                            status = state.scanner,
                            onSetup = { onOpenService(ExternalService.MALWAREBAZAAR) },
                            onClick = onOpenScanner,
                        )
                    }
                }
            }
            item {
                GroupCard {
                    ListRow(
                        title = "Test działania",
                        subtitle = "Sprawdź jednym tapnięciem, czy każdy moduł działa na tym telefonie",
                        leading = { IconBubble(Icons.Rounded.TaskAlt, size = 44) },
                        modifier = Modifier.clickable(onClick = onOpenDiagnostics),
                    )
                }
            }
            item { HowToTip() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopBar() {
    TopAppBar(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(36.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Shield, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp))
                    }
                }
                Text("Tarcza", style = MaterialTheme.typography.headlineSmall)
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

/**
 * Stan ochrony. Kolor statusu tylko w ikonie i pigułkach modułów — tło karty jest neutralne,
 * dzięki czemu nic nie gryzie się z kolorami marki ani z kolorami z tapety.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusHero(state: HomeUiState, onEnable: () -> Unit, onOpenHistory: () -> Unit) {
    val active = state.activeCount > 0
    val full = state.activeCount == state.availableCount && state.availableCount > 0
    val s = ShieldTheme.status
    val color = when {
        full -> s.safe
        active -> s.suspicious
        else -> s.danger
    }
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                Surface(shape = CircleShape, color = color.container, contentColor = color.onContainer, modifier = Modifier.size(64.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(if (full) Icons.Rounded.VerifiedUser else Icons.Rounded.GppMaybe, null, Modifier.size(34.dp))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        when {
                            full -> "Jesteś chroniony"
                            active -> "Ochrona częściowa"
                            else -> "Ochrona wyłączona"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        "${state.activeCount} z ${state.availableCount} modułów · działa offline",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // FlowRow: przy dużej czcionce pigułki przechodzą do nowej linii zamiast się ucinać.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.fillMaxWidth(),
            ) {
                ModulePill("Linki", state.linkShield)
                ModulePill("Połączenia", state.callShield)
                ModulePill("SMS", state.messageShield)
                ModulePill("Skaner", state.scanner)
            }
            val today = listOfNotNull(
                state.blockedToday.takeIf { it > 0 }?.let { "$it ${callsWord(it)}" },
                state.flaggedToday.takeIf { it > 0 }?.let { "$it ${messagesWord(it)}" },
            )
            if (today.isNotEmpty()) {
                Surface(
                    onClick = onOpenHistory,
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                    ) {
                        Icon(Icons.Rounded.History, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(
                            "Dziś zatrzymano: ${today.joinToString(", ")}",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                    }
                }
            }
            if (!active) {
                Button(onClick = onEnable, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Włącz ochronę linków") }
            }
        }
    }
}

@Composable
private fun ModulePill(label: String, status: ModuleStatus, modifier: Modifier = Modifier) {
    val s = ShieldTheme.status
    val (color, icon) = when (status) {
        ModuleStatus.ACTIVE -> s.safe to Icons.Rounded.CheckCircle
        ModuleStatus.OFF, ModuleStatus.NEEDS_SETUP -> s.suspicious to Icons.Rounded.ErrorOutline
        ModuleStatus.COMING_SOON -> s.unknown to Icons.Rounded.Schedule
    }
    Surface(shape = CircleShape, color = color.container, contentColor = color.onContainer, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Icon(icon, null, Modifier.size(16.dp))
            Text(" $label", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
        }
    }
}

/** Pole w stylu paska wyszukiwania: wklej → sprawdź. Jedno dotknięcie ze schowka. */
@Composable
private fun QuickLinkCheck(onCheckLink: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val clipboard = rememberClipboard()
    val submit = { if (text.isNotBlank()) onCheckLink(text.trim()).also { text = "" } }

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        TextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text("Wklej link lub treść SMS-a") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                when {
                    text.isNotEmpty() -> IconButton(onClick = submit) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, "Sprawdź", tint = MaterialTheme.colorScheme.primary)
                    }
                    clipboard.hasText -> IconButton(onClick = { clipboard.read()?.let(onCheckLink) }) {
                        Icon(Icons.Rounded.ContentPaste, "Sprawdź ze schowka")
                    }
                }
            },
            singleLine = true,
            shape = CircleShape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        )
        if (text.isBlank() && clipboard.hasText) {
            FilledTonalButton(
                onClick = { clipboard.read()?.let(onCheckLink) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.ContentPaste, null, Modifier.size(18.dp))
                Text("  Sprawdź ze schowka")
            }
        }
    }
}

@Composable
private fun ModuleRow(
    icon: ImageVector,
    title: String,
    description: String,
    status: ModuleStatus,
    onToggle: ((Boolean) -> Unit)? = null,
    onSetup: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val s = ShieldTheme.status
    val (statusText, statusColor) = when (status) {
        ModuleStatus.ACTIVE -> "Aktywny" to s.safe
        ModuleStatus.OFF -> "Wyłączony" to s.suspicious
        ModuleStatus.NEEDS_SETUP -> "Nieaktywny" to s.suspicious
        ModuleStatus.COMING_SOON -> "Wkrótce" to s.unknown
    }
    ListRow(
        title = title,
        subtitle = null,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        leading = { IconBubble(icon, size = 44) },
        trailing = {
            when {
                status == ModuleStatus.NEEDS_SETUP && onSetup != null -> FilledTonalButton(onClick = onSetup) { Text("Włącz") }
                onToggle != null && status != ModuleStatus.COMING_SOON ->
                    Switch(checked = status == ModuleStatus.ACTIVE, onCheckedChange = onToggle)
            }
        },
        supporting = {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = statusColor.content, fontWeight = FontWeight.SemiBold)) { append(statusText) }
                    append(" · ")
                    append(description)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

/** Zachęta do pobrania polskiej listy ostrzeżeń — największy zysk ochrony jednym dotknięciem. */
@Composable
private fun BoostTip(onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(Spacing.l), horizontalArrangement = Arrangement.spacedBy(Spacing.l), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Download, null, Modifier.size(28.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Wzmocnij ochronę linków", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Pobierz listę CERT Polska — 130 tys. polskich stron wyłudzających dane, sprawdzanych offline. Bez klucza.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        }
    }
}

private fun formatCount(n: Int): String = "%,d".format(n).replace(',', ' ')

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
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(Spacing.l), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Icon(Icons.Rounded.TipsAndUpdates, null, tint = MaterialTheme.colorScheme.tertiary)
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text("Najszybciej: prosto z SMS-a", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Przytrzymaj link → Udostępnij → Tarcza. Albo zaznacz tekst → „Sprawdź w Tarczy”. " +
                        "Wynik pojawi się od razu, bez wychodzenia z wiadomości.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
