package io.github.jack4b.shield.feature.settings

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import io.github.jack4b.shield.ui.components.rememberClipboard
import io.github.jack4b.shield.ui.theme.MonoStyle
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
                    StatusBadge(serviceStatus(service, state.hasKey, state.consent))
                }
            }

            if (service.acceptsKey) {
                SectionCard("Klucz API") {
                    if (state.editing) {
                        KeyEditor(state, actions)
                    } else {
                        SavedKey(state.maskedKey.orEmpty(), onReplace = actions.onStartEditing, onRemove = actions.onRemove)
                    }
                    service.keyUrl?.let { url ->
                        TextButton(onClick = { actions.onOpenUrl(url) }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                            Text("  Skąd wziąć klucz?")
                        }
                    }
                }
            }

            SectionCard("Zgoda") {
                val needsKey = service.keyRequirement == KeyRequirement.REQUIRED && !state.hasKey
                val enabled = service.implemented && !needsKey
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                    Column(Modifier.weight(1f)) {
                        Text("Zezwól na zapytania", style = MaterialTheme.typography.titleMedium)
                        Text(
                            when {
                                !service.implemented ->
                                    "Integracja w przygotowaniu." + if (service.acceptsKey) " Klucz możesz zapisać już teraz." else ""
                                needsKey -> "Najpierw dodaj klucz API."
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
                PrivacyRow(Icons.Rounded.TouchApp, "Kiedy", "Tylko po Twojej akcji. Nigdy w tle.")
                if (service.acceptsKey) {
                    PrivacyRow(Icons.Rounded.Lock, "Klucz", "Szyfrowany (Android Keystore), wysyłany tylko do ${service.host}.")
                }
            }
        }
    }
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
