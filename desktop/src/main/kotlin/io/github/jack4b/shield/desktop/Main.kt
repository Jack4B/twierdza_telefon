package io.github.jack4b.shield.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.jack4b.shield.engine.link.Domains
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.link.LinkReport
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import io.github.jack4b.shield.engine.scan.FileReputation
import io.github.jack4b.shield.engine.scan.FileSource
import io.github.jack4b.shield.engine.scan.FileVerdict
import io.github.jack4b.shield.engine.scan.SourceLevel
import io.github.jack4b.shield.engine.scan.SourceResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.net.URI

/**
 * Tarcza na Windowsa (1.2.0): sprawdzanie linków, wiadomości i plików tym samym silnikiem co telefon
 * + kopia zapasowa w tym samym formacie. Bez funkcji, które wymagają Androida (VPN, filtr połączeń, powiadomienia).
 */
private val Accent = Color(0xFF5ED6C3)
private val Danger = Color(0xFFFF6B6B)
private val Warn = Color(0xFFFFC857)
private val Safe = Color(0xFF6BD68A)
private val Muted = Color(0xFF8A94A3)

private val appVersion: String = Store::class.java.`package`?.implementationVersion ?: System.getProperty("jpackage.app-version") ?: "dev"

fun main(args: Array<String>) = application {
    val store = remember { Store() }
    val blocker = remember { Blocker(store) }
    val scope = rememberCoroutineScope()
    var visible by remember { mutableStateOf("--minimized" !in args) }
    var tab by remember { mutableIntStateOf(0) }
    // Ochrona „włączona” = serwer DNS Tarczy działa i Windows (zgoda przez UAC) kieruje do niego zapytania.
    // Źródło prawdy to sam Windows (czy DNS wskazuje na Tarczę), nie zapisana flaga — kopia z telefonu ma własne „enabled”.
    var protectionOn by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            blocker.refresh(all = false)
            // Serwer startuje zawsze, gdy Windows nadal wskazuje na Tarczę — inaczej internet by nie działał.
            if (WinDns.systemUsesTarcza()) {
                blocker.start()
                protectionOn = true
            }
        }
    }

    fun setProtection(on: Boolean) {
        busy = true
        scope.launch {
            withContext(Dispatchers.IO) {
                if (on) {
                    blocker.start()
                    if (blocker.state.value.running && (WinDns.systemUsesTarcza() || WinDns.enable())) {
                        protectionOn = true
                        // Po restarcie komputera Windows nadal pyta 127.0.0.1 — Tarcza musi wtedy wstać sama.
                        if (!WinDns.autostartEnabled()) WinDns.setAutostart(true)
                    }
                } else {
                    if (!WinDns.systemUsesTarcza() || WinDns.disable()) {
                        blocker.stop()
                        protectionOn = false
                    }
                }
            }
            busy = false
        }
    }

    fun quit() {
        scope.launch {
            // Wyjście przy włączonej ochronie: najpierw DNS Windows z powrotem, żeby internet działał bez Tarczy.
            withContext(Dispatchers.IO) { if (WinDns.systemUsesTarcza()) WinDns.disable() }
            blocker.stop()
            exitApplication()
        }
    }

    Tray(
        icon = androidx.compose.ui.graphics.painter.ColorPainter(if (protectionOn) Accent else Muted),
        tooltip = if (protectionOn) "Tarcza — ochrona aktywna" else "Tarcza — ochrona wyłączona",
        onAction = { visible = true },
        menu = {
            Item("Otwórz Tarczę", onClick = { visible = true })
            Item(if (protectionOn) "Wyłącz ochronę" else "Włącz ochronę", onClick = { setProtection(!protectionOn) })
            Item("Wstrzymaj na 1 godz.", onClick = { blocker.pause(60) })
            Separator()
            Item("Zakończ (przywróć DNS)", onClick = { quit() })
        },
    )

    // Zamknięcie okna chowa Tarczę do zasobnika — ochrona działa dalej (jak AdGuard).
    Window(onCloseRequest = { visible = false }, visible = visible, title = "Tarcza", state = rememberWindowState(width = 1040.dp, height = 780.dp)) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = Accent, onPrimary = Color(0xFF00201B), background = Color(0xFF0B0E12),
                surface = Color(0xFF12161C), surfaceVariant = Color(0xFF1A2029), outline = Color(0xFF232A34),
            ),
        ) {
            Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                Row {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        listOf("Ochrona", "Dziennik", "Listy", "Reguły", "Sprawdź", "Kopia", "Ustawienia").forEachIndexed { i, label ->
                            NavigationRailItem(selected = tab == i, onClick = { tab = i }, icon = { Text(label.take(1)) }, label = { Text(label) })
                        }
                    }
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        when (tab) {
                            0 -> ProtectionTab(blocker, protectionOn, busy, ::setProtection) { tab = 2 }
                            1 -> LogTab(blocker)
                            2 -> ListsTab(blocker)
                            3 -> { BlockerRules(blocker); RulesTab(store) }
                            4 -> CheckTab(store)
                            5 -> BackupTab(store) { blocker.rebuild() }
                            else -> SettingsTab(blocker) { protectionOn = WinDns.systemUsesTarcza() }
                        }
                    }
                }
            }
        }
    }
}

/** Sprawdź — link, wiadomość albo plik (jak pole „Sprawdź” w telefonie). */
@Composable
private fun CheckTab(store: Store) {
    var mode by remember { mutableIntStateOf(0) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Link", "Wiadomość", "Plik").forEachIndexed { i, label ->
            androidx.compose.material3.FilterChip(selected = mode == i, onClick = { mode = i }, label = { Text(label) })
        }
    }
    when (mode) {
        0 -> LinkTab(store)
        1 -> MessageTab(store)
        else -> FileTab(store)
    }
}

@Composable
private fun Title(text: String, subtitle: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall)
    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Muted)
}

@Composable
private fun VerdictCard(title: String, color: Color, lines: List<String>, extra: @Composable () -> Unit = {}) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, color.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = color)
            lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            extra()
        }
    }
}

private fun fmt(template: String, detail: String?) =
    if ('%' in template) runCatching { String.format(template, detail ?: "") }.getOrDefault(template) else listOfNotNull(template, detail).joinToString(": ")

private fun verdictTitle(v: Verdict) = when (v) {
    Verdict.DANGEROUS -> "Niebezpieczny" to Danger
    Verdict.SUSPICIOUS -> "Podejrzany" to Warn
    Verdict.SAFE -> "Nic groźnego nie wykryto" to Safe
    Verdict.UNKNOWN -> "Nie można ocenić" to Muted
}

private fun openUrl(url: String) = runCatching { Desktop.getDesktop().browse(URI(url)) }

// ---------------------------------------------------------------- Link
@Composable
private fun LinkTab(store: Store) {
    var input by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<LinkReport?>(null) }
    var online by remember { mutableStateOf<SourceResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Title("Sprawdź link", "Offline: podszywanie się pod marki, homografy, podejrzane domeny, przekierowania, trackery.")
    OutlinedTextField(input, { input = it }, label = { Text("Adres albo tekst z linkiem") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    Button(onClick = { report = LinkAnalyzer().analyze(input.trim()); online = null }) { Text("Sprawdź") }
    report?.let { r ->
        val host = r.registrableDomain
        val rule = when {
            store.domains(true).any { host == it || host.endsWith(".$it") } -> "Twoja reguła: zaufana domena" to Safe
            store.domains(false).any { host == it || host.endsWith(".$it") } -> "Twoja reguła: zablokowana domena" to Danger
            else -> null
        }
        val (title, color) = rule ?: verdictTitle(r.verdict)
        VerdictCard(
            "$title · ${r.score} pkt", color,
            r.findings.map { fmt(Texts.finding[it.code.name] ?: it.code.name, it.detail) },
        ) {
            SelectionContainer { Text(r.cleanedUrl, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = Muted) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { store.setDomain(host, true); report = r.copy() }) { Text("Ufaj $host") }
                OutlinedButton(onClick = { store.setDomain(host, false); report = r.copy() }) { Text("Blokuj $host") }
                if (store.apiKey("virustotal") != null) {
                    Button(enabled = !busy, onClick = {
                        busy = true
                        scope.launch { online = Online.checkUrl(r.cleanedUrl, store); busy = false }
                    }) { Text(if (busy) "Sprawdzam…" else "VirusTotal") }
                }
            }
            online?.let { SourceLine(it) }
        }
    }
}

// ---------------------------------------------------------------- Wiadomość
@Composable
private fun MessageTab(store: Store) {
    var sender by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<io.github.jack4b.shield.engine.message.MessageReport?>(null) }
    Title("Sprawdź wiadomość", "SMS, e-mail albo wiadomość z komunikatora — wzorce oszustw po polsku i angielsku.")
    OutlinedTextField(sender, { sender = it }, label = { Text("Nadawca (opcjonalnie)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(text, { text = it }, label = { Text("Treść wiadomości") }, minLines = 5, modifier = Modifier.fillMaxWidth())
    Button(onClick = {
        result = MessageAnalyzer().analyze(sender.ifBlank { null }, text, store.messageRules("KEYWORD"), store.messageRules("TRUSTED_SENDER").toSet())
    }) { Text("Sprawdź") }
    result?.let { r ->
        val (title, color) = verdictTitle(r.verdict)
        VerdictCard(
            "$title · ${r.score} pkt", color,
            r.findings.map { fmt(Texts.signal[it.signal.name] ?: it.signal.name, it.detail) } +
                r.links.map { "Link ${it.registrableDomain}: ${verdictTitle(it.verdict).first.lowercase()}" },
        )
    }
}

// ---------------------------------------------------------------- Plik
@Composable
private fun FileTab(store: Store) {
    var file by remember { mutableStateOf<File?>(null) }
    var sha by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<SourceResult>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Title("Sprawdź plik", "Liczony jest skrót SHA-256 — do serwisów idzie tylko skrót, nigdy sam plik.")
    Button(onClick = {
        pickFile("Wybierz plik do sprawdzenia", save = false)?.let { f ->
            file = f; sha = null; results = null; busy = true
            scope.launch { sha = withContext(Dispatchers.IO) { Online.sha256(f) }; busy = false }
        }
    }) { Text("Wybierz plik…") }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    val f = file
    val h = sha
    if (f != null && h != null) {
        val apk = f.name.substringAfterLast('.').lowercase() in setOf("apk", "apks", "xapk", "apkm")
        Text("${f.name} · ${"%.1f".format(f.length() / 1_048_576.0)} MB", style = MaterialTheme.typography.titleMedium)
        SelectionContainer { Text(h, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = Muted) }
        Button(enabled = !busy, onClick = {
            busy = true
            scope.launch { results = Online.checkFile(h, apk, store); busy = false }
        }) { Text("Sprawdź online (${Online.sourceCount(store, apk)})") }
        results?.let { list ->
            val (title, color) = when (FileReputation.combine(list)) {
                FileVerdict.DANGEROUS -> "Groźny plik — nie otwieraj, usuń go" to Danger
                FileVerdict.SUSPICIOUS -> "Podejrzany plik" to Warn
                FileVerdict.KNOWN_GOOD -> "Znany, powszechny plik" to Safe
                FileVerdict.CLEAN -> "Nic nie wykryto" to Safe
                FileVerdict.UNKNOWN -> "Nikt nie zna tego pliku — to nie znaczy, że jest bezpieczny" to Muted
            }
            VerdictCard(title, color, emptyList()) { list.forEach { SourceLine(it) } }
        }
    }
}

@Composable
private fun SourceLine(r: SourceResult) {
    val color = when (r.level) {
        SourceLevel.MALICIOUS -> Danger
        SourceLevel.SUSPICIOUS -> Warn
        SourceLevel.CLEAN, SourceLevel.KNOWN_GOOD -> Safe
        else -> Muted
    }
    val name = when (r.source) {
        FileSource.VIRUSTOTAL -> "VirusTotal"; FileSource.OPENTIP -> "Kaspersky"; FileSource.KOODOUS -> "Koodous"
        FileSource.CIRCL -> "CIRCL"; FileSource.LOCAL -> "Baza lokalna"
    }
    val level = when {
        r.source == FileSource.VIRUSTOTAL && r.engines > 0 -> "${r.detections} / ${r.engines} silników"
        r.level == SourceLevel.MALICIOUS -> "złośliwy"
        r.level == SourceLevel.SUSPICIOUS -> "podejrzany"
        r.level == SourceLevel.CLEAN -> "nic nie wykrył"
        r.level == SourceLevel.KNOWN_GOOD -> "znany, powszechny plik"
        r.level == SourceLevel.UNKNOWN -> "nie zna pliku"
        else -> "błąd"
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(name, fontFamily = FontFamily.Monospace, color = Muted, modifier = Modifier.width(110.dp))
        Text(listOfNotNull(level, r.detail).joinToString(" · "), color = color, modifier = Modifier.weight(1f))
        r.reportUrl?.let { url -> TextButton(onClick = { openUrl(url) }) { Text("Raport") } }
    }
}

// ---------------------------------------------------------------- Reguły i klucze
@Composable
private fun RulesTab(store: Store) {
    var refresh by remember { mutableIntStateOf(0) }
    var domain by remember { mutableStateOf("") }
    var keyword by remember { mutableStateOf("") }
    Title("Reguły i klucze", "Te same reguły co w telefonie — przenosisz je kopią zapasową.")
    key(refresh) {
        Text("Twoje reguły domen", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(domain, { domain = it }, label = { Text("Domena albo adres") }, singleLine = true, modifier = Modifier.weight(1f))
            listOf(true to "Ufaj", false to "Blokuj").forEach { (trusted, label) ->
                OutlinedButton(onClick = {
                    Domains.normalizeUserDomain(domain)?.let { store.setDomain(it, trusted); domain = ""; refresh++ }
                }) { Text(label) }
            }
        }
        Chips(store.domains(true).map { "✓ $it" to it } + store.domains(false).map { "✕ $it" to it }) { store.removeDomain(it); refresh++ }

        Text("Słowa kluczowe w wiadomościach", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(keyword, { keyword = it }, label = { Text("Słowo albo fraza") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { store.addMessageRule("KEYWORD", keyword); keyword = ""; refresh++ }) { Text("Dodaj") }
        }
        Chips(store.messageRules("KEYWORD").map { it to it }) { store.removeMessageRule("KEYWORD", it); refresh++ }

        Text("Klucze API", style = MaterialTheme.typography.titleMedium)
        Text("Zapisane w profilu Windows (%APPDATA%\\Tarcza). Do kopii trafiają tylko przy zapisie z hasłem.", color = Muted, style = MaterialTheme.typography.bodySmall)
        listOf("virustotal" to "VirusTotal", "kaspersky_opentip" to "Kaspersky OpenTIP", "koodous" to "Koodous (opcjonalnie)").forEach { (id, label) ->
            var value by remember(id) { mutableStateOf(store.apiKey(id).orEmpty()) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value, { value = it }, label = { Text(label) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { store.setApiKey(id, value); refresh++ }) { Text(if (store.apiKey(id) == value.trim() && value.isNotBlank()) "Zapisany" else "Zapisz") }
            }
        }
    }
}

@Composable
private fun key(k: Int, content: @Composable () -> Unit) = androidx.compose.runtime.key(k) { content() }

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Chips(items: List<Pair<String, String>>, onRemove: (String) -> Unit) {
    if (items.isEmpty()) {
        Text("Brak", color = Muted)
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { (label, value) ->
            InputChip(selected = false, onClick = { onRemove(value) }, label = { Text(label) }, trailingIcon = { Icon(Icons.Rounded.Close, "Usuń") })
        }
    }
}

// ---------------------------------------------------------------- Kopia zapasowa
@Composable
private fun BackupTab(store: Store, onImported: () -> Unit = {}) {
    var message by remember { mutableStateOf<String?>(null) }
    var askPassword by remember { mutableStateOf<String?>(null) }
    var exportDialog by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    Title("Kopia zapasowa", "Ten sam format co w telefonie (Ochrona → Kopia zapasowa) — także szyfrowana hasłem.")
    key(refresh) {
        val s = store.summary()
        VerdictCard(
            if (store.fromPhone) "Dane z kopii telefonu" else "Dane tylko z tego komputera", Accent,
            listOf(
                "Reguły połączeń: ${s.callRules}", "Reguły wiadomości: ${s.messageRules}",
                "Ustawienia telefonu: ${s.settings}", "Klucze API: ${s.apiKeys}",
            ),
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            pickFile("Wczytaj kopię Tarczy", save = false)?.let { f ->
                val text = f.readText()
                if (Crypto.isEncrypted(text)) askPassword = text else runImport(store, text, null) { message = it; refresh++; onImported() }
            }
        }) { Text("Wczytaj kopię z telefonu…") }
        OutlinedButton(onClick = { exportDialog = true }) { Text("Zapisz kopię dla telefonu…") }
    }
    if (!store.fromPhone) {
        Text(
            "Nie wczytano kopii z telefonu: zapisana kopia nie zawiera ustawień, więc przywrócenie w telefonie ich nie zmieni — dopisze tylko reguły wiadomości i klucze.",
            color = Muted, style = MaterialTheme.typography.bodySmall,
        )
    }
    message?.let { Text(it, color = Accent) }

    askPassword?.let { text ->
        PasswordDialog("Kopia zaszyfrowana", "Podaj hasło ustawione przy zapisie kopii.", confirm = "Wczytaj", onDismiss = { askPassword = null }) { pwd ->
            askPassword = null
            runImport(store, text, pwd) { message = it; refresh++; onImported() }
        }
    }
    if (exportDialog) {
        PasswordDialog(
            "Zapisz kopię", "Z hasłem (min. 8 znaków) kopia jest szyfrowana i zawiera klucze API. Bez hasła — jawny plik bez kluczy.",
            confirm = "Zapisz", allowEmpty = true, onDismiss = { exportDialog = false },
        ) { pwd ->
            exportDialog = false
            val out = runCatching { store.exportBackup(pwd, appVersion) }.getOrElse { message = it.message; return@PasswordDialog }
            pickFile("Zapisz kopię Tarczy", save = true, suggested = "tarcza-kopia-windows.json")?.let { f ->
                f.writeText(out)
                message = "Zapisano: ${f.absolutePath}. W telefonie: Ochrona → Kopia zapasowa → Przywróć."
            }
            pwd?.fill(' ')
        }
    }
}

private fun runImport(store: Store, text: String, pwd: CharArray?, done: (String) -> Unit) {
    val r = runCatching { store.importBackup(text, pwd) }
    pwd?.fill(' ')
    done(r.fold({ "Wczytano: ${it.messageRules} reguł wiadomości, ${it.callRules} reguł połączeń, ${it.apiKeys} kluczy API." }, { it.message ?: "Nie udało się wczytać kopii" }))
}

@Composable
private fun PasswordDialog(title: String, text: String, confirm: String, allowEmpty: Boolean = false, onDismiss: () -> Unit, onConfirm: (CharArray?) -> Unit) {
    var pwd by remember { mutableStateOf("") }
    val ok = (allowEmpty && pwd.isEmpty()) || pwd.length >= 8 || (!allowEmpty && pwd.isNotEmpty())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text)
                OutlinedTextField(pwd, { pwd = it }, label = { Text("Hasło") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onConfirm(pwd.takeIf { it.isNotEmpty() }?.toCharArray()) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

private fun pickFile(title: String, save: Boolean, suggested: String? = null): File? {
    val d = FileDialog(null as Frame?, title, if (save) FileDialog.SAVE else FileDialog.LOAD)
    suggested?.let { d.file = it }
    d.isVisible = true
    return d.file?.let { File(d.directory, it) }
}

