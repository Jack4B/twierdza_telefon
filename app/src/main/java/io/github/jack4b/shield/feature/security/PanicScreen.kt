package io.github.jack4b.shield.feature.security

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sos
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.data.scan.PermissionAudit
import io.github.jack4b.shield.engine.scan.ApkCapability
import io.github.jack4b.shield.engine.security.OfficialHelplines
import io.github.jack4b.shield.feature.adblock.AdblockViewModel
import io.github.jack4b.shield.ui.components.ActionTile
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.components.TileAccents
import io.github.jack4b.shield.ui.components.TileGrid
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PanicScanSummary(
    val loading: Boolean = true,
    val remoteTools: List<String> = emptyList(),
    val remotePackages: List<String> = emptyList(),
    val accessibilityApps: Int = 0,
    val hiddenApps: Int = 0,
    val userCaCount: Int = 0,
) {
    val totalFindings: Int get() = remoteTools.size + accessibilityApps + hiddenApps + userCaCount
}

/**
 * Tryb Paniki („Podejrzewam atak!”):
 * 1-tap izolacja sieci (Lockdown), czyszczenie schowka, opcjonalny Atomic Stop (Shizuku),
 * błyskawiczny skan wektorów trojanów bankowych, skróty do ustawień i oficjalne numery alarmowe PL/UK (100% offline).
 */
@Composable
fun PanicScreen(
    onBack: () -> Unit,
    onOpenAudit: () -> Unit = {},
    onOpenHardening: () -> Unit = {},
    onOpenTools: () -> Unit = {},
    onOpenScamGuide: () -> Unit = {},
    onOpenFamily: () -> Unit = {},
) {
    val context = LocalContext.current
    val family by context.appContainer.familyStore.family.collectAsStateWithLifecycle(initialValue = io.github.jack4b.shield.data.family.Family())
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val shizuku = context.appContainer.shizukuManager
    val shizukuStatus by shizuku.status.collectAsStateWithLifecycle()
    val shizukuReady = shizukuStatus is io.github.jack4b.shield.data.shizuku.ShizukuStatus.Ready
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val vpnConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            vm.setLockdownMode(true)
            vm.start(context)
        }
    }

    val summary by produceState(PanicScanSummary()) {
        value = withContext(Dispatchers.IO) {
            val auditor = PermissionAudit(context)
            val audits = runCatching { auditor.audit() }.getOrDefault(emptyList())
            val cas = runCatching { auditor.userCaCertificates() }.getOrDefault(emptyList())
            val remotes = audits.filter { it.remoteTool != null }
            PanicScanSummary(
                loading = false,
                remoteTools = remotes.mapNotNull { it.remoteTool?.displayName },
                remotePackages = remotes.map { it.packageName },
                accessibilityApps = audits.count { ApkCapability.ACCESSIBILITY in it.risk.capabilities },
                hiddenApps = audits.count { !it.hasLauncherIcon },
                userCaCount = cas.size,
            )
        }
    }

    fun openSystemSettings(action: String) {
        runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    fun dial(number: String) = contactHelpline(context, number)

    fun wipeClipboard() {
        runCatching {
            val cm = context.getSystemService(ClipboardManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                cm?.clearPrimaryClip()
            } else {
                cm?.setPrimaryClip(ClipData.newPlainText("", ""))
            }
            Toast.makeText(context, context.getString(R.string.tools_clip_wiped), Toast.LENGTH_SHORT).show()
        }
    }

    fun runAtomicStop() {
        if (!shizukuReady || summary.remotePackages.isEmpty()) return
        scope.launch {
            val stopped = shizuku.atomicPanicStop(summary.remotePackages)
            if (stopped > 0) {
                Toast.makeText(context, context.getString(R.string.shizuku_atomic_panic_toast, stopped), Toast.LENGTH_LONG).show()
            }
        }
    }

    val lockdownActive = state.settings.lockdownMode && state.vpn.status == VpnStatus.ON
    PanicContent(
        lockdownActive = lockdownActive,
        summary = summary,
        shizukuReady = shizukuReady,
        onBack = onBack,
        onToggleLockdown = { enable ->
            if (enable) {
                vm.setLockdownMode(true)
                runAtomicStop()
                if (state.vpn.status != VpnStatus.ON) {
                    val intent = VpnService.prepare(context)
                    if (intent != null) vpnConsent.launch(intent) else vm.start(context)
                }
            } else {
                vm.setLockdownMode(false)
            }
        },
        onAtomicPanicStop = ::runAtomicStop,
        onWipeClipboard = ::wipeClipboard,
        onOpenAccessibility = { openSystemSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
        onOpenSecuritySettings = { openSystemSettings(Settings.ACTION_SECURITY_SETTINGS) },
        onOpenAppsSettings = { openSystemSettings(Settings.ACTION_APPLICATION_SETTINGS) },
        onOpenAudit = onOpenAudit,
        onOpenHardening = onOpenHardening,
        onOpenTools = onOpenTools,
        onOpenScamGuide = onOpenScamGuide,
        family = family,
        onCallFamily = { io.github.jack4b.shield.feature.family.callFamily(context, family) },
        onOpenFamily = onOpenFamily,
        onDial = ::dial,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PanicContent(
    lockdownActive: Boolean,
    summary: PanicScanSummary,
    shizukuReady: Boolean = false,
    onBack: () -> Unit,
    onToggleLockdown: (Boolean) -> Unit = {},
    onAtomicPanicStop: () -> Unit = {},
    onWipeClipboard: () -> Unit = {},
    onOpenAccessibility: () -> Unit = {},
    onOpenSecuritySettings: () -> Unit = {},
    onOpenAppsSettings: () -> Unit = {},
    onOpenAudit: () -> Unit = {},
    onOpenHardening: () -> Unit = {},
    onOpenTools: () -> Unit = {},
    onDial: (String) -> Unit = {},
    onOpenScamGuide: () -> Unit = {},
    family: io.github.jack4b.shield.data.family.Family = io.github.jack4b.shield.data.family.Family(),
    onCallFamily: () -> Unit = {},
    onOpenFamily: () -> Unit = {},
) {
    val s = ShieldTheme.status
    val a = TileAccents
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.panic_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                StatusCard(
                    icon = if (lockdownActive) Icons.Rounded.Lock else Icons.Rounded.GppBad,
                    color = if (lockdownActive) s.danger else s.suspicious,
                    title = stringResource(if (lockdownActive) R.string.panic_lockdown_on_title else R.string.panic_hero_title),
                    subtitle = stringResource(if (lockdownActive) R.string.panic_lockdown_on_sub else R.string.panic_hero_sub),
                ) {
                    Button(
                        onClick = { onToggleLockdown(!lockdownActive) },
                        colors = if (lockdownActive) {
                            ButtonDefaults.buttonColors()
                        } else {
                            ButtonDefaults.buttonColors(
                                containerColor = s.danger.content,
                                contentColor = MaterialTheme.colorScheme.onError,
                            )
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = Spacing.primaryButtonHeight),
                    ) {
                        Icon(if (lockdownActive) Icons.Rounded.LockOpen else Icons.Rounded.Lock, null)
                        Text(" " + stringResource(if (lockdownActive) R.string.panic_lockdown_off_btn else R.string.panic_lockdown_on_btn))
                    }
                    if (shizukuReady && summary.remotePackages.isNotEmpty()) {
                        androidx.compose.material3.FilledTonalButton(
                            onClick = onAtomicPanicStop,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.GppBad, null)
                            Text(" " + stringResource(R.string.shizuku_atomic_panic_btn))
                        }
                    }
                    OutlinedButton(
                        onClick = onWipeClipboard,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.CleaningServices, null)
                        Text(" " + stringResource(R.string.tools_clip_wipe_btn))
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.panic_scan_header)) }
            item {
                if (summary.loading) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            Text(stringResource(R.string.panic_scanning), style = MaterialTheme.typography.titleSmall)
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                } else {
                    val clean = summary.totalFindings == 0
                    StatusCard(
                        icon = if (clean) Icons.Rounded.VerifiedUser else Icons.Rounded.Warning,
                        color = if (clean) s.safe else s.danger,
                        title = stringResource(if (clean) R.string.panic_scan_clean else R.string.panic_scan_found, summary.totalFindings),
                        subtitle = if (clean) {
                            stringResource(R.string.panic_scan_clean_sub)
                        } else {
                            buildString {
                                if (summary.remoteTools.isNotEmpty()) append(stringResource(R.string.panic_find_remote, summary.remoteTools.joinToString())).append("\n")
                                if (summary.accessibilityApps > 0) append(stringResource(R.string.panic_find_a11y, summary.accessibilityApps)).append("\n")
                                if (summary.hiddenApps > 0) append(stringResource(R.string.panic_find_hidden, summary.hiddenApps)).append("\n")
                                if (summary.userCaCount > 0) append(stringResource(R.string.panic_find_ca, summary.userCaCount))
                            }.trim()
                        },
                    ) {
                        OutlinedButton(onClick = onOpenAudit, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.panic_open_audit))
                        }
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.panic_actions_header)) }
            item {
                val tiles: List<@Composable (Modifier) -> Unit> = listOf(
                    { m ->
                        ActionTile(
                            Icons.Rounded.AccessibilityNew,
                            stringResource(R.string.panic_tile_a11y),
                            stringResource(R.string.panic_tile_a11y_sub),
                            a.danger,
                            onOpenAccessibility,
                            m,
                        )
                    },
                    { m ->
                        ActionTile(
                            Icons.Rounded.AdminPanelSettings,
                            stringResource(R.string.panic_tile_admin),
                            stringResource(R.string.panic_tile_admin_sub),
                            a.warn,
                            onOpenSecuritySettings,
                            m,
                        )
                    },
                    { m ->
                        ActionTile(
                            Icons.Rounded.Apps,
                            stringResource(R.string.panic_tile_apps),
                            stringResource(R.string.panic_tile_apps_sub),
                            a.primary,
                            onOpenAppsSettings,
                            m,
                        )
                    },
                    { m ->
                        ActionTile(
                            Icons.Rounded.Security,
                            stringResource(R.string.hardening_tile_short),
                            stringResource(R.string.hardening_tile_sub),
                            a.safe,
                            onOpenHardening,
                            m,
                        )
                    },
                )
                TileGrid(tiles, columns = 2)
            }

            item { SectionHeader(stringResource(R.string.panic_emergency_header)) }
            item {
                val emergency = OfficialHelplines.ALL.filter { it.emergency }
                GroupCard {
                    io.github.jack4b.shield.feature.family.FamilyRow(family, onCallFamily, onOpenFamily)
                    ListRow(
                        title = stringResource(R.string.sg_title),
                        subtitle = stringResource(R.string.sg_row_sub),
                        leading = { IconBubble(Icons.Rounded.Sos, container = s.danger.container, content = s.danger.onContainer, size = 36) },
                        modifier = Modifier.clickable(onClick = onOpenScamGuide),
                    )
                    emergency.forEach { h ->
                        ListRow(
                            title = h.institution,
                            subtitle = "${h.numberDisplay} · ${h.note}",
                            leading = {
                                IconBubble(
                                    Icons.Rounded.Call,
                                    container = s.danger.container,
                                    content = s.danger.onContainer,
                                    size = 36,
                                )
                            },
                            modifier = Modifier.clickable { onDial(h.numberDisplay) },
                        )
                    }
                    ListRow(
                        title = stringResource(R.string.panic_all_banks),
                        subtitle = stringResource(R.string.panic_all_banks_sub),
                        leading = {
                            IconBubble(
                                Icons.Rounded.VerifiedUser,
                                container = MaterialTheme.colorScheme.primaryContainer,
                                content = MaterialTheme.colorScheme.primary,
                                size = 36,
                            )
                        },
                        modifier = Modifier.clickable(onClick = onOpenTools),
                    )
                }
            }
        }
    }
}
