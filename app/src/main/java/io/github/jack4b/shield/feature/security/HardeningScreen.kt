package io.github.jack4b.shield.feature.security

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.security.DeviceHardeningScanner
import io.github.jack4b.shield.engine.security.HardeningCheck
import io.github.jack4b.shield.engine.security.HardeningCheckId
import io.github.jack4b.shield.engine.security.HardeningReport
import io.github.jack4b.shield.engine.security.HardeningSeverity
import io.github.jack4b.shield.ui.components.ActionTile
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.components.TileAccents
import io.github.jack4b.shield.ui.components.TileGrid
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.TechType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Audyt twardości urządzenia (Hardening Score 0–100%, 100% offline).
 * Ocenia blokadę ekranu, ADB/USB debugging, opcje programisty, profil służbowy (Vwork),
 * obce instalatory APK, wiek łatek bezpieczeństwa, proxy HTTP, certyfikaty CA, zdalny pulpit i ukryte aplikacje.
 */
@Composable
fun HardeningScreen(
    onBack: () -> Unit,
    onOpenAudit: () -> Unit = {},
    onOpenTrackerRadar: () -> Unit = {},
) {
    val context = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    val report by produceState<HardeningReport?>(null, reload) {
        value = withContext(Dispatchers.IO) { DeviceHardeningScanner(context).scan() }
    }

    fun openSettings(action: String) {
        runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    fun remediate(check: HardeningCheck) {
        when (check.id) {
            HardeningCheckId.SCREEN_LOCK -> openSettings(Settings.ACTION_SECURITY_SETTINGS)
            HardeningCheckId.USB_DEBUGGING,
            HardeningCheckId.DEVELOPER_OPTIONS,
            -> openSettings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            HardeningCheckId.WORK_PROFILE -> openSettings(Settings.ACTION_SYNC_SETTINGS)
            HardeningCheckId.UNKNOWN_INSTALLERS,
            HardeningCheckId.REMOTE_ACCESS_APPS,
            HardeningCheckId.HIDDEN_APPS,
            HardeningCheckId.USER_CA_CERTS,
            -> onOpenAudit()
            HardeningCheckId.SECURITY_PATCH -> openSettings(Settings.ACTION_DEVICE_INFO_SETTINGS)
            HardeningCheckId.HTTP_PROXY -> openSettings(Settings.ACTION_WIFI_SETTINGS)
            HardeningCheckId.PRIVATE_DNS_BYPASS -> openSettings(Settings.ACTION_WIRELESS_SETTINGS)
        }
    }

    HardeningContent(
        report = report,
        onBack = onBack,
        onRefresh = { reload++ },
        onFix = ::remediate,
        onOpenAudit = onOpenAudit,
        onOpenTrackerRadar = onOpenTrackerRadar,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HardeningContent(
    report: HardeningReport?,
    onBack: () -> Unit,
    onRefresh: () -> Unit = {},
    onFix: (HardeningCheck) -> Unit = {},
    onOpenAudit: () -> Unit = {},
    onOpenTrackerRadar: () -> Unit = {},
) {
    val s = ShieldTheme.status
    val a = TileAccents
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.hardening_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, stringResource(R.string.action_refresh))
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
            if (report == null) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            Text(stringResource(R.string.hardening_scanning), style = MaterialTheme.typography.titleMedium)
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                }
            } else {
                item { HardeningHero(report) }
                item {
                    val tiles: List<@Composable (Modifier) -> Unit> = listOf(
                        { m ->
                            ActionTile(
                                Icons.Rounded.Security,
                                stringResource(R.string.pa_anti_trojan_title),
                                stringResource(R.string.hardening_link_audit),
                                a.danger,
                                onOpenAudit,
                                m,
                            )
                        },
                        { m ->
                            ActionTile(
                                Icons.Rounded.Radar,
                                stringResource(R.string.tr_title),
                                stringResource(R.string.hardening_link_radar),
                                a.warn,
                                onOpenTrackerRadar,
                                m,
                            )
                        },
                    )
                    TileGrid(tiles, columns = 2)
                }
                item { SectionHeader(stringResource(R.string.hardening_checks_header, report.checks.size)) }
                item {
                    GroupCard {
                        report.checks.forEach { check ->
                            val color = when (check.severity) {
                                HardeningSeverity.OK -> s.safe
                                HardeningSeverity.WARNING -> s.suspicious
                                HardeningSeverity.CRITICAL -> s.danger
                            }
                            val icon = when (check.severity) {
                                HardeningSeverity.OK -> Icons.Rounded.CheckCircle
                                HardeningSeverity.WARNING -> Icons.Rounded.Warning
                                HardeningSeverity.CRITICAL -> Icons.Rounded.GppBad
                            }
                            GroupItem(
                                Modifier
                                    .then(if (check.severity != HardeningSeverity.OK) Modifier.clickable { onFix(check) } else Modifier)
                                    .padding(horizontal = Spacing.l, vertical = Spacing.m),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    IconBubble(icon, container = color.container, content = color.onContainer, size = 36)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(stringResource(checkTitleRes(check.id)), style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            checkDescription(check),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (check.severity != HardeningSeverity.OK) {
                                        OutlinedButton(onClick = { onFix(check) }) {
                                            Text(stringResource(R.string.hardening_fix_btn))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HardeningHero(report: HardeningReport) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    val color = when {
        report.score >= 85 && report.criticalCount == 0 -> s.safe
        report.score >= 60 -> s.suspicious
        else -> s.danger
    }
    val headline = when {
        report.score >= 85 && report.criticalCount == 0 -> stringResource(R.string.hardening_grade_strong)
        report.score >= 60 -> stringResource(R.string.hardening_grade_medium)
        else -> stringResource(R.string.hardening_grade_weak)
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, color.content.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.l),
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        0f to color.container.copy(alpha = 0.65f),
                        0.65f to scheme.surfaceContainer,
                    ),
                )
                .padding(Spacing.l),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(76.dp)) {
                val track = scheme.surfaceContainerHighest
                val accent = color.content
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 6.dp.toPx()
                    val inset = stroke / 2f + 2.dp.toPx()
                    val sz = Size(size.width - inset * 2, size.height - inset * 2)
                    val tl = Offset(inset, inset)
                    drawArc(track, -90f, 360f, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
                    drawArc(accent, -90f, 360f * (report.score / 100f), false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                Text(
                    "${report.score}%",
                    style = TechType.number.copy(fontSize = 18.sp),
                    color = accent,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TechLabel(stringResource(R.string.hardening_score_label), color = color.content)
                Text(headline, style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.hardening_summary, report.criticalCount, report.warningCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@androidx.annotation.StringRes
private fun checkTitleRes(id: HardeningCheckId): Int = when (id) {
    HardeningCheckId.SCREEN_LOCK -> R.string.hc_screen_lock
    HardeningCheckId.USB_DEBUGGING -> R.string.hc_adb
    HardeningCheckId.DEVELOPER_OPTIONS -> R.string.hc_dev_opts
    HardeningCheckId.WORK_PROFILE -> R.string.hc_work_profile
    HardeningCheckId.UNKNOWN_INSTALLERS -> R.string.hc_unknown_installers
    HardeningCheckId.SECURITY_PATCH -> R.string.hc_security_patch
    HardeningCheckId.HTTP_PROXY -> R.string.hc_http_proxy
    HardeningCheckId.USER_CA_CERTS -> R.string.hc_user_ca
    HardeningCheckId.PRIVATE_DNS_BYPASS -> R.string.hc_private_dns
    HardeningCheckId.REMOTE_ACCESS_APPS -> R.string.hc_remote_access
    HardeningCheckId.HIDDEN_APPS -> R.string.hc_hidden_apps
}

@Composable
private fun checkDescription(check: HardeningCheck): String {
    if (check.severity == HardeningSeverity.OK) return stringResource(R.string.hc_ok_desc)
    return when (check.id) {
        HardeningCheckId.SCREEN_LOCK -> stringResource(R.string.hc_screen_lock_bad)
        HardeningCheckId.USB_DEBUGGING -> stringResource(R.string.hc_adb_bad)
        HardeningCheckId.DEVELOPER_OPTIONS -> stringResource(R.string.hc_dev_opts_bad)
        HardeningCheckId.WORK_PROFILE -> stringResource(R.string.hc_work_profile_bad, check.detail)
        HardeningCheckId.UNKNOWN_INSTALLERS -> stringResource(R.string.hc_unknown_installers_bad, check.detail)
        HardeningCheckId.SECURITY_PATCH -> stringResource(R.string.hc_security_patch_bad, check.detail)
        HardeningCheckId.HTTP_PROXY -> stringResource(R.string.hc_http_proxy_bad, check.detail)
        HardeningCheckId.USER_CA_CERTS -> stringResource(R.string.hc_user_ca_bad, check.detail)
        HardeningCheckId.PRIVATE_DNS_BYPASS -> stringResource(R.string.hc_private_dns_bad)
        HardeningCheckId.REMOTE_ACCESS_APPS -> stringResource(R.string.hc_remote_access_bad, check.detail)
        HardeningCheckId.HIDDEN_APPS -> stringResource(R.string.hc_hidden_apps_bad, check.detail)
    }
}
