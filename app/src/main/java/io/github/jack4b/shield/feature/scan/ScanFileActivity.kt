package io.github.jack4b.shield.feature.scan

import io.github.jack4b.shield.R
import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.data.AppText
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.scan.FileInspection
import io.github.jack4b.shield.data.scan.MalwareScanner
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.OnlineVerdict
import io.github.jack4b.shield.data.services.toVerdict
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.engine.scan.ApkRiskLevel
import io.github.jack4b.shield.feature.links.UrlOpener
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * Skan pojedynczego pliku: "Udostępnij → Tarcza" albo "Otwórz za pomocą" przy pliku APK.
 * Skrót SHA-256 porównany z lokalną bazą + (dla APK) ryzykowne uprawnienia. Plik nie opuszcza telefonu.
 */
class ScanFileActivity : ComponentActivity() {

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val uri = extractUri(intent)
        val c = appContainer
        setContent {
            val settings by c.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val signatures by c.feedRepository.malwareHashCount.collectAsStateWithLifecycle(initialValue = 0)
            val keys by c.apiKeyStore.savedKeys.collectAsStateWithLifecycle(initialValue = emptySet())
            val result by produceState<Result<FileInspection>?>(null, uri) {
                value = if (uri == null) Result.failure(IllegalArgumentException(AppText.get(R.string.sf_1))) else runCatching { c.fileInspector.inspect(uri) }
            }
            var report by remember { mutableStateOf<io.github.jack4b.shield.data.scan.FileReputationReport?>(null) }
            var checking by remember { mutableStateOf(false) }
            var uploadStage by remember { mutableStateOf(-1) }
            val scope = rememberCoroutineScope()
            val vtReady = ExternalService.VIRUSTOTAL in keys && ExternalService.VIRUSTOTAL in settings.serviceConsent
            val sources by produceState(emptyList<String>(), keys, settings.serviceConsent) {
                value = c.fileReputation.readyServices().map { it.displayName }
            }

            ShieldTheme(
                themeMode = settings.themeMode,
                palette = settings.themePalette,
                dynamicColor = settings.dynamicColor,
                customAccentColor = settings.customAccentColor,
                amoledBlack = settings.amoledBlack,
            ) {
                ModalBottomSheet(
                    onDismissRequest = { finish() },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(Spacing.cardGap),
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = Spacing.screen)
                            .padding(bottom = Spacing.xxl),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Shield, null, tint = MaterialTheme.colorScheme.primary)
                            Text(AppText.get(R.string.sf_2), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { finish() }) { Icon(Icons.Rounded.Close, "Zamknij") }
                        }
                        when (val r = result) {
                            null -> {
                                Text(AppText.get(R.string.sf_3), style = MaterialTheme.typography.bodyMedium)
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                            else -> r.fold(
                                onSuccess = { inspection ->
                                    val apk = inspection.apk != null || io.github.jack4b.shield.engine.scan.OnlineCheckPolicy.isAndroidPackage(inspection.name)
                                    FileReport(
                                        inspection = inspection,
                                        signatures = signatures,
                                        onlineSources = sources.size,
                                        report = report,
                                        checking = checking,
                                        // Wysłanie pliku ma sens, gdy VirusTotal go nie zna (po sprawdzeniu skrótu).
                                        canUpload = vtReady && uri != null && report?.results?.any {
                                            it.source == io.github.jack4b.shield.engine.scan.FileSource.VIRUSTOTAL && it.level == io.github.jack4b.shield.engine.scan.SourceLevel.UNKNOWN
                                        } == true,
                                        uploadStage = uploadStage,
                                        onCheckOnline = {
                                            checking = true
                                            scope.launch {
                                                report = c.fileReputation.check(inspection.sha256, apk)
                                                checking = false
                                            }
                                        },
                                        onUpload = {
                                            val source = uri ?: return@FileReport
                                            uploadStage = 0
                                            scope.launch {
                                                val vt = c.fileReputation.uploadToVirusTotal(
                                                    inspection.sha256, inspection.name, inspection.size,
                                                    open = { contentResolver.openInputStream(source) ?: throw java.io.IOException() },
                                                    onProgress = { uploadStage = it },
                                                )
                                                report = report?.let { r -> r.copy(results = r.results.filter { it.source != vt.source } + vt) }
                                                uploadStage = -1
                                            }
                                        },
                                        onAddServices = {
                                            startActivity(
                                                Intent(this@ScanFileActivity, MainActivity::class.java)
                                                    .putExtra(MainActivity.EXTRA_OPEN_SERVICES, true)
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                            )
                                            finish()
                                        },
                                        onOpenUrl = { UrlOpener.open(this@ScanFileActivity, it) },
                                        onCopy = { UrlOpener.copy(this@ScanFileActivity, it) },
                                    )
                                },
                                onFailure = { e ->
                                    StatusCard(
                                        icon = Icons.Rounded.Warning,
                                        color = ShieldTheme.status.unknown,
                                        title = AppText.get(R.string.bk_read_failed),
                                        subtitle = e.message ?: AppText.get(R.string.sf_5),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun extractUri(intent: Intent?): Uri? = when (intent?.action) {
        Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        Intent.ACTION_VIEW -> intent.data
        else -> null
    }
}

@Composable
fun FileReport(
    inspection: FileInspection,
    signatures: Int,
    /** Liczba gotowych źródeł online (1.1.0). */
    onlineSources: Int,
    report: io.github.jack4b.shield.data.scan.FileReputationReport?,
    checking: Boolean,
    canUpload: Boolean,
    /** -1 = nic, 0 = wysyłanie, 1 = analiza w VirusTotal. */
    uploadStage: Int,
    onCheckOnline: () -> Unit,
    onUpload: () -> Unit,
    onAddServices: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onCopy: (String) -> Unit,
    /** Dla testów zrzutów: okno potwierdzenia od razu otwarte, w treści ekranu. */
    confirmUploadInline: Boolean = false,
) {
    val s = ShieldTheme.status
    val malware = inspection.malware
    val risk = inspection.apk?.risk
    when {
        malware != null && malware.first == MalwareScanner.TEST_SOURCE -> StatusCard(
            icon = Icons.Rounded.GppBad, color = s.danger,
            title = AppText.get(R.string.sf_6),
            subtitle = AppText.get(R.string.sf_7),
        )
        malware != null -> StatusCard(
            icon = Icons.Rounded.GppBad, color = s.danger,
            title = AppText.get(R.string.sf_8),
            subtitle = AppText.get(R.string.sf_recognised, malware.second ?: AppText.get(R.string.fw_known_malware), malware.first),
        )
        risk?.level == ApkRiskLevel.HIGH -> StatusCard(
            icon = Icons.Rounded.GppMaybe, color = s.suspicious,
            title = AppText.get(R.string.sf_9),
            subtitle = AppText.get(R.string.sf_10),
        )
        else -> StatusCard(
            icon = Icons.Rounded.VerifiedUser, color = if (signatures > 0) s.safe else s.unknown,
            title = AppText.get(R.string.sf_11),
            subtitle = if (signatures > 0) {
                AppText.get(R.string.sf_checked, signatures)
            } else {
                AppText.get(R.string.sf_12)
            },
        )
    }

    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            val apk = inspection.apk
            if (apk != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    val bmp = remember(apk.packageName) { apk.icon?.let { runCatching { it.toBitmap(96, 96).asImageBitmap() }.getOrNull() } }
                    if (bmp != null) Image(bmp, null, Modifier.size(44.dp))
                    Column(Modifier.weight(1f)) {
                        Text(apk.label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOfNotNull(apk.packageName, apk.versionName?.let { AppText.get(R.string.sf_version, it) }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    if (apk.installedLabel != null) AppText.get(R.string.sf_update_of, apk.installedLabel) else AppText.get(R.string.sf_13),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text(inspection.name, style = MaterialTheme.typography.titleMedium)
            }
            Text(AppText.get(R.string.sf_size, ScanTexts.size(inspection.size)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (risk != null && risk.capabilities.isNotEmpty()) {
            GroupItem(Modifier.padding(Spacing.l)) {
                Text(AppText.get(R.string.sf_14), style = MaterialTheme.typography.titleSmall)
                risk.capabilities.forEach { cap ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        Text("•", color = if (cap.points >= 3) s.suspicious.content else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(ScanTexts.capability(cap)), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        GroupItem(Modifier.padding(Spacing.l)) {
            Text("SHA-256", style = MaterialTheme.typography.titleSmall)
            SelectionContainer {
                Text(inspection.sha256, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
            }
            OutlinedButton(onClick = { onCopy(inspection.sha256) }) { Text(AppText.get(R.string.sf_15)) }
        }
    }

    if (report != null) ReputationCard(report, onOpenUrl)
    var confirmUpload by remember { mutableStateOf(confirmUploadInline) }
    if (confirmUpload) {
        io.github.jack4b.shield.ui.components.ShieldAlertDialog(
            inline = confirmUploadInline,
            onDismissRequest = { confirmUpload = false },
            title = { Text(stringResource(R.string.rep_upload_title)) },
            text = { Text(stringResource(R.string.rep_upload_text)) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { confirmUpload = false; onUpload() }) { Text(stringResource(R.string.rep_upload_confirm)) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmUpload = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    when {
        uploadStage >= 0 -> Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text(stringResource(if (uploadStage == 0) R.string.rep_uploading else R.string.rep_analyzing), style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        canUpload -> OutlinedButton(onClick = { confirmUpload = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.rep_upload))
        }
    }
    if (onlineSources > 0) {
        if (report == null) {
            FilledTonalButton(
                onClick = onCheckOnline,
                enabled = !checking,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(if (checking) stringResource(R.string.rep_checking) else stringResource(R.string.rep_check, onlineSources)) }
        }
    } else {
        OutlinedButton(onClick = onAddServices, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.rep_add_services)) }
    }
    Text(
        stringResource(R.string.rep_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
