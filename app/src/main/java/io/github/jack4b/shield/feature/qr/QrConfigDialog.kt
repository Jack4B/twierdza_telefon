package io.github.jack4b.shield.feature.qr

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import io.github.jack4b.shield.R
import io.github.jack4b.shield.engine.backup.QrConfigCodec
import io.github.jack4b.shield.engine.backup.QrConfigPayload
import io.github.jack4b.shield.feature.adblock.ProfileTileService
import io.github.jack4b.shield.ui.theme.Spacing

import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** Generator bitmapy kodu QR (ZXing core, 100% offline). */
object QrBitmapGenerator {
    fun render(content: String, sizePx: Int = 512): ImageBitmap? = runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                pixels[rowOffset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }.asImageBitmap()
    }.getOrNull()
}

/** Okno wyświetlające kod QR z konfiguracją Tarczy do szybkiego przeniesienia na drugi telefon (np. rodziców). */
@Composable
fun QrConfigExportDialog(
    payload: QrConfigPayload,
    onDismiss: () -> Unit,
) {
    val encoded = remember(payload) { QrConfigCodec.encode(payload) }
    val bitmap = remember(encoded) { QrBitmapGenerator.render(encoded) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.qr_cfg_export_title)) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (bitmap != null) {
                    Surface(color = androidx.compose.ui.graphics.Color.White, shape = MaterialTheme.shapes.medium) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = stringResource(R.string.qr_cfg_export_title),
                            modifier = Modifier.size(220.dp).padding(12.dp),
                        )
                    }
                }
                Text(
                    stringResource(
                        R.string.qr_cfg_export_summary,
                        stringResource(ProfileTileService.profileLabelRes(payload.profile)),
                        payload.lists.size,
                        payload.callBlockedNumbers.size + payload.callTrustedNumbers.size + payload.blockedDomains.size + payload.allowedDomains.size,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(R.string.qr_cfg_no_secrets),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
    )
}
