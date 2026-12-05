package io.github.jack4b.shield.feature.scan

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DesktopAccessDisabled
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.scan.AppAudit
import io.github.jack4b.shield.data.scan.PermissionAudit
import io.github.jack4b.shield.engine.scan.ApkCapability
import io.github.jack4b.shield.engine.scan.ApkRiskLevel
import io.github.jack4b.shield.engine.security.UserCaCertificate
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AuditActions(
    val onAppInfo: (String) -> Unit = {},
    val onUninstall: (String) -> Unit = {},
    val onOpenAccessibility: () -> Unit = {},
    val onOpenSecuritySettings: () -> Unit = {},
)

private enum class AuditFilter { RISKY, REMOTE, HIDDEN, ALL }

@Composable
fun PermissionAuditScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var refresh by rememberSaveable { mutableStateOf(0) }
    LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose {} }
    val loaded by produceState<Pair<List<AppAudit>, List<UserCaCertificate>>?>(null, refresh) {
        value = withContext(Dispatchers.IO) {
            val auditor = PermissionAudit(context)
            auditor.audit() to auditor.userCaCertificates()
        }
    }
    PermissionAuditContent(
        audits = loaded?.first,
        userCaCerts = loaded?.second.orEmpty(),
        onBack = onBack,
        actions = AuditActions(
            onAppInfo = { pkg -> runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$pkg".toUri())) } },
            onUninstall = { pkg -> runCatching { context.startActivity(Intent(Intent.ACTION_DELETE, "package:$pkg".toUri())) } },
            onOpenAccessibility = { runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } },
            onOpenSecuritySettings = { runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) } },
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PermissionAuditContent(
    audits: List<AppAudit>?,
    actions: AuditActions,
    onBack: () -> Unit,
    userCaCerts: List<UserCaCertificate> = emptyList(),
) {
    var filter by rememberSaveable { mutableStateOf(AuditFilter.RISKY) }
    val s = ShieldTheme.status
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pa_anti_trojan_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            if (audits == null) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                return@LazyColumn
            }
            val high = audits.count { it.level == ApkRiskLevel.HIGH } + userCaCerts.size
            val elevated = audits.count { it.level == ApkRiskLevel.ELEVATED }
            val accessibility = audits.filter { ApkCapability.ACCESSIBILITY in it.active }
            val remoteTools = audits.filter { it.remoteTool != null }
            val hiddenApps = audits.filter { !it.hasLauncherIcon }

            item {
                StatusCard(
                    icon = if (high > 0) Icons.Rounded.GppBad else if (elevated > 0 || remoteTools.isNotEmpty()) Icons.Rounded.GppMaybe else Icons.Rounded.VerifiedUser,
                    color = if (high > 0) s.danger else if (elevated > 0 || remoteTools.isNotEmpty()) s.suspicious else s.safe,
                    title = when {
                        high > 0 -> stringResource(R.string.pa_to_check, high)
                        elevated > 0 || remoteTools.isNotEmpty() -> stringResource(R.string.pa_1)
                        else -> stringResource(R.string.pa_2)
                    },
                    subtitle = stringResource(R.string.pa_trojan_summary, audits.size, accessibility.size, remoteTools.size, hiddenApps.size, userCaCerts.size),
                ) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        if (accessibility.isNotEmpty()) {
                            OutlinedButton(onClick = actions.onOpenAccessibility) { Text(stringResource(R.string.pa_4)) }
                        }
                        if (userCaCerts.isNotEmpty()) {
                            OutlinedButton(onClick = actions.onOpenSecuritySettings) { Text(stringResource(R.string.pa_open_certs)) }
                        }
                    }
                }
            }

            // Tarcza Anti-Vishing: AnyDesk / TeamViewer / RustDesk / AirDroid
            if (remoteTools.isNotEmpty()) {
                item {
                    StatusCard(
                        icon = Icons.Rounded.DesktopAccessDisabled,
                        color = s.suspicious,
                        title = stringResource(R.string.vishing_card_title, remoteTools.size),
                        subtitle = stringResource(R.string.vishing_card_sub, remoteTools.joinToString { it.remoteTool?.displayName ?: it.label }),
                    )
                }
            }

            // Obce certyfikaty CA użytkownika (wykrywanie podsłuchu HTTPS / MITM)
            if (userCaCerts.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.pa_user_ca_header)) }
                item {
                    GroupCard {
                        userCaCerts.forEach { cert ->
                            GroupItem(Modifier.padding(Spacing.l)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                    Icon(Icons.Rounded.Security, null, tint = s.danger.content)
                                    Text(cert.subject, style = MaterialTheme.typography.titleSmall)
                                }
                                if (cert.sha256Short.isNotBlank()) {
                                    Text("SHA-256: ${cert.sha256Short}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(stringResource(R.string.pa_user_ca_warn), style = MaterialTheme.typography.bodySmall, color = s.danger.content)
                            }
                        }
                    }
                }
            }

            val effectiveFilter = when {
                filter == AuditFilter.REMOTE && remoteTools.isEmpty() -> AuditFilter.RISKY
                filter == AuditFilter.HIDDEN && hiddenApps.isEmpty() -> AuditFilter.RISKY
                else -> filter
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    FilterChip(selected = effectiveFilter == AuditFilter.RISKY, onClick = { filter = AuditFilter.RISKY }, label = { Text(stringResource(R.string.pa_filter_risky)) })
                    if (remoteTools.isNotEmpty()) {
                        FilterChip(selected = effectiveFilter == AuditFilter.REMOTE, onClick = { filter = AuditFilter.REMOTE }, label = { Text(stringResource(R.string.pa_filter_remote, remoteTools.size)) })
                    }
                    if (hiddenApps.isNotEmpty()) {
                        FilterChip(selected = effectiveFilter == AuditFilter.HIDDEN, onClick = { filter = AuditFilter.HIDDEN }, label = { Text(stringResource(R.string.pa_filter_hidden, hiddenApps.size)) })
                    }
                    FilterChip(selected = effectiveFilter == AuditFilter.ALL, onClick = { filter = AuditFilter.ALL }, label = { Text(stringResource(R.string.pa_5)) })
                }
            }

            val visible = when (effectiveFilter) {
                AuditFilter.RISKY -> audits.filter { it.level != ApkRiskLevel.LOW || it.active.isNotEmpty() || it.remoteTool != null || !it.hasLauncherIcon }
                AuditFilter.REMOTE -> remoteTools
                AuditFilter.HIDDEN -> hiddenApps
                AuditFilter.ALL -> audits
            }
            if (visible.isEmpty()) {
                item { Text(stringResource(R.string.pa_6), style = MaterialTheme.typography.bodyMedium) }
            }
            items(visible, key = { it.packageName }) { AuditRow(it, actions) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuditRow(a: AppAudit, actions: AuditActions) {
    val s = ShieldTheme.status
    val visual = when (a.level) {
        ApkRiskLevel.HIGH -> StatusVisual(stringResource(R.string.pa_7), Icons.Rounded.GppBad, s.danger)
        ApkRiskLevel.ELEVATED -> StatusVisual(stringResource(R.string.pa_8), Icons.Rounded.GppMaybe, s.suspicious)
        ApkRiskLevel.LOW -> StatusVisual(stringResource(R.string.pa_9), Icons.Rounded.VerifiedUser, s.safe)
    }
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(a.label, style = MaterialTheme.typography.titleMedium)
                StatusBadge(visual)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                if (a.sideloaded) {
                    Surface(shape = CircleShape, color = s.suspicious.container, contentColor = s.suspicious.onContainer) {
                        Text(stringResource(R.string.pa_10), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
                if (a.overlayGranted) {
                    Surface(shape = CircleShape, color = s.danger.container, contentColor = s.danger.onContainer) {
                        Text(stringResource(R.string.pa_overlay_active), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
                if (!a.hasLauncherIcon) {
                    Surface(shape = CircleShape, color = s.danger.container, contentColor = s.danger.onContainer) {
                        Text(stringResource(R.string.pa_hidden_stalkerware), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
                a.remoteTool?.let { tool ->
                    Surface(shape = CircleShape, color = s.suspicious.container, contentColor = s.suspicious.onContainer) {
                        Text(stringResource(R.string.pa_remote_badge, tool.family), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
                a.active.forEach { cap ->
                    Surface(shape = CircleShape, color = s.danger.container, contentColor = s.danger.onContainer) {
                        Text(stringResource(R.string.pa_enabled, activeLabel(cap)), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
            }
            a.risk.capabilities.take(6).forEach { cap ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text("•", color = if (cap.points >= 3) s.suspicious.content else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(ScanTexts.capability(cap)), style = MaterialTheme.typography.bodyMedium)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                TextButton(onClick = { actions.onAppInfo(a.packageName) }) { Text(stringResource(R.string.msg_25)) }
                TextButton(onClick = { actions.onUninstall(a.packageName) }) { Text(stringResource(R.string.action_uninstall)) }
            }
        }
    }
}

@Composable
private fun activeLabel(c: ApkCapability) = when (c) {
    ApkCapability.ACCESSIBILITY -> stringResource(R.string.pa_cap_accessibility)
    ApkCapability.NOTIFICATION_LISTENER -> stringResource(R.string.pa_cap_notifications)
    ApkCapability.DEVICE_ADMIN -> stringResource(R.string.pa_cap_admin)
    else -> c.name.lowercase()
}
