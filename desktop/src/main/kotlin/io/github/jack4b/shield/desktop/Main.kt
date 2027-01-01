package io.github.jack4b.shield.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tarcza na Windowsa: bloker reklam i zagrożeń dla całego systemu (lokalny serwer DNS) + sprawdzanie linków, wiadomości
 * i plików tym samym silnikiem co telefon. Wygląd techniczny jak w aplikacji (paleta grafit + morski, Space Grotesk,
 * JetBrains Mono, kafelki z obramowaniem), ekrany jak dolny pasek telefonu: Start, Zdarzenia, Sieć, Sprawdź, Ochrona.
 */
fun main(args: Array<String>) = application {
    val scope = rememberCoroutineScope()
    val model = remember { Store().let { store -> AppModel(store, Blocker(store, uiThrottleMs = 350L), scope) } }
    var visible by remember { mutableStateOf("--minimized" !in args) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            model.autostart = WinDns.autostartEnabled()
            // Źródło prawdy to Windows: gdy DNS nadal wskazuje na Tarczę, serwer musi wstać — inaczej internet by nie działał.
            if (WinDns.systemUsesTarcza()) {
                model.blocker.start()
                model.protectionOn = true
            }
            // Filtrowanie stron: serwer wstaje z Tarczą; PAC wskazuje faktyczny port (mógł się zmienić).
            if (model.web.enabled()) {
                model.web.rebuild()
                if (model.web.start() && !WinWeb.pacConfigured(model.web.pacUrl)) WinWeb.setPac(model.web.pacUrl)
            } else {
                WinWeb.clearPac()
            }
            model.blocker.refresh(all = false)
            model.changed()
        }
    }

    // Nowe Wi-Fi, kabel albo VPN: świeże połączenie z serwerem DNS i ostrzeżenie, gdy tunel omija Tarczę.
    LaunchedEffect(model.protectionOn) {
        var prev: NetWatch.Snapshot? = null
        var checkedAt = 0L
        while (WinDns.isWindows) {
            withContext(Dispatchers.IO) {
                val now = NetWatch.snapshot()
                val t = System.nanoTime() / 1_000_000
                if (NetWatch.needsCheck(prev, now, model.tunnelBypass != null, t - checkedAt)) {
                    model.onNetworkChanged(changed = prev != null && now != prev, tunnelUp = now.tunnel)
                    checkedAt = t
                }
                prev = now
            }
            delay(NetWatch.PERIOD_MS)
        }
    }

    // Zdalny pulpit + strona banku = ostrzeżenie na wierzchu ekranu.
    LaunchedEffect(Unit) {
        while (WinDns.isWindows) {
            withContext(Dispatchers.IO) { runCatching { WinProcesses.list().let { procs -> model.programs.onProcesses(procs); model.remoteTick(procs, WinProcesses::windows) } } }
            delay(RemoteGuard.PERIOD_MS)
        }
    }

    // Programy bez filtra: o które zablokowane domeny pytają. Dziennik jest czytany tylko wtedy, gdy któryś działa.
    LaunchedEffect(Unit) {
        while (WinDns.isWindows) {
            if (model.protectionOn) withContext(Dispatchers.IO) { runCatching { model.programs.tick() } }.onSuccess { if (it > 0) model.changed() }
            delay(Programs.PERIOD_MS)
        }
    }

    fun quit() {
        scope.launch {
            // Wyjście przy włączonej ochronie: najpierw DNS Windows z powrotem, żeby internet działał bez Tarczy.
            withContext(Dispatchers.IO) {
                if (WinDns.systemUsesTarcza()) WinDns.disable()
                // Bez Tarczy przeglądarka i tak łączy się bezpośrednio (PAC „; DIRECT”), ale sprzątamy.
                WinWeb.clearPac()
                model.web.stop()
            }
            model.blocker.stop()
            exitApplication()
        }
    }

    val trayIcon = remember(model.protectionOn, C.palette) { ShieldPainter(if (model.protectionOn) C.accent else C.muted) }
    Tray(
        icon = trayIcon,
        tooltip = if (model.protectionOn) "Tarcza — ochrona aktywna" else "Tarcza — ochrona wyłączona",
        onAction = { visible = true },
        menu = {
            Item("Otwórz Tarczę", onClick = { visible = true })
            Item(if (model.protectionOn) "Wyłącz ochronę" else "Włącz ochronę", onClick = { model.setProtection(!model.protectionOn) })
            if (model.protectionOn) Item(if (model.blocker.paused) "Wznów blokowanie" else "Wstrzymaj na 1 godz.", onClick = { model.pause(if (model.blocker.paused) 0 else 60) })
            Item("Sprawdź zrzut ze schowka", onClick = { visible = true; if (!model.pasteImage()) { model.check = CheckRequest.Image; model.go(Screen.CHECK); model.message = AppModel.NO_IMAGE } })
            Item("Sprawdź aktualizacje", onClick = { visible = true; model.openPage(Page.UPDATES); model.checkUpdates() })
            Separator()
            Item("Zakończ (przywróć DNS)", onClick = { quit() })
        },
    )

    model.remoteWarning?.let { w ->
        RemoteWarningWindow(model, w) { model.remoteWarning = null; model.scamCase = ScamCase.REMOTE; model.openPage(Page.SCAM); visible = true }
    }

    // Zamknięcie okna chowa Tarczę do zasobnika — ochrona działa dalej (jak AdGuard).
    Window(
        onCloseRequest = { visible = false }, visible = visible, title = "Tarcza",
        icon = remember(C.palette) { ShieldPainter(C.accent, C.accentContainer) },
        state = rememberWindowState(size = DpSize(1180.dp, 840.dp)),
        // Ctrl+V z obrazem w schowku działa na każdym ekranie; tekst trafia jak zwykle do pola.
        onPreviewKeyEvent = { e -> e.type == KeyEventType.KeyDown && e.isCtrlPressed && !e.isAltPressed && e.key == Key.V && model.pasteImage() },
    ) {
        window.minimumSize = java.awt.Dimension(900, 640)
        ShieldTheme { AppContent(model) }
    }
}

/** Osobne okno: widać je także wtedy, gdy Tarcza jest schowana przy zegarze. */
@Composable
private fun RemoteWarningWindow(m: AppModel, w: RemoteWarning, onGuide: () -> Unit) {
    Window(
        onCloseRequest = {}, title = "Tarcza: nie loguj się teraz do banku", undecorated = true, resizable = false, alwaysOnTop = true,
        icon = remember(C.palette) { ShieldPainter(C.accent, C.accentContainer) },
        state = rememberWindowState(size = DpSize(600.dp, if (m.remoteEndFailed) 560.dp else 470.dp), position = WindowPosition(Alignment.Center)),
    ) {
        LaunchedEffect(w) { window.toFront() }
        ShieldTheme { RemoteWarningContent(w, m.remoteEndFailed, onEnd = m::endRemote, onGuide = onGuide, onClose = { m.remoteWarning = null }) }
    }
}

@Composable
fun AppContent(m: AppModel) {
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            Sidebar(m)
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val scroll = rememberScrollState()
                LaunchedEffect(m.screen, m.page) { scroll.scrollTo(0) }
                Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
                    Column(
                        Modifier.widthIn(max = 1040.dp).fillMaxWidth().padding(horizontal = 32.dp, vertical = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        when (m.screen) {
                            Screen.START -> StartScreen(m)
                            Screen.EVENTS -> EventsScreen(m)
                            Screen.NETWORK -> NetworkScreen(m)
                            Screen.CHECK -> CheckScreen(m)
                            Screen.PROTECTION -> ProtectionScreen(m)
                        }
                    }
                }
                VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp))
            }
        }
        m.message?.let { msg ->
            LaunchedEffect(msg) { delay(5_000); if (m.message == msg) m.message = null }
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp).widthIn(max = 640.dp)
                    .clip(RoundedCornerShape(12.dp)).background(C.tileHigh).border(1.dp, C.line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(msg, modifier = Modifier.weight(1f, fill = false))
                Text("OK", color = C.accent, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clickable { m.message = null })
            }
        }
        m.explainHost?.let { ExplainDialog(m, it) }
    }
}

/** Pasek boczny — odpowiednik dolnego paska telefonu + mały stan ochrony na dole. */
@Composable
private fun Sidebar(m: AppModel) {
    val s by m.blocker.state.collectAsState()
    Column(
        Modifier.width(232.dp).fillMaxHeight().background(C.tile).border(1.dp, C.line).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 18.dp, top = 4.dp)) {
            Logo(40)
            Column {
                Text("Tarcza", style = MaterialTheme.typography.titleLarge)
                TechLabel("windows · $appVersion")
            }
        }
        Screen.entries.forEach { sc ->
            val sel = m.screen == sc
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (sel) C.accentContainer else C.tile)
                    .clickable(role = Role.Tab) { m.go(sc) }.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(sc.icon, null, tint = if (sel) C.accent else C.textVariant, modifier = Modifier.size(22.dp))
                Text(sc.label, color = if (sel) C.accent else C.text, style = MaterialTheme.typography.titleSmall)
            }
        }
        Spacer(Modifier.weight(1f))
        val st = when {
            s.error != null -> Status.DANGER
            !m.protectionOn -> Status.OFF
            m.blocker.paused || m.tunnelBypass != null -> Status.WARN
            else -> Status.ON
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.bg).border(1.dp, st.color.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                .clickable { m.go(Screen.START) }.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TechLabel("${st.glyph} " + when (st) { Status.ON -> "ochrona aktywna"; Status.WARN -> if (m.blocker.paused) "wstrzymana" else "vpn omija tarczę"; Status.DANGER -> "błąd dns"; else -> "ochrona wyłączona" }, color = st.color)
            Text("${fmt(s.todayBlocked)} zablokowanych dziś", style = T.value, color = C.textVariant)
        }
    }
}
