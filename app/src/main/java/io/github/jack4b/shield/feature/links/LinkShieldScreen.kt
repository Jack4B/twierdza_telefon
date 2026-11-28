package io.github.jack4b.shield.feature.links

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.feature.diagnostics.SystemChecks
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

/** Ustawienia Link Shield — w tym tryb "domyślna przeglądarka" (sprawdzanie każdego kliknięcia, jak URLCheck). */
@Composable
fun LinkShieldScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = context.appContainer
    val scope = rememberCoroutineScope()
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    var isDefault by remember { mutableStateOf(SystemChecks.isDefaultBrowser(context)) }
    var browsers by remember { mutableStateOf(BrowserList.browsers(context)) }
    LifecycleResumeEffect(Unit) {
        isDefault = SystemChecks.isDefaultBrowser(context)
        browsers = BrowserList.browsers(context)
        onPauseOrDispose {}
    }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = SystemChecks.isDefaultBrowser(context)
    }
    LinkShieldContent(
        settings = settings,
        isDefaultBrowser = isDefault,
        browsers = browsers,
        onBack = onBack,
        onEnabled = { scope.launch { container.linkShieldToggle.setEnabled(it) } },
        onDefaultBrowser = {
            val intents = SystemChecks.browserRoleIntents(context)
            val first = intents.first()
            runCatching { roleLauncher.launch(first) }.onFailure { runCatching { context.startActivity(intents.last()) } }
        },
        onAutoOpen = { scope.launch { container.settingsRepository.setAutoOpenSafeLinks(it) } },
        onTargetBrowser = { scope.launch { container.settingsRepository.setTargetBrowser(it) } },
        onTry = { context.startActivity(SystemChecks.tryLinkIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkShieldContent(
    settings: AppSettings,
    isDefaultBrowser: Boolean,
    browsers: List<BrowserApp>,
    onBack: () -> Unit,
    onEnabled: (Boolean) -> Unit,
    onDefaultBrowser: () -> Unit,
    onAutoOpen: (Boolean) -> Unit,
    onTargetBrowser: (String?) -> Unit,
    onTry: () -> Unit,
) {
    var pickBrowser by remember { mutableStateOf(false) }
    val s = ShieldTheme.status
    val target = browsers.firstOrNull { it.packageName == settings.targetBrowser }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Linki") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Wstecz") } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                GroupCard {
                    SwitchRow(
                        title = "Link Shield",
                        subtitle = "Tarcza w „Otwórz za pomocą”, „Udostępnij” i menu zaznaczenia tekstu",
                        checked = settings.linkShieldEnabled,
                        onCheckedChange = onEnabled,
                        icon = Icons.Rounded.Link,
                    )
                    ListRow(
                        title = "Wypróbuj",
                        subtitle = "Pokaż arkusz sprawdzenia dla testowego linku oszustwa",
                        leading = { IconBubble(Icons.Rounded.TouchApp, size = 40) },
                        modifier = Modifier.clickable(onClick = onTry),
                    )
                }
            }

            item { SectionHeader("Sprawdzaj każde kliknięcie") }
            item {
                Text(
                    "Ustaw Tarczę jako domyślną przeglądarkę: każdy kliknięty link (SMS, poczta, komunikatory) trafi najpierw do Tarczy, " +
                        "a po sprawdzeniu — do Twojej przeglądarki. Tak działa URLCheck.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs),
                )
            }
            item {
                GroupCard {
                    ListRow(
                        title = "Domyślna przeglądarka",
                        subtitle = if (isDefaultBrowser) "Tarcza sprawdza każdy kliknięty link" else "Linki idą prosto do przeglądarki",
                        leading = { IconBubble(Icons.Rounded.Public, size = 40) },
                        trailing = {
                            StatusBadge(
                                if (isDefaultBrowser) StatusVisual("Tarcza", Icons.Rounded.Link, s.safe)
                                else StatusVisual("Ustaw", Icons.AutoMirrored.Rounded.OpenInNew, s.unknown),
                            )
                        },
                        modifier = Modifier.clickable(onClick = onDefaultBrowser),
                    )
                    ListRow(
                        title = "Otwieraj w",
                        subtitle = target?.label ?: when (browsers.size) {
                            0 -> "Brak przeglądarki"
                            1 -> browsers.first().label
                            else -> "Pytaj za każdym razem"
                        },
                        leading = { BrowserIcon(target) },
                        modifier = Modifier.clickable { pickBrowser = true },
                    )
                    SwitchRow(
                        title = "Bezpieczne otwieraj od razu",
                        subtitle = "Arkusz tylko przy podejrzanych i niebezpiecznych linkach (dotyczy kliknięć)",
                        checked = settings.autoOpenSafeLinks,
                        onCheckedChange = onAutoOpen,
                        icon = Icons.Rounded.Bolt,
                    )
                }
            }
            item {
                Text(
                    "Sprawdzenie jest offline i trwa ułamek sekundy. Tarcza nie łączy się ze stroną — robi to dopiero wybrana przeglądarka.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.s),
                )
            }
        }
    }

    if (pickBrowser) {
        AlertDialog(
            onDismissRequest = { pickBrowser = false },
            title = { Text("Otwieraj linki w") },
            text = {
                LazyColumn {
                    item { BrowserOption("Pytaj za każdym razem", null, settings.targetBrowser == null) { onTargetBrowser(null); pickBrowser = false } }
                    items(browsers, key = { it.packageName }) { b ->
                        BrowserOption(b.label, b, settings.targetBrowser == b.packageName) { onTargetBrowser(b.packageName); pickBrowser = false }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickBrowser = false }) { Text("Zamknij") } },
        )
    }
}

@Composable
private fun BrowserOption(label: String, app: BrowserApp?, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = Spacing.s),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        if (app != null) BrowserIcon(app, size = 28)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun BrowserIcon(app: BrowserApp?, size: Int = 40) {
    val bitmap = remember(app?.packageName) {
        app?.icon?.let { runCatching { it.toBitmap(96, 96).asImageBitmap() }.getOrNull() }
    }
    if (bitmap != null) {
        Image(bitmap, contentDescription = null, modifier = Modifier.size(androidx.compose.ui.unit.Dp(size.toFloat())))
    } else {
        IconBubble(Icons.Rounded.Public, size = size)
    }
}
