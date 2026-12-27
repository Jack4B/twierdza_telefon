package io.github.jack4b.shield.feature.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.BuildConfig
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.shizuku.ShizukuStatus
import io.github.jack4b.shield.data.update.AppRelease
import io.github.jack4b.shield.data.update.AppUpdater
import io.github.jack4b.shield.data.update.DownloadResult
import io.github.jack4b.shield.data.update.DownloadedApk
import io.github.jack4b.shield.data.update.UpdateCheckResult
import io.github.jack4b.shield.engine.dns.DataSaved
import io.github.jack4b.shield.feature.links.UrlOpener
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val latest: String) : UpdateUiState
    data class Available(val release: AppRelease) : UpdateUiState
    data class Downloading(val release: AppRelease, val downloaded: Long, val total: Long) : UpdateUiState
    data class Ready(val release: AppRelease, val apk: DownloadedApk) : UpdateUiState
    data class Error(val message: String, val release: AppRelease? = null) : UpdateUiState
}

/** Podstrona „Aktualizacje” w Ochronie: sprawdzanie GitHub Releases, weryfikacja SHA-256 + podpisu i instalacja APK. */
@Composable
fun UpdateSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var canInstall by remember { mutableStateOf(AppUpdater.canInstallPackages(context)) }
    val checksumErr = stringResource(R.string.upd_err_checksum)
    val installErr = stringResource(R.string.upd_err_install)

    LifecycleResumeEffect(Unit) {
        canInstall = AppUpdater.canInstallPackages(context)
        onPauseOrDispose {}
    }

    fun checkNow() {
        downloadJob?.cancel()
        state = UpdateUiState.Checking
        scope.launch {
            state = when (val r = AppUpdater.check(BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.Available -> UpdateUiState.Available(r.release)
                is UpdateCheckResult.UpToDate -> UpdateUiState.UpToDate(r.latestVersion)
                is UpdateCheckResult.Error -> UpdateUiState.Error(r.message)
            }
        }
    }

    fun startDownload(release: AppRelease) {
        downloadJob?.cancel()
        state = UpdateUiState.Downloading(release, 0L, release.apkSizeBytes)
        downloadJob = scope.launch {
            when (
                val res = AppUpdater.downloadAndVerify(context, release) { done, total ->
                    state = UpdateUiState.Downloading(release, done, total)
                }
            ) {
                is DownloadResult.Ready -> {
                    state = UpdateUiState.Ready(release, res.apk)
                    if (res.apk.signatureMatches != false && AppUpdater.canInstallPackages(context)) {
                        AppUpdater.launchInstaller(context, res.apk.file)
                    }
                }
                is DownloadResult.ChecksumMismatch -> state = UpdateUiState.Error(checksumErr, release)
                is DownloadResult.Error -> state = UpdateUiState.Error(res.message, release)
            }
        }
    }

    val scheme = MaterialTheme.colorScheme
    val status = ShieldTheme.status

    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        SectionHeader(stringResource(R.string.upd_section))

        // Karta bieżącej wersji + akcja sprawdzania
        Surface(
            shape = MaterialTheme.shapes.large,
            color = scheme.surfaceContainer,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBubble(
                        Icons.Rounded.SystemUpdate,
                        container = scheme.primaryContainer,
                        content = scheme.primary,
                        size = 44,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TechLabel(stringResource(R.string.upd_current_label))
                        Text(
                            "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                Text(
                    stringResource(R.string.upd_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                if (state !is UpdateUiState.Checking && state !is UpdateUiState.Downloading) {
                    Button(
                        onClick = ::checkNow,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth().height(Spacing.primaryButtonHeight),
                    ) {
                        Icon(Icons.Rounded.CloudDownload, null, Modifier.size(18.dp))
                        Text(" " + stringResource(R.string.upd_check_button))
                    }
                }
            }
        }

        val container = context.appContainer
        val auto by container.settingsRepository.settings.map { it.autoUpdate }.collectAsStateWithLifecycle(initialValue = false)
        val shizuku by container.shizukuManager.status.collectAsStateWithLifecycle()
        AutoUpdateCard(
            on = auto,
            silent = canInstall || shizuku is ShizukuStatus.Ready,
            onToggle = { scope.launch { container.settingsRepository.setAutoUpdate(it) } },
            onAllow = { AppUpdater.openInstallPermissionSettings(context) },
        )

        when (val st = state) {
            UpdateUiState.Idle -> Unit

            UpdateUiState.Checking -> Surface(
                shape = MaterialTheme.shapes.large,
                color = scheme.surfaceContainer,
                border = BorderStroke(1.dp, scheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text(stringResource(R.string.upd_checking), style = MaterialTheme.typography.titleSmall, color = scheme.primary)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }

            is UpdateUiState.UpToDate -> Surface(
                shape = MaterialTheme.shapes.large,
                color = scheme.surfaceContainer,
                border = BorderStroke(1.dp, status.safe.content.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(Spacing.l),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBubble(Icons.Rounded.CheckCircle, container = status.safe.container, content = status.safe.content, size = 40)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.upd_up_to_date), style = MaterialTheme.typography.titleSmall, color = status.safe.content)
                        Text(
                            stringResource(R.string.upd_up_to_date_text, st.latest),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            is UpdateUiState.Available -> AvailableCard(
                release = st.release,
                onDownload = { startDownload(st.release) },
                onOpenGithub = { UrlOpener.open(context, st.release.htmlUrl) },
            )

            is UpdateUiState.Downloading -> Surface(
                shape = MaterialTheme.shapes.large,
                color = scheme.surfaceContainer,
                border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    TechLabel(stringResource(R.string.upd_downloading_label), color = scheme.primary)
                    Text(stringResource(R.string.upd_downloading, st.release.version), style = MaterialTheme.typography.titleSmall)
                    if (st.total > 0L) {
                        val frac = (st.downloaded.toFloat() / st.total.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                        Text(
                            "${DataSaved.formatBytes(st.downloaded)} / ${DataSaved.formatBytes(st.total)} · ${(frac * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(DataSaved.formatBytes(st.downloaded), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                    OutlinedButton(
                        onClick = {
                            downloadJob?.cancel()
                            state = UpdateUiState.Available(st.release)
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }

            is UpdateUiState.Ready -> Surface(
                shape = MaterialTheme.shapes.large,
                color = scheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (st.apk.signatureMatches == false) status.suspicious.content.copy(alpha = 0.5f)
                    else status.safe.content.copy(alpha = 0.5f),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(
                            Icons.Rounded.VerifiedUser,
                            container = if (st.apk.signatureMatches == false) status.suspicious.container else status.safe.container,
                            content = if (st.apk.signatureMatches == false) status.suspicious.content else status.safe.content,
                            size = 40,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                stringResource(R.string.upd_ready_title, st.release.version),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                stringResource(if (st.apk.sha256Verified) R.string.upd_sha_ok else R.string.upd_sha_computed, st.apk.sha256Hex.take(12)),
                                style = MaterialTheme.typography.bodySmall,
                                color = status.safe.content,
                            )
                        }
                    }
                    when (st.apk.signatureMatches) {
                        true -> Text(
                            stringResource(R.string.upd_sig_ok),
                            style = MaterialTheme.typography.bodySmall,
                            color = status.safe.content,
                        )
                        false -> Text(
                            stringResource(R.string.upd_sig_mismatch),
                            style = MaterialTheme.typography.bodySmall,
                            color = status.suspicious.content,
                        )
                        null -> Unit
                    }
                    if (st.apk.signatureMatches == false) {
                        OutlinedButton(
                            onClick = { UrlOpener.open(context, st.release.htmlUrl) },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.OpenInNew, null, Modifier.size(18.dp))
                            Text(" " + stringResource(R.string.upd_open_github))
                        }
                    } else if (!canInstall) {
                        Text(
                            stringResource(R.string.upd_need_perm),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { AppUpdater.openInstallPermissionSettings(context) },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth().height(Spacing.primaryButtonHeight),
                        ) {
                            Text(stringResource(R.string.upd_grant_perm))
                        }
                    } else {
                        Button(
                            onClick = {
                                if (!AppUpdater.launchInstaller(context, st.apk.file)) {
                                    state = UpdateUiState.Error(installErr, st.release)
                                }
                            },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth().height(Spacing.primaryButtonHeight),
                        ) {
                            Text(stringResource(R.string.upd_install_now))
                        }
                    }
                }
            }

            is UpdateUiState.Error -> Surface(
                shape = MaterialTheme.shapes.large,
                color = scheme.surfaceContainer,
                border = BorderStroke(1.dp, status.danger.content.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(Icons.Rounded.ErrorOutline, container = status.danger.container, content = status.danger.content, size = 40)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.upd_error_title), style = MaterialTheme.typography.titleSmall, color = status.danger.content)
                            Text(st.message, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        }
                    }
                    OutlinedButton(
                        onClick = { UrlOpener.open(context, st.release?.htmlUrl ?: AppUpdater.RELEASES_URL) },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.OpenInNew, null, Modifier.size(18.dp))
                        Text(" " + stringResource(R.string.upd_open_github))
                    }
                }
            }
        }

        // Karta źródeł (GitHub / Obtainium / F-Droid)
        SectionHeader(stringResource(R.string.upd_sources_section))
        GroupCard {
            ListRow(
                title = stringResource(R.string.upd_github_releases),
                subtitle = stringResource(R.string.upd_github_releases_sub),
                leading = { IconBubble(Icons.Rounded.OpenInNew, size = 40) },
                modifier = Modifier.clickable { UrlOpener.open(context, AppUpdater.RELEASES_URL) },
            )
            ListRow(
                title = stringResource(R.string.upd_verify_info_title),
                subtitle = stringResource(R.string.upd_verify_info_sub),
                leading = { IconBubble(Icons.Rounded.Security, size = 40) },
                trailing = null,
            )
        }
    }
}

@Composable
private fun AvailableCard(
    release: AppRelease,
    onDownload: () -> Unit,
    onOpenGithub: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
                IconBubble(Icons.Rounded.NewReleases, container = scheme.primaryContainer, content = scheme.primary, size = 44)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TechLabel(stringResource(R.string.upd_available_label), color = scheme.primary)
                    Text(
                        stringResource(R.string.upd_available_title, release.version),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (release.apkSizeBytes > 0L) {
                        Text(
                            "${release.apkName} · ${DataSaved.formatBytes(release.apkSizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (release.notes.isNotBlank()) {
                val snippet = release.notes.lines()
                    .filterNot { it.startsWith("SHA-256") || it.startsWith("```") }
                    .take(10)
                    .joinToString("\n")
                    .trim()
                if (snippet.isNotBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = scheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            snippet,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(Spacing.m),
                        )
                    }
                }
            }
            Button(
                onClick = onDownload,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().height(Spacing.primaryButtonHeight),
            ) {
                Icon(Icons.Rounded.CloudDownload, null, Modifier.size(18.dp))
                Text(" " + stringResource(R.string.upd_download_install))
            }
            OutlinedButton(
                onClick = onOpenGithub,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.OpenInNew, null, Modifier.size(18.dp))
                Text(" " + stringResource(R.string.upd_open_github))
            }
        }
    }
}

/** Aktualizacje w tle. [silent] = jest czym zainstalować bez pytania (zgoda na instalowanie albo Shizuku). */
@Composable
fun AutoUpdateCard(on: Boolean, silent: Boolean, onToggle: (Boolean) -> Unit, onAllow: () -> Unit) {
    GroupCard {
        SwitchRow(
            title = stringResource(R.string.au_title),
            subtitle = stringResource(R.string.au_text),
            checked = on,
            onCheckedChange = onToggle,
        )
        if (on && !silent) {
            ListRow(
                title = stringResource(R.string.au_allow),
                subtitle = stringResource(R.string.au_allow_text),
                modifier = Modifier.clickable(onClick = onAllow),
            )
        }
    }
}
