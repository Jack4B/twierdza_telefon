package io.github.jack4b.shield.feature.network

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.BlockExplanation
import io.github.jack4b.shield.data.adblock.BlockSource
import io.github.jack4b.shield.data.adblock.FilterList
import io.github.jack4b.shield.feature.adblock.FilterListTexts
import io.github.jack4b.shield.feature.adblock.PinGate
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.theme.MonoStyle
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.StatusColor
import io.github.jack4b.shield.ui.theme.TechType
import kotlinx.coroutines.launch

/** Domena do wyjaśnienia — z aplikacją (szczegóły aplikacji, dziennik) albo bez (top domen). */
data class DomainTarget(val domain: String, val pkg: String? = null, val appLabel: String? = null)

data class DomainInfoActions(
    val onAllowEverywhere: (String) -> Unit = {},
    val onRemoveAllow: (String) -> Unit = {},
    val onAllowInApp: (pkg: String, domain: String, allow: Boolean) -> Unit = { _, _, _ -> },
    val onDisableList: (FilterList) -> Unit = {},
    val onDone: () -> Unit = {},
)

/**
 * „Dlaczego zablokowana?” (0.34): stan zwracany przez [open] otwiera arkusz z listami, które blokują domenę,
 * i akcjami — zezwól tylko w tej aplikacji (zalecane, gdy aplikacja przestała działać), zezwól wszędzie,
 * wyłącz listę. Złagodzenie w trybie rodzinnym przez PIN.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberDomainInfo(settings: AdblockSettings, gate: PinGate): Pair<(DomainTarget) -> Unit, @Composable () -> Unit> {
    val c = LocalContext.current.appContainer
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf<DomainTarget?>(null) }
    val sheet: @Composable () -> Unit = {
        target?.let { t ->
            val explanation by produceState<BlockExplanation?>(null, t, settings) {
                value = c.adblockRepository.explain(t.domain, settings, t.pkg)
            }
            val repo = c.adblockRepository
            val actions = DomainInfoActions(
                onAllowEverywhere = { d -> gate.guard { scope.launch { repo.addUserDomain(d, block = false) } } },
                onRemoveAllow = { d -> scope.launch { repo.removeUserDomain(d) } },
                onAllowInApp = { pkg, d, allow ->
                    if (allow) gate.guard { scope.launch { repo.setAppAllowed(pkg, d, true) } } else scope.launch { repo.setAppAllowed(pkg, d, false) }
                },
                onDisableList = { list -> gate.guard { scope.launch { repo.setList(list.id, false) } } },
                onDone = { target = null },
            )
            ModalBottomSheet(onDismissRequest = { target = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                DomainInfoContent(t, explanation, actions, Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding())
            }
        }
    }
    return { t: DomainTarget -> target = t } to sheet
}

@Composable
fun DomainInfoContent(target: DomainTarget, explanation: BlockExplanation?, actions: DomainInfoActions, modifier: Modifier = Modifier) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    Column(modifier.padding(horizontal = Spacing.screen, vertical = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        TechLabel(stringResource(R.string.di_title))
        Text(breakableHost(target.domain), style = MonoStyle.copy(fontSize = 18.sp))
        if (explanation == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.di_checking), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            return@Column
        }
        // Stan: co teraz rozstrzyga.
        val (stateText, stateColor) = when {
            explanation.appAllowed -> stringResource(R.string.di_state_app, target.appLabel ?: target.pkg.orEmpty()) to s.safe.content
            explanation.userAllowed != null -> stringResource(R.string.di_state_everywhere) to s.safe.content
            explanation.sources.isEmpty() -> stringResource(R.string.di_state_none) to scheme.onSurfaceVariant
            else -> stringResource(R.string.di_state_blocked) to s.danger.content
        }
        Text(stateText, style = MaterialTheme.typography.bodyMedium, color = stateColor)

        if (explanation.sources.isNotEmpty()) {
            TechLabel(stringResource(R.string.di_sources, explanation.sources.size))
            explanation.sources.forEach { SourceRow(it, explanation.domain) }
        }

        // Akcje — najpierw najwęższa (tylko ta aplikacja), potem szersze.
        val pkg = target.pkg
        if (pkg != null) {
            if (explanation.appAllowed) {
                OutlinedButton(
                    onClick = { actions.onAllowInApp(pkg, explanation.appAllowedEntry ?: explanation.domain, false) },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.di_undo_app, target.appLabel ?: pkg), textAlign = TextAlign.Center)
                }
            } else if (explanation.userAllowed == null) {
                Button(onClick = { actions.onAllowInApp(pkg, explanation.domain, true) }, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.di_allow_app, target.appLabel ?: pkg), textAlign = TextAlign.Center)
                }
                Text(stringResource(R.string.di_allow_app_hint), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
        if (explanation.userAllowed != null) {
            OutlinedButton(onClick = { actions.onRemoveAllow(explanation.userAllowed) }, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.di_remove_allow, explanation.userAllowed), textAlign = TextAlign.Center)
            }
        } else if (!explanation.appAllowed) {
            OutlinedButton(
                onClick = { actions.onAllowEverywhere(explanation.domain) },
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, scheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.di_allow_everywhere), color = scheme.onSurface, textAlign = TextAlign.Center) }
        }
        explanation.sources.filterIsInstance<BlockSource.List>().forEach { src ->
            TextButton(onClick = { actions.onDisableList(src.list) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.di_disable_list, FilterListTexts.name(src.list)), color = s.suspicious.content, textAlign = TextAlign.Center)
            }
        }
        TextButton(onClick = actions.onDone, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.action_close)) }
    }
}

/** Źródło blokady: etykieta rodzaju (LISTA / BAZA / TWOJA / RODZ. / DOH), nazwa i wpis, gdy dotyczy domeny nadrzędnej. */
@Composable
private fun SourceRow(source: BlockSource, domain: String) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    val (tag, color, name, entry) = when (source) {
        is BlockSource.List -> SourceInfo(R.string.di_tag_list, s.danger, FilterListTexts.name(source.list), source.entry)
        is BlockSource.Security -> SourceInfo(R.string.di_tag_db, s.danger, source.feed.service.displayName, source.entry)
        is BlockSource.User -> SourceInfo(R.string.di_tag_user, s.suspicious, stringResource(R.string.di_user_rule), source.entry)
        is BlockSource.Family -> SourceInfo(R.string.di_tag_family, s.suspicious, stringResource(source.category.label), null)
        BlockSource.BrowserDoh -> SourceInfo(R.string.di_tag_doh, s.unknown, stringResource(R.string.di_doh), null)
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Surface(shape = MaterialTheme.shapes.extraSmall, color = color.container, contentColor = color.content) {
                Text(
                    stringResource(tag),
                    style = TechType.value.copy(fontSize = 11.sp),
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                if (entry != null && entry != domain) {
                    Text(stringResource(R.string.di_entry, entry), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

private data class SourceInfo(val tag: Int, val color: StatusColor, val name: String, val entry: String?)
