package io.github.jack4b.shield.feature.scan

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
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
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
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
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.jack4b.shield.data.scan.AppAudit
import io.github.jack4b.shield.data.scan.PermissionAudit
import io.github.jack4b.shield.engine.scan.ApkCapability
import io.github.jack4b.shield.engine.scan.ApkRiskLevel
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AuditActions(val onAppInfo: (String) -> Unit = {}, val onUninstall: (String) -> Unit = {}, val onOpenAccessibility: () -> Unit = {})

@Composable
fun PermissionAuditScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var refresh by rememberSaveable { mutableStateOf(0) }
    LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose {} }
    val audits by produceState<List<AppAudit>?>(null, refresh) { value = withContext(Dispatchers.IO) { PermissionAudit(context).audit() } }
    PermissionAuditContent(
        audits = audits,
        onBack = onBack,
        actions = AuditActions(
            onAppInfo = { pkg -> runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$pkg".toUri())) } },
            onUninstall = { pkg -> runCatching { context.startActivity(Intent(Intent.ACTION_DELETE, "package:$pkg".toUri())) } },
            onOpenAccessibility = { runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } },
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionAuditContent(audits: List<AppAudit>?, actions: AuditActions, onBack: () -> Unit) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val s = ShieldTheme.status
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.scan_15)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_back)) } },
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
            val high = audits.count { it.level == ApkRiskLevel.HIGH }
            val elevated = audits.count { it.level == ApkRiskLevel.ELEVATED }
            val accessibility = audits.filter { ApkCapability.ACCESSIBILITY in it.active }
            item {
                StatusCard(
                    icon = if (high > 0) Icons.Rounded.GppBad else if (elevated > 0) Icons.Rounded.GppMaybe else Icons.Rounded.VerifiedUser,
                    color = if (high > 0) s.danger else if (elevated > 0) s.suspicious else s.safe,
                    title = when {
                        high > 0 -> stringResource(R.string.pa_to_check, high)
                        elevated > 0 -> stringResource(R.string.pa_1)
                        else -> stringResource(R.string.pa_2)
                    },
                    subtitle = stringResource(R.string.pa_summary, audits.size, accessibility.size) +
                        stringResource(R.string.pa_3),
                ) {
                    if (accessibility.isNotEmpty()) OutlinedButton(onClick = actions.onOpenAccessibility) { Text(stringResource(R.string.pa_4)) }
                }
            }
            item { FilterChip(selected = showAll, onClick = { showAll = !showAll }, label = { Text(stringResource(R.string.pa_5)) }) }
            val visible = if (showAll) audits else audits.filter { it.level != ApkRiskLevel.LOW || it.active.isNotEmpty() }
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
            if (a.sideloaded) Text(stringResource(R.string.pa_10), style = MaterialTheme.typography.labelMedium, color = s.suspicious.content)
            if (a.active.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    a.active.forEach { cap ->
                        Surface(shape = CircleShape, color = s.danger.container, contentColor = s.danger.onContainer) {
                            Text(stringResource(R.string.pa_enabled, activeLabel(cap)), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                        }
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
