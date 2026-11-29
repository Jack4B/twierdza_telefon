package io.github.jack4b.shield.feature.links

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Add
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.feature.diagnostics.SystemChecks
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

/** Ustawienia Link Shield — w tym tryb "domyślna przeglądarka" (sprawdzanie każdego kliknięcia, jak URLCheck). */
@Composable
fun LinkShieldScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = context.appContainer
    val scope = rememberCoroutineScope()
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    var isDefault by remember { mutableStateOf(SystemChecks.isDefaultBrowser(context)) }
    var browsers by remember { mutableStateOf(BrowserList.browsers(context)) }
    LifecycleResumeEffect(Unit) {
        isDefault = SystemChecks.isDefaultBrowser(context)
        browsers = BrowserList.browsers(context)
        onPauseOrDispose {}
    }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = SystemChecks.isDefaultBrowser(context)
    }
    LinkShieldContent(
        settings = settings,
        isDefaultBrowser = isDefault,
        browsers = browsers,
        onBack = onBack,
        onEnabled = { scope.launch { container.linkShieldToggle.setEnabled(it) } },
        onDefaultBrowser = {
            val intents = SystemChecks.browserRoleIntents(context)
            val first = intents.first()
            runCatching { roleLauncher.launch(first) }.onFailure { runCatching { context.startActivity(intents.last()) } }
        },
        onAutoOpen = { scope.launch { container.settingsRepository.setAutoOpenSafeLinks(it) } },
        onTargetBrowser = { scope.launch { container.settingsRepository.setTargetBrowser(it) } },
        onTry = { context.startActivity(SystemChecks.tryLinkIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
        onAddDomain = { domain, trusted -> scope.launch { container.settingsRepository.setDomainRule(domain, trusted) } },
        onRemoveDomain = { scope.launch { container.settingsRepository.removeDomainRule(it) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkShieldContent(
    settings: AppSettings,
    isDefaultBrowser: Boolean,
    browsers: List<BrowserApp>,
    onBack: () -> Unit,
    onEnabled: (Boolean) -> Unit,
    onDefaultBrowser: () -> Unit,
    onAutoOpen: (Boolean) -> Unit,
    onTargetBrowser: (String?) -> Unit,
    onTry: () -> Unit,
    onAddDomain: (String, Boolean) -> Unit = { _, _ -> },
    onRemoveDomain: (String) -> Unit = {},
    addDomainOpen: Boolean = false,
    inlineDialogs: Boolean = false,
) {
    var pickBrowser by remember { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(addDomainOpen) }
    val s = ShieldTheme.status
    val target = browsers.firstOrNull { it.packageName == settings.targetBrowser }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.onb_feat_links)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                GroupCard {
                    SwitchRow(
                        title = stringResource(R.string.ls_1),
                        subtitle = stringResource(R.string.ls_2),
                        checked = settings.linkShieldEnabled,
                        onCheckedChange = onEnabled,
                        icon = Icons.Rounded.Link,
                    )
                    ListRow(
                        title = stringResource(R.string.ls_3),
                        subtitle = stringResource(R.string.ls_4),
                        leading = { IconBubble(Icons.Rounded.TouchApp, size = 40) },
                        modifier = Modifier.clickable(onClick = onTry),
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.ls_5)) }
            item {
                Text(
                    stringResource(R.string.ls_6) +
                        stringResource(R.string.ls_7),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs),
                )
            }
            item {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.ls_8),
                        subtitle = if (isDefaultBrowser) stringResource(R.string.ls_9) else stringResource(R.string.ls_10),
                        leading = { IconBubble(Icons.Rounded.Public, size = 40) },
                        trailing = {
                            StatusBadge(
                                if (isDefaultBrowser) StatusVisual(stringResource(R.string.app_name), Icons.Rounded.Link, s.safe)
                                else StatusVisual(stringResource(R.string.action_set_up), Icons.AutoMirrored.Rounded.OpenInNew, s.unknown),
                            )
                        },
                        modifier = Modifier.clickable(onClick = onDefaultBrowser),
                    )
                    ListRow(
                        title = stringResource(R.string.ls_11),
                        subtitle = target?.label ?: when (browsers.size) {
                            0 -> stringResource(R.string.ls_12)
                            1 -> browsers.first().label
                            else -> stringResource(R.string.ls_13)
                        },
                        leading = { BrowserIcon(target) },
                        modifier = Modifier.clickable { pickBrowser = true },
                    )
                    SwitchRow(
                        title = stringResource(R.string.ls_14),
                        subtitle = stringResource(R.string.ls_15),
                        checked = settings.autoOpenSafeLinks,
                        onCheckedChange = onAutoOpen,
                        icon = Icons.Rounded.Bolt,
                    )
                }
            }
            item { SectionHeader(stringResource(R.string.ld_title)) }
            item { DomainRulesCard(settings.trustedDomains, settings.blockedDomains, onRemoveDomain, onAdd = { adding = true }) }
            if (adding && inlineDialogs) item { AddDomainDialog(inline = true, onDismiss = { adding = false }) { d, t -> adding = false; onAddDomain(d, t) } }
            item {
                Text(
                    stringResource(R.string.ls_16),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.s),
                )
            }
        }
    }

    if (adding && !inlineDialogs) AddDomainDialog(inline = false, onDismiss = { adding = false }) { d, t -> adding = false; onAddDomain(d, t) }

    if (pickBrowser) {
        AlertDialog(
            onDismissRequest = { pickBrowser = false },
            title = { Text(stringResource(R.string.ls_17)) },
            text = {
                LazyColumn {
                    item { BrowserOption(stringResource(R.string.ls_13), null, settings.targetBrowser == null) { onTargetBrowser(null); pickBrowser = false } }
                    items(browsers, key = { it.packageName }) { b ->
                        BrowserOption(b.label, b, settings.targetBrowser == b.packageName) { onTargetBrowser(b.packageName); pickBrowser = false }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickBrowser = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

@Composable
private fun BrowserOption(label: String, app: BrowserApp?, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = Spacing.s),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        if (app != null) BrowserIcon(app, size = 28)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun BrowserIcon(app: BrowserApp?, size: Int = 40) {
    val bitmap = remember(app?.packageName) {
        app?.icon?.let { runCatching { it.toBitmap(96, 96).asImageBitmap() }.getOrNull() }
    }
    if (bitmap != null) {
        Image(bitmap, contentDescription = null, modifier = Modifier.size(androidx.compose.ui.unit.Dp(size.toFloat())))
    } else {
        IconBubble(Icons.Rounded.Public, size = size)
    }
}

/** Reguły domen użytkownika: zaufane (zawsze bezpieczne) i zablokowane (zawsze niebezpieczne) — z subdomenami. */
@Composable
private fun DomainRulesCard(trusted: Set<String>, blocked: Set<String>, onRemove: (String) -> Unit, onAdd: () -> Unit) {
    val s = ShieldTheme.status
    val all = (trusted.map { it to true } + blocked.map { it to false }).sortedBy { it.first }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        if (all.isEmpty()) {
            Text(
                stringResource(R.string.ld_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.xs),
            )
        } else {
            GroupCard {
                all.forEach { (domain, isTrusted) ->
                    val color = if (isTrusted) s.safe else s.danger
                    ListRow(
                        title = io.github.jack4b.shield.ui.components.breakableHost(domain),
                        subtitle = stringResource(if (isTrusted) R.string.ld_trusted_sub else R.string.ld_blocked_sub),
                        leading = {
                            IconBubble(
                                if (isTrusted) Icons.Rounded.VerifiedUser else Icons.Rounded.Block,
                                container = color.container, content = color.onContainer, size = 40,
                            )
                        },
                        trailing = {
                            IconButton(onClick = { onRemove(domain) }) {
                                Icon(Icons.Rounded.Delete, stringResource(R.string.ld_remove, domain))
                            }
                        },
                    )
                }
            }
        }
        androidx.compose.material3.OutlinedButton(onClick = onAdd, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
            Text(" " + stringResource(R.string.ld_add))
        }
    }
}

@Composable
private fun AddDomainDialog(inline: Boolean, onDismiss: () -> Unit, onAdd: (String, Boolean) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var trusted by rememberSaveable { mutableStateOf(false) }
    val normalized = io.github.jack4b.shield.engine.link.Domains.normalizeUserDomain(text)
    io.github.jack4b.shield.ui.components.ShieldAlertDialog(
        inline = inline,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ld_add_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                androidx.compose.material3.OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.ld_domain_label)) },
                    singleLine = true,
                    isError = text.isNotBlank() && normalized == null,
                    supportingText = {
                        Text(
                            when {
                                text.isBlank() -> stringResource(R.string.ld_domain_hint)
                                normalized == null -> stringResource(R.string.ld_domain_invalid)
                                else -> stringResource(R.string.ld_domain_preview, normalized)
                            },
                        )
                    },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(Modifier.selectableGroup()) {
                    listOf(false to R.string.ld_block_option, true to R.string.ld_trust_option).forEach { (t, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .selectable(selected = trusted == t, role = androidx.compose.ui.semantics.Role.RadioButton) { trusted = t }
                                .padding(vertical = Spacing.xs),
                        ) {
                            androidx.compose.material3.RadioButton(selected = trusted == t, onClick = null)
                            Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = Spacing.m))
                        }
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { normalized?.let { onAdd(it, trusted) } }, enabled = normalized != null) {
                Text(stringResource(R.string.action_add))
            }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
