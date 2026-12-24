package io.github.jack4b.shield.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.engine.link.FindingCode
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.link.LinkReport
import io.github.jack4b.shield.engine.link.Severity
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import io.github.jack4b.shield.engine.message.MessageReport
import io.github.jack4b.shield.engine.message.MessageSignal
import io.github.jack4b.shield.engine.scan.FileReputation
import io.github.jack4b.shield.engine.scan.FileSource
import io.github.jack4b.shield.engine.scan.FileVerdict
import io.github.jack4b.shield.engine.scan.SourceLevel
import io.github.jack4b.shield.engine.scan.SourceResult
import java.awt.Desktop
import java.io.File
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun openUrl(url: String) = runCatching { Desktop.getDesktop().browse(URI(url)) }

private fun verdictStatus(v: Verdict) = when (v) {
    Verdict.DANGEROUS -> Status.DANGER
    Verdict.SUSPICIOUS -> Status.WARN
    Verdict.SAFE -> Status.ON
    Verdict.UNKNOWN -> Status.OFF
}

private fun fill(template: String, detail: String?) =
    if ("%s" in template) template.replace("%s", detail.orEmpty()) else template

@Composable
fun CheckScreen(m: AppModel) {
    var tab by remember { mutableIntStateOf(0) }
    var linkSeed by remember { mutableStateOf("") }
    var phoneSeed by remember { mutableStateOf("") }
    var messageSeed by remember { mutableStateOf("") }
    var fileSeed by remember { mutableStateOf<File?>(null) }
    // Wejście z pola na Starcie.
    LaunchedEffect(m.check) {
        when (val c = m.check) {
            is CheckRequest.Link -> { tab = 0; linkSeed = c.text }
            is CheckRequest.Phone -> { tab = 1; phoneSeed = c.text }
            is CheckRequest.Message -> { tab = 2; messageSeed = c.text }
            is CheckRequest.Image -> { tab = 3 }
            is CheckRequest.FileCheck -> { tab = 4; fileSeed = c.file }
            is CheckRequest.Password -> { tab = 5 }
            null -> {}
        }
        m.check = null
    }
    ScreenHeader("Sprawdź", "offline · ten sam silnik co w telefonie + polskie bazy spamu, HIBP, IBAN i EXIF")
    TechTabs(listOf("Link", "Numer", "Wiadomość", "Zrzut", "Plik", "Hasło / IBAN", "EXIF"), tab) { tab = it }
    when (tab) {
        0 -> LinkCheck(m, linkSeed)
        1 -> PhoneCheck(m, phoneSeed)
        2 -> MessageCheck(m, messageSeed)
        3 -> ShotCheck(m)
        4 -> FileCheck(m, fileSeed)
        5 -> PasswordCheck()
        else -> ExifStripCheck(m)
    }
}

// ================================================================ Link

@Composable
private fun LinkCheck(m: AppModel, seed: String) {
    var input by remember(seed) { mutableStateOf(seed) }
    var report by remember { mutableStateOf<LinkReport?>(null) }
    var online by remember { mutableStateOf<SourceResult?>(null) }
    var onlineBusy by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var expanding by remember { mutableStateOf(false) }
    var notLink by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun analyze() {
        val t = input.trim()
        if (t.isEmpty()) return
        val r = m.linkAnalyzer().let { a -> a.analyze(t) ?: a.analyzeText(t).firstOrNull() }
        report = r
        notLink = r == null
        online = null
    }
    LaunchedEffect(seed) { if (seed.isNotBlank()) analyze() }

    TechField(input, { input = it }, "Wklej link albo tekst z linkiem", leading = Icons.Rounded.Search, mono = true, onSubmit = ::analyze) {
        if (input.isNotEmpty()) IconTile(Icons.Rounded.Close, "Wyczyść") { input = ""; report = null; notLink = false }
        IconTile(Icons.Rounded.ContentPaste, "Wklej ze schowka") { Clipboard.text()?.let { input = it.trim(); analyze() } }
        TechButton("Sprawdź", filled = true, enabled = input.isNotBlank()) { analyze() }
    }
    if (notLink) Tile { Text("To nie wygląda na link. Wiadomość z linkami sprawdź w zakładce „Wiadomość”.", color = C.textVariant) }
    val r = report ?: return
    val st = verdictStatus(r.verdict)
    val rule = r.findings.any { it.code == FindingCode.ALLOWLISTED || it.code == FindingCode.BLOCKLISTED && it.detail == "Twoja reguła" }

    // adres: host w kolorze werdyktu
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF07090C)).border(1.dp, C.line, RoundedCornerShape(14.dp)).padding(16.dp)) {
        SelectionContainer {
            val url = r.originalUrl
            val host = listOf(r.url.unicodeHost, r.url.hostKey, r.url.rawHost).firstOrNull { it.isNotEmpty() && url.contains(it) } ?: ""
            val i = if (host.isEmpty()) -1 else url.indexOf(host)
            Text(
                buildAnnotatedString {
                    if (i < 0) append(url) else {
                        withStyle(SpanStyle(color = C.muted)) { append(url.substring(0, i)) }
                        withStyle(SpanStyle(color = st.color, fontWeight = FontWeight.SemiBold)) { append(host) }
                        withStyle(SpanStyle(color = C.muted)) { append(url.substring(i + host.length)) }
                    }
                },
                style = T.mono,
            )
        }
    }

    // werdykt + punkty + pasek 10 segmentów
    Tile(border = st.color.copy(alpha = 0.5f), tint = st.color) {
        Row {
            TechLabel("${st.glyph} werdykt", Modifier.weight(1f), color = st.color)
            TechLabel("ryzyko")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (r.verdict) {
                    Verdict.DANGEROUS -> "Niebezpieczny link"; Verdict.SUSPICIOUS -> "Podejrzany link"
                    Verdict.SAFE -> "Nic groźnego nie wykryto"; Verdict.UNKNOWN -> "Nie można ocenić"
                },
                style = MaterialTheme.typography.headlineMedium, color = st.color, modifier = Modifier.weight(1f),
            )
            Text(r.score.toString(), style = T.big.copy(color = st.color))
            Text(" pkt", style = T.value, color = C.muted)
        }
        SegmentBar(10, { i ->
            when {
                r.verdict == Verdict.SAFE -> if (i == 0) C.safe else C.line
                i >= r.score -> C.line
                i < 5 -> C.warn
                else -> C.danger
            }
        })
        Text(
            r.primaryFinding?.let { Texts.finding[it.code.name] } ?: if (r.verdict == Verdict.SAFE) "Adres nie pasuje do znanych wzorców oszustw ani baz zagrożeń." else "",
            color = C.text,
        )
    }

    val signals = r.findings.sortedByDescending { it.severity }
    if (signals.isNotEmpty()) {
        SectionHeader("sygnały · ${signals.size}")
        signals.forEach { f ->
            Tile(padding = 14) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    val (label, c, bg) = when (f.severity) {
                        Severity.CRITICAL -> Triple("kryt", C.danger, C.dangerContainer)
                        Severity.HIGH -> Triple("wys", C.danger, C.dangerContainer)
                        Severity.MEDIUM -> Triple("śr", C.warn, C.warnContainer)
                        Severity.LOW -> Triple("nis", C.textVariant, C.unknownContainer)
                        Severity.INFO -> Triple("info", C.accent, C.accentContainer)
                    }
                    Box(Modifier.width(56.dp)) { Badge(label, c, bg) }
                    Column(Modifier.weight(1f)) {
                        Text(Texts.finding[f.code.name] ?: f.code.name, style = MaterialTheme.typography.titleSmall)
                        Texts.findingText[f.code.name]?.let { Text(fill(it, f.detail), color = C.textVariant, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        }
    }

    // szczegóły techniczne
    Tile(onClick = { details = !details }, padding = 16) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TechLabel("szczegóły techniczne", Modifier.weight(1f))
            Icon(if (details) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = C.muted)
        }
        if (details) {
            Detail("host", r.url.unicodeHost)
            if (r.url.hostKey != r.url.unicodeHost) Detail("ascii", r.url.hostKey)
            Detail("domena", r.registrableDomain)
            Detail("protokół", r.url.scheme, if (r.url.scheme == "http") C.warn else C.text)
            if (r.via.isNotEmpty()) Detail("przez", r.via.joinToString(" → "))
            if (r.removedParams.isNotEmpty()) Detail("trackery", r.removedParams.joinToString(", "))
            Detail("czysty adres", r.cleanedUrl)
        }
    }

    // akcje
    val vt = m.store.apiKey("virustotal") != null
    val trusted = m.store.domains(true).contains(r.registrableDomain)
    val blocked = m.store.domains(false).contains(r.registrableDomain)
    TileRow {
        if (vt) ActionTile(Icons.Rounded.Cloud, if (onlineBusy) "Sprawdzam…" else "Online (1)", Modifier.weight(1f).fillMaxHeight(), enabled = !onlineBusy) {
            onlineBusy = true
            scope.launch { online = Online.checkUrl(r.cleanedUrl, m.store); onlineBusy = false }
        } else ActionTile(Icons.Rounded.Key, "Dodaj klucz", Modifier.weight(1f).fillMaxHeight(), subtitle = "virustotal") { m.openPage(Page.SERVICES) }
        when {
            trusted || blocked -> ActionTile(Icons.Rounded.Close, "Usuń regułę", Modifier.weight(1f).fillMaxHeight(), subtitle = r.registrableDomain) {
                m.store.removeDomain(r.registrableDomain); m.changed("Usunięto regułę: ${r.registrableDomain}"); analyze()
            }
            r.verdict == Verdict.SAFE -> ActionTile(Icons.Rounded.VerifiedUser, "Ufaj domenie", Modifier.weight(1f).fillMaxHeight(), subtitle = r.registrableDomain) {
                m.store.setDomain(r.registrableDomain, true); m.changed("Zaufana: ${r.registrableDomain}"); analyze()
            }
            else -> ActionTile(Icons.Rounded.Block, "Blokuj domenę", Modifier.weight(1f).fillMaxHeight(), tint = C.danger, subtitle = r.registrableDomain) {
                m.store.setDomain(r.registrableDomain, false)
                // Na komputerze reguła działa od razu także w blokerze DNS.
                m.blocker.setUserRule(r.registrableDomain, block = true)
                m.changed("Zablokowano: ${r.registrableDomain}"); analyze()
            }
        }
        ActionTile(Icons.Rounded.ContentCopy, "Kopiuj", Modifier.weight(1f).fillMaxHeight(), subtitle = if (r.removedParams.isNotEmpty()) "bez trackerów" else null) {
            Clipboard.copy(r.cleanedUrl); m.message = "Skopiowano adres${if (r.removedParams.isNotEmpty()) " bez trackerów" else ""}"
        }
        ActionTile(Icons.Rounded.OpenInNew, if (r.verdict == Verdict.DANGEROUS) "Otwórz mimo to" else "Otwórz", Modifier.weight(1f).fillMaxHeight(), tint = if (r.verdict == Verdict.DANGEROUS) C.danger else C.accent) {
            openUrl(r.cleanedUrl)
        }
    }
    val shortener = LinkAnalyzer.isShortener(r.registrableDomain)
    val risky = r.verdict == Verdict.DANGEROUS || r.verdict == Verdict.SUSPICIOUS
    if (shortener || risky) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (shortener) TechButton(if (expanding) "Rozwijam…" else "Rozwiń skrót", Icons.Rounded.Link, filled = true, enabled = !expanding) {
                expanding = true
                scope.launch {
                    Online.unshorten(r.originalUrl).fold(
                        onSuccess = { input = it; analyze() },
                        onFailure = { m.message = it.message ?: "Nie udało się rozwinąć skrótu" },
                    )
                    expanding = false
                }
            }
            if (risky) {
                TechButton("Zgłoś stronę", Icons.Rounded.Campaign) { ScamGuide.reportSite(m, r.cleanedUrl) }
                TechButton("Coś tu już wpisano?") { m.scamCase = null; m.openPage(Page.SCAM) }
            }
        }
        if (shortener) Text("Tarcza zapyta tylko serwis skracający, dokąd prowadzi link. Nie połączy się ze stroną docelową.", style = MaterialTheme.typography.bodySmall, color = C.muted)
    }
    if (rule) TechLabel("werdykt wynika z twojej reguły domeny")
    if (onlineBusy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent, trackColor = C.line)
    online?.let { SourcesTile(listOf(it), null) }
}

@Composable
private fun Detail(label: String, value: String, color: Color = C.text) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TechLabel(label, Modifier.width(120.dp))
        SelectionContainer { Text(value, style = T.value, color = color) }
    }
}

// ================================================================ Wiadomość

@Composable
private fun MessageCheck(m: AppModel, seed: String) {
    var sender by remember { mutableStateOf("") }
    var text by remember(seed) { mutableStateOf(seed) }
    var result by remember { mutableStateOf<MessageReport?>(null) }
    fun analyze() {
        if (text.isBlank()) return
        result = MessageAnalyzer(m.linkAnalyzer()).analyze(sender.ifBlank { null }, text, m.store.messageRules("KEYWORD"), m.store.messageRules("TRUSTED_SENDER").toSet())
    }
    LaunchedEffect(seed) { if (seed.isNotBlank()) analyze() }
    TechField(sender, { sender = it }, "Nadawca (opcjonalnie) — numer, nazwa albo adres e-mail", mono = true)
    TechField(text, { text = it }, "Treść SMS-a, e-maila albo wiadomości z komunikatora", singleLine = false, minHeight = 120)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TechButton("Sprawdź", Icons.Rounded.Search, filled = true, enabled = text.isNotBlank()) { analyze() }
        TechButton("Wklej ze schowka", Icons.Rounded.ContentPaste) { if (!m.pasteImage()) Clipboard.text()?.let { text = it; analyze() } }
    }
    result?.let { MessageResult(m, it) }
}

/** Werdykt, sygnały i linki — wspólne dla wpisanej wiadomości i zrzutu ekranu. */
@Composable
internal fun MessageResult(m: AppModel, r: MessageReport) {
    val st = verdictStatus(r.verdict)
    Tile(border = st.color.copy(alpha = 0.5f), tint = st.color) {
        Row {
            TechLabel("${st.glyph} werdykt", Modifier.weight(1f), color = st.color)
            TechLabel("punkty")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (r.verdict) {
                    Verdict.DANGEROUS -> "Prawdopodobne oszustwo"; Verdict.SUSPICIOUS -> "Podejrzana wiadomość"
                    Verdict.SAFE -> "Nic groźnego nie wykryto"; Verdict.UNKNOWN -> "Nie można ocenić"
                },
                style = MaterialTheme.typography.headlineMedium, color = st.color, modifier = Modifier.weight(1f),
            )
            Text(r.score.toString(), style = T.big.copy(color = st.color))
            Text(" pkt", style = T.value, color = C.muted)
        }
        SegmentBar(10, { i ->
            when {
                r.verdict == Verdict.SAFE -> if (i == 0) C.safe else C.line
                i >= r.score -> C.line
                i < 3 -> C.warn
                else -> C.danger
            }
        })
        if (r.verdict == Verdict.DANGEROUS) Text("Nie klikaj w linki, nie podawaj kodów BLIK, PIN-ów ani haseł. Bank i kurier nigdy o nie nie proszą.", color = C.text)
        if (r.verdict != Verdict.SAFE && r.verdict != Verdict.UNKNOWN) TechButton("Już kliknięto albo wpisano dane?") { m.scamCase = null; m.openPage(Page.SCAM) }
    }
    if (r.findings.isNotEmpty()) {
        SectionHeader("sygnały · ${r.findings.size}")
        r.findings.sortedByDescending { it.signal.points }.forEach { f ->
            Tile(padding = 14) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    val strong = f.signal in setOf(MessageSignal.DANGEROUS_LINK, MessageSignal.CREDENTIALS_REQUEST, MessageSignal.USER_KEYWORD, MessageSignal.FOREIGN_LINK)
                    Box(Modifier.width(56.dp)) {
                        Badge("+${f.signal.points}", if (strong) C.danger else C.warn, if (strong) C.dangerContainer else C.warnContainer)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(Texts.signal[f.signal.name] ?: f.signal.name, style = MaterialTheme.typography.titleSmall)
                        Texts.signalText[f.signal.name]?.let {
                            val d = if (f.signal == MessageSignal.BRAND_FROM_PHONE_NUMBER) f.detail?.uppercase() ?: "firma" else f.detail
                            Text(fill(it, d), color = C.textVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
    if (r.links.isNotEmpty()) {
        SectionHeader("linki · ${r.links.size}")
        GroupCard(
            rows = r.links.map { l ->
                {
                    val ls = verdictStatus(l.verdict)
                    Row(Modifier.fillMaxWidth().clickable { m.check = CheckRequest.Link(l.originalUrl) }.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Badge(
                            when (l.verdict) { Verdict.DANGEROUS -> "groźny"; Verdict.SUSPICIOUS -> "podejrz."; Verdict.SAFE -> "ok"; else -> "?" },
                            ls.color, ls.container,
                        )
                        Text(l.cleanedUrl, style = T.mono, modifier = Modifier.weight(1f), maxLines = 1)
                        TechLabel("${l.score} pkt")
                    }
                }
            },
        )
    }
}

// ================================================================ Plik

@Composable
private fun FileCheck(m: AppModel, seed: File?) {
    var file by remember(seed) { mutableStateOf(seed) }
    var sha by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<SourceResult>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(file) {
        val f = file ?: return@LaunchedEffect
        sha = null; results = null; busy = true
        sha = withContext(Dispatchers.IO) { runCatching { Online.sha256(f) }.getOrNull() }
        busy = false
    }
    Tile(onClick = { pickFile("Wybierz plik do sprawdzenia", save = false)?.let { file = it } }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.heightIn(min = 64.dp)) {
            Icon(Icons.Rounded.FolderOpen, null, tint = C.accent)
            Column(Modifier.weight(1f)) {
                Text(file?.name ?: "Wybierz plik do sprawdzenia", style = MaterialTheme.typography.titleMedium)
                Text(
                    file?.let { "${mb(it.length())} · ${it.parent}" }
                        ?: "Liczony jest skrót SHA-256 — do serwisów idzie tylko skrót, nigdy sam plik.",
                    color = C.textVariant, style = MaterialTheme.typography.bodySmall,
                )
            }
            TechButton(if (file == null) "Wybierz…" else "Inny plik…") { pickFile("Wybierz plik do sprawdzenia", save = false)?.let { file = it } }
        }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent, trackColor = C.line)
    val f = file ?: return
    val h = sha ?: return
    val apk = f.name.substringAfterLast('.').lowercase() in setOf("apk", "apks", "xapk", "apkm")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TechLabel("sha-256")
        SelectionContainer(Modifier.weight(1f)) { Text(h, style = T.value, color = C.textVariant) }
        IconTile(Icons.Rounded.ContentCopy, "Kopiuj skrót") { Clipboard.copy(h); m.message = "Skopiowano skrót" }
    }
    val n = Online.sourceCount(m.store, apk)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TechButton("Sprawdź online ($n)", Icons.Rounded.Cloud, filled = true, enabled = !busy) {
            busy = true
            scope.launch { results = Online.checkFile(h, apk, m.store); busy = false }
        }
        TechButton("VirusTotal w przeglądarce", Icons.Rounded.OpenInNew) { openUrl("https://www.virustotal.com/gui/file/$h") }
        if (m.store.apiKey("virustotal") == null || m.store.apiKey("kaspersky_opentip") == null) TechButton("Dodaj klucze", Icons.Rounded.Key) { m.openPage(Page.SERVICES) }
    }
    results?.let { SourcesTile(it, FileReputation.combine(it)) }
}

@Composable
private fun SourcesTile(list: List<SourceResult>, verdict: FileVerdict?) {
    val st = when (verdict ?: FileReputation.combine(list)) {
        FileVerdict.DANGEROUS -> Status.DANGER
        FileVerdict.SUSPICIOUS -> Status.WARN
        FileVerdict.KNOWN_GOOD, FileVerdict.CLEAN -> Status.ON
        FileVerdict.UNKNOWN -> Status.OFF
    }
    Tile(border = st.color.copy(alpha = 0.5f), tint = st.color) {
        TechLabel("${st.glyph} wynik online", color = st.color)
        if (verdict != null) Text(
            when (verdict) {
                FileVerdict.DANGEROUS -> "Groźny plik — nie otwieraj, usuń go"
                FileVerdict.SUSPICIOUS -> "Podejrzany plik"
                FileVerdict.KNOWN_GOOD -> "Znany, powszechny plik"
                FileVerdict.CLEAN -> "Nic nie wykryto"
                FileVerdict.UNKNOWN -> "Nikt nie zna tego pliku — to nie znaczy, że jest bezpieczny"
            },
            style = MaterialTheme.typography.titleLarge, color = st.color,
        )
        list.forEach { SourceLine(it) }
    }
}

@Composable
private fun SourceLine(r: SourceResult) {
    val (label, color, bg) = when (r.level) {
        SourceLevel.MALICIOUS -> Triple("złośliwy", C.danger, C.dangerContainer)
        SourceLevel.SUSPICIOUS -> Triple("podejrz.", C.warn, C.warnContainer)
        SourceLevel.CLEAN -> Triple("czysty", C.safe, C.safeContainer)
        SourceLevel.KNOWN_GOOD -> Triple("znany", C.safe, C.safeContainer)
        SourceLevel.UNKNOWN -> Triple("nie zna", C.textVariant, C.unknownContainer)
        else -> Triple("błąd", C.textVariant, C.unknownContainer)
    }
    val name = when (r.source) {
        FileSource.VIRUSTOTAL -> "VirusTotal"; FileSource.OPENTIP -> "Kaspersky"; FileSource.KOODOUS -> "Koodous"
        FileSource.CIRCL -> "CIRCL"; FileSource.LOCAL -> "Baza lokalna"
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(name, style = T.value, color = C.text, modifier = Modifier.width(110.dp))
        Box(Modifier.width(96.dp)) { Badge(label, color, bg) }
        Text(
            listOfNotNull(if (r.source == FileSource.VIRUSTOTAL && r.engines > 0) "${r.detections} / ${r.engines} silników" else null, r.detail).joinToString(" · "),
            color = C.textVariant, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
        )
        r.reportUrl?.let { url -> TechButton("Raport", Icons.Rounded.OpenInNew) { openUrl(url) } }
    }
}
