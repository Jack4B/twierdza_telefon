package io.github.jack4b.shield.feature.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import io.github.jack4b.shield.ui.theme.ShieldTheme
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
    var exportDialog by remember { mutableStateOf(false) }
    // Hasło czeka tylko do wyboru pliku (SAF), potem jest zerowane.
    var pendingPassword by remember { mutableStateOf<CharArray?>(null) }
    var locked by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val savedKeys by c.apiKeyStore.savedKeys.collectAsStateWithLifecycle()
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val password = pendingPassword
        pendingPassword = null
        if (uri == null) { password?.fill(' '); return@rememberLauncherForActivityResult }
        c.applicationScope.launch {
            val ok = runCatching {
                val text = withContext(Dispatchers.Default) { c.backup.export(password) }
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(text) } }
            }
            password?.fill(' ')
            withContext(Dispatchers.Main) {
                toast(
                    when {
                        ok.isFailure -> "Nie udało się zapisać: ${ok.exceptionOrNull()?.message}"
                        password != null -> "Zaszyfrowana kopia zapisana (z kluczami API). Zapamiętaj hasło — bez niego kopii nie da się odczytać."
                        else -> "Kopia zapisana. Klucze API nie są w pliku."
                    },
                )
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        c.applicationScope.launch {
            val result = runCatching {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.use { s -> s.readBytes().also { require(it.size < 5_000_000) { "Plik jest za duży" } }.decodeToString() }
                }
                if (io.github.jack4b.shield.data.backup.BackupCrypto.isEncrypted(text)) text to null else text to c.backup.preview(text)
            }
            withContext(Dispatchers.Main) {
                result.onSuccess { (text, p) -> if (p != null) preview = p else { passwordError = null; locked = text } }
                    .onFailure { toast(it.message ?: "Nie udało się odczytać pliku") }
            }
        }
    }

    if (exportDialog) {
        BackupExportDialog(
            keyCount = savedKeys.size,
            onDismiss = { exportDialog = false },
            onConfirm = { password ->
                exportDialog = false
                pendingPassword = password?.toCharArray()
                val suffix = if (password != null) "-szyfrowana" else ""
                save.launch("tarcza-kopia-${LocalDate.now()}$suffix.json")
            },
        )
    }
    locked?.let { text ->
        BackupPasswordDialog(
            error = passwordError,
            busy = busy,
            onDismiss = { locked = null },
            onConfirm = { pwd ->
                busy = true
                c.applicationScope.launch {
                    val r = runCatching { withContext(Dispatchers.Default) { c.backup.preview(text, pwd.toCharArray()) } }
                    withContext(Dispatchers.Main) {
                        busy = false
                        r.onSuccess { locked = null; preview = it }
                            .onFailure { passwordError = it.message ?: "Nie udało się odszyfrować" }
                    }
                }
            },
        )
    }

    GroupCard {
        ListRow(
            title = "Zapisz kopię do pliku",
            subtitle = "Reguły, ustawienia, bloker reklam, harmonogram, tryb rodzinny. Z hasłem — zaszyfrowana i z kluczami API. Bez historii.",
            leading = { IconBubble(Icons.Rounded.SaveAlt, size = 40) },
            modifier = Modifier.clickable { exportDialog = true },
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
                        "• reguły połączeń: ${p.callRules}\n• reguły wiadomości: ${p.messageRules}\n• ustawienia: ${p.settings + p.adblockSettings}" +
                            (if (p.encrypted) "\n• klucze API: ${p.apiKeys}" else ""),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Ustawienia zostaną zastąpione, reguły dopisane. Bazy i listy pobiorą się ponownie. " +
                            if (p.apiKeys > 0) "Klucze API z kopii zastąpią zapisane na telefonie." else "Klucze API trzeba wpisać jeszcze raz.",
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
                                toast(
                                    r.fold(
                                        { "Przywrócono. Nowe reguły: ${it.rulesAdded}, już były: ${it.rulesExisting}" + (if (it.keysRestored > 0) ", klucze API: ${it.keysRestored}." else ".") },
                                        { "Nie udało się: ${it.message}" },
                                    ),
                                )
                            }
                        }
                    }
                }) { Text("Przywróć") }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("Anuluj") } },
        )
    }
}

/** Zapis kopii: z hasłem (szyfrowana, z kluczami API) albo bez (jawna, bez kluczy). */
@Composable
fun BackupExportDialog(keyCount: Int, onDismiss: () -> Unit, onConfirm: (String?) -> Unit, inline: Boolean = false) {
    var encrypt by remember { mutableStateOf(true) }
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val tooShort = password.length < MIN_PASSWORD
    val mismatch = repeat.isNotEmpty() && repeat != password
    io.github.jack4b.shield.ui.components.ShieldAlertDialog(
        inline = inline,
        onDismissRequest = onDismiss,
        icon = { androidx.compose.material3.Icon(Icons.Rounded.SaveAlt, null) },
        title = { Text("Zapisz kopię") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().toggleable(value = encrypt, role = Role.Switch, onValueChange = { encrypt = it }),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Zaszyfruj hasłem", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (keyCount > 0) "Dołącza klucze API ($keyCount). AES-256, hasło nie jest nigdzie zapisywane." else "AES-256, hasło nie jest nigdzie zapisywane.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = encrypt, onCheckedChange = null)
                }
                if (encrypt) {
                    val transform = if (visible) VisualTransformation.None else PasswordVisualTransformation()
                    OutlinedTextField(
                        value = password, onValueChange = { password = it }, singleLine = true,
                        label = { Text("Hasło") },
                        supportingText = { Text(if (password.isEmpty() || tooShort) "Min. $MIN_PASSWORD znaków" else "Długość: ${password.length}") },
                        visualTransformation = transform,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        trailingIcon = {
                            IconButton(onClick = { visible = !visible }) {
                                androidx.compose.material3.Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (visible) "Ukryj hasło" else "Pokaż hasło")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = repeat, onValueChange = { repeat = it }, singleLine = true,
                        label = { Text("Powtórz hasło") },
                        visualTransformation = transform,
                        isError = mismatch,
                        supportingText = { if (mismatch) Text("Hasła się różnią") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "Zapamiętaj hasło — bez niego kopii nie da się odczytać, nikt jej nie odzyska.",
                        style = MaterialTheme.typography.bodySmall, color = ShieldTheme.status.suspicious.content,
                    )
                } else {
                    Text(
                        "Kopia bez hasła to zwykły plik tekstowy: reguły i ustawienia, bez kluczy API.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(if (encrypt) password else null) },
                enabled = !encrypt || (!tooShort && repeat == password),
            ) { Text("Wybierz plik") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

/** Hasło do zaszyfrowanej kopii przy przywracaniu. */
@Composable
fun BackupPasswordDialog(error: String?, busy: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit, inline: Boolean = false) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    io.github.jack4b.shield.ui.components.ShieldAlertDialog(
        inline = inline,
        onDismissRequest = onDismiss,
        icon = { androidx.compose.material3.Icon(Icons.Rounded.Lock, null) },
        title = { Text("Kopia zaszyfrowana") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text("Podaj hasło ustawione przy zapisie kopii.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = password, onValueChange = { password = it }, singleLine = true,
                    label = { Text("Hasło") },
                    isError = error != null,
                    supportingText = { error?.let { Text(it) } },
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            androidx.compose.material3.Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (visible) "Ukryj hasło" else "Pokaż hasło")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (busy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(password) }, enabled = password.isNotEmpty() && !busy) { Text("Odszyfruj") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

const val MIN_PASSWORD = 8
