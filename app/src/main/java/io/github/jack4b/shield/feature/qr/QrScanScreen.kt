package io.github.jack4b.shield.feature.qr

import android.net.Uri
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
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.jack4b.shield.engine.link.LinkExtractor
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
}

/** Kod QR → sprawdzenie linku. Zdjęcie aparatem (bez uprawnienia CAMERA) albo z galerii / zrzutu ekranu. */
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
            val link = text?.let { LinkExtractor.extract(it).firstOrNull() }
            if (link != null) onCheckLink(link)
            result = if (text == null) QrResult.NotFound else QrResult.Text(text)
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
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrScanContent(result: QrResult, onBack: () -> Unit, onCamera: () -> Unit, onGallery: () -> Unit, onCopy: (String) -> Unit) {
    val s = ShieldTheme.status
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Kod QR") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Wstecz") } },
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
                    title = "Sprawdź kod QR",
                    subtitle = "Naklejki na parkometrach, ulotki, maile „zeskanuj, aby dopłacić” — oszuści podmieniają kody. Tarcza odczyta kod na telefonie i sprawdzi link, zanim go otworzysz.",
                ) {
                    Button(onClick = onCamera, modifier = Modifier.fillMaxWidth().heightIn(min = Spacing.primaryButtonHeight)) {
                        Icon(Icons.Rounded.CameraAlt, null); Text("  Zrób zdjęcie kodu")
                    }
                    OutlinedButton(onClick = onGallery, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Icon(Icons.Rounded.Image, null); Text("  Wybierz zdjęcie lub zrzut ekranu")
                    }
                }
            }
            when (result) {
                QrResult.Idle -> Unit
                QrResult.Working -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                QrResult.NotFound -> item {
                    Text(
                        "Nie znaleziono kodu na zdjęciu. Zrób zdjęcie z bliska, prosto i bez odblasków.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                    )
                }
                is QrResult.Text -> item {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            Text("Zawartość kodu", style = MaterialTheme.typography.titleMedium)
                            SelectionContainer { Text(result.text, style = MaterialTheme.typography.bodyLarge) }
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                Text(
                                    if (LinkExtractor.extract(result.text).isEmpty()) "To nie jest link — Tarcza nic nie otwiera." else "Link został sprawdzony na osobnym ekranie.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedButton(onClick = { onCopy(result.text) }) { Text("Kopiuj") }
                            }
                        }
                    }
                }
            }
        }
    }
}
