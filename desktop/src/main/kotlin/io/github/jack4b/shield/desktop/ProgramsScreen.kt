package io.github.jack4b.shield.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.FilterListOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Ochrona → Programy bez filtra. */
@Composable
fun ProgramsPage(m: AppModel) {
    @Suppress("UNUSED_VARIABLE") val rev = m.revision
    LaunchedEffect(Unit) { m.loadPrograms() }
    Text(
        "Program z tej listy nie jest filtrowany. Gdy działa, Tarcza przepuszcza domeny, których potrzebuje. " +
            "Groźne strony i Twoje reguły „blokuj” zostają zablokowane.",
        color = C.textVariant,
    )
    if (m.programsBusy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent, trackColor = C.line)
    val list = m.programs.list()
    if (list.isNotEmpty() && m.dnsLogOn == false) {
        Tile(border = C.warn.copy(alpha = 0.5f), tint = C.warn) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TechLabel("▲ tarcza nie wie, który program pyta", color = C.warn)
                    Text("Wyłączony jest dziennik zapytań DNS Windows, więc zablokowane domeny tych programów nie zostaną odblokowane.", color = C.textVariant)
                }
                TechButton("Włącz dziennik", filled = true, enabled = !m.programsBusy) { m.enableDnsLog() }
            }
        }
    }
    list.forEach { ProgramCard(m, it) }

    val picked = m.pickedProgram
    SectionHeader(if (picked == null) "dodaj program" else "dodajesz")
    if (picked != null) {
        AddProgram(m, picked)
        return
    }
    PickProgram(m, list.map { it.exe.lowercase() }.toSet())
    Text(
        "Jak to działa: Windows nie mówi serwerowi DNS, który program pyta. Tarcza sprawdza to chwilę później w dzienniku zapytań DNS Windows, " +
            "więc przy pierwszym uruchomieniu program może chwilę czekać albo wymagać ponownego włączenia. Przepuszczona domena działa wtedy w całym komputerze, dopóki program jest włączony. " +
            "Dziennik zostaje na tym komputerze; Windows przechowuje w nim ostatnie nazwy domen.",
        style = MaterialTheme.typography.bodySmall, color = C.muted,
    )
}

@Composable
private fun ProgramCard(m: AppModel, p: FreeProgram) {
    val live = m.programs.isRunning(p.exe)
    val domains = m.programs.domains(p.exe)
    val known = live && m.dnsLogOn != false
    Tile {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                TechLabel(if (live) "● działa, bez filtra" else "○ teraz wyłączony", color = if (live) C.safe else C.muted)
                Text(p.name, style = MaterialTheme.typography.titleLarge)
            }
            TechButton("Usuń z listy", color = C.danger, enabled = !m.programsBusy) { m.removeProgram(p.exe) }
        }
    }
    GroupCard(
        rows = listOf(
            {
                ListRow(
                    if (domains.isEmpty()) (if (known) "Filtr na razie nic mu nie blokuje" else "Jeszcze nie wiadomo, co filtr mu blokuje") else "Odblokowane domeny: ${domains.size}",
                    when {
                        domains.isEmpty() && !known -> if (m.dnsLogOn == false) "Najpierw włącz dziennik u góry strony." else "Uruchom program i zajrzyj tu ponownie."
                        domains.isEmpty() -> "Jeśli program nadal nie działa, przyczyna jest gdzie indziej. Sprawdź wiersz niżej."
                        domains.size <= 6 -> domains.joinToString(", ")
                        else -> domains.take(6).joinToString(", ") + " i ${domains.size - 6} więcej"
                    },
                    Icons.Rounded.FilterListOff,
                )
            },
            {
                val a = m.lan[p.exe]
                ListRow(
                    "Urządzenia w domowej sieci",
                    when (a) {
                        LanAccess.ALLOWED -> "Zapora Windows przepuszcza połączenia z innych urządzeń."
                        LanAccess.ASKED_AND_BLOCKED -> "Zapora Windows blokuje ten program. Tak się dzieje po kliknięciu „Anuluj” w jej oknie. „Zezwól” wyłączy tę blokadę."
                        LanAccess.NOT_ALLOWED -> "Zapora Windows nie ma zgody dla tego programu, więc telefon może go nie widzieć."
                        LanAccess.UNKNOWN -> "Nie udało się sprawdzić zapory. Dodaj program ponownie, gdy jest włączony."
                        null -> "Sprawdzam zaporę Windows…"
                    },
                    Icons.Rounded.Devices, iconTint = if (a == LanAccess.ASKED_AND_BLOCKED) C.danger else C.accent,
                ) {
                    if (a == LanAccess.ASKED_AND_BLOCKED || a == LanAccess.NOT_ALLOWED) {
                        TechButton("Zezwól w zaporze", filled = a == LanAccess.ASKED_AND_BLOCKED, enabled = !m.programsBusy) { m.allowLan(p) }
                    }
                }
            },
        ),
    )
}

/** Potwierdzenie: co dokładnie się zmieni, zanim Windows zapyta o zgodę administratora. */
@Composable
private fun AddProgram(m: AppModel, p: RunningProgram) {
    var lan by remember(p) { mutableStateOf(p.listens) }
    Tile {
        Text(p.name, style = MaterialTheme.typography.titleLarge)
        Text(p.path ?: p.exe, style = T.value, color = C.muted)
        if (p.exe.lowercase() in RemoteTools.BROWSERS) {
            Text("To przeglądarka: wrócą w niej reklamy i trackery, a ich domeny zostaną odblokowane w całym komputerze. Dla jednej strony lepiej użyj „Zezwól” przy jej domenie.", color = C.warn)
        }
    }
    GroupCard(
        rows = listOf(
            { ListRow("Nie filtruj tego programu", "Reklamy i trackery w nim przestaną być blokowane.", Icons.Rounded.FilterListOff) { TechLabel("zawsze") } },
            {
                ListRow(
                    "Pozwól łączyć się z nim urządzeniom w tej samej sieci",
                    if (p.listens) "Ten program czeka na połączenia z innych urządzeń, na przykład z telefonu. Potrzebna jest zgoda Zapory Windows." else "Potrzebne programom do przesyłania plików, drukarkom i serwerom multimediów.",
                    Icons.Rounded.Devices,
                ) { TechSwitch(lan, enabled = p.path != null) { lan = it } }
            },
        ),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TechButton("Dodaj ${p.name}", Icons.Rounded.Add, filled = true, enabled = !m.programsBusy) { m.addProgram(FreeProgram(p.exe, p.path), lan) }
        TechButton("Anuluj", color = C.textVariant) { m.pickedProgram = null }
    }
    Text("Windows może poprosić o zgodę administratora.", style = MaterialTheme.typography.bodySmall, color = C.muted)
}

@Composable
private fun PickProgram(m: AppModel, chosen: Set<String>) {
    var query by remember { mutableStateOf("") }
    TechField(query, { query = it }, "Szukaj wśród działających programów", leading = Icons.Rounded.Search) {
        TechButton("Wybierz plik .exe", Icons.Rounded.FolderOpen) {
            pickFile("Wybierz program", save = false)?.takeIf { it.name.endsWith(".exe", true) }?.let { m.pickedProgram = RunningProgram(it.name, it.absolutePath, window = false) }
        }
        TechButton("Odśwież") { m.loadPrograms() }
    }
    val all = m.runningPrograms
    val q = query.trim()
    val shown = all.orEmpty().filter { it.exe.lowercase() !in chosen && (q.isEmpty() || it.name.contains(q, true) || it.exe.contains(q, true)) }
    when {
        all == null -> Tile { Text("Czytam listę programów…", color = C.textVariant) }
        shown.isEmpty() -> Tile { Text(if (q.isEmpty()) "Nie widzę działających programów. Uruchom program i kliknij „Odśwież” albo wybierz jego plik." else "Nic nie pasuje. Uruchom program i kliknij „Odśwież”.", color = C.textVariant) }
        else -> GroupCard(
            rows = shown.take(SHOWN).map { p ->
                {
                    ListRow(p.name, listOfNotNull(p.exe, "działa w tle".takeIf { !p.window }, "łączy się z urządzeniami w sieci".takeIf { p.listens }).joinToString(" · "), Icons.Rounded.Apps) {
                        TechButton("Wybierz") { m.pickedProgram = p }
                    }
                }
            },
        )
    }
    if (shown.size > SHOWN) Text("Jeszcze ${shown.size - SHOWN}. Wpisz nazwę, żeby zawęzić listę.", style = MaterialTheme.typography.bodySmall, color = C.muted)
}

private const val SHOWN = 12
