package io.github.jack4b.shield.feature.qr

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.engine.backup.QrConfigCodec
import io.github.jack4b.shield.engine.backup.QrConfigPayload
import io.github.jack4b.shield.engine.link.LinkExtractor
import io.github.jack4b.shield.feature.adblock.ProfileTileService
import io.github.jack4b.shield.feature.links.UrlOpener
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch
import java.io.File

sealed interface QrResult {
    data object Idle : QrResult
    data object Working : QrResult
    data object NotFound : QrResult
    data class Text(val text: String) : QrResult
    data class Config(val payload: QrConfigPayload, val applied: Boolean = false) : QrResult
}

/** Kod QR → sprawdzenie linku LUB import ustawień Tarczy (`tarcza-qr:v1:...`). */
@Composable
fun QrScanScreen(onBack: () -> Unit, onCheckLink: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<QrResult>(QrResult.Idle) }
    val photoUri = remember {
        val dir = File(context.cacheDir, "qr").apply { mkdirs() }
        FileProvider.getUriForFile(context, "${context.packageName}.files", File(dir, "qr.jpg"))
    }
    fun handle(uri: Uri) {
        result = QrResult.Working
        scope.launch {
            val text = QrDecoder.decode(context, uri)
            runCatching { File(context.cacheDir, "qr/qr.jpg").delete() }
            if (text == null) {
                result = QrResult.NotFound
                return@launch
            }
            val cfg = QrConfigCodec.decode(text)
            if (cfg != null) {
                result = QrResult.Config(cfg)
                return@launch
            }
            val link = LinkExtractor.extract(text).firstOrNull()
            if (link != null) onCheckLink(link)
            result = QrResult.Text(text)
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) handle(photoUri) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::handle) }
    QrScanContent(
        result = result,
        onBack = onBack,
        onCamera = { runCatching { camera.launch(photoUri) } },
        onGallery = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onCopy = { UrlOpener.copy(context, it) },
        onApplyConfig = { payload ->
            scope.launch {
                context.appContainer.profileManager.importQrConfig(payload)
                result = QrResult.Config(payload, applied = true)
                Toast.makeText(context, context.getString(R.string.qr_cfg_imported), Toast.LENGTH_LONG).show()
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrScanContent(
    result: QrResult,
    onBack: () -> Unit,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onCopy: (String) -> Unit,
    onApplyConfig: (QrConfigPayload) -> Unit = {},
) {
    val s = ShieldTheme.status
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.qr_1)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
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
                    icon = Icons.Rounded.QrCodeScanner,
                    color = s.unknown,
                    title = stringResource(R.string.qr_label),
                    subtitle = stringResource(R.string.qr_2),
                ) {
                    Button(onClick = onCamera, modifier = Modifier.fillMaxWidth().heightIn(min = Spacing.primaryButtonHeight)) {
                        Icon(Icons.Rounded.CameraAlt, null); Text(stringResource(R.string.qr_3))
                    }
                    OutlinedButton(onClick = onGallery, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Icon(Icons.Rounded.Image, null); Text(stringResource(R.string.qr_4))
                    }
                }
            }
            when (result) {
                QrResult.Idle -> Unit
                QrResult.Working -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                QrResult.NotFound -> item {
                    Text(
                        stringResource(R.string.qr_5),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                    )
                }
                is QrResult.Config -> item {
                    val p = result.payload
                    StatusCard(
                        icon = Icons.Rounded.Tune,
                        color = s.safe,
                        title = stringResource(if (result.applied) R.string.qr_cfg_imported else R.string.qr_cfg_found_title),
                        subtitle = stringResource(
                            R.string.qr_cfg_export_summary,
                            stringResource(ProfileTileService.profileLabelRes(p.profile)),
                            p.lists.size,
                            p.callBlockedNumbers.size + p.callTrustedNumbers.size + p.blockedDomains.size + p.allowedDomains.size,
                        ),
                    ) {
                        if (!result.applied) {
                            Button(
                                onClick = { onApplyConfig(p) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.qr_cfg_apply_btn))
                            }
                        }
                    }
                }
                is QrResult.Text -> item {
                    val ussd = io.github.jack4b.shield.engine.security.UssdGuard.inspect(result.text)
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        if (ussd != null) {
                            StatusCard(
                                icon = androidx.compose.material.icons.Icons.Rounded.Warning,
                                color = s.danger,
                                title = stringResource(
                                    if (ussd.risk == io.github.jack4b.shield.engine.security.UssdRisk.CALL_FORWARDING) R.string.ussd_danger_forward_title
                                    else R.string.ussd_danger_service_title,
                                ),
                                subtitle = if (ussd.forwardingTarget != null) {
                                    stringResource(R.string.ussd_danger_forward_target, ussd.code, ussd.forwardingTarget!!)
                                } else {
                                    stringResource(R.string.ussd_danger_generic_sub, ussd.code)
                                },
                            )
                        }
                        GroupCard {
                            GroupItem(Modifier.padding(Spacing.l)) {
                                Text(stringResource(R.string.qr_6), style = MaterialTheme.typography.titleMedium)
                                SelectionContainer { Text(result.text, style = MaterialTheme.typography.bodyLarge) }
                                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                    Text(
                                        if (LinkExtractor.extract(result.text).isEmpty()) stringResource(R.string.qr_7) else stringResource(R.string.qr_8),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    OutlinedButton(onClick = { onCopy(result.text) }) { Text(stringResource(R.string.action_copy)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
