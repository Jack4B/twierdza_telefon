package io.github.jack4b.shield.feature.links

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

/** Otwieranie linków z oknem wyboru Tarczy (zamiast systemowego, które na części telefonów było puste). */
class UrlOpenerHandle internal constructor(
    val open: (String) -> Unit,
    val openWith: (String) -> Unit,
)

data class OpenChoice(val label: String, val packageName: String, val icon: ImageBitmap?, val isApp: Boolean)

/**
 * [onOpened] — po otwarciu linku (np. zamknięcie arkusza). Okno wyboru trzeba wywołać w kompozycji:
 * zwracana para (uchwyt, okno).
 */
@Composable
fun rememberUrlOpener(onOpened: () -> Unit = {}): Pair<UrlOpenerHandle, @Composable () -> Unit> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Pair<String, List<OpenChoice>>?>(null) }
    var offerRemember by remember { mutableStateOf(false) }

    fun choices(url: String) = UrlOpener.candidates(context, url).map {
        OpenChoice(it.label, it.packageName, runCatching { it.icon?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull(), it.isApp)
    }

    fun ask(url: String, remember: Boolean) {
        val list = choices(url)
        when {
            list.isEmpty() -> UrlOpener.noApp(context, url)
            else -> { offerRemember = remember; pending = url to list }
        }
    }

    val handle = remember {
        UrlOpenerHandle(
            open = { url ->
                val target = UrlOpener.directTarget(context, url)
                if (target != null && UrlOpener.launch(context, url, target)) onOpened() else ask(url, remember = true)
            },
            openWith = { url -> ask(url, remember = false) },
        )
    }
    val dialog: @Composable () -> Unit = {
        pending?.let { (url, list) ->
            OpenWithDialog(
                url = url,
                choices = list,
                offerRemember = offerRemember,
                onPick = { choice, always ->
                    pending = null
                    if (always && !choice.isApp) {
                        UrlOpener.preferredBrowser = choice.packageName
                        scope.launch { context.appContainer.settingsRepository.setTargetBrowser(choice.packageName) }
                    }
                    if (UrlOpener.launch(context, url, choice.packageName)) onOpened() else UrlOpener.noApp(context, url)
                },
                onDismiss = { pending = null },
            )
        }
    }
    return handle to dialog
}

@Composable
fun OpenWithDialog(
    url: String,
    choices: List<OpenChoice>,
    offerRemember: Boolean,
    onPick: (OpenChoice, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var always by remember { mutableStateOf(false) }
    val host = remember(url) { runCatching { android.net.Uri.parse(url).host }.getOrNull() ?: url }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ow_1)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(breakableHost(host), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                choices.forEach { c ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .clickable { onPick(c, always) }.padding(vertical = Spacing.xs),
                    ) {
                        c.icon?.let { Image(it, null, Modifier.size(36.dp)) } ?: Icon(Icons.Rounded.Public, null, Modifier.size(36.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.label, style = MaterialTheme.typography.bodyLarge)
                            if (c.isApp) Text(stringResource(R.string.ow_2), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (offerRemember && choices.any { !it.isApp }) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .toggleable(value = always, role = Role.Checkbox, onValueChange = { always = it })
                            .padding(top = Spacing.s),
                    ) {
                        Checkbox(checked = always, onCheckedChange = null)
                        Text(
                            stringResource(R.string.ow_3),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = Spacing.s),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
