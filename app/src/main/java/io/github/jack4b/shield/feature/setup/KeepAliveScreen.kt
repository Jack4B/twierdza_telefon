package io.github.jack4b.shield.feature.setup

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.shizuku.SelfSetting
import io.github.jack4b.shield.data.shizuku.ShizukuStatus
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

/** Test ustawień telefonu, które decydują, czy Tarcza przeżyje w tle, i ich naprawa ręczna albo przez Shizuku. */
@Composable
fun KeepAliveScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val scope = rememberCoroutineScope()
    val shizuku by c.shizukuManager.status.collectAsStateWithLifecycle()
    val settings by c.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
    var state by remember { mutableStateOf<KeepState?>(null) }
    var busy by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        c.shizukuManager.refresh()
        onPauseOrDispose { }
    }
    val guard = settings?.callGuard == true
    LaunchedEffect(tick, shizuku, guard) { state = KeepAlive.read(context, c.shizukuManager, popups = guard) }
    KeepAliveContent(
        state = state ?: return,
        shizuku = shizuku,
        busy = busy,
        onBack = onBack,
        onFix = { setting ->
            // Tego telefon nie pozwala odczytać, więc pamiętamy chociaż, że użytkownik był w tym miejscu.
            if (state?.unknown?.any { it.setting == setting } == true) c.transferStore.markOpened(setting.name)
            BackgroundGuide.openFirst(context, KeepAlive.intents(context, setting, state?.maker ?: PhoneMaker.OTHER))
        },
        actions = shizukuActions(context) { todo ->
            scope.launch {
                busy = true
                KeepAlive.apply(context, c.shizukuManager, todo)
                busy = false
                tick++
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeepAliveContent(
    state: KeepState,
    shizuku: ShizukuStatus,
    busy: Boolean,
    onBack: () -> Unit,
    onFix: (SelfSetting) -> Unit,
    actions: ShizukuCardActions,
) {
    val s = ShieldTheme.status
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val missing = state.missing.size
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ka_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.s, bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                StatusCard(
                    icon = Icons.Rounded.Shield,
                    color = if (missing > 0) s.suspicious else if (state.unknown.isNotEmpty()) s.unknown else s.safe,
                    title = when {
                        missing > 0 -> pluralStringResource(R.plurals.ka_missing, missing, missing)
                        state.unknown.isNotEmpty() -> stringResource(R.string.ka_unknown_title)
                        else -> stringResource(R.string.ka_ok)
                    },
                    subtitle = killText(state.kills),
                )
            }
            item { SectionHeader(stringResource(R.string.ka_section)) }
            item { GroupCard { state.items.forEach { KeepRow(it, state.maker) { onFix(it.setting) } } } }
            // Nieznany stan też idzie na listę: ustawienie jeszcze raz tego samego niczego nie psuje.
            item { ShizukuCard(shizuku, state.items.filter { it.ok != true }.map { it.setting }, state.maker, busy, actions) }
            if (state.maker == PhoneMaker.XIAOMI) {
                item { Text(stringResource(R.string.ka_xiaomi_manual), style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.s)) }
            }
        }
    }
}

@Composable
private fun killText(kills: KillHistory?): String = when {
    kills == null -> stringResource(R.string.ka_kills_na)
    kills.count == 0 -> stringResource(R.string.ka_kills_none)
    else -> pluralStringResource(
        R.plurals.ka_kills, kills.count, kills.count,
        DateUtils.formatDateTime(LocalContext.current, kills.last ?: 0, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_NUMERIC_DATE),
    )
}

@Composable
private fun KeepRow(item: KeepItem, maker: PhoneMaker, onFix: () -> Unit) {
    val s = ShieldTheme.status
    val icon = when (item.setting) {
        SelfSetting.BATTERY -> Icons.Rounded.BatteryChargingFull
        SelfSetting.BACKGROUND -> Icons.Rounded.Memory
        SelfSetting.UNUSED -> Icons.Rounded.HourglassEmpty
        SelfSetting.POPUPS -> Icons.Rounded.OpenInNew
        else -> Icons.Rounded.RestartAlt
    }
    val text = stringResource(
        when (item.setting) {
            SelfSetting.BATTERY -> R.string.ka_battery_sub
            SelfSetting.BACKGROUND -> R.string.ka_background_sub
            SelfSetting.UNUSED -> R.string.ka_unused_sub
            SelfSetting.POPUPS -> R.string.ka_popups_sub
            else -> maker.autostartText ?: R.string.mv_autostart_oplus
        },
    )
    ListRow(
        title = stringResource(item.setting.label),
        subtitle = if (item.ok == null) text + " " + stringResource(R.string.ka_check_yourself) else text,
        leading = {
            if (item.ok == false) IconBubble(icon, container = s.suspicious.container, content = s.suspicious.content, size = 40)
            else IconBubble(icon, size = 40)
        },
        trailing = {
            if (item.ok == true) Icon(Icons.Rounded.CheckCircle, stringResource(R.string.ka_set), tint = s.safe.content)
            else Text(stringResource(R.string.mv_open), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        },
        modifier = if (item.ok == true) Modifier else Modifier.clickable(onClick = onFix),
    )
}
