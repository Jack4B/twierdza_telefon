package io.github.jack4b.shield.feature.privacy

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.engine.privacy.ImageFormat
import io.github.jack4b.shield.engine.privacy.ImageMetadataStripper
import io.github.jack4b.shield.engine.privacy.MetadataSummary
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

data class CleanedPhoto(
    val uri: Uri,
    val mimeType: String,
    val summary: MetadataSummary,
)

/**
 * Akcja systemowa „Udostępnij zdjęcie → Tarcza: Usuń lokalizację i metadane”.
 * Usuwa współrzędne GPS, model telefonu, datę, komentarze i dane EXIF/XMP/IPTC zanim zdjęcie trafi
 * na OLX, Vinted lub komunikator — w 100% offline.
 */
class ExifStripActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val inputUris = extractImageUris(intent)
        if (inputUris.isEmpty()) {
            finish()
            return
        }
        val settingsFlow = appContainer.settingsRepository.settings

        setContent {
            val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
            var cleaned by remember { mutableStateOf<List<CleanedPhoto>?>(null) }
            var error by remember { mutableStateOf<String?>(null) }

            LaunchedEffect(Unit) {
                val res = withContext(Dispatchers.IO) { runCatching { stripAll(inputUris) } }
                res.onSuccess { cleaned = it }.onFailure { error = it.message ?: getString(R.string.err_generic) }
            }

            ShieldTheme(
                themeMode = settings.themeMode,
                palette = settings.themePalette,
                dynamicColor = settings.dynamicColor,
                customAccentColor = settings.customAccentColor,
                amoledBlack = settings.amoledBlack,
            ) {
                ExifStripContent(
                    photos = cleaned,
                    error = error,
                    onShare = { list -> shareCleaned(list) },
                    onClose = { finish() },
                )
            }
        }
    }

    private fun extractImageUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                listOfNotNull(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                list.orEmpty().take(10)
            }
            else -> {
                val extra = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_URI, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_URI)
                }
                listOfNotNull(extra)
            }
        }
    }

    private fun stripAll(uris: List<Uri>): List<CleanedPhoto> {
        val dir = File(cacheDir, "clean_photos").apply {
            mkdirs()
            // Posprzątaj stare pliki sprzed >1 godz.
            val cutoff = System.currentTimeMillis() - 60 * 60 * 1000L
            listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        }
        val out = mutableListOf<CleanedPhoto>()
        val stamp = System.currentTimeMillis()
        val maxPhotoBytes = 40 * 1024 * 1024
        for ((idx, uri) in uris.withIndex()) {
            val raw = contentResolver.openInputStream(uri)?.use { input ->
                val bos = ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxPhotoBytes) throw IllegalArgumentException(getString(R.string.exif_error))
                    bos.write(buf, 0, n)
                }
                bos.toByteArray()
            } ?: continue
            val stripped = ImageMetadataStripper.strip(raw)
            val (finalBytes, ext, mime, summary) = when (stripped.summary.format) {
                ImageFormat.JPEG -> Quad(stripped.cleanBytes, "jpg", "image/jpeg", stripped.summary)
                ImageFormat.PNG -> Quad(stripped.cleanBytes, "png", "image/png", stripped.summary)
                ImageFormat.UNKNOWN -> {
                    // Fallback dla WebP/HEIC: dekodowanie pikseli do czystego JPEG bez żadnych metadanych.
                    val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size)
                        ?: continue
                    val bos = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, 95, bos)
                    bmp.recycle()
                    val clean = bos.toByteArray()
                    Quad(
                        clean, "jpg", "image/jpeg",
                        MetadataSummary(ImageFormat.JPEG, removedSections = listOf("RE-ENCODED"), bytesRemoved = (raw.size - clean.size).coerceAtLeast(0)),
                    )
                }
            }
            val file = File(dir, "clean_${stamp}_$idx.$ext")
            file.writeBytes(finalBytes)
            val shareUri = FileProvider.getUriForFile(this, "$packageName.files", file)
            out += CleanedPhoto(shareUri, mime, summary)
        }
        if (out.isEmpty()) throw IllegalStateException(getString(R.string.exif_error))
        return out
    }

    private fun shareCleaned(photos: List<CleanedPhoto>) {
        if (photos.isEmpty()) return
        val share = if (photos.size == 1) {
            val single = photos.single()
            Intent(Intent.ACTION_SEND).apply {
                type = single.mimeType
                putExtra(Intent.EXTRA_STREAM, single.uri)
                clipData = android.content.ClipData.newRawUri(null, single.uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val uris = ArrayList(photos.map { it.uri })
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                clipData = android.content.ClipData.newRawUri(null, uris.first()).apply {
                    uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) }
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        startActivity(Intent.createChooser(share, getString(R.string.exif_share_title)))
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    companion object {
        private const val EXTRA_URI = "io.github.jack4b.shield.EXIF_URI"

        fun intent(context: Context, uri: Uri): Intent =
            Intent(context, ExifStripActivity::class.java).putExtra(EXTRA_URI, uri)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExifStripContent(
    photos: List<CleanedPhoto>?,
    error: String?,
    onShare: (List<CleanedPhoto>) -> Unit,
    onClose: () -> Unit,
) {
    val s = ShieldTheme.status
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.exif_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.action_close))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(Spacing.screen),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            if (error != null) {
                item {
                    StatusCard(
                        icon = Icons.Rounded.PhotoCamera,
                        color = s.danger,
                        title = stringResource(R.string.exif_error),
                        subtitle = error,
                    )
                }
                return@LazyColumn
            }
            if (photos == null) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                return@LazyColumn
            }
            val anyGps = photos.any { it.summary.hasGps }
            val anyMeta = photos.any { it.summary.hasMetadata }
            val totalRemoved = photos.sumOf { it.summary.bytesRemoved }
            val removedKb = if (totalRemoved > 0) maxOf(1, (totalRemoved + 511) / 1024) else 0
            item {
                StatusCard(
                    icon = if (anyGps) Icons.Rounded.LocationOff else Icons.Rounded.VerifiedUser,
                    color = s.safe,
                    title = stringResource(if (anyGps) R.string.exif_gps_removed else if (anyMeta) R.string.exif_meta_removed else R.string.exif_already_clean),
                    subtitle = stringResource(R.string.exif_ready_sub, photos.size, removedKb),
                ) {
                    Button(
                        onClick = { onShare(photos) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = Spacing.primaryButtonHeight),
                    ) {
                        Icon(Icons.Rounded.Share, null)
                        Text(" " + stringResource(R.string.exif_share_clean))
                    }
                }
            }
            photos.forEachIndexed { idx, photo ->
                val sum = photo.summary
                item(key = "p_$idx") {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            Text(
                                stringResource(R.string.exif_photo_n, idx + 1, sum.format.name),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            if (sum.hasGps) {
                                Surface(shape = CircleShape, color = s.danger.container, contentColor = s.danger.onContainer) {
                                    Text(
                                        stringResource(R.string.exif_gps_found, sum.gpsCoordinates ?: "GPS"),
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            sum.cameraLabel?.let {
                                Text(stringResource(R.string.exif_camera, it), style = MaterialTheme.typography.bodyMedium)
                            }
                            sum.dateTime?.let {
                                Text(stringResource(R.string.exif_date, it), style = MaterialTheme.typography.bodyMedium)
                            }
                            if (sum.removedSections.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                    sum.removedSections.forEach { tag ->
                                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                            Text(tag, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    stringResource(R.string.exif_none_found),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
