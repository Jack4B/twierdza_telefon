package io.github.jack4b.shield.feature.tools

import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.security.HibpClient
import io.github.jack4b.shield.data.security.PasswordCheckResult
import io.github.jack4b.shield.engine.security.ClipperGuard
import io.github.jack4b.shield.engine.security.ClipperResult
import io.github.jack4b.shield.engine.security.ClipperStatus
import io.github.jack4b.shield.engine.security.CryptoAddressDetector
import io.github.jack4b.shield.engine.security.HibpKAnonymity
import io.github.jack4b.shield.engine.security.IbanValidator
import io.github.jack4b.shield.feature.privacy.ExifStripActivity
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

@Composable
fun SecurityToolsScreen(
    onBack: () -> Unit,
    onOpenAudit: () -> Unit = {},
    onOpenTrackerRadar: () -> Unit = {},
    onOpenHardening: () -> Unit = {},
) {
    val context = LocalContext.current
    val appSettings by context.appContainer.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = io.github.jack4b.shield.data.settings.AppSettings())
    val easyMode = appSettings.isEasy
    val scope = rememberCoroutineScope()
    var checkingPwd by remember { mutableStateOf(false) }
    var pwdResult by remember { mutableStateOf<PasswordCheckResult?>(null) }
    var pwdError by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching { context.startActivity(ExifStripActivity.intent(context, uri)) }
        }
    }

    fun readClipboard(): String = runCatching {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
    }.getOrDefault("")

    fun wipeClipboard() {
        runCatching {
            val cm = context.getSystemService(ClipboardManager::class.java)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                cm?.clearPrimaryClip()
            } else {
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("", ""))
            }
            android.widget.Toast.makeText(context, context.getString(R.string.tools_clip_wiped), android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun dial(number: String) {
        runCatching {
            context.startActivity(
                android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:$number"))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    SecurityToolsContent(
        onBack = onBack,
        onReadClipboard = ::readClipboard,
        onWipeClipboard = ::wipeClipboard,
        onDial = ::dial,
        checkingPassword = checkingPwd,
        passwordResult = pwdResult,
        passwordError = pwdError,
        onCheckPassword = { pwd ->
            checkingPwd = true
            pwdError = null
            pwdResult = null
            val chars = pwd.toCharArray()
            scope.launch {
                val res = HibpClient.checkPassword(chars)
                chars.fill(' ')
                checkingPwd = false
                res.onSuccess { pwdResult = it }.onFailure { pwdError = it.message }
            }
        },
        onClearPasswordResult = {
            pwdResult = null
            pwdError = null
        },
        onPickPhotoForExif = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onOpenAudit = onOpenAudit,
        onOpenTrackerRadar = onOpenTrackerRadar,
        onOpenHardening = onOpenHardening,
        easyMode = easyMode,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SecurityToolsContent(
    onBack: () -> Unit,
    onReadClipboard: () -> String = { "" },
    onWipeClipboard: () -> Unit = {},
    onDial: (String) -> Unit = {},
    checkingPassword: Boolean = false,
    passwordResult: PasswordCheckResult? = null,
    passwordError: String? = null,
    onCheckPassword: (String) -> Unit = {},
    onClearPasswordResult: () -> Unit = {},
    onPickPhotoForExif: () -> Unit = {},
    onOpenAudit: () -> Unit = {},
    onOpenTrackerRadar: () -> Unit = {},
    onOpenHardening: () -> Unit = {},
    easyMode: Boolean = false,
) {
    val s = ShieldTheme.status
    var accountInput by rememberSaveable { mutableStateOf("") }
    var expectedInput by rememberSaveable { mutableStateOf("") }
    var clipperResult by remember { mutableStateOf<ClipperResult?>(null) }

    // Hasło trzymane tylko w pamięci lokalnej (bez rememberSaveable), czyszczone przy opuszczeniu ekranu.
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { password = "" } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tools_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            // 1. Strażnik numeru konta (IBAN / NRB + Crypto Clipper Check)
            item { SectionHeader(stringResource(R.string.tools_iban_header)) }
            item {
                GroupCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(
                            stringResource(R.string.tools_iban_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = accountInput,
                            onValueChange = { accountInput = it; clipperResult = null },
                            label = { Text(stringResource(R.string.tools_iban_label)) },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(onClick = { accountInput = onReadClipboard(); clipperResult = null }) {
                                    Icon(Icons.Rounded.ContentPaste, stringResource(R.string.action_paste))
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val trimmed = accountInput.trim()
                        if (trimmed.isNotEmpty()) {
                            val iban = if (IbanValidator.looksLikeIban(trimmed)) IbanValidator.validate(trimmed) else null
                            val crypto = if (iban == null) CryptoAddressDetector.detect(trimmed) else null
                            when {
                                iban != null && iban.valid -> StatusCard(
                                    icon = Icons.Rounded.VerifiedUser,
                                    color = s.safe,
                                    title = stringResource(R.string.tools_iban_valid, iban.countryCode),
                                    subtitle = buildString {
                                        append(iban.formatted)
                                        iban.bankName?.let { append("\n").append(stringResource(R.string.tools_iban_bank, it)) }
                                    },
                                )
                                iban != null -> StatusCard(
                                    icon = Icons.Rounded.GppBad,
                                    color = s.danger,
                                    title = stringResource(R.string.tools_iban_invalid),
                                    subtitle = stringResource(R.string.tools_iban_invalid_sub),
                                )
                                crypto != null -> StatusCard(
                                    icon = Icons.Rounded.AccountBalance,
                                    color = s.suspicious,
                                    title = stringResource(R.string.tools_crypto_detected, crypto.kind.name),
                                    subtitle = stringResource(R.string.tools_crypto_clipper_tip),
                                )
                                else -> Text(
                                    stringResource(R.string.tools_iban_unrecognized),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Porównanie przeciwko malware typu Clipper (podmiana schowka)
                        OutlinedTextField(
                            value = expectedInput,
                            onValueChange = { expectedInput = it; clipperResult = null },
                            label = { Text(stringResource(R.string.tools_clipper_expected)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            Button(
                                onClick = {
                                    val freshClip = onReadClipboard()
                                    if (expectedInput.isNotBlank()) {
                                        val actual = freshClip.ifBlank { accountInput }
                                        if (freshClip.isNotBlank()) accountInput = freshClip
                                        clipperResult = ClipperGuard.compare(expectedInput, actual)
                                    } else {
                                        val actual = freshClip.ifBlank { accountInput }
                                        clipperResult = ClipperGuard.compare(accountInput, actual)
                                    }
                                },
                                enabled = expectedInput.isNotBlank() || accountInput.isNotBlank(),
                            ) {
                                Text(stringResource(R.string.tools_clipper_check_btn))
                            }
                            if (accountInput.isNotBlank() && expectedInput.isBlank()) {
                                OutlinedButton(onClick = { expectedInput = accountInput }) {
                                    Text(stringResource(R.string.tools_clipper_save_pattern))
                                }
                            }
                        }
                        clipperResult?.let { res ->
                            when (res.status) {
                                ClipperStatus.MATCH -> StatusCard(
                                    icon = Icons.Rounded.VerifiedUser,
                                    color = s.safe,
                                    title = stringResource(R.string.tools_clipper_match),
                                    subtitle = stringResource(R.string.tools_clipper_match_sub),
                                )
                                ClipperStatus.CLIPPER_SUSPECTED -> StatusCard(
                                    icon = Icons.Rounded.GppBad,
                                    color = s.danger,
                                    title = stringResource(R.string.tools_clipper_alert),
                                    subtitle = stringResource(R.string.tools_clipper_alert_sub),
                                )
                                ClipperStatus.INVALID_IBAN -> StatusCard(
                                    icon = Icons.Rounded.GppBad,
                                    color = s.danger,
                                    title = stringResource(R.string.tools_iban_invalid),
                                    subtitle = stringResource(R.string.tools_iban_invalid_sub),
                                )
                                ClipperStatus.DIFFERENT -> StatusCard(
                                    icon = Icons.Rounded.GppMaybe,
                                    color = s.suspicious,
                                    title = stringResource(R.string.tools_clipper_diff),
                                    subtitle = stringResource(R.string.tools_clipper_diff_sub),
                                )
                            }
                        }
                    }
                }
            }

            // 2. Sprawdzanie haseł (HIBP k-anonymity)
            item { SectionHeader(stringResource(R.string.tools_hibp_header)) }
            item {
                GroupCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(
                            stringResource(R.string.tools_hibp_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                onClearPasswordResult()
                            },
                            label = { Text(stringResource(R.string.tools_hibp_label)) },
                            singleLine = true,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                                imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                            ),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                onDone = { if (password.isNotEmpty() && !checkingPassword) onCheckPassword(password) },
                            ),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        stringResource(if (showPassword) R.string.bk_16 else R.string.bk_17),
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (password.isNotEmpty()) {
                            val strength = HibpKAnonymity.evaluateStrength(password.toCharArray())
                            val strengthText = when (strength) {
                                HibpKAnonymity.PasswordStrength.WEAK -> stringResource(R.string.tools_pwd_weak)
                                HibpKAnonymity.PasswordStrength.FAIR -> stringResource(R.string.tools_pwd_fair)
                                HibpKAnonymity.PasswordStrength.STRONG -> stringResource(R.string.tools_pwd_strong)
                            }
                            Text(
                                stringResource(R.string.tools_pwd_strength, strengthText),
                                style = MaterialTheme.typography.labelLarge,
                                color = when (strength) {
                                    HibpKAnonymity.PasswordStrength.WEAK -> s.danger.content
                                    HibpKAnonymity.PasswordStrength.FAIR -> s.suspicious.content
                                    HibpKAnonymity.PasswordStrength.STRONG -> s.safe.content
                                },
                            )
                        }
                        Button(
                            onClick = { onCheckPassword(password) },
                            enabled = password.isNotEmpty() && !checkingPassword,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Password, null)
                            Text(" " + stringResource(R.string.tools_hibp_btn))
                        }
                        if (checkingPassword) LinearProgressIndicator(Modifier.fillMaxWidth())
                        passwordError?.let { err ->
                            Text(err, style = MaterialTheme.typography.bodySmall, color = s.danger.content)
                        }
                        passwordResult?.let { res ->
                            if (res.breachCount > 0) {
                                StatusCard(
                                    icon = Icons.Rounded.GppBad,
                                    color = s.danger,
                                    title = stringResource(R.string.tools_hibp_pwned, res.breachCount),
                                    subtitle = stringResource(R.string.tools_hibp_pwned_sub, res.prefixSent),
                                )
                            } else {
                                StatusCard(
                                    icon = Icons.Rounded.VerifiedUser,
                                    color = s.safe,
                                    title = stringResource(R.string.tools_hibp_safe),
                                    subtitle = stringResource(R.string.tools_hibp_safe_sub, res.prefixSent),
                                )
                            }
                        }
                    }
                }
            }

            // 3. Skaner załączników (RLO / podwójne rozszerzenia) i nagłówków e-mail
            item { SectionHeader(stringResource(R.string.tools_att_header)) }
            item { AttachmentInspectorCard(onReadClipboard = onReadClipboard) }

            // 4. Oficjalne infolinie bankowe PL / UK (100% offline weryfikator)
            item { SectionHeader(stringResource(R.string.tools_helplines_header)) }
            item { OfficialHelplinesCard(onDial = onDial) }

            // 5. Higiena prywatności + Szybkie audyty
            item { SectionHeader(stringResource(R.string.tools_privacy_header)) }
            item {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.tools_clip_wipe_btn),
                        subtitle = stringResource(R.string.tools_clip_wipe_sub),
                        leading = {
                            IconBubble(
                                androidx.compose.material.icons.Icons.Rounded.CleaningServices,
                                container = MaterialTheme.colorScheme.secondaryContainer,
                                content = MaterialTheme.colorScheme.onSecondaryContainer,
                                size = 36,
                            )
                        },
                        modifier = Modifier.clickable(onClick = onWipeClipboard),
                    )
                    ListRow(
                        title = stringResource(R.string.exif_title),
                        subtitle = stringResource(R.string.tools_exif_sub),
                        leading = { IconBubble(Icons.Rounded.LocationOff, container = MaterialTheme.colorScheme.primaryContainer, content = MaterialTheme.colorScheme.primary, size = 36) },
                        modifier = Modifier.clickable(onClick = onPickPhotoForExif),
                    )
                    if (!easyMode) {
                        ListRow(
                            title = stringResource(R.string.hardening_title),
                            subtitle = stringResource(R.string.hardening_tile_sub),
                            leading = { IconBubble(Icons.Rounded.VerifiedUser, container = s.safe.container, content = s.safe.onContainer, size = 36) },
                            modifier = Modifier.clickable(onClick = onOpenHardening),
                        )
                        ListRow(
                            title = stringResource(R.string.pa_anti_trojan_title),
                            subtitle = stringResource(R.string.tools_audit_sub),
                            leading = { IconBubble(Icons.Rounded.Security, container = s.danger.container, content = s.danger.onContainer, size = 36) },
                            modifier = Modifier.clickable(onClick = onOpenAudit),
                        )
                        ListRow(
                            title = stringResource(R.string.tr_title),
                            subtitle = stringResource(R.string.tools_radar_sub),
                            leading = { IconBubble(Icons.Rounded.Radar, container = s.suspicious.container, content = s.suspicious.onContainer, size = 36) },
                            modifier = Modifier.clickable(onClick = onOpenTrackerRadar),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentInspectorCard(onReadClipboard: () -> String) {
    val s = ShieldTheme.status
    var input by rememberSaveable { mutableStateOf("") }
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            Text(
                stringResource(R.string.tools_att_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(stringResource(R.string.tools_att_label)) },
                maxLines = 4,
                trailingIcon = {
                    IconButton(onClick = { input = onReadClipboard() }) {
                        Icon(Icons.Rounded.ContentPaste, stringResource(R.string.action_paste))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (input.isNotBlank()) {
                val report = remember(input) { io.github.jack4b.shield.engine.security.AttachmentInspector.inspect(input) }
                if (report.dangerous) {
                    val lines = report.findings.map { f ->
                        val title = when (f.code) {
                            io.github.jack4b.shield.engine.security.AttachmentFindingCode.RLO_SPOOFING -> R.string.att_rlo
                            io.github.jack4b.shield.engine.security.AttachmentFindingCode.DOUBLE_EXTENSION -> R.string.att_double_ext
                            io.github.jack4b.shield.engine.security.AttachmentFindingCode.DANGEROUS_EXTENSION -> R.string.att_danger_ext
                            io.github.jack4b.shield.engine.security.AttachmentFindingCode.EMAIL_REPLY_MISMATCH -> R.string.att_reply_mismatch
                            io.github.jack4b.shield.engine.security.AttachmentFindingCode.EMAIL_AUTH_FAIL -> R.string.att_auth_fail
                            io.github.jack4b.shield.engine.security.AttachmentFindingCode.EMBEDDED_USSD -> R.string.att_ussd
                        }
                        "• ${stringResource(title)}: ${f.detail}"
                    }
                    StatusCard(
                        icon = Icons.Rounded.GppBad,
                        color = s.danger,
                        title = stringResource(R.string.tools_att_danger_title),
                        subtitle = lines.joinToString("\n"),
                    )
                } else {
                    StatusCard(
                        icon = Icons.Rounded.VerifiedUser,
                        color = s.safe,
                        title = stringResource(R.string.tools_att_safe_title),
                        subtitle = stringResource(R.string.tools_att_safe_sub),
                    )
                }
            }
        }
    }
}

@Composable
private fun OfficialHelplinesCard(onDial: (String) -> Unit) {
    val s = ShieldTheme.status
    var query by rememberSaveable { mutableStateOf("") }
    val verified = remember(query) { io.github.jack4b.shield.engine.security.OfficialHelplines.verify(query) }
    val matches = remember(query) { io.github.jack4b.shield.engine.security.OfficialHelplines.search(query).take(6) }
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            Text(
                stringResource(R.string.tools_helplines_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.tools_helplines_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (verified != null) {
                StatusCard(
                    icon = Icons.Rounded.VerifiedUser,
                    color = s.safe,
                    title = stringResource(R.string.tools_helpline_verified, verified.institution),
                    subtitle = verified.numberDisplay + if (verified.note.isNotBlank()) " · ${verified.note}" else "",
                ) {
                    OutlinedButton(onClick = { onDial(verified.numberDisplay) }) {
                        Text(stringResource(R.string.tools_helpline_dial))
                    }
                }
            } else if (query.count { it.isDigit() } >= 7) {
                StatusCard(
                    icon = Icons.Rounded.GppMaybe,
                    color = s.suspicious,
                    title = stringResource(R.string.tools_helpline_unknown),
                    subtitle = stringResource(R.string.tools_helpline_unknown_sub),
                )
            }
        }
        matches.forEach { h ->
            ListRow(
                title = h.institution,
                subtitle = "${h.numberDisplay} · ${h.region.name}" + if (h.note.isNotBlank()) " · ${h.note}" else "",
                leading = {
                    IconBubble(
                        androidx.compose.material.icons.Icons.Rounded.Call,
                        container = if (h.emergency) s.danger.container else MaterialTheme.colorScheme.primaryContainer,
                        content = if (h.emergency) s.danger.onContainer else MaterialTheme.colorScheme.primary,
                        size = 36,
                    )
                },
                modifier = Modifier.clickable { onDial(h.numberDisplay) },
            )
        }
    }
}
