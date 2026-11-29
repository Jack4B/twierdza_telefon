package io.github.jack4b.shield.feature.scan

import androidx.compose.ui.res.stringResource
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
                value = if (uri == null) Result.failure(IllegalArgumentException("Brak pliku")) else runCatching { c.fileInspector.inspect(uri) }
            }
            var online by remember { mutableStateOf<OnlineVerdict?>(null) }
            var onlineRunning by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val vtReady = ExternalService.VIRUSTOTAL in keys && ExternalService.VIRUSTOTAL in settings.serviceConsent

            ShieldTheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor) {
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
                            Text("  Tarcza · skan pliku", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { finish() }) { Icon(Icons.Rounded.Close, "Zamknij") }
                        }
                        when (val r = result) {
                            null -> {
                                Text("Liczę skrót SHA-256…", style = MaterialTheme.typography.bodyMedium)
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                            else -> r.fold(
                                onSuccess = { inspection ->
                                    FileReport(
                                        inspection = inspection,
                                        signatures = signatures,
                                        online = online,
                                        onlineRunning = onlineRunning,
                                        virusTotalReady = vtReady,
                                        onVirusTotal = {
                                            onlineRunning = true
                                            scope.launch {
                                                val key = c.apiKeyStore.get(ExternalService.VIRUSTOTAL)
                                                online = if (key == null) {
                                                    OnlineVerdict(ExternalService.VIRUSTOTAL, OnlineVerdict.Level.ERROR, "Brak klucza VirusTotal")
                                                } else {
                                                    c.virusTotalClient.lookupFile(key, inspection.sha256).toVerdict()
                                                }
                                                onlineRunning = false
                                            }
                                        },
                                        onAddVirusTotal = {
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
                                        title = "Nie udało się odczytać pliku",
                                        subtitle = e.message ?: "Aplikacja nie udostępniła pliku.",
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
    online: OnlineVerdict?,
    onlineRunning: Boolean,
    virusTotalReady: Boolean,
    onVirusTotal: () -> Unit,
    onAddVirusTotal: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onCopy: (String) -> Unit,
) {
    val s = ShieldTheme.status
    val malware = inspection.malware
    val risk = inspection.apk?.risk
    when {
        malware != null && malware.first == MalwareScanner.TEST_SOURCE -> StatusCard(
            icon = Icons.Rounded.GppBad, color = s.danger,
            title = "Plik testowy wykryty",
            subtitle = "To niegroźny plik testowy Tarczy — skaner działa poprawnie.",
        )
        malware != null -> StatusCard(
            icon = Icons.Rounded.GppBad, color = s.danger,
            title = "Złośliwy plik",
            subtitle = "Rozpoznany jako ${malware.second ?: "znane malware"} (${malware.first}). Nie otwieraj i nie instaluj — usuń plik.",
        )
        risk?.level == ApkRiskLevel.HIGH -> StatusCard(
            icon = Icons.Rounded.GppMaybe, color = s.suspicious,
            title = "Ryzykowna aplikacja",
            subtitle = "Nie ma jej w bazie, ale prosi o uprawnienia typowe dla trojanów bankowych. Instaluj tylko ze sprawdzonego źródła.",
        )
        else -> StatusCard(
            icon = Icons.Rounded.VerifiedUser, color = if (signatures > 0) s.safe else s.unknown,
            title = "Nie znaleziono w bazie",
            subtitle = if (signatures > 0) {
                "Sprawdzono w $signatures sygnaturach. Brak w bazie nie gwarantuje bezpieczeństwa — liczy się źródło pliku."
            } else {
                "Baza sygnatur jest pusta — pobierz MalwareBazaar w Skanerze, by rozpoznawać znane zagrożenia."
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
                            listOfNotNull(apk.packageName, apk.versionName?.let { "wersja $it" }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    if (apk.installedLabel != null) "Aktualizacja zainstalowanej aplikacji „${apk.installedLabel}”." else "Ta aplikacja nie jest zainstalowana.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text(inspection.name, style = MaterialTheme.typography.titleMedium)
            }
            Text("Rozmiar: ${ScanTexts.size(inspection.size)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (risk != null && risk.capabilities.isNotEmpty()) {
            GroupItem(Modifier.padding(Spacing.l)) {
                Text("Uprawnienia warte uwagi", style = MaterialTheme.typography.titleSmall)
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
            OutlinedButton(onClick = { onCopy(inspection.sha256) }) { Text("Kopiuj skrót") }
        }
    }

    if (online != null) {
        val color = when (online.level) {
            OnlineVerdict.Level.CLEAN -> s.safe
            OnlineVerdict.Level.SUSPICIOUS -> s.suspicious
            OnlineVerdict.Level.MALICIOUS -> s.danger
            else -> s.unknown
        }
        StatusCard(icon = Icons.Rounded.Shield, color = color, title = online.title, subtitle = online.detail ?: "VirusTotal") {
            online.reportUrl?.let { url -> OutlinedButton(onClick = { onOpenUrl(url) }) { Text("Raport VirusTotal") } }
        }
    }
    if (virusTotalReady) {
        FilledTonalButton(
            onClick = onVirusTotal,
            enabled = !onlineRunning && online == null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(if (onlineRunning) "Sprawdzam…" else "Sprawdź w VirusTotal (tylko skrót)") }
    } else {
        OutlinedButton(onClick = onAddVirusTotal, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Dodaj VirusTotal (sprawdzanie po skrócie)") }
    }
    Text(
        "Plik nie opuszcza telefonu. Do VirusTotal trafia tylko skrót SHA-256 — i tylko po tapnięciu.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
