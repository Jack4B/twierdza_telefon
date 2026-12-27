package io.github.jack4b.shield.feature.adblock

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.R
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.theme.Spacing

/** Podstrona Blokera: pasek z „Wstecz” i przewijana lista. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdblockSubpage(
    title: String,
    onBack: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    content: LazyListScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.s, bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
            content = content,
        )
    }
}

/** Bloker → Działanie w tle: kiedy bloker wraca sam, kiedy odświeża listy i co pokazuje w powiadomieniu. */
@Composable
fun AdblockBackgroundScreen(onBack: () -> Unit) {
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    AdblockBackgroundContent(state, rememberAdblockActions(vm, state), onBack)
}

@Composable
fun AdblockBackgroundContent(
    state: AdblockUiState,
    actions: AdblockActions,
    onBack: () -> Unit,
    maker: io.github.jack4b.shield.feature.setup.PhoneMaker = io.github.jack4b.shield.feature.setup.PhoneMaker.current(),
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val settings = state.settings
    AdblockSubpage(stringResource(R.string.blk_bg), onBack) {
        item {
            GroupCard {
                SwitchRow(
                    title = stringResource(R.string.ab_40),
                    subtitle = stringResource(R.string.ab_41),
                    checked = settings.autostart,
                    onCheckedChange = actions.onAutostart,
                )
                SwitchRow(
                    title = stringResource(R.string.ab_auto_resume_title),
                    subtitle = stringResource(R.string.ab_auto_resume_desc),
                    checked = settings.autoResumeAfterVpn,
                    onCheckedChange = actions.onAutoResumeAfterVpn,
                )
                SwitchRow(
                    title = stringResource(R.string.ab_42),
                    subtitle = stringResource(R.string.ab_43),
                    checked = settings.autoRefresh,
                    onCheckedChange = actions.onAutoRefresh,
                )
                SwitchRow(
                    title = stringResource(R.string.ab_44),
                    subtitle = stringResource(R.string.ab_45),
                    checked = settings.notificationStats,
                    onCheckedChange = actions.onNotificationStats,
                )
            }
        }
        item {
            GroupCard {
                ListRow(
                    title = stringResource(R.string.ab_52),
                    subtitle = stringResource(R.string.ab_53),
                    leading = { IconBubble(Icons.Rounded.Shield, size = 40) },
                    modifier = Modifier.clickable(onClick = actions.onOpenVpnSettings),
                )
                maker.autostartText?.let { text ->
                    ListRow(
                        title = stringResource(R.string.mv_autostart),
                        subtitle = stringResource(text),
                        leading = { IconBubble(Icons.Rounded.RestartAlt, size = 40) },
                        modifier = Modifier.clickable {
                            io.github.jack4b.shield.feature.setup.BackgroundGuide.run { openFirst(context, autostartIntents(context, maker)) }
                        },
                    )
                }
            }
        }
    }
}
