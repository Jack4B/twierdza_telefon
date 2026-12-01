package io.github.jack4b.shield.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jack4b.shield.engine.link.Domains
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val PAccent = Color(0xFF5ED6C3)
internal val PDanger = Color(0xFFFF6B6B)
internal val PWarn = Color(0xFFFFC857)
internal val PSafe = Color(0xFF6BD68A)
internal val PMuted = Color(0xFF8A94A3)

@Composable
internal fun Tile(border: Color = MaterialTheme.colorScheme.outline, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, border),
        modifier = Modifier.fillMaxWidth(),
    ) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() } }
}

@Composable
private fun Label(text: String) = Text(text.uppercase(), fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = PMuted)

private fun fmtNum(n: Long) = "%,d".format(n).replace(',', ' ')

/** Ochrona — odpowiednik ekranu głównego AdGuarda: stan, przełącznik, dzień, najczęściej blokowane. */
@Composable
internal fun ProtectionTab(blocker: Blocker, protectionOn: Boolean, busy: Boolean, onToggle: (Boolean) -> Unit, onOpenLists: () -> Unit) {
    val s by blocker.state.collectAsState()
    var pausedTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); pausedTick++ } }
    val paused = pausedTick >= 0 && blocker.paused
    val (title, color) = when {
        s.error != null -> "Serwer DNS nie działa" to PDanger
        !protectionOn -> "Ochrona wyłączona" to PMuted
        paused -> "Wstrzymana" to PWarn
        else -> "Ochrona aktywna" to PSafe
    }
    Tile(border = color.copy(alpha = 0.6f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label(if (protectionOn) "● bloker · doh ${blocker.upstream().name.lowercase()}" else "○ bloker wyłączony")
                Text(title, style = MaterialTheme.typography.headlineMedium, color = color)
                Text(
                    when {
                        s.error != null -> s.error!!
                        !protectionOn -> "Włącz, a Windows będzie pytać Tarczę o każdą domenę — reklamy, trackery i niebezpieczne strony zostaną zablokowane w każdej aplikacji i przeglądarce."
                        else -> "Filtr: ${fmtNum(s.domains.toLong())} domen z ${blocker.enabledLists().size} list. DNS szyfrowany do ${blocker.upstream().label}."
                    },
                    color = PMuted,
                )
            }
            if (busy) LinearProgressIndicator(Modifier.width(80.dp)) else Switch(checked = protectionOn, onCheckedChange = onToggle)
        }
        if (protectionOn) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (paused) Button(onClick = { blocker.pause(0); pausedTick++ }) { Text("Wznów") }
            else OutlinedButton(onClick = { blocker.pause(60); pausedTick++ }) { Text("Wstrzymaj na 1 godz.") }
            OutlinedButton(onClick = onOpenLists) { Text("Listy filtrów") }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(
            "zablokowane dziś" to fmtNum(s.todayBlocked),
            "zapytania dziś" to fmtNum(s.todayQueries),
            "odsetek" to if (s.todayQueries > 0) "${s.todayBlocked * 100 / s.todayQueries}%" else "—",
        ).forEach { (label, value) ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.weight(1f),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Label(label)
                    Text(value, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.headlineSmall)
                }
            }
        }
    }
    Tile {
        Label("blokady w ciągu dnia")
        val max = (s.hourly.maxOrNull() ?: 0).coerceAtLeast(1)
        Canvas(Modifier.fillMaxWidth().height(90.dp)) {
            val w = size.width / 24f
            s.hourly.forEachIndexed { h, v ->
                val bh = size.height * v / max
                drawRect(PAccent.copy(alpha = if (v > 0) 0.85f else 0.15f), Offset(h * w + 2, size.height - bh.coerceAtLeast(2f)), Size(w - 4, bh.coerceAtLeast(2f)))
            }
        }
        Row { listOf("0", "6", "12", "18").forEach { Text(it, color = PMuted, fontSize = 11.sp, modifier = Modifier.weight(1f)) } }
    }
    Tile {
        Label("najczęściej blokowane dziś")
        if (s.top.isEmpty()) Text("Jeszcze nic — blokady pojawią się po włączeniu ochrony.", color = PMuted)
        s.top.forEach { (host, n) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(host, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                Text(fmtNum(n.toLong()), fontFamily = FontFamily.Monospace, color = PDanger)
                TextButton(onClick = { blocker.setUserRule(host, block = false) }) { Text("Zezwól") }
            }
        }
    }
}

/** Dziennik zapytań — ostatnie 500, z szybkim „zezwól / zablokuj”. */
@Composable
internal fun LogTab(blocker: Blocker) {
    val s by blocker.state.collectAsState()
    var onlyBlocked by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    Text("Dziennik zapytań", style = MaterialTheme.typography.headlineSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(query, { query = it }, label = { Text("Szukaj domeny") }, singleLine = true, modifier = Modifier.weight(1f))
        FilterChip(selected = onlyBlocked, onClick = { onlyBlocked = !onlyBlocked }, label = { Text("Tylko zablokowane") })
    }
    val rows = s.log.filter { (!onlyBlocked || it.blocked) && (query.isBlank() || query.trim() in it.host) }.take(200)
    if (rows.isEmpty()) Text("Brak zapytań — dziennik zapełni się po włączeniu ochrony.", color = PMuted)
    rows.forEach { e ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(e.time.toString().take(8), fontFamily = FontFamily.Monospace, color = PMuted, modifier = Modifier.width(80.dp))
            Text(if (e.blocked) "●" else "○", color = if (e.blocked) PDanger else PSafe, modifier = Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Text(e.host, fontFamily = FontFamily.Monospace)
                if (e.reason.isNotEmpty()) Text(e.reason, color = PMuted, fontSize = 12.sp)
            }
            if (e.blocked) TextButton(onClick = { blocker.setUserRule(e.host, block = false) }) { Text("Zezwól") }
            else TextButton(onClick = { blocker.setUserRule(e.host, block = true) }) { Text("Zablokuj") }
        }
    }
}

/** Listy filtrów — wbudowane jak w telefonie + własne (adres https albo link „Subskrybuj” abp:/ubo:). */
@Composable
internal fun ListsTab(blocker: Blocker) {
    var refresh by remember { mutableIntStateOf(0) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Text("Listy filtrów", style = MaterialTheme.typography.headlineSmall)
    Text("Te same listy co w telefonie. Działają tylko listy z całymi domenami — listy kosmetyczne (ukrywanie elementów stron) dodaj w uBlock Origin.", color = PMuted)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(input, { input = it }, label = { Text("Adres listy albo link abp:subscribe…") }, singleLine = true, modifier = Modifier.weight(1f))
        Button(enabled = !busy && input.isNotBlank(), onClick = {
            busy = true
            scope.launch {
                message = withContext(Dispatchers.IO) { blocker.addList(input) }.fold({ it }, { it.message })
                input = ""; busy = false; refresh++
            }
        }) { Text("Dodaj") }
        OutlinedButton(enabled = !busy, onClick = {
            busy = true
            scope.launch {
                val errors = withContext(Dispatchers.IO) { blocker.refresh(all = true) }
                message = if (errors.isEmpty()) "Listy odświeżone" else errors.joinToString("\n")
                busy = false; refresh++
            }
        }) { Text("Odśwież wszystkie") }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    message?.let { Text(it, color = PAccent) }
    androidx.compose.runtime.key(refresh) {
        val on = blocker.enabledLists()
        blocker.allLists().groupBy { it.group }.forEach { (group, lists) ->
            Label(group)
            Tile {
                lists.forEach { l ->
                    val file = blocker.listFile(l.id)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
                        val enable = l.id !in on
                        blocker.setList(l.id, enable)
                        busy = true
                        scope.launch {
                            if (enable && !file.exists()) message = withContext(Dispatchers.IO) { blocker.download(l) }.fold({ "${l.name}: $it domen" }, { "${l.name}: ${it.message}" })
                            withContext(Dispatchers.IO) { blocker.rebuild() }
                            busy = false; refresh++
                        }
                    }) {
                        Checkbox(checked = l.id in on, onCheckedChange = null)
                        Column(Modifier.weight(1f)) {
                            Text(l.name)
                            Text(
                                if (file.exists()) "pobrana · ${"%.1f".format(file.length() / 1_048_576.0)} MB" else "niepobrana",
                                color = PMuted, fontSize = 12.sp,
                            )
                        }
                        if (l.custom) TextButton(onClick = { blocker.removeList(l); refresh++ }) { Text("Usuń") }
                    }
                }
            }
        }
    }
}

/** Reguły blokera — własne „blokuj” i „zezwól” (jak w telefonie: Bloker reklam → Twoje domeny). */
@Composable
internal fun BlockerRules(blocker: Blocker) {
    var refresh by remember { mutableIntStateOf(0) }
    var domain by remember { mutableStateOf("") }
    Text("Twoje domeny w blokerze", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(domain, { domain = it }, label = { Text("Domena (obejmuje subdomeny)") }, singleLine = true, modifier = Modifier.weight(1f))
        Button(onClick = { Domains.normalizeUserDomain(domain)?.let { blocker.setUserRule(it, true); domain = ""; refresh++ } }, colors = ButtonDefaults.buttonColors(containerColor = PDanger)) { Text("Blokuj") }
        OutlinedButton(onClick = { Domains.normalizeUserDomain(domain)?.let { blocker.setUserRule(it, false); domain = ""; refresh++ } }) { Text("Zezwól") }
    }
    androidx.compose.runtime.key(refresh) {
        (blocker.userBlocked().map { "✕ $it" to it } + blocker.userAllowed().map { "✓ $it" to it }).ifEmpty { listOf("Brak własnych reguł" to "") }.forEach { (label, value) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f), color = if (value.isEmpty()) PMuted else Color.Unspecified)
                if (value.isNotEmpty()) TextButton(onClick = { blocker.setUserRule(value, null); refresh++ }) { Text("Usuń") }
            }
        }
    }
}

/** Ustawienia: serwer DNS, odpowiedź na blokadę, autostart, przywracanie DNS Windows. */
@Composable
internal fun SettingsTab(blocker: Blocker, onRestart: () -> Unit) {
    var refresh by remember { mutableIntStateOf(0) }
    var custom by remember { mutableStateOf(blocker.customDoh().orEmpty()) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Text("Ustawienia", style = MaterialTheme.typography.headlineSmall)
    androidx.compose.runtime.key(refresh) {
        Tile {
            Label("serwer dns (dozwolone zapytania)")
            Upstream.entries.forEach { u ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { blocker.setUpstream(u, if (u == Upstream.CUSTOM) custom else null); refresh++ }) {
                    RadioButton(selected = blocker.upstream() == u, onClick = null)
                    Text(u.label)
                }
            }
            OutlinedTextField(custom, { custom = it }, label = { Text("Własny adres DoH (https://…/dns-query)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedButton(onClick = { blocker.setUpstream(Upstream.CUSTOM, custom); refresh++ }) { Text("Użyj własnego") }
        }
        Tile {
            Label("blokowanie")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Odpowiadaj „domena nie istnieje” (NXDOMAIN) zamiast 0.0.0.0", modifier = Modifier.weight(1f))
                Switch(checked = blocker.nxdomain(), onCheckedChange = { blocker.setNxdomain(it); refresh++ })
            }
        }
        if (WinDns.isWindows) Tile {
            Label("windows")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Uruchamiaj z Windows (w zasobniku) — bez tego po restarcie komputera DNS wskazuje na wyłączoną Tarczę", modifier = Modifier.weight(1f))
                Switch(checked = WinDns.autostartEnabled(), onCheckedChange = { WinDns.setAutostart(it); refresh++ })
            }
            Text("Gdy internet przestał działać (np. Tarcza zamknięta przy włączonej ochronie):", color = PMuted)
            OutlinedButton(onClick = {
                scope.launch { message = if (withContext(Dispatchers.IO) { WinDns.disable() }) "DNS Windows przywrócony (DHCP)" else "Nie przywrócono — potwierdź okno administratora"; onRestart() }
            }) { Text("Przywróć DNS Windows") }
        }
    }
    message?.let { Text(it, color = PAccent) }
}
