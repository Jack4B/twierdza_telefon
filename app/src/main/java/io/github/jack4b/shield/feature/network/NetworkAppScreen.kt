package io.github.jack4b.shield.feature.network

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AppWeek
import io.github.jack4b.shield.data.adblock.NetworkInsights
import io.github.jack4b.shield.data.adblock.QueryLogEntry
import io.github.jack4b.shield.feature.adblock.AdblockUiState
import io.github.jack4b.shield.feature.adblock.AdblockViewModel
import io.github.jack4b.shield.feature.adblock.AppEntry
import io.github.jack4b.shield.feature.adblock.AppMode
import io.github.jack4b.shield.feature.adblock.AppsActions
import io.github.jack4b.shield.feature.adblock.LogActions
import io.github.jack4b.shield.feature.adblock.LogEntryRow
import io.github.jack4b.shield.feature.adblock.rememberPinGate
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.MetaRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.fits
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Szczegóły aplikacji: zapora (tryb), tymczasowe odblokowanie, 7 dni blokad, domeny, ostatnie zapytania. */
@Composable
fun NetworkAppScreen(packageName: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val week = rememberLiveWeek(c, 0)
    val app by produceState<AppEntry?>(null, packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                val info = pm.getApplicationInfo(packageName, 0)
                AppEntry(packageName, pm.getApplicationLabel(info).toString(), false, runCatching { info.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull())
            }.getOrNull()
        }
    }
    val (gate, pinDialog) = rememberPinGate(state.settings.family)
    pinDialog()
    NetworkAppContent(
        packageName = packageName,
        app = app,
        appWeek = NetworkInsights.appWeek(week, packageName),
        state = state,
        appActions = rememberAppModeActions(state.settings, gate),
        logActions = LogActions(
            onEnableLog = { vm.setLog(true) },
            onAllow = { d -> gate.guard { vm.addDomain(d, false) } },
            onBlock = { vm.addDomain(it, true) },
            onUnblockApp = { pkg, m -> gate.guard { vm.unblockApp(pkg, m) } },
            onBlockApp = vm::blockApp,
        ),
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NetworkAppContent(
    packageName: String,
    app: AppEntry?,
    appWeek: AppWeek?,
    state: AdblockUiState,
    appActions: AppsActions,
    logActions: LogActions,
    onBack: () -> Unit,
) {
    val s = ShieldTheme.status
    val settings = state.settings
    val mode = modeOf(settings, packageName)
    val until = settings.tempExcluded[packageName]?.takeIf { it > System.currentTimeMillis() }
    val real = isRealPackage(packageName)
    val label = if (packageName == "?") "Nieustalona aplikacja" else app?.label ?: appWeek?.label ?: packageName
    val recent: List<QueryLogEntry> = state.log.filter { it.packageName == packageName }.take(30)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(label, maxLines = 1) },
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
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                            app?.icon?.let { Image(it, null, Modifier.size(48.dp)) } ?: IconBubble(Icons.Rounded.Apps, size = 48)
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.titleLarge)
                                MetaRow(packageName)
                            }
                        }
                        if (!real) {
                            Text(
                                if (packageName == "?") {
                                    "Android nie podał, która aplikacja wysłała te zapytania. Od wersji 0.19 Tarcza ustala to przed odpowiedzią, " +
                                        "więc takich wpisów będzie mało — zostają głównie dane z poprzednich dni i zapytania wysłane z pominięciem systemowego DNS."
                                } else {
                                    "Usługa systemowa bez własnej aplikacji (np. DNS, stos sieciowy). Nie da się jej odciąć internetu — można zezwolić domenom poniżej."
                                },
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else Text(
                            when (mode) {
                                AppMode.FILTERED -> "Filtrowana — reklamy i trackery są blokowane, reszta działa normalnie."
                                AppMode.BYPASS -> "Bez filtra — aplikacja omija Tarczę (nic nie jest blokowane ani liczone)."
                                AppMode.BLOCKED -> "Bez internetu — każde zapytanie aplikacji jest odrzucane."
                            },
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        until?.let {
                            Text(
                                "Tymczasowo odblokowana do ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(it))}",
                                style = MaterialTheme.typography.labelLarge, color = s.suspicious.content,
                            )
                        }
                    }
                }
            }
            if (real) item { SectionHeader("Zapora") }
            if (real) item {
                GroupCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            AppMode.entries.forEach { m ->
                                FilterChip(selected = mode == m, onClick = { appActions.onMode(packageName, m) }, label = { Text(m.label) })
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            when {
                                until != null -> Button(onClick = { appActions.onUnblockFor(packageName, 0) }) { Text("Przywróć teraz") }
                                mode != AppMode.BYPASS -> {
                                    val what = if (mode == AppMode.BLOCKED) "Wpuść" else "Bez filtra"
                                    OutlinedButton(onClick = { appActions.onUnblockFor(packageName, 15) }) { Text("$what na 15 min") }
                                    OutlinedButton(onClick = { appActions.onUnblockFor(packageName, 60) }) { Text("$what na 1 godz.") }
                                }
                            }
                        }
                    }
                }
            }
            item { SectionHeader("Ostatnie 7 dni") }
            item { AppWeekCard(appWeek) }
            val domains = appWeek?.domains.orEmpty().entries
                .filter { it.key != io.github.jack4b.shield.data.adblock.AppStatsCollector.OTHER }
                .sortedByDescending { it.value }.take(20).map { it.key to it.value }
            if (domains.isNotEmpty()) {
                item { SectionHeader("Zablokowane serwery") }
                item { DomainsCard(domains, settings.userAllowed, logActions.onAllow) }
            }
            item { SectionHeader("Ostatnie zapytania") }
            if (!settings.logEnabled) {
                item {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            Text(
                                "Włącz dziennik, żeby zobaczyć każde zapytanie tej aplikacji (tylko w pamięci telefonu).",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(onClick = logActions.onEnableLog) { Text("Włącz dziennik") }
                        }
                    }
                }
            } else if (recent.isEmpty()) {
                item { Hint("Brak zapytań tej aplikacji w dzienniku.") }
            } else {
                items(recent, key = { it.id }) { LogEntryRow(it, state, logActions) }
            }
        }
    }
}

@Composable
private fun AppWeekCard(a: AppWeek?) {
    val s = ShieldTheme.status
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
            if (a == null) {
                Text(
                    "Brak blokad tej aplikacji w raporcie — nie łączyła się z reklamami ani trackerami albo bloker nie działał.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val inRow = fits(maxWidth, 300.dp)
                val numbers: List<@Composable (Modifier) -> Unit> = listOf(
                    { m -> Num(NetworkInsights.fmt(a.today), "dziś", s.danger.content, m) },
                    { m -> Num(NetworkInsights.fmt(a.total), "w 7 dni", s.danger.content, m) },
                    { m -> Num(NetworkInsights.fmt(a.servers), "serwerów reklam i trackerów", s.suspicious.content, m) },
                )
                if (inRow) Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) { numbers.forEach { it(Modifier.weight(1f)) } }
                else Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) { numbers.forEach { it(Modifier.fillMaxWidth()) } }
            }
            val color = s.danger.content
            val base = MaterialTheme.colorScheme.surfaceContainerHighest
            val max = (a.perDay.maxOrNull() ?: 0).coerceAtLeast(1)
            Canvas(Modifier.fillMaxWidth().height(96.dp).semantics { contentDescription = "Blokady w 7 dni: " + a.perDay.joinToString() }) {
                val slot = size.width / 7f
                val bar = slot * 0.55f
                a.perDay.forEachIndexed { i, v ->
                    val x = i * slot + (slot - bar) / 2
                    val h = (size.height * v / max).coerceAtLeast(3f)
                    drawRoundRect(if (v == 0) base else color, Offset(x, size.height - h), Size(bar, h), CornerRadius(bar / 4, bar / 4))
                }
            }
            val today = java.time.LocalDate.now()
            Row(Modifier.fillMaxWidth()) {
                (6 downTo 0).forEach { back ->
                    Text(
                        listOf("pn", "wt", "śr", "cz", "pt", "so", "nd")[today.minusDays(back.toLong()).dayOfWeek.value - 1],
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun Num(value: String, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color, maxLines = 1, softWrap = false)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
