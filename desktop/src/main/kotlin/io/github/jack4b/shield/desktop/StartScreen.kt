package io.github.jack4b.shield.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter

/** Start — jak ekran Start w telefonie: stan, jedno pole „Sprawdź”, zatrzymane dziś z wykresem, liczniki, akcje, ostatnie. */
@Composable
fun StartScreen(m: AppModel) {
    val s by m.blocker.state.collectAsState()
    @Suppress("UNUSED_VARIABLE") val rev = m.revision
    val modules = m.modules()
    val active = modules.count { it.status == Status.ON }
    val paused = m.protectionOn && m.blocker.paused
    val status = when {
        s.error != null -> Status.DANGER
        !m.protectionOn -> Status.OFF
        paused || active < modules.size -> Status.WARN
        else -> Status.ON
    }

    ScreenHeader("Tarcza", "windows · ${fmtShort(s.domains)} domen w listach") {
        TechButton("Podejrzewam oszustwo", Icons.Rounded.Warning, color = C.danger) { m.scamCase = null; m.openPage(Page.SCAM) }
        TechButton("Coś nie działa?", Icons.Rounded.Build) { m.openProblem(null) }
    }
    m.tunnelBypass?.takeIf { m.protectionOn }?.let { name ->
        Tile(border = C.warn.copy(alpha = 0.5f), tint = C.warn, onClick = { m.openProblem(Problem.VPN) }) {
            TechLabel("▲ vpn omija tarczę", color = C.warn)
            Text("„$name” pyta własny serwer DNS, więc reklamy i groźne strony nie są blokowane. Naprawia to jedna linia w konfiguracji.", color = C.textVariant)
        }
    }
    m.remoteActive?.takeIf { it.name !in m.remoteIgnored() }?.let { r ->
        Tile(border = C.warn.copy(alpha = 0.5f), tint = C.warn, onClick = { m.openPage(Page.REMOTE) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TechLabel("▲ działa ${r.name}", color = C.warn)
                    Text("Ktoś może widzieć ten ekran i klikać za Ciebie. Nie loguj się teraz do banku.", color = C.textVariant)
                }
                TechButton("Zamknij ${r.name}", color = C.danger) { m.endRemote() }
            }
        }
    }

    // ---- stan
    Tile(border = status.color.copy(alpha = 0.45f), tint = status.color) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TechLabel(
                "${status.glyph} " + when (status) {
                    Status.ON -> "ochrona aktywna"; Status.WARN -> if (paused) "wstrzymana" else "ochrona niepełna"
                    Status.DANGER -> "błąd serwera dns"; else -> "ochrona wyłączona"
                },
                Modifier.weight(1f).fillMaxHeight(), color = status.color,
            )
            TechLabel("moduły")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    when (status) {
                        Status.ON -> "Pełna ochrona"; Status.DANGER -> "Serwer DNS nie działa"
                        Status.WARN -> if (paused) "Wstrzymana do ${m.pausedUntilText()}" else "Ochrona niepełna"
                        else -> "Ochrona wyłączona"
                    },
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    when {
                        s.error != null -> s.error!!
                        !m.protectionOn -> "Włącz, a reklamy, trackery i niebezpieczne strony znikną z każdej przeglądarki i aplikacji."
                        paused -> "Filtr przepuszcza wszystko do ${m.pausedUntilText()}."
                        active < modules.size -> "Do włączenia: " + modules.filter { it.status != Status.ON }.joinToString(", ") { it.title }
                        else -> "Wszystkie moduły działają"
                    },
                    color = C.textVariant,
                )
            }
            Text(buildString { append(active); append("/"); append(modules.size) }, style = T.big.copy(color = status.color))
            VGap(20)
            if (m.busy) CircularProgressIndicator(Modifier.size(32.dp), color = C.accent, strokeWidth = 3.dp)
            else TechSwitch(m.protectionOn) { m.setProtection(it) }
        }
        Gap(4)
        SegmentBar(modules.size, { i -> if (modules[i].status == Status.ON) status.color else C.line })
    }

    // ---- jedno pole „Sprawdź”
    var input by remember { mutableStateOf("") }
    fun submit() {
        val t = input.trim()
        if (t.isEmpty()) return
        m.check = QuickInput.route(t)
        input = ""
        m.go(Screen.CHECK)
    }
    TechField(input, { input = it }, "Sprawdź link, numer telefonu, wiadomość lub plik", leading = Icons.Rounded.Search, onSubmit = ::submit) {
        IconTile(Icons.Rounded.ContentPaste, "Wklej ze schowka (tekst albo zrzut ekranu)") { if (!m.pasteImage()) Clipboard.text()?.let { input = it } }
        IconTile(Icons.Rounded.FolderOpen, "Sprawdź plik") {
            pickFile("Wybierz plik do sprawdzenia", save = false)?.let { m.check = CheckRequest.FileCheck(it); m.go(Screen.CHECK) }
        }
    }

    // ---- zatrzymane dziś + 7 dni + oszczędzony transfer
    val week = remember(s.todayBlocked / 50, m.revision) { m.blocker.history(7) }
    val prev = week.dropLast(1).map { it.blocked }.filter { it > 0 }
    val avg = if (prev.isNotEmpty()) prev.average() else 0.0
    val savedBytes = remember(s.todayBlocked, m.revision) {
        io.github.jack4b.shield.engine.dns.DataSaved.estimateBytesForDomains(m.blocker.topTodaySnapshot(), s.todayBlocked)
    }
    val savedTime = io.github.jack4b.shield.engine.dns.DataSaved.formatDuration(
        io.github.jack4b.shield.engine.dns.DataSaved.estimateTimeSavedMs(s.todayBlocked),
        polish = true,
    )
    Tile(onClick = { m.networkTab = 0; m.go(Screen.NETWORK) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TechLabel("zatrzymane · dziś")
                    if (s.todayBlocked > 0) {
                        Badge(
                            "zaoszczędzono ${io.github.jack4b.shield.engine.dns.DataSaved.formatBytes(savedBytes, PL)} · $savedTime",
                            C.accent,
                            C.accentContainer,
                        )
                    }
                }
                Text(fmt(s.todayBlocked), style = T.big)
                Text(
                    when {
                        avg <= 0 -> "${fmt(s.todayQueries)} zapytań dziś"
                        else -> {
                            val d = ((s.todayBlocked - avg) / avg * 100).toInt()
                            "${if (d >= 0) "+" else ""}$d% vs średnia z 7 dni"
                        }
                    },
                    color = C.textVariant,
                )
            }
            AreaChart(week.map { it.blocked }, Modifier.width(320.dp).height(96.dp))
        }
    }

    // ---- 4 liczniki
    val ads = (s.todayBlocked - s.todayThreats - s.todayRules).coerceAtLeast(0)
    TileRow {
        CounterTile("reklamy", fmt(ads), "reklamy i trackery dziś", C.accent, Modifier.weight(1f).fillMaxHeight()) { m.eventsFilter = 1; m.go(Screen.EVENTS) }
        CounterTile("zagrożenia", fmt(s.todayThreats), "groźne strony dziś", if (s.todayThreats > 0) C.danger else C.safe, Modifier.weight(1f).fillMaxHeight()) { m.eventsFilter = 2; m.go(Screen.EVENTS) }
        CounterTile("twoje reguły", fmt(s.todayRules), "zablokowane regułą", C.warn, Modifier.weight(1f).fillMaxHeight()) { m.networkTab = 3; m.go(Screen.NETWORK) }
        CounterTile(
            "zapytania", fmt(s.todayQueries),
            if (s.todayQueries > 0) "${s.todayBlocked * 100 / s.todayQueries}% zablokowane" else "dziś", null, Modifier.weight(1f).fillMaxHeight(),
        ) { m.eventsFilter = 0; m.go(Screen.EVENTS) }
    }

    // ---- szybkie akcje
    SectionHeader("szybkie akcje")
    TileRow {
        when {
            !m.protectionOn -> ActionTile(Icons.Rounded.PowerSettingsNew, "Włącz ochronę", Modifier.weight(1f).fillMaxHeight(), enabled = !m.busy) { m.setProtection(true) }
            paused -> ActionTile(Icons.Rounded.PlayArrow, "Wznów", Modifier.weight(1f).fillMaxHeight()) { m.pause(0) }
            else -> ActionTile(Icons.Rounded.Pause, "Wstrzymaj 1 godz.", Modifier.weight(1f).fillMaxHeight()) { m.pause(60) }
        }
        ActionTile(Icons.Rounded.FilterList, "Listy filtrów", Modifier.weight(1f).fillMaxHeight(), subtitle = "${m.blocker.enabledLists().size} włączonych") { m.networkTab = 2; m.go(Screen.NETWORK) }
        ActionTile(Icons.Rounded.Image, "Sprawdź zrzut", Modifier.weight(1f).fillMaxHeight(), subtitle = "Win + Shift + S") {
            if (!m.pasteImage()) { m.check = CheckRequest.Image; m.go(Screen.CHECK) }
        }
        ActionTile(Icons.Rounded.Block, "Zablokuj domenę", Modifier.weight(1f).fillMaxHeight(), tint = C.danger) { m.networkTab = 3; m.go(Screen.NETWORK) }
    }

    // ---- ostatnio zatrzymane
    val recent = s.log.filter { it.blocked }.take(5)
    SectionHeader("ostatnio zatrzymane", if (recent.isNotEmpty()) "Wszystko" else null) { m.eventsFilter = 1; m.go(Screen.EVENTS) }
    if (recent.isEmpty()) {
        Tile { Text(if (m.protectionOn) "Jeszcze nic dziś — zablokowane domeny pojawią się tutaj." else "Włącz ochronę, a zablokowane reklamy i zagrożenia pojawią się tutaj.", color = C.textVariant) }
    } else {
        GroupCard(rows = recent.map { e -> { EventRow(m, e, compact = true) } })
    }
}

/** Mały kwadratowy przycisk z ikoną (w polu „Sprawdź”); opis jako podpowiedź po najechaniu. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun IconTile(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, tint: androidx.compose.ui.graphics.Color = C.text, onClick: () -> Unit) {
    androidx.compose.foundation.TooltipArea(
        tooltip = {
            Box(Modifier.clip(RoundedCornerShape(6.dp)).background(C.tileHigh).padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(description, style = MaterialTheme.typography.bodySmall)
            }
        },
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(C.tileHigh).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, description, tint = tint, modifier = Modifier.size(20.dp)) }
    }
}

/** Wiersz zdarzenia: kropka, domena, rodzaj, godzina, akcje. */
@Composable
fun EventRow(m: AppModel, e: LogEntry, compact: Boolean = false, repeat: Int = 1) {
    val (label, color) = kindLabel(e.kind)
    Row(
        Modifier.fillMaxWidth().clickable { if (e.blocked) m.explainHost = e.host }.padding(horizontal = 18.dp, vertical = if (compact) 12.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Text(e.host, style = T.mono, maxLines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = T.label, color = color)
                if (e.blocked && e.reason.isNotEmpty() && !compact) Text(e.reason.take(80), style = MaterialTheme.typography.bodySmall, color = C.muted, maxLines = 1)
            }
        }
        if (repeat > 1) Badge("×$repeat", C.textVariant, C.unknownContainer)
        Text(e.time.format(DateTimeFormatter.ofPattern("HH:mm:ss")), style = T.value, color = C.muted)
        if (!compact) {
            if (e.kind == BlockKind.WEB) {
                // Element strony (adres z reguły listy) — wyłączyć można całą stronę w Ochrona → Filtrowanie stron.
            } else if (e.kind == BlockKind.RULE) {
                // Reguła mogła dotyczyć domeny nadrzędnej — nazwa jest w nawiasie powodu.
                val rule = Regex("\\(([^)]+)\\)").find(e.reason)?.groupValues?.get(1) ?: e.host
                TechButton("Usuń regułę") { m.blocker.setUserRule(rule, null); m.changed("Usunięto regułę: $rule") }
            } else if (e.blocked) {
                TechButton("Dlaczego?") { m.explainHost = e.host }
                TechButton("Zezwól") { m.allow(e.host) }
            } else {
                TechButton("Zablokuj", color = C.danger) { m.block(e.host) }
            }
        }
    }
}

fun kindLabel(k: BlockKind) = when (k) {
    BlockKind.AD -> "reklama / tracker" to C.accent
    BlockKind.THREAT -> "zagrożenie" to C.danger
    BlockKind.RULE -> "twoja reguła" to C.warn
    BlockKind.WEB -> "reklama na stronie" to C.accent
    BlockKind.NONE -> "dozwolone" to C.muted
}

fun fmtShort(n: Int): String = when {
    n >= 1_000_000 -> String.format(PL, "%.1f mln", n / 1_000_000.0)
    n >= 1_000 -> "${n / 1000} tys."
    else -> n.toString()
}

val PL: java.util.Locale = java.util.Locale.forLanguageTag("pl-PL")

fun mb(bytes: Long): String = String.format(PL, "%.1f MB", bytes / 1_048_576.0)

/** Pole „Sprawdź” → link / numer telefonu / wiadomość / plik (jak `QuickInput` w telefonie). */
object QuickInput {
    private val PHONE_LIKE = Regex("""^[+\d][\d\s\-().]{6,22}$""")

    fun route(text: String): CheckRequest {
        val trimmed = text.trim()
        val single = !trimmed.contains(Regex("\\s"))
        val f = java.io.File(trimmed.trim('"'))
        val digits = trimmed.count(Char::isDigit)
        return when {
            trimmed.length < 400 && f.isFile -> CheckRequest.FileCheck(f)
            PHONE_LIKE.matches(trimmed) && digits in 7..15 && !trimmed.contains('.') -> CheckRequest.Phone(trimmed)
            single && (trimmed.contains('.') || trimmed.contains("://")) -> CheckRequest.Link(trimmed)
            else -> CheckRequest.Message(trimmed)
        }
    }
}

/** Schowek systemowy (tekst). */
object Clipboard {
    fun text(): String? = runCatching {
        java.awt.Toolkit.getDefaultToolkit().systemClipboard.getData(java.awt.datatransfer.DataFlavor.stringFlavor) as? String
    }.getOrNull()

    /** Obraz ze schowka (zrzut albo plik graficzny skopiowany w Eksploratorze). Gdy jest też tekst, np. z Worda, liczy się tekst. */
    fun image(): java.awt.image.BufferedImage? = runCatching {
        val c = java.awt.Toolkit.getDefaultToolkit().systemClipboard
        val flavors = java.awt.datatransfer.DataFlavor.stringFlavor to java.awt.datatransfer.DataFlavor.imageFlavor
        if (c.isDataFlavorAvailable(java.awt.datatransfer.DataFlavor.javaFileListFlavor)) {
            val file = (c.getData(java.awt.datatransfer.DataFlavor.javaFileListFlavor) as? List<*>)?.singleOrNull() as? java.io.File
            return@runCatching file?.takeIf(Shot::isImage)?.let(Shot::load)
        }
        if (c.isDataFlavorAvailable(flavors.first) || !c.isDataFlavorAvailable(flavors.second)) return@runCatching null
        val img = c.getData(flavors.second) as? java.awt.Image ?: return@runCatching null
        img as? java.awt.image.BufferedImage ?: java.awt.image.BufferedImage(img.getWidth(null), img.getHeight(null), java.awt.image.BufferedImage.TYPE_INT_RGB)
            .also { b -> b.createGraphics().run { drawImage(img, 0, 0, null); dispose() } }
    }.getOrNull()

    fun copy(text: String) = runCatching {
        java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text), null)
    }
}
