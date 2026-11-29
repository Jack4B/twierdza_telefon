package io.github.jack4b.shield.feature.adblock

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.ContentCategory
import io.github.jack4b.shield.data.adblock.Pin
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

data class FamilyActions(
    val onEnabled: (Boolean) -> Unit = {},
    val onCategory: (ContentCategory, Boolean) -> Unit = { _, _ -> },
    val onSafeSearch: (Boolean) -> Unit = {},
    val onSetPin: () -> Unit = {},
    val onRemovePin: () -> Unit = {},
    val onUnlock: () -> Unit = {},
    val onOpenVpnSettings: () -> Unit = {},
)

@Composable
fun AdblockFamilyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = context.appContainer.adblockRepository
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = AdblockSettings())
    val lists by repo.listStatus.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var unlocked by remember { mutableStateOf(false) }
    var askPin by remember { mutableStateOf(false) }
    var setPin by remember { mutableStateOf(false) }
    val locked = settings.family.locked && !unlocked

    AdblockFamilyContent(
        settings = settings,
        downloaded = ContentCategory.entries.filter { it.listId == null || it.listId in lists }.toSet(),
        locked = locked,
        onBack = onBack,
        actions = FamilyActions(
            onEnabled = { on -> scope.launch { repo.setFamilyEnabled(on) }; if (on && settings.family.pin == null) setPin = true },
            onCategory = { c, on -> scope.launch { repo.setFamilyCategory(c, on) } },
            onSafeSearch = { on -> scope.launch { repo.setFamilySafeSearch(on) } },
            onSetPin = { setPin = true },
            onRemovePin = { scope.launch { repo.setFamilyPin(null) } },
            onUnlock = { askPin = true },
            onOpenVpnSettings = { runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) } },
        ),
    )
    if (askPin) {
        PinDialog(stringResource(R.string.ab_27), stringResource(R.string.fam_1), onDismiss = { askPin = false }) { pin ->
            Pin.verify(pin, settings.family.pin).also { if (it) { unlocked = true; askPin = false } }
        }
    }
    if (setPin) {
        PinDialog("Ustaw PIN", stringResource(R.string.fam_2), onDismiss = { setPin = false }, confirmLabel = "Zapisz") { pin ->
            scope.launch { repo.setFamilyPin(pin) }
            unlocked = true
            setPin = false
            true
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdblockFamilyContent(
    settings: AdblockSettings,
    downloaded: Set<ContentCategory>,
    locked: Boolean,
    actions: FamilyActions,
    onBack: () -> Unit,
) {
    val s = ShieldTheme.status
    val family = settings.family
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ab_27)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                StatusCard(
                    icon = Icons.Rounded.FamilyRestroom,
                    color = if (family.enabled) s.safe else s.unknown,
                    title = if (family.enabled) stringResource(R.string.fam_3) else stringResource(R.string.fam_4),
                    subtitle = when {
                        family.enabled && family.pin != null -> stringResource(R.string.fam_5)
                        family.enabled -> stringResource(R.string.fam_6)
                        else -> stringResource(R.string.fam_7)
                    },
                ) {
                    if (locked) FilledTonalButton(onClick = actions.onUnlock) { Icon(Icons.Rounded.LockOpen, null); Text(stringResource(R.string.fam_8)) }
                }
            }
            item {
                GroupCard {
                    SwitchRow(
                        title = stringResource(R.string.ab_27),
                        subtitle = stringResource(R.string.fam_9),
                        checked = family.enabled,
                        onCheckedChange = { if (!locked) actions.onEnabled(it) else actions.onUnlock() },
                        icon = Icons.Rounded.Shield,
                    )
                }
            }
            item { SectionHeader(stringResource(R.string.rules_24)) }
            item {
                GroupCard {
                    ContentCategory.entries.forEach { c ->
                        SwitchRow(
                            title = stringResource(c.label),
                            subtitle = stringResource(c.description) + if (c in family.categories && family.enabled && c !in downloaded) stringResource(R.string.fam_10) else "",
                            checked = c in family.categories,
                            onCheckedChange = { if (!locked) actions.onCategory(c, it) else actions.onUnlock() },
                        )
                    }
                }
            }
            item {
                GroupCard {
                    SwitchRow(
                        title = stringResource(R.string.fam_11),
                        subtitle = stringResource(R.string.fam_12),
                        checked = family.safeSearch,
                        onCheckedChange = { if (!locked) actions.onSafeSearch(it) else actions.onUnlock() },
                    )
                }
            }
            item { SectionHeader("PIN") }
            item {
                GroupCard {
                    ListRow(
                        title = if (family.pin == null) "Ustaw PIN" else stringResource(R.string.fam_13),
                        subtitle = stringResource(R.string.fam_14),
                        leading = { IconBubble(Icons.Rounded.Lock, size = 40) },
                        modifier = Modifier.clickable { if (!locked) actions.onSetPin() else actions.onUnlock() },
                    )
                    if (family.pin != null) {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            TextButton(onClick = { if (!locked) actions.onRemovePin() else actions.onUnlock() }) { Text(stringResource(R.string.fam_15)) }
                        }
                    }
                }
            }
            item {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.fam_16),
                        subtitle = stringResource(R.string.fam_17),
                        leading = { IconBubble(Icons.Rounded.Shield, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenVpnSettings),
                    )
                }
            }
            item {
                Text(
                    stringResource(R.string.fam_18),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.s),
                )
            }
        }
    }
}
