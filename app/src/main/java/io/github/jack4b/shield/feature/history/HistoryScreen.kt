package io.github.jack4b.shield.feature.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneDisabled
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.engine.call.Decision
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.feature.calls.CallTexts
import io.github.jack4b.shield.ui.components.EmptyState
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.ui.components.TopLevelScaffold
import io.github.jack4b.shield.ui.theme.MonoStyle
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun HistoryScreen() {
    val viewModel: HistoryViewModel = viewModel(factory = HistoryViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is HistoryEvent.Unblocked -> {
                    val r = snackbar.showSnackbar("${PhoneNumbers.format(event.number)} — zaufany, będzie przechodzić", "Cofnij")
                    if (r == SnackbarResult.ActionPerformed) viewModel.undoUnblock(event.result)
                }
                is HistoryEvent.Blocked -> {
                    val r = snackbar.showSnackbar("${PhoneNumbers.format(event.number)} — zablokowany na stałe", "Cofnij")
                    if (r == SnackbarResult.ActionPerformed) event.rule?.let(viewModel::undoBlock)
                }
                is HistoryEvent.Deleted -> {
                    val r = snackbar.showSnackbar("Usunięto wpis", "Cofnij")
                    if (r == SnackbarResult.ActionPerformed) viewModel.restore(event.call)
                }
            }
        }
    }
    HistoryContent(state, snackbar, viewModel::unblock, viewModel::block, viewModel::delete, viewModel::clearAll)
}

@Composable
fun HistoryContent(
    state: HistoryUiState,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    onUnblock: (HistoryItem) -> Unit = {},
    onBlock: (HistoryItem) -> Unit = {},
    onDelete: (HistoryItem) -> Unit = {},
    onClearAll: () -> Unit = {},
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        TopLevelScaffold(
            title = "Historia",
            actions = {
                if (state.items.isNotEmpty()) {
                    IconButton(onClick = { confirmClear = true }) { Icon(Icons.Rounded.DeleteSweep, "Wyczyść historię") }
                }
            },
        ) { padding ->
            LazyColumn(
                contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, bottom = Spacing.xxl),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                if (state.loaded && state.items.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.History,
                            title = "Na razie pusto",
                            message = "Tu pojawią się zatrzymane połączenia. Każde odblokujesz jednym dotknięciem. " +
                                "Historia nigdy nie opuszcza telefonu.",
                        )
                    }
                }
                items(state.items, key = { it.call.id }) { item ->
                    HistoryRow(item, onUnblock, onBlock, onDelete)
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.l))
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Wyczyścić historię?") },
            text = { Text("Wpisy zostaną usunięte z telefonu. Reguły zostają bez zmian.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClearAll()
                }) { Text("Wyczyść") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Anuluj") } },
        )
    }
}

@Composable
private fun HistoryRow(
    item: HistoryItem,
    onUnblock: (HistoryItem) -> Unit,
    onBlock: (HistoryItem) -> Unit,
    onDelete: (HistoryItem) -> Unit,
) {
    val s = ShieldTheme.status
    val call = item.call
    val color = if (call.decision == Decision.REJECT) s.danger else s.suspicious
    var menu by remember { mutableStateOf(false) }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = Spacing.l, top = Spacing.m, bottom = Spacing.m, end = Spacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                IconBubble(
                    if (call.decision == Decision.REJECT) Icons.Rounded.PhoneDisabled else Icons.Rounded.NotificationsOff,
                    container = color.container,
                    content = color.content,
                    size = 40,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        CallTexts.number(call.number),
                        style = MonoStyle.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize),
                        maxLines = 1,
                    )
                    Text(
                        CallTexts.reason(call),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Więcej") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (call.number != null && !item.blockedExplicitly) {
                            DropdownMenuItem(
                                text = { Text("Blokuj na stałe") },
                                leadingIcon = { Icon(Icons.Rounded.Block, null) },
                                onClick = {
                                    menu = false
                                    onBlock(item)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Usuń z historii") },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                            onClick = {
                                menu = false
                                onDelete(item)
                            },
                        )
                    }
                }
            }
            // Druga linia: kiedy + najważniejsza akcja (wyrównane do tekstu, nie do ikony).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 52.dp, end = Spacing.m, top = Spacing.xs),
            ) {
                Text(
                    "${CallTexts.decision(call.decision)} · ${formatTime(call.timestamp)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                when {
                    item.trusted -> StatusBadge(StatusVisual("Zaufany", Icons.Rounded.VerifiedUser, s.safe))
                    call.number != null -> FilledTonalButton(onClick = { onUnblock(item) }) { Text("Odblokuj") }
                }
            }
        }
    }
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm")
private val DATE = DateTimeFormatter.ofPattern("d.MM")

internal fun formatTime(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): String {
    val dateTime = Instant.ofEpochMilli(epochMillis).atZone(zone)
    val day = when (dateTime.toLocalDate()) {
        today -> "dziś"
        today.minusDays(1) -> "wczoraj"
        else -> dateTime.format(DATE)
    }
    return "$day ${dateTime.format(TIME)}"
}
