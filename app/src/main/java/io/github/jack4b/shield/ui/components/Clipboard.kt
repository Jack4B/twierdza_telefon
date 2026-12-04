package io.github.jack4b.shield.ui.components

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * Dostęp do schowka. [hasText] sprawdza tylko opis zawartości — bez czytania treści
 * (Android 12+ pokazuje komunikat przy odczycie), treść czytamy dopiero po tapnięciu "Wklej".
 */
class ClipboardAccess(val hasText: Boolean, val read: () -> String?)

@Composable
fun rememberClipboard(): ClipboardAccess {
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    var hasText by remember { mutableStateOf(clipboard.hasTextDescription()) }
    DisposableEffect(clipboard) {
        val listener = ClipboardManager.OnPrimaryClipChangedListener { hasText = clipboard.hasTextDescription() }
        clipboard.addPrimaryClipChangedListener(listener)
        onDispose { clipboard.removePrimaryClipChangedListener(listener) }
    }
    return remember(hasText) { ClipboardAccess(hasText) { readClipboard(context) } }
}

private fun ClipboardManager.hasTextDescription(): Boolean =
    primaryClipDescription?.let { it.hasMimeType("text/plain") || it.hasMimeType("text/html") || it.hasMimeType("text/uri-list") } == true

private fun readClipboard(context: Context): String? =
    context.getSystemService(ClipboardManager::class.java)
        .primaryClip?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()?.ifEmpty { null }
