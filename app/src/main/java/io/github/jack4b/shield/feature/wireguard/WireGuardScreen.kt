package io.github.jack4b.shield.feature.wireguard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.VpnState
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.data.adblock.WgLink
import io.github.jack4b.shield.data.wireguard.WgServer
import io.github.jack4b.shield.data.wireguard.WireGuardSettings
import io.github.jack4b.shield.engine.dns.DataSaved
import io.github.jack4b.shield.engine.wg.WgConfigError
import io.github.jack4b.shield.engine.wg.WgConfigException
import io.github.jack4b.shield.feature.adblock.AdblockMessages
import io.github.jack4b.shield.feature.adblock.AdblockSubpage
import io.github.jack4b.shield.feature.adblock.AdblockViewModel
import io.github.jack4b.shield.feature.adblock.rememberAdblockActions
import io.github.jack4b.shield.feature.network.Hint
import io.github.jack4b.shield.feature.qr.QrDecoder
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.ModuleHero
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.ShieldAlertDialog
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Skąd użytkownik bierze konfigurację serwera. */
enum class WgSource { FILE, CAMERA, GALLERY, PASTE }

/** Dlaczego konfiguracji nie dodano; [value] = fragment, którego nie udało się odczytać. */
data class WgAddError(@StringRes val text: Int, val value: String? = null)

data class WireGuardActions(
    val onBack: () -> Unit = {},
    val onToggle: (Boolean) -> Unit = {},
    val onStartBlocker: () -> Unit = {},
    val onSelect: (WgServer) -> Unit = {},
    val onRename: (WgServer) -> Unit = {},
    val onRemove: (WgServer) -> Unit = {},
    val onAdd: (WgSource) -> Unit = {},
    val onLan: (Boolean) -> Unit = {},
    val onBanks: () -> Unit = {},
    val onSystemVpn: () -> Unit = {},
    val onAddTile: () -> Unit = {},
)

/** WireGuard w tym samym tunelu co bloker: Android pozwala na jeden VPN naraz, więc Tarcza łączy oba. */
@Composable
fun WireGuardScreen(onBack: () -> Unit, onOpenBanks: () -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val store = c.wireGuardStore
    val scope = rememberCoroutineScope()
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val wg by store.settings.collectAsStateWithLifecycle(initialValue = WireGuardSettings())
    val blocker = rememberAdblockActions(vm, state)
    val snackbar = remember { SnackbarHostState() }
    AdblockMessages(vm, state.message, snackbar)
    var error by remember { mutableStateOf<WgAddError?>(null) }
    var pasting by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<WgServer?>(null) }
    var removing by remember { mutableStateOf<WgServer?>(null) }

    fun add(name: String, conf: String?) {
        error = null
        scope.launch {
            error = when {
                conf == null -> WgAddError(R.string.wg_err_read)
                else -> try {
                    val s = withContext(Dispatchers.Default) { store.add(name, conf) }
                    snackbar.showSnackbar(context.getString(R.string.wg_added, s.name))
                    null
                } catch (e: WgConfigException) {
                    WgAddError(e.error.text(), e.value)
                } catch (_: Exception) {
                    // Keystore odmówił zaszyfrowania: nie zapisujemy klucza jawnie.
                    WgAddError(R.string.wg_err_save)
                }
            }
        }
    }
    fun addImage(uri: Uri, temporary: File? = null) {
        scope.launch {
            val text = QrDecoder.load(context, uri)?.let { b -> withContext(Dispatchers.Default) { QrDecoder.decode(b) } }
            // Zdjęcie zawiera klucz prywatny, więc nie zostaje na telefonie.
            temporary?.delete()
            if (text == null) error = WgAddError(R.string.wg_err_qr) else add("", text)
        }
    }
    val photo = remember { File(File(context.cacheDir, "qr").apply { mkdirs() }, "wg.jpg") }
    val photoUri = remember { FileProvider.getUriForFile(context, "${context.packageName}.files", photo) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val (name, text) = withContext(Dispatchers.IO) { readConf(context, uri) }
                add(name, text)
            }
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) addImage(photoUri, photo) else photo.delete() }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) addImage(uri) }

    if (pasting) PasteDialog(onDismiss = { pasting = false }) { name, conf -> pasting = false; add(name, conf) }
    renaming?.let { s ->
        RenameDialog(s.name, onDismiss = { renaming = null }) { name -> renaming = null; scope.launch { store.rename(s.id, name) } }
    }
    removing?.let { s ->
        ShieldAlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.wg_remove_title, s.name)) },
            text = { Text(stringResource(R.string.wg_remove_text)) },
            confirmButton = { TextButton(onClick = { removing = null; scope.launch { store.remove(s.id) } }) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    WireGuardContent(
        settings = wg,
        vpn = state.vpn,
        httpsFiltering = state.settings.httpsFiltering,
        error = error,
        snackbar = snackbar,
        actions = WireGuardActions(
            onBack = onBack,
            onToggle = { on ->
                scope.launch { store.setEnabled(on) }
                if (on && state.vpn.status == VpnStatus.OFF || on && state.vpn.status == VpnStatus.ERROR) blocker.onEnable()
            },
            onStartBlocker = { if (state.vpn.isBankingMode()) blocker.onResumeBankingMode() else blocker.onEnable() },
            onSelect = { scope.launch { store.select(it.id) } },
            onRename = { renaming = it },
            onRemove = { removing = it },
            onAdd = { source ->
                error = null
                when (source) {
                    WgSource.FILE -> file.launch(arrayOf("*/*"))
                    WgSource.CAMERA -> runCatching { camera.launch(photoUri) }.onFailure { error = WgAddError(R.string.wg_err_camera) }
                    WgSource.GALLERY -> gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    WgSource.PASTE -> pasting = true
                }
            },
            onLan = { on -> scope.launch { store.setLanDirect(on) } },
            onBanks = onOpenBanks,
            onAddTile = {
                if (Build.VERSION.SDK_INT >= 33) {
                    WireGuardTileService.requestAdd(context) { text -> if (text != null) scope.launch { snackbar.showSnackbar(context.getString(text)) } }
                } else {
                    scope.launch { snackbar.showSnackbar(context.getString(R.string.wg_tile_manual)) }
                }
            },
            onSystemVpn = { runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) } },
        ),
    )
}

/** Nazwa pliku bez „.conf” i treść; null, gdy pliku nie da się odczytać albo jest za duży na konfigurację. */
private fun readConf(context: Context, uri: Uri): Pair<String, String?> {
    val name = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull().orEmpty()
    val text = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(MAX_CONF + 1)
            var n = 0
            while (n < buf.size) {
                val r = input.read(buf, n, buf.size - n)
                if (r < 0) break
                n += r
            }
            if (n > MAX_CONF) null else String(buf, 0, n)
        }
    }.getOrNull()
    return name.removeSuffix(".conf") to text
}

private const val MAX_CONF = 64 * 1024

@StringRes
internal fun WgConfigError.text(): Int = when (this) {
    WgConfigError.EMPTY, WgConfigError.NO_INTERFACE -> R.string.wg_err_not_conf
    WgConfigError.NO_PEER -> R.string.wg_err_no_peer
    WgConfigError.MANY_PEERS -> R.string.wg_err_many_peers
    WgConfigError.PRIVATE_KEY -> R.string.wg_err_private
    WgConfigError.PUBLIC_KEY -> R.string.wg_err_public
    WgConfigError.PRESHARED_KEY -> R.string.wg_err_psk
    WgConfigError.ADDRESS -> R.string.wg_err_address
    WgConfigError.ALLOWED_IPS -> R.string.wg_err_allowed
    WgConfigError.ENDPOINT -> R.string.wg_err_endpoint
    WgConfigError.AMNEZIA -> R.string.wg_err_amnezia
}

@Composable
fun WireGuardContent(
    settings: WireGuardSettings,
    vpn: VpnState,
    actions: WireGuardActions,
    httpsFiltering: Boolean = false,
    error: WgAddError? = null,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    lanSupported: Boolean = Build.VERSION.SDK_INT >= 33,
) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    AdblockSubpage(stringResource(R.string.wg_title), actions.onBack, snackbar) {
        if (settings.servers.isEmpty()) {
            item { Text(stringResource(R.string.wg_intro), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp)) }
        } else {
            item { StateHero(settings, vpn, actions) }
        }
        error?.let { e ->
            item {
                val text = stringResource(e.text)
                StatusCard(
                    icon = Icons.Rounded.Warning, color = s.suspicious,
                    title = stringResource(R.string.wg_err_title),
                    subtitle = if (e.value.isNullOrBlank()) text else stringResource(R.string.wg_err_value, text, e.value.take(60)),
                )
            }
        }
        if (settings.servers.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.wg_servers)) }
            item {
                GroupCard(Modifier.selectableGroup()) {
                    settings.servers.forEach { ServerRow(it, it.id == settings.activeId, actions) }
                }
            }
        }
        if (settings.servers.isNotEmpty()) {
            item {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.wg_tile_row),
                        subtitle = stringResource(R.string.wg_tile_row_sub),
                        leading = { IconBubble(Icons.Rounded.VpnKey, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onAddTile),
                    )
                }
            }
        }
        item { SectionHeader(stringResource(R.string.wg_add)) }
        item {
            GroupCard {
                listOf(
                    Triple(WgSource.FILE, Icons.Rounded.Description, R.string.wg_add_file),
                    Triple(WgSource.CAMERA, Icons.Rounded.CameraAlt, R.string.wg_add_camera),
                    Triple(WgSource.GALLERY, Icons.Rounded.Image, R.string.wg_add_gallery),
                    Triple(WgSource.PASTE, Icons.Rounded.ContentPaste, R.string.wg_add_paste),
                ).forEach { (source, icon, label) ->
                    ListRow(
                        title = stringResource(label),
                        subtitle = if (source == WgSource.FILE) stringResource(R.string.wg_add_file_sub) else null,
                        leading = { IconBubble(icon, size = 40) },
                        modifier = Modifier.clickable { actions.onAdd(source) },
                    )
                }
            }
        }
        if (settings.servers.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.wg_outside)) }
            item {
                GroupCard {
                    if (httpsFiltering && settings.active?.everything != false) {
                        ListRow(
                            title = stringResource(R.string.blk_https),
                            subtitle = stringResource(R.string.wg_https_sub),
                            leading = { IconBubble(Icons.Rounded.CleaningServices, container = s.suspicious.container, content = s.suspicious.content, size = 40) },
                            trailing = {},
                        )
                    }
                    ListRow(
                        title = stringResource(R.string.wg_banks),
                        subtitle = stringResource(R.string.wg_banks_sub),
                        leading = { IconBubble(Icons.Rounded.AccountBalance, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onBanks),
                    )
                    if (lanSupported) {
                        SwitchRow(
                            title = stringResource(R.string.wg_lan),
                            subtitle = stringResource(R.string.wg_lan_sub),
                            checked = settings.lanDirect,
                            onCheckedChange = actions.onLan,
                            icon = Icons.Rounded.Print,
                        )
                    }
                    ListRow(
                        title = stringResource(R.string.wg_kill),
                        subtitle = stringResource(R.string.wg_kill_sub),
                        leading = { IconBubble(Icons.Rounded.VpnLock, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onSystemVpn),
                    )
                }
            }
        }
        item { Hint(stringResource(R.string.wg_privacy)) }
    }
}

@Composable
private fun StateHero(settings: WireGuardSettings, vpn: VpnState, actions: WireGuardActions) {
    val s = ShieldTheme.status
    val status = vpn.wireGuard
    val server = settings.active
    val banking = vpn.isBankingMode()
    // Włączony WireGuard bez działającego blokera nie chroni niczego — oba są jednym połączeniem VPN.
    val stopped = settings.on && status == null && vpn.status != VpnStatus.STARTING
    val connected = settings.on && status?.link == WgLink.CONNECTED
    val down = settings.on && status?.down == true
    ModuleHero(
        stateLabel = stringResource(
            when {
                !settings.on -> R.string.wg_state_off
                stopped -> R.string.wg_state_stopped
                connected -> R.string.wg_state_on
                down -> R.string.wg_state_down
                else -> R.string.wg_state_connecting
            },
        ),
        color = when {
            !settings.on -> s.unknown
            connected -> s.safe
            down -> s.danger
            else -> s.suspicious
        },
        title = server?.name ?: stringResource(R.string.wg_pick),
        checked = settings.on.takeIf { server != null },
        onCheckedChange = actions.onToggle,
        switchLabel = stringResource(R.string.wg_title),
        stats = if (connected && status != null) {
            listOf(
                stringResource(R.string.wg_received) to DataSaved.formatBytes(status.received),
                stringResource(R.string.wg_sent) to DataSaved.formatBytes(status.sent),
            )
        } else {
            emptyList()
        },
    ) {
        val text = when {
            server == null -> R.string.wg_pick_sub
            !settings.on -> if (server.everything) R.string.wg_off_all else R.string.wg_off_some
            banking -> R.string.wg_banking_sub
            vpn.status == VpnStatus.STANDBY && stopped -> R.string.wg_other_vpn
            stopped -> R.string.wg_stopped_sub
            status?.link == WgLink.KEY_LOST -> R.string.wg_key_lost
            down && !status.stopsInternet -> R.string.wg_down_some
            status?.link == WgLink.NO_ADDRESS -> R.string.wg_no_address
            down -> R.string.wg_down_sub
            connected -> if (server.everything) R.string.wg_on_all else R.string.wg_on_some
            else -> R.string.wg_connecting_sub
        }
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val m = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        if (down) {
            Button(onClick = { actions.onToggle(false) }, shape = MaterialTheme.shapes.medium, modifier = m) { Text(stringResource(R.string.wg_turn_off)) }
        } else if (stopped && (banking || vpn.status != VpnStatus.STANDBY)) {
            OutlinedButton(onClick = actions.onStartBlocker, shape = MaterialTheme.shapes.medium, modifier = m) {
                Text(stringResource(if (banking) R.string.vpn_resume_now else R.string.wg_start_blocker))
            }
        }
    }
}

@Composable
private fun ServerRow(server: WgServer, selected: Boolean, actions: WireGuardActions) {
    var menu by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    GroupItem(
        Modifier.selectable(selected = selected, role = Role.RadioButton) { actions.onSelect(server) }.padding(start = Spacing.l, end = Spacing.xs, top = Spacing.s, bottom = Spacing.s),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            RadioButton(selected = selected, onClick = null)
            Column(Modifier.weight(1f)) {
                Text(server.name, style = MaterialTheme.typography.titleSmall)
                Text(breakableHost(server.endpoint), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                Text(
                    stringResource(if (server.everything) R.string.wg_route_all else R.string.wg_route_some),
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Rounded.MoreVert, stringResource(R.string.wg_more, server.name))
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.wg_rename)) }, onClick = { menu = false; actions.onRename(server) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { menu = false; actions.onRemove(server) })
                }
            }
        }
    }
}

@Composable
internal fun PasteDialog(inline: Boolean = false, onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var conf by remember { mutableStateOf("") }
    ShieldAlertDialog(
        onDismissRequest = onDismiss,
        inline = inline,
        title = { Text(stringResource(R.string.wg_add_paste)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text(stringResource(R.string.wg_name)) }, singleLine = true)
                OutlinedTextField(conf, { conf = it.take(MAX_CONF) }, label = { Text(stringResource(R.string.wg_conf)) }, minLines = 4, maxLines = 8)
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(name, conf) }, enabled = conf.isNotBlank()) { Text(stringResource(R.string.action_add)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(current) }
    ShieldAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.wg_rename)) },
        text = { OutlinedTextField(name, { name = it.take(40) }, label = { Text(stringResource(R.string.wg_name)) }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
