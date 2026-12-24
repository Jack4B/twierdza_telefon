package io.github.jack4b.shield.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.engine.dns.DnsLink
import io.github.jack4b.shield.engine.link.Domains
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val pl = Locale.forLanguageTag("pl-PL")
private val dayFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** Podtytuł stanu blokera jak w nagłówku Sieci w telefonie. */
fun blockerSubtitle(m: AppModel, link: DnsLink): Pair<String, androidx.compose.ui.graphics.Color> = when {
    !m.protectionOn -> "○ bloker wyłączony" to C.muted
    m.blocker.paused -> "▲ wstrzymany do ${m.pausedUntilText()}" to C.warn
    link == DnsLink.PLAIN_FALLBACK -> "▲ dns chwilowo bez szyfrowania" to C.warn
    link == DnsLink.ENCRYPTED_DOWN -> "▲ szyfrowany dns nie odpowiada" to C.warn
    else -> "● bloker · doh ${m.blocker.upstream().name.lowercase()}" to C.safe
}

// ================================================================ Zdarzenia

/** Zdarzenia — oś czasu zapytań DNS (jak Zdarzenia w telefonie): filtry, szukanie, dzień, godzina, akcje. */
@Composable
fun EventsScreen(m: AppModel) {
    val s by m.blocker.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var limit by remember { mutableIntStateOf(100) }
    val counts = listOf(s.log.size, s.log.count { it.blocked }, s.log.count { it.kind == BlockKind.THREAT }, s.log.count { !it.blocked })
    ScreenHeader("Zdarzenia", "dziennik dns · ostatnie ${s.log.size} zapytań")
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        TechTabs(
            listOf("Wszystkie ${counts[0]}", "Zablokowane ${counts[1]}", "Zagrożenia ${counts[2]}", "Dozwolone ${counts[3]}"),
            m.eventsFilter,
        ) { m.eventsFilter = it; limit = 100 }
        TechField(query, { query = it; limit = 100 }, "Szukaj domeny", Modifier.weight(1f), leading = Icons.Rounded.Search, mono = true)
    }
    val rows = s.log.filter {
        when (m.eventsFilter) { 1 -> it.blocked; 2 -> it.kind == BlockKind.THREAT; 3 -> !it.blocked; else -> true } &&
            (query.isBlank() || query.trim().lowercase() in it.host)
    }
    if (rows.isEmpty()) {
        Tile {
            Text(
                when {
                    !m.protectionOn -> "Dziennik zapełni się po włączeniu ochrony."
                    query.isNotBlank() -> "Brak zapytań z „${query.trim()}”."
                    else -> "Brak zdarzeń w tym filtrze."
                },
                color = C.textVariant,
            )
        }
        return
    }
    rows.take(limit).groupBy { it.date }.forEach { (date, entries) ->
        SectionHeader(dayTitle(date))
        // Powtórzenia tej samej domeny jedno po drugim (przeglądarka pyta o A i AAAA, ponawia) — jeden wiersz „×N”.
        val folded = mutableListOf<Pair<LogEntry, Int>>()
        entries.forEach { e ->
            val last = folded.lastOrNull()
            if (last != null && last.first.host == e.host && last.first.kind == e.kind) folded[folded.size - 1] = last.first to last.second + 1
            else folded += e to 1
        }
        GroupCard(rows = folded.map { (e, n) -> { EventRow(m, e, repeat = n) } })
    }
    if (rows.size > limit) {
        TechButton("Pokaż kolejne ${minOf(100, rows.size - limit)} (zostało ${rows.size - limit})", modifier = Modifier.fillMaxWidth()) { limit += 100 }
    }
}

fun dayTitle(d: LocalDate): String {
    val today = LocalDate.now()
    val prefix = when (d) { today -> "dziś · "; today.minusDays(1) -> "wczoraj · "; else -> "" }
    return prefix + d.format(DateTimeFormatter.ofPattern("EEE dd.MM", pl))
}

// ================================================================ Sieć

@Composable
fun NetworkScreen(m: AppModel) {
    val s by m.blocker.state.collectAsState()
    val (sub, color) = blockerSubtitle(m, s.dnsLink)
    ScreenHeader("Sieć", sub, color) {
        TechButton("Coś nie działa?", Icons.Rounded.Build) { m.openProblem(null) }
        if (m.protectionOn) {
            if (m.blocker.paused) TechButton("Wznów", Icons.Rounded.PlayArrow, filled = true) { m.pause(0) }
            else TechButton("1 godz.", Icons.Rounded.Pause) { m.pause(60) }
        }
    }
    TechTabs(listOf("Przegląd", "Domeny", "Listy", "Reguły"), m.networkTab) { m.networkTab = it }
    when (m.networkTab) {
        0 -> Overview(m)
        1 -> DomainsTab(m)
        2 -> ListsTab(m)
        else -> RulesTab(m)
    }
}

@Composable
private fun Overview(m: AppModel) {
    val s by m.blocker.state.collectAsState()
    @Suppress("UNUSED_VARIABLE") val rev = m.revision
    if (!m.protectionOn) {
        Tile(border = C.warn.copy(alpha = 0.5f), tint = C.warn) {
            TechLabel("▲ blokowanie nieaktywne", color = C.warn)
            Text("Windows nie pyta Tarczy o domeny — reklamy i groźne strony nie są blokowane.", color = C.textVariant)
            TechButton("Włącz ochronę", filled = true, enabled = !m.busy) { m.setProtection(true) }
        }
    }
    val lifetime = remember(s.todayBlocked / 100) { m.blocker.lifetime() }
    val week = remember(s.todayBlocked / 50, m.revision) { m.blocker.history(7) }
    TileRow {
        Tile(Modifier.weight(1.4f).fillMaxHeight()) {
            TechLabel("dziś")
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Stat(fmt(s.todayBlocked), "zablokowane", C.accent)
                Stat(fmt(s.todayQueries), "zapytania", C.text)
                Stat(if (s.todayQueries > 0) "${s.todayBlocked * 100 / s.todayQueries}%" else "—", "odsetek", C.text)
            }
            HourBars(s.hourly)
            lifetime.second?.let { Text("Łącznie od ${it.format(dayFmt)}: ${fmt(lifetime.first)}", style = T.value, color = C.muted) }
        }
        Tile(Modifier.weight(1f).fillMaxHeight()) {
            TechLabel("7 dni")
            Text(fmt(week.sumOf { it.blocked }), style = T.number)
            Text("zablokowanych · ${fmt(week.sumOf { it.threats })} zagrożeń", color = C.textVariant, style = MaterialTheme.typography.bodySmall)
            AreaChart(week.map { it.blocked }, Modifier.fillMaxWidth().height(90.dp))
            Row { week.forEach { TechLabel(it.date.format(DateTimeFormatter.ofPattern("EEE", pl)).take(2), Modifier.weight(1f)) } }
        }
    }
    DataSavedTile(m, s, week, lifetime.first)
    SectionHeader("najczęściej blokowane dziś", if (s.top.isNotEmpty()) "Wszystko" else null) { m.networkTab = 1 }
    if (s.top.isEmpty()) Tile { Text("Jeszcze nic dziś.", color = C.textVariant) }
    else GroupCard(rows = s.top.take(5).map { (host, n) -> { DomainRow(m, host, n) } })

    val on = m.blocker.enabledLists()
    val bytes = m.blocker.allLists().filter { it.id in on }.sumOf { m.blocker.listFile(it.id).length() }
    TileRow {
        CounterTile("listy", "${on.size}", "${fmtShort(s.domains)} domen · ${mb(bytes)}", C.accent, Modifier.weight(1f).fillMaxHeight()) { m.networkTab = 2 }
        CounterTile("twoje reguły", "${m.blocker.userBlocked().size + m.blocker.userAllowed().size}", "${m.blocker.userBlocked().size} blokuj · ${m.blocker.userAllowed().size} zezwól", C.warn, Modifier.weight(1f).fillMaxHeight()) { m.networkTab = 3 }
        CounterTile("serwer dns", m.blocker.upstream().label.substringBefore(" ("), when { !m.protectionOn -> "ochrona wyłączona"; s.dnsLink == DnsLink.PLAIN_FALLBACK -> "chwilowo bez szyfrowania"; s.dnsLink == DnsLink.ENCRYPTED_DOWN -> "nie odpowiada"; m.blocker.strictDns() -> "zawsze szyfrowany (DoH)"; else -> "szyfrowany (DoH)" }, when { !m.protectionOn -> C.muted; s.dnsLink == DnsLink.AS_CONFIGURED -> C.safe; else -> C.warn }, Modifier.weight(1f).fillMaxHeight()) { m.openPage(Page.DNS) }
        CounterTile("ochrona dns", "${fmt(s.cnameBlocked + s.rebindingBlocked)}", "CNAME: ${s.cnameBlocked} · Rebinding: ${s.rebindingBlocked}", if (m.blocker.cnameUncloaking() && m.blocker.dnsRebinding()) C.safe else C.warn, Modifier.weight(1f).fillMaxHeight()) { m.openPage(Page.DNS) }
    }
}

@Composable
private fun DataSavedTile(m: AppModel, s: BlockerState, week: List<DayStat>, lifetimeBlocked: Long) {
    val todayBytes = io.github.jack4b.shield.engine.dns.DataSaved.estimateBytesForDomains(m.blocker.topTodaySnapshot(), s.todayBlocked)
    val weekBytes = io.github.jack4b.shield.engine.dns.DataSaved.estimateBytesForCount(week.sumOf { it.blocked }).coerceAtLeast(todayBytes)
    val lifeBytes = io.github.jack4b.shield.engine.dns.DataSaved.estimateBytesForCount(lifetimeBlocked.coerceAtLeast(s.todayBlocked)).coerceAtLeast(weekBytes)
    val savedTime = io.github.jack4b.shield.engine.dns.DataSaved.formatDuration(
        io.github.jack4b.shield.engine.dns.DataSaved.estimateTimeSavedMs(s.todayBlocked),
        polish = true,
    )
    val pct = if (s.todayQueries == 0L) 0 else ((s.todayBlocked * 100L) / s.todayQueries).toInt().coerceIn(0, 100)
    val fmtB = { b: Long -> io.github.jack4b.shield.engine.dns.DataSaved.formatBytes(b, pl) }

    Tile(border = C.accent.copy(alpha = 0.35f), tint = C.accent) {
        TechLabel("oszczędzony transfer i czas ładowania", color = C.accent)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.fillMaxWidth()) {
            androidx.compose.foundation.layout.Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(88.dp),
            ) {
                val track = C.line
                val c1 = C.accent
                val c2 = C.accentSecondary
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    val stroke = 7.dp.toPx()
                    val inset = stroke / 2f + 2.dp.toPx()
                    val sz = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2)
                    val tl = androidx.compose.ui.geometry.Offset(inset, inset)
                    drawArc(
                        color = track,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = tl,
                        size = sz,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                    )
                    if (pct > 0) {
                        drawArc(
                            brush = androidx.compose.ui.graphics.Brush.sweepGradient(listOf(c1, c2, c1)),
                            startAngle = -90f,
                            sweepAngle = (360f * pct / 100f).coerceAtLeast(10f),
                            useCenter = false,
                            topLeft = tl,
                            size = sz,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$pct%", style = T.number, color = C.text, maxLines = 1)
                    TechLabel("blokad")
                }
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Stat(fmtB(todayBytes), "dziś", C.accent)
                Stat(fmtB(weekBytes), "7 dni", C.accentSecondary)
                Stat(fmtB(lifeBytes), "od początku", C.text)
                Stat(savedTime, "czas dziś", C.safe)
            }
        }
        Text(
            "Szacunek na podstawie zablokowanych skryptów, banerów i reklam wideo — bez odczytywania treści stron.",
            color = C.muted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun Stat(value: String, label: String, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(value, style = T.number.copy(color = color))
        TechLabel(label)
    }
}

@Composable
fun DomainRow(m: AppModel, host: String, n: Int) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(host, style = T.mono, modifier = Modifier.weight(1f), maxLines = 1)
        Text(fmt(n), style = T.value.copy(fontWeight = FontWeight.SemiBold), color = C.danger)
        TechButton("Dlaczego?") { m.explainHost = host }
        TechButton("Zezwól") { m.allow(host) }
    }
}

@Composable
private fun DomainsTab(m: AppModel) {
    val s by m.blocker.state.collectAsState()
    var range by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var limit by remember { mutableIntStateOf(30) }
    val all = remember(range, s.todayBlocked / 20, m.revision) { m.blocker.topDomains(if (range == 0) 1 else 7) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        TechTabs(listOf("Dziś", "7 dni"), range) { range = it; limit = 30 }
        TechField(query, { query = it; limit = 30 }, "Szukaj domeny", Modifier.weight(1f), leading = Icons.Rounded.Search, mono = true)
    }
    val rows = all.filter { query.isBlank() || query.trim().lowercase() in it.first }
    TechLabel("zablokowane domeny · ${rows.size}")
    if (rows.isEmpty()) Tile { Text("Brak zablokowanych domen w tym okresie.", color = C.textVariant) }
    else GroupCard(rows = rows.take(limit).map { (h, n) -> { DomainRow(m, h, n) } })
    if (rows.size > limit) TechButton("Pokaż kolejne ${minOf(30, rows.size - limit)} (zostało ${rows.size - limit})", modifier = Modifier.fillMaxWidth()) { limit += 30 }
}

/** Listy filtrów — jak edytor list w telefonie: podsumowanie, dodawanie (adres / Subskrybuj), grupy z przełącznikami. */
@Composable
private fun ListsTab(m: AppModel) {
    @Suppress("UNUSED_VARIABLE") val rev = m.revision
    val s by m.blocker.state.collectAsState()
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    val b = m.blocker
    val on = b.enabledLists()
    val bytes = b.allLists().filter { it.id in on }.sumOf { b.listFile(it.id).length() }
    Tile {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Stat("${on.size}", "włączone", C.accent)
                Stat(fmtShort(s.domains), "domen", C.text)
                Stat(mb(bytes), "na dysku", C.text)
            }
            TechButton("Odśwież wszystkie", Icons.Rounded.Refresh, enabled = busy == null) {
                busy = "Odświeżam listy…"
                m.io {
                    val errors = b.refresh(all = true)
                    busy = null
                    m.changed(if (errors.isEmpty()) "Listy odświeżone" else errors.joinToString("\n"))
                }
            }
        }
        Text("Działają listy z całymi domenami. Listy kosmetyczne (ukrywanie elementów stron) dodaj w uBlock Origin.", color = C.muted, style = MaterialTheme.typography.bodySmall)
    }
    TechField(input, { input = it }, "Adres listy albo link „Subskrybuj” (abp:subscribe…)", mono = true, leading = Icons.Rounded.Add, onSubmit = {}) {
        TechButton("Dodaj", filled = true, enabled = busy == null && input.isNotBlank()) {
            busy = "Pobieram listę…"
            val text = input
            m.io {
                val r = b.addList(text)
                busy = null
                if (r.isSuccess) input = ""
                m.changed(r.fold({ it }, { it.message }))
            }
        }
    }
    busy?.let {
        LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent, trackColor = C.line)
        TechLabel(it)
    }
    b.allLists().groupBy { it.group }.forEach { (group, lists) ->
        SectionHeader("$group · ${lists.count { it.id in on }}/${lists.size}")
        GroupCard(
            rows = lists.map { l ->
                {
                    val f = b.listFile(l.id)
                    val count = b.listDomains(l.id)
                    ListRow(
                        l.name,
                        when {
                            !f.exists() -> if (l.id in on) "▲ niepobrana" else "niepobrana"
                            else -> listOfNotNull(count?.let { "${fmtShort(it)} domen" }, mb(f.length())).joinToString(" · ")
                        },
                    ) {
                        if (l.custom) IconTile(Icons.Rounded.Delete, "Usuń listę", C.danger) { b.removeList(l); m.changed("Usunięto: ${l.name}") }
                        TechSwitch(l.id in on, enabled = busy == null) { enable ->
                            b.setList(l.id, enable)
                            busy = if (enable && !f.exists()) "Pobieram ${l.name}…" else "Przebudowuję filtr…"
                            m.io {
                                val msg = if (enable && !f.exists()) b.download(l).fold({ "${l.name}: ${fmt(it)} domen" }, { "${l.name}: ${it.message}" }) else null
                                b.rebuild()
                                busy = null
                                m.changed(msg)
                            }
                        }
                    }
                }
            },
        )
    }
}

/** Twoje domeny w blokerze (jak „Twoje domeny” w telefonie). */
@Composable
private fun RulesTab(m: AppModel) {
    @Suppress("UNUSED_VARIABLE") val rev = m.revision
    var domain by remember { mutableStateOf("") }
    val normalized = Domains.normalizeUserDomain(domain)
    TechField(domain, { domain = it }, "Domena albo adres (obejmuje subdomeny)", mono = true, leading = Icons.Rounded.Add) {
        TechButton("Blokuj", Icons.Rounded.Block, filled = true, color = C.danger, enabled = normalized != null) { m.block(normalized!!); domain = "" }
        TechButton("Zezwól", Icons.Rounded.Check, enabled = normalized != null) { m.allow(normalized!!); domain = "" }
    }
    if (domain.isNotBlank()) TechLabel(normalized?.let { "reguła obejmie: $it i subdomeny" } ?: "to nie jest domena")
    TileRow {
        RuleList("blokowane", m.blocker.userBlocked(), C.danger, Modifier.weight(1f)) { m.blocker.setUserRule(it, null); m.changed("Usunięto regułę: $it") }
        RuleList("dozwolone", m.blocker.userAllowed(), C.safe, Modifier.weight(1f)) { m.blocker.setUserRule(it, null); m.changed("Usunięto regułę: $it") }
    }
}

@Composable
fun RuleList(title: String, items: Set<String>, color: androidx.compose.ui.graphics.Color, modifier: Modifier, onRemove: (String) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader("$title · ${items.size}")
        if (items.isEmpty()) Tile { Text("Brak", color = C.muted) }
        else GroupCard(
            rows = items.sorted().map { d ->
                {
                    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("●", color = color, modifier = Modifier.width(18.dp))
                        Text(d, style = T.mono, modifier = Modifier.weight(1f))
                        IconTile(Icons.Rounded.Delete, "Usuń") { onRemove(d) }
                    }
                }
            },
        )
    }
}

// ================================================================ „Dlaczego zablokowana?”

@Composable
fun ExplainDialog(m: AppModel, host: String) {
    val sources by produceState<List<String>?>(null, host, m.revision) { value = withContext(Dispatchers.IO) { m.blocker.explain(host) } }
    AlertDialog(
        onDismissRequest = { m.explainHost = null },
        containerColor = C.tile,
        title = {
            Column {
                TechLabel("dlaczego zablokowana?")
                Text(host, style = T.mono.copy(fontWeight = FontWeight.SemiBold), color = C.text)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.width(520.dp)) {
                when {
                    sources == null -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent)
                    sources!!.isEmpty() -> Text("Teraz żadna lista ani reguła jej nie blokuje (np. lista została wyłączona albo dodano „zezwól”).", color = C.textVariant)
                    else -> GroupCard(rows = sources!!.map { src -> { ListRow(src.substringBefore(": "), src.substringAfter(": ", ""), titleStyle = MaterialTheme.typography.bodyMedium) } })
                }
                Text("Zezwolenie obejmuje też subdomeny. Możesz je cofnąć w Sieć → Reguły.", color = C.muted, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TechButton("Zezwól tej domenie", filled = true) { m.allow(host); m.explainHost = null } },
        dismissButton = { TechButton("Zamknij") { m.explainHost = null } },
    )
}
