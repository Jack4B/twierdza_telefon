package io.github.jack4b.shield.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.KeyRequirement
import io.github.jack4b.shield.feature.links.UrlOpener
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.data.services.KeyTestResult
import io.github.jack4b.shield.ui.components.rememberClipboard
import io.github.jack4b.shield.ui.theme.MonoStyle
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

/** Akcje ekranu serwisu — oddzielone od ViewModelu, by treść była bezstanowa (podgląd, testy). */
data class ServiceDetailActions(
    val onKeyInput: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onStartEditing: () -> Unit = {},
    val onCancelEditing: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onConsent: (Boolean) -> Unit = {},
    val onOpenUrl: (String) -> Unit = {},
    val onUpdateFeed: () -> Unit = {},
    val onTestKey: () -> Unit = {},
    val onClearFeed: () -> Unit = {},
)

@Composable
fun ServiceDetailScreen(service: ExternalService, onBack: () -> Unit) {
    val viewModel: ServiceDetailViewModel = viewModel(factory = ServiceDetailViewModel.factory(service))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                ServiceEvent.KeySaved -> snackbar.showSnackbar("Klucz zapisany i zaszyfrowany na tym telefonie")
                ServiceEvent.KeyRemoved -> {
                    val result = snackbar.showSnackbar("Klucz usunięty", actionLabel = "Cofnij", duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoRemove()
                }
                is ServiceEvent.FeedUpdated -> snackbar.showSnackbar("Pobrano ${event.entryCount} wpisów — sprawdzanie działa offline")
                is ServiceEvent.FeedFailed -> snackbar.showSnackbar("Nie udało się pobrać: ${event.message}", duration = SnackbarDuration.Long)
                ServiceEvent.FeedCleared -> snackbar.showSnackbar("Usunięto lokalną bazę")
            }
        }
    }

    ServiceDetailContent(
        state = state,
        snackbar = snackbar,
        onBack = onBack,
        actions = ServiceDetailActions(
            onKeyInput = viewModel::onKeyInput,
            onSave = viewModel::saveKey,
            onStartEditing = viewModel::startEditing,
            onCancelEditing = viewModel::cancelEditing,
            onRemove = viewModel::removeKey,
            onConsent = viewModel::setConsent,
            onOpenUrl = { UrlOpener.open(context, it) },
            onUpdateFeed = viewModel::updateFeed,
            onTestKey = viewModel::testKey,
            onClearFeed = viewModel::clearFeed,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceDetailContent(
    state: ServiceDetailUiState,
    actions: ServiceDetailActions,
    onBack: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val service = state.service
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(service.displayName) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Wstecz") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.cardGap),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(Spacing.screen),
        ) {
            // Nagłówek: czym jest serwis + aktualny status.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                IconBubble(service.icon(), size = 56)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(service.description, style = MaterialTheme.typography.bodyLarge)
                    StatusBadge(serviceStatus(service, state.hasKey, state.consent, state.feedStatus?.entryCount))
                }
            }
            service.note?.let { NoteBanner(it) }

            if (service.acceptsKey && !state.hasKey && service.keySteps.isNotEmpty()) {
                SectionCard("Jak zdobyć klucz — ${service.keySteps.size} kroki") { KeyWizard(service, actions) }
            }

            if (service.acceptsKey) {
                SectionCard("Klucz API") {
                    if (state.editing) {
                        KeyEditor(state, actions)
                    } else {
                        SavedKey(state.maskedKey.orEmpty(), onReplace = actions.onStartEditing, onRemove = actions.onRemove)
                        if (service.implemented) KeyTestRow(state, actions)
                    }
                    if (service.keySteps.isEmpty()) {
                        service.keyUrl?.let { url ->
                            TextButton(onClick = { actions.onOpenUrl(url) }) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                                Text("  Skąd wziąć klucz?")
                            }
                        }
                    }
                }
            }

            if (service.feed) {
                SectionCard("Baza lokalna") { FeedSection(state, actions) }
            }

            SectionCard("Zgoda") {
                val needsKey = service.keyRequirement == KeyRequirement.REQUIRED && !state.hasKey
                val enabled = service.implemented && !needsKey && (!service.feed || state.feedStatus != null)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (service.feed) "Używaj tej bazy" else "Zezwól na zapytania",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            when {
                                !service.implemented ->
                                    "Integracja w przygotowaniu." + if (service.acceptsKey) " Klucz możesz zapisać już teraz." else ""
                                needsKey -> "Najpierw dodaj klucz API."
                                service.feed && state.feedStatus == null -> "Najpierw pobierz bazę."
                                service.feed -> "Linki są porównywane z pobraną listą na telefonie — bez wysyłania czegokolwiek."
                                else -> "Nawet z włączoną zgodą zapytanie wysyłasz sam, przyciskiem przy linku."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = state.consent && enabled, onCheckedChange = actions.onConsent, enabled = enabled)
                }
            }

            SectionCard("Co opuszcza telefon") {
                PrivacyRow(Icons.Rounded.Upload, "Wysyłane dane", service.dataSent)
                PrivacyRow(Icons.Rounded.Public, "Dokąd", service.host)
                PrivacyRow(
                    Icons.Rounded.TouchApp,
                    "Kiedy",
                    if (service.feed) "Tylko gdy dotkniesz „Pobierz teraz”. Nigdy w tle." else "Tylko po Twojej akcji. Nigdy w tle.",
                )
                if (service.acceptsKey) {
                    PrivacyRow(Icons.Rounded.Lock, "Klucz", "Szyfrowany (Android Keystore), wysyłany tylko do ${service.host}.")
                }
            }
        }
    }
}

@Composable
private fun NoteBanner(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(Spacing.m), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Icon(Icons.Rounded.Info, null, Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Kreator klucza: numerowane kroki z przyciskami do właściwych stron. */
@Composable
private fun KeyWizard(service: ExternalService, actions: ServiceDetailActions) {
    service.keySteps.forEachIndexed { index, step ->
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(28.dp),
            ) {
                Box(contentAlignment = Alignment.Center) { Text("${index + 1}", style = MaterialTheme.typography.labelLarge) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(step.text, style = MaterialTheme.typography.bodyMedium)
                if (step.url != null) {
                    OutlinedButton(onClick = { actions.onOpenUrl(step.url) }) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp))
                        Text("  ${step.linkLabel ?: "Otwórz"}")
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyTestRow(state: ServiceDetailUiState, actions: ServiceDetailActions) {
    val s = ShieldTheme.status
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
        OutlinedButton(onClick = actions.onTestKey, enabled = state.keyTest != KeyTestUi.Testing) {
            if (state.keyTest == KeyTestUi.Testing) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            } else {
                Icon(Icons.Rounded.NetworkCheck, null, Modifier.size(16.dp))
            }
            Text("  Testuj klucz")
        }
        when (val r = (state.keyTest as? KeyTestUi.Done)?.result) {
            KeyTestResult.Valid -> StatusBadge(StatusVisual("Działa", Icons.Rounded.CheckCircle, s.safe))
            KeyTestResult.Invalid -> StatusBadge(StatusVisual("Odrzucony", Icons.Rounded.Error, s.danger))
            is KeyTestResult.Failed -> Text(r.message, style = MaterialTheme.typography.labelMedium, color = s.suspicious.content)
            null -> Unit
        }
    }
}

@Composable
private fun FeedSection(state: ServiceDetailUiState, actions: ServiceDetailActions) {
    val status = state.feedStatus
    val needsKey = state.service.keyRequirement == KeyRequirement.REQUIRED && !state.hasKey
    if (status == null) {
        Text(
            "Nie pobrano. Po pobraniu linki z tej listy będą rozpoznawane natychmiast i bez internetu.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        val ageDays = ((System.currentTimeMillis() - status.updatedAt) / 86_400_000L).toInt()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Icon(Icons.Rounded.Storage, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text("${status.entryCount} wpisów", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Aktualizacja: ${formatFeedAge(ageDays)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (ageDays >= STALE_DAYS) {
            Text(
                "Strony phishingowe żyją zwykle kilka dni — pobierz świeżą listę.",
                style = MaterialTheme.typography.bodyMedium,
                color = ShieldTheme.status.suspicious.content,
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = actions.onUpdateFeed,
            enabled = !state.feedUpdating && !needsKey,
            modifier = Modifier.height(48.dp),
        ) {
            if (state.feedUpdating) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Text("  Pobieram…")
            } else {
                Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                Text(if (status == null) "  Pobierz teraz" else "  Odśwież")
            }
        }
        if (status != null) {
            TextButton(onClick = actions.onClearFeed, enabled = !state.feedUpdating) {
                Text("Usuń bazę", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (needsKey) {
        Text("Wymaga klucza — dodaj go wyżej.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private const val STALE_DAYS = 3

private fun formatFeedAge(days: Int): String = when (days) {
    0 -> "dziś"
    1 -> "wczoraj"
    else -> "$days dni temu"
}

@Composable
private fun KeyEditor(state: ServiceDetailUiState, actions: ServiceDetailActions) {
    var visible by rememberSaveable { mutableStateOf(false) }
    val clipboard = rememberClipboard()
    val hint = state.service.keyHint
    OutlinedTextField(
        value = state.keyInput,
        onValueChange = actions.onKeyInput,
        label = { Text("Klucz API") },
        singleLine = true,
        textStyle = MonoStyle,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        isError = state.formatWarning,
        supportingText = when {
            state.formatWarning -> { { Text("Nietypowy format — sprawdź, czy skopiowano cały klucz. Oczekiwano: $hint") } }
            hint != null -> { { Text(hint) } }
            else -> null
        },
        trailingIcon = {
            Row {
                if (clipboard.hasText && state.keyInput.isEmpty()) {
                    IconButton(onClick = { clipboard.read()?.let(actions.onKeyInput) }) { Icon(Icons.Rounded.ContentPaste, "Wklej") }
                }
                IconButton(onClick = { visible = !visible }) {
                    Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (visible) "Ukryj" else "Pokaż")
                }
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (state.canSave) actions.onSave() }),
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.fillMaxWidth()) {
        if (state.hasKey) {
            OutlinedButton(onClick = actions.onCancelEditing, modifier = Modifier.weight(1f).height(Spacing.primaryButtonHeight)) {
                Text("Anuluj")
            }
        }
        Button(
            onClick = actions.onSave,
            enabled = state.canSave,
            modifier = Modifier.weight(1f).height(Spacing.primaryButtonHeight),
        ) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(18.dp))
            Text("  Zapisz zaszyfrowany")
        }
    }
}

@Composable
private fun SavedKey(masked: String, onReplace: () -> Unit, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Icon(Icons.Rounded.Key, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(masked, style = MonoStyle.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize))
            Text(
                "Zaszyfrowany, tylko na tym telefonie",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        OutlinedButton(onClick = onReplace) { Text("Zamień") }
        TextButton(onClick = onRemove) { Text("Usuń", color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun PrivacyRow(icon: ImageVector, label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp).padding(top = 2.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
