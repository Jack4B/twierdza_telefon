package io.github.jack4b.shield.feature.settings

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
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
import androidx.compose.material.icons.rounded.PhoneAndroid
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/** Kopia zapasowa ustawień i reguł do pliku wybranego przez użytkownika (SAF) oraz przenoszenie przez kod QR — bez chmury. */
@Composable
fun BackupSection(onScanQr: () -> Unit = {}, onOpenTransfer: () -> Unit = {}) {
    val context = LocalContext.current
    val strings = androidx.compose.ui.platform.LocalResources.current
    val c = context.appContainer
    val adSettings by c.adblockRepository.settings.collectAsStateWithLifecycle(initialValue = AdblockSettings())
    val (gate, pinDialog) = rememberPinGate(adSettings.family)
    pinDialog()
    var preview by remember { mutableStateOf<BackupPreview?>(null) }
    var exportDialog by remember { mutableStateOf(false) }
    var qrExportPayload by remember { mutableStateOf<io.github.jack4b.shield.engine.backup.QrConfigPayload?>(null) }
    // Hasło czeka tylko do wyboru pliku (SAF), potem jest zerowane.
    var pendingPassword by remember { mutableStateOf<CharArray?>(null) }
    var locked by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var restored by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(restored) {
        if (restored) { restored = false; onOpenTransfer() }
    }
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
                        ok.isFailure -> strings.getString(R.string.bk_save_failed, ok.exceptionOrNull()?.message.orEmpty())
                        password != null -> strings.getString(R.string.bk_saved_encrypted)
                        else -> strings.getString(R.string.bk_saved_plain)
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
                    context.contentResolver.openInputStream(uri)!!.use { s -> s.readBytes().also { require(it.size < 5_000_000) { strings.getString(R.string.bk_too_big) } }.decodeToString() }
                }
                if (io.github.jack4b.shield.data.backup.BackupCrypto.isEncrypted(text)) text to null else text to c.backup.preview(text)
            }
            withContext(Dispatchers.Main) {
                result.onSuccess { (text, p) -> if (p != null) preview = p else { passwordError = null; locked = text } }
                    .onFailure { toast(it.message ?: strings.getString(R.string.bk_read_failed)) }
            }
        }
    }

    qrExportPayload?.let { payload ->
        io.github.jack4b.shield.feature.qr.QrConfigExportDialog(
            payload = payload,
            onDismiss = { qrExportPayload = null },
        )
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
                            .onFailure { passwordError = it.message ?: strings.getString(R.string.bk_decrypt_failed) }
                    }
                }
            },
        )
    }

    GroupCard {
        ListRow(
            title = stringResource(R.string.bk_3),
            subtitle = stringResource(R.string.bk_4),
            leading = { IconBubble(Icons.Rounded.SaveAlt, size = 40) },
            modifier = Modifier.clickable { exportDialog = true },
        )
        ListRow(
            title = stringResource(R.string.bk_5),
            subtitle = stringResource(R.string.bk_6),
            leading = { IconBubble(Icons.Rounded.Restore, size = 40) },
            modifier = Modifier.clickable { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
        )
        ListRow(
            title = stringResource(R.string.qr_cfg_export_row),
            subtitle = stringResource(R.string.qr_cfg_export_row_sub),
            leading = { IconBubble(Icons.Rounded.Lock, size = 40) },
            modifier = Modifier.clickable {
                c.applicationScope.launch {
                    val payload = c.profileManager.exportQrConfig()
                    withContext(Dispatchers.Main) { qrExportPayload = payload }
                }
            },
        )
        ListRow(
            title = stringResource(R.string.qr_cfg_import_row),
            subtitle = stringResource(R.string.qr_cfg_import_row_sub),
            leading = { IconBubble(Icons.Rounded.Restore, size = 40) },
            modifier = Modifier.clickable(onClick = onScanQr),
        )
        ListRow(
            title = stringResource(R.string.mv_title),
            subtitle = stringResource(R.string.mv_row_sub),
            leading = { IconBubble(Icons.Rounded.PhoneAndroid, size = 40) },
            modifier = Modifier.clickable(onClick = onOpenTransfer),
        )
    }

    preview?.let { p ->
        AlertDialog(
            onDismissRequest = { preview = null },
            icon = { androidx.compose.material3.Icon(Icons.Rounded.Restore, null) },
            title = { Text(stringResource(R.string.bk_7)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text(
                        stringResource(R.string.bk_from, SimpleDateFormat("d.MM.yyyy, HH:mm", Locale.getDefault()).format(Date(p.createdAt)), p.appVersion),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.bk_contents, p.callRules, p.messageRules, p.settings + p.adblockSettings) +
                            (if (p.encrypted) stringResource(R.string.bk_contents_keys, p.apiKeys) else ""),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.bk_8) +
                            if (p.apiKeys > 0) stringResource(R.string.bk_9) else stringResource(R.string.bk_10),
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
                            r.onSuccess {
                                // Ustawienie z kopii ma też włączyć albo wyłączyć „Otwórz za pomocą” w systemie.
                                runCatching { c.linkShieldToggle.setEnabled(c.settingsRepository.settings.first().linkShieldEnabled) }
                                c.transferStore.begin()
                                // Kopia nie ma w sobie baz i list: pobierz wszystko, co było włączone.
                                c.setupDownloader.start(suggest = false)
                            }
                            withContext(Dispatchers.Main) {
                                restored = r.isSuccess
                                toast(
                                    r.fold(
                                        { strings.getString(R.string.bk_restored, it.rulesAdded, it.rulesExisting) + (if (it.keysRestored > 0) strings.getString(R.string.bk_restored_keys, it.keysRestored) else ".") },
                                        { strings.getString(R.string.bk_restore_failed, it.message.orEmpty()) },
                                    ),
                                )
                            }
                        }
                    }
                }) { Text(stringResource(R.string.bk_11)) }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text(stringResource(R.string.action_cancel)) } },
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
        title = { Text(stringResource(R.string.bk_12)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().toggleable(value = encrypt, role = Role.Switch, onValueChange = { encrypt = it }),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.bk_13), style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (keyCount > 0) stringResource(R.string.bk_encrypt_keys, keyCount) else stringResource(R.string.bk_14),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = encrypt, onCheckedChange = null)
                }
                if (encrypt) {
                    val transform = if (visible) VisualTransformation.None else PasswordVisualTransformation()
                    OutlinedTextField(
                        value = password, onValueChange = { password = it }, singleLine = true,
                        label = { Text(stringResource(R.string.bk_15)) },
                        supportingText = { Text(if (password.isEmpty() || tooShort) stringResource(R.string.bk_min_chars, MIN_PASSWORD) else stringResource(R.string.bk_length, password.length)) },
                        visualTransformation = transform,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        trailingIcon = {
                            IconButton(onClick = { visible = !visible }) {
                                androidx.compose.material3.Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (visible) stringResource(R.string.bk_16) else stringResource(R.string.bk_17))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = repeat, onValueChange = { repeat = it }, singleLine = true,
                        label = { Text(stringResource(R.string.bk_18)) },
                        visualTransformation = transform,
                        isError = mismatch,
                        supportingText = { if (mismatch) Text(stringResource(R.string.bk_19)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.bk_20),
                        style = MaterialTheme.typography.bodySmall, color = ShieldTheme.status.suspicious.content,
                    )
                } else {
                    Text(
                        stringResource(R.string.bk_21),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(if (encrypt) password else null) },
                enabled = !encrypt || (!tooShort && repeat == password),
            ) { Text(stringResource(R.string.bk_22)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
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
        title = { Text(stringResource(R.string.bk_23)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text(stringResource(R.string.bk_24), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = password, onValueChange = { password = it }, singleLine = true,
                    label = { Text(stringResource(R.string.bk_15)) },
                    isError = error != null,
                    supportingText = { error?.let { Text(it) } },
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            androidx.compose.material3.Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (visible) stringResource(R.string.bk_16) else stringResource(R.string.bk_17))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (busy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(password) }, enabled = password.isNotEmpty() && !busy) { Text(stringResource(R.string.bk_25)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

const val MIN_PASSWORD = 8
