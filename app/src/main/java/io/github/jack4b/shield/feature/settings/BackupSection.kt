package io.github.jack4b.shield.feature.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.backup.BackupPreview
import io.github.jack4b.shield.feature.adblock.rememberPinGate
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/** Kopia zapasowa ustawień i reguł do pliku wybranego przez użytkownika (SAF) — bez chmury. */
@Composable
fun BackupSection() {
    val context = LocalContext.current
    val c = context.appContainer
    val adSettings by c.adblockRepository.settings.collectAsStateWithLifecycle(initialValue = AdblockSettings())
    val (gate, pinDialog) = rememberPinGate(adSettings.family)
    pinDialog()
    var preview by remember { mutableStateOf<BackupPreview?>(null) }
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        c.applicationScope.launch {
            val ok = runCatching {
                val text = c.backup.export()
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(text) } }
            }
            withContext(Dispatchers.Main) { toast(if (ok.isSuccess) "Kopia zapisana. Klucze API nie są w pliku." else "Nie udało się zapisać: ${ok.exceptionOrNull()?.message}") }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        c.applicationScope.launch {
            val result = runCatching {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.use { s -> s.readBytes().also { require(it.size < 5_000_000) { "Plik jest za duży" } }.decodeToString() }
                }
                c.backup.preview(text)
            }
            withContext(Dispatchers.Main) {
                result.onSuccess { preview = it }.onFailure { toast(it.message ?: "Nie udało się odczytać pliku") }
            }
        }
    }

    GroupCard {
        ListRow(
            title = "Zapisz kopię do pliku",
            subtitle = "Reguły, ustawienia, bloker reklam, harmonogram, tryb rodzinny. Bez kluczy API i historii.",
            leading = { IconBubble(Icons.Rounded.SaveAlt, size = 40) },
            modifier = Modifier.clickable { save.launch("tarcza-kopia-${LocalDate.now()}.json") },
        )
        ListRow(
            title = "Przywróć z pliku",
            subtitle = "Np. po reinstalacji albo na nowym telefonie. Najpierw zobaczysz, co jest w kopii.",
            leading = { IconBubble(Icons.Rounded.Restore, size = 40) },
            modifier = Modifier.clickable { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
        )
    }

    preview?.let { p ->
        AlertDialog(
            onDismissRequest = { preview = null },
            icon = { androidx.compose.material3.Icon(Icons.Rounded.Restore, null) },
            title = { Text("Przywrócić kopię?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text(
                        "Kopia z ${SimpleDateFormat("d.MM.yyyy, HH:mm", Locale.getDefault()).format(Date(p.createdAt))} (Tarcza ${p.appVersion}).",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "• reguły połączeń: ${p.callRules}\n• reguły wiadomości: ${p.messageRules}\n• ustawienia: ${p.settings + p.adblockSettings}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Ustawienia zostaną zastąpione, reguły dopisane. Bazy i listy pobiorą się ponownie. Klucze API trzeba wpisać jeszcze raz.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val chosen = p
                    preview = null
                    gate.guard {
                        c.applicationScope.launch {
                            val r = runCatching { c.backup.restore(chosen) }
                            // Listy blokera z kopii — pobranie brakujących w tle.
                            runCatching {
                                val s = c.adblockRepository.current()
                                s.allLists.filter { it.id in s.lists && it.id !in c.adblockRepository.listStatus.value }.forEach { c.adblockRepository.download(it) }
                            }
                            withContext(Dispatchers.Main) {
                                toast(r.fold({ "Przywrócono. Nowe reguły: ${it.rulesAdded}, już były: ${it.rulesExisting}." }, { "Nie udało się: ${it.message}" }))
                            }
                        }
                    }
                }) { Text("Przywróć") }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("Anuluj") } },
        )
    }
}
