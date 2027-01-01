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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FilterListOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.engine.dns.DnsLink
import io.github.jack4b.shield.engine.link.Domains

val appVersion: String = Store::class.java.`package`?.implementationVersion ?: System.getProperty("jpackage.app-version") ?: "dev"

@Composable
fun ProtectionScreen(m: AppModel) {
    val page = m.page
    if (page != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(Icons.AutoMirrored.Rounded.ArrowBack, "Wstecz") {
                when {
                    page == Page.TROUBLE && m.problem != null -> m.problem = null
                    page == Page.PROGRAMS && m.pickedProgram != null -> m.pickedProgram = null
                    page == Page.SCAM && m.scamCase != null -> m.scamCase = null
                    else -> m.page = null
                }
            }
            Column {
                TechLabel("ochrona")
                Text(page.title, style = MaterialTheme.typography.headlineMedium)
            }
        }
        when (page) {
            Page.TROUBLE -> TroublePage(m)
            Page.SCAM -> ScamGuidePage(m)
            Page.DIAGNOSTICS -> DiagnosticsPage(m)
            Page.WEB -> WebPage(m)
            Page.REMOTE -> RemoteGuardPage(m)
            Page.PROGRAMS -> ProgramsPage(m)
            Page.SERVICES -> ServicesPage(m)
            Page.LINK_RULES -> LinkRulesPage(m)
            Page.MESSAGE_RULES -> MessageRulesPage(m)
            Page.DNS -> DnsPage(m)
            Page.BACKUP -> BackupPage(m)
            Page.UPDATES -> UpdatesPage(m)
            Page.ABOUT -> AboutPage(m)
        }
        return
    }
    @Suppress("UNUSED_VARIABLE") val rev = m.revision
    ScreenHeader("Ochrona", "moduły · reguły · wygląd · aktualizacje")
    val modules = m.modules()
    val icons = listOf(Icons.Rounded.FilterList, Icons.Rounded.GppMaybe, Icons.Rounded.Lock, Icons.Rounded.Language, Icons.Rounded.VerifiedUser, Icons.Rounded.PowerSettingsNew, Icons.Rounded.ScreenShare)
    modules.chunked(2).forEachIndexed { row, pair ->
        TileRow {
            pair.forEachIndexed { col, mod ->
                val i = row * 2 + col
                ModuleTile(mod, icons[i], Modifier.weight(1f).fillMaxHeight(), onClick = {
                    when (i) { 0 -> m.go(Screen.NETWORK); 1 -> { m.networkTab = 2; m.go(Screen.NETWORK) }; 2, 4 -> m.openPage(Page.DNS); 3 -> m.openPage(Page.WEB); 6 -> m.openPage(Page.REMOTE); else -> {} }
                }) {
                    when (i) {
                        0 -> TechSwitch(m.protectionOn, enabled = !m.busy) { m.setProtection(it) }
                        1 -> {
                            val sec = m.blocker.allLists().filter { it.group == Blocker.SECURITY }
                            val on = sec.any { it.id in m.blocker.enabledLists() }
                            TechSwitch(on) { enable ->
                                sec.filter { it.defaultOn || !enable }.forEach { m.blocker.setList(it.id, enable) }
                                m.io { if (enable) m.blocker.refresh(all = false) else m.blocker.rebuild(); m.changed(if (enable) "Bazy zagrożeń włączone" else "Bazy zagrożeń wyłączone") }
                            }
                        }
                        3 -> TechSwitch(m.web.enabled(), enabled = !m.webBusy) { m.setWeb(it) }
                        5 -> if (WinDns.isWindows) TechSwitch(m.autostart) { WinDns.setAutostart(it); m.autostart = WinDns.autostartEnabled(); m.changed() }
                        6 -> TechSwitch(m.remoteGuardOn) { m.setRemoteGuard(it) }
                        else -> {}
                    }
                }
            }
            if (pair.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f).fillMaxHeight())
        }
    }

    SectionHeader("pomoc")
    GroupCard(
        rows = listOf(
            { SettingsRow(Icons.Rounded.Build, Page.TROUBLE.title, "strona, program albo LocalSend nie działa, wracają reklamy") { m.openProblem(null) } },
            { SettingsRow(Icons.Rounded.Warning, Page.SCAM.title, "co zrobić po kolei: bank, hasła, PESEL, zgłoszenie") { m.scamCase = null; m.openPage(Page.SCAM) } },
            { SettingsRow(Icons.Rounded.MonitorHeart, Page.DIAGNOSTICS.title, "czy zapytania Windows trafiają do Tarczy · audyt bezpieczeństwa") { m.diagnostics = null; m.openPage(Page.DIAGNOSTICS) } },
        ),
    )

    SectionHeader("narzędzia sprawdzania")
    TileRow {
        ActionTile(Icons.Rounded.Link, "Sprawdź link", Modifier.weight(1f).fillMaxHeight(), subtitle = "${m.store.domains(true).size + m.store.domains(false).size} reguł") { m.check = CheckRequest.Link(""); m.go(Screen.CHECK) }
        ActionTile(Icons.Rounded.Phone, "Sprawdź numer", Modifier.weight(1f).fillMaxHeight(), subtitle = "PL bazy + UKE") { m.check = CheckRequest.Phone(""); m.go(Screen.CHECK) }
        ActionTile(Icons.Rounded.Mail, "Wiadomość", Modifier.weight(1f).fillMaxHeight(), subtitle = "${m.store.messageRules("KEYWORD").size} słów") { m.check = CheckRequest.Message(""); m.go(Screen.CHECK) }
        ActionTile(Icons.Rounded.FolderOpen, "Sprawdź plik", Modifier.weight(1f).fillMaxHeight(), subtitle = "${Online.sourceCount(m.store, true)} źródła") {
            pickFile("Wybierz plik do sprawdzenia", save = false)?.let { m.check = CheckRequest.FileCheck(it); m.go(Screen.CHECK) }
        }
        ActionTile(Icons.Rounded.Key, "Hasło / HIBP", Modifier.weight(1f).fillMaxHeight(), subtitle = "k-anonimowość") { m.check = CheckRequest.Password(); m.go(Screen.CHECK) }
    }

    SectionHeader("paleta kolorów")
    Tile {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            DesktopPalette.entries.forEach { pal ->
                val selected = C.palette == pal
                Row(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) pal.accentContainer else C.tileHigh)
                        .border(1.dp, if (selected) pal.accent else C.line, RoundedCornerShape(12.dp))
                        .clickable { m.setPalette(pal) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(16.dp).clip(CircleShape).background(pal.accent))
                    Text(pal.label, style = MaterialTheme.typography.titleSmall, color = if (selected) pal.accent else C.text)
                }
            }
        }
    }

    SectionHeader("ustawienia")
    val keys = listOf("virustotal", "kaspersky_opentip", "koodous", "phoneblock").count { m.store.apiKey(it) != null }
    GroupCard(
        rows = listOf(
            {
                SettingsRow(Icons.Rounded.FilterListOff, Page.PROGRAMS.title, m.programs.list().let { l -> if (l.isEmpty()) "gdy jeden program nie działa z blokerem, na przykład LocalSend" else l.joinToString(", ") { it.name } }) { m.openPage(Page.PROGRAMS) }
            },
            { SettingsRow(Icons.Rounded.Cloud, Page.SERVICES.title, "$keys z 4 kluczy · CIRCL i polskie bazy numerów bez klucza") { m.openPage(Page.SERVICES) } },
            { SettingsRow(Icons.Rounded.Link, Page.LINK_RULES.title, "${m.store.domains(true).size} zaufanych · ${m.store.domains(false).size} zablokowanych") { m.openPage(Page.LINK_RULES) } },
            { SettingsRow(Icons.Rounded.Mail, Page.MESSAGE_RULES.title, "${m.store.messageRules("KEYWORD").size} słów · ${m.store.messageRules("TRUSTED_SENDER").size} zaufanych nadawców") { m.openPage(Page.MESSAGE_RULES) } },
            { SettingsRow(Icons.Rounded.Dns, Page.DNS.title, "${m.blocker.upstream().label} · CNAME ${if (m.blocker.cnameUncloaking()) "WŁ." else "WYŁ."} · Rebinding ${if (m.blocker.dnsRebinding()) "WŁ." else "WYŁ."}") { m.openPage(Page.DNS) } },
            { SettingsRow(Icons.Rounded.Backup, Page.BACKUP.title, if (m.store.fromPhone) "wczytano kopię z telefonu" else "zgodna z telefonem, także szyfrowana") { m.openPage(Page.BACKUP) } },
            { SettingsRow(Icons.Rounded.SystemUpdateAlt, Page.UPDATES.title, "wersja $appVersion · sprawdź wydania GitHub (MSI + SHA-256)") { m.openPage(Page.UPDATES) } },
            { SettingsRow(Icons.Rounded.Info, Page.ABOUT.title, "wersja $appVersion · GPL-3.0") { m.openPage(Page.ABOUT) } },
        ),
    )
}

@Composable
private fun ModuleTile(mod: Module, icon: ImageVector, modifier: Modifier, onClick: () -> Unit, action: @Composable () -> Unit) {
    Tile(modifier, border = if (mod.status == Status.WARN) C.warn.copy(alpha = 0.5f) else C.line, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TechLabel(
                "${mod.status.glyph} " + when (mod.status) { Status.ON -> "wł."; Status.WARN -> "uwaga"; else -> "wył." },
                Modifier.weight(1f), color = mod.status.color,
            )
            action()
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, tint = C.accent, modifier = Modifier.size(22.dp))
            Text(mod.title, style = MaterialTheme.typography.titleLarge)
        }
        Text(mod.line, style = T.value, color = C.textVariant)
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) =
    ListRow(title, subtitle, icon, onClick = onClick) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.muted) }

// ================================================================ podstrony

private data class Service(val id: String?, val name: String, val what: String, val sends: String, val keyUrl: String, val optional: Boolean = false)

private val services = listOf(
    Service("virustotal", "VirusTotal", "Linki i pliki — ponad 70 silników antywirusowych.", "wysyła: adres bez trackerów albo skrót SHA-256 pliku", "https://www.virustotal.com/gui/my-apikey"),
    Service("kaspersky_opentip", "Kaspersky OpenTIP", "Pliki — reputacja skrótu (~2 000 zapytań dziennie).", "wysyła: skrót SHA-256 pliku", "https://opentip.kaspersky.com/"),
    Service("koodous", "Koodous", "Aplikacje Android (APK) — działa też bez klucza.", "wysyła: skrót SHA-256 pliku APK", "https://developer.koodous.com/", optional = true),
    Service("phoneblock", "PhoneBlock (token API)", "Sprawdzanie numerów telefonów w bazie społeczności (opcjonalny klucz — polskie bazy OdebraćTelefon, Nieznany-Numer i Tellows działają bez klucza).", "wysyła: sprawdzany numer po kliknięciu", "https://phoneblock.net/phoneblock/settings", optional = true),
    Service(null, "CIRCL hashlookup", "Znane, powszechne pliki (np. systemowe) — bez klucza.", "wysyła: skrót SHA-256 pliku", "https://hashlookup.circl.lu/"),
)

@Composable
private fun ServicesPage(m: AppModel) {
    @Suppress("UNUSED_VARIABLE") val rev = m.revision
    Text("Zapytania idą tylko po kliknięciu „Sprawdź online”. Klucze są zapisane w profilu Windows (%APPDATA%\\Tarcza) i trafiają do kopii tylko przy zapisie z hasłem.", color = C.textVariant)
    services.forEach { s ->
        val saved = s.id?.let { m.store.apiKey(it) }
        var value by remember(s.id, m.revision) { mutableStateOf(saved.orEmpty()) }
        val st = when { s.id == null || saved != null -> Status.ON; s.optional -> Status.ACCENT; else -> Status.OFF }
        Tile {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    TechLabel("${st.glyph} " + when { s.id == null -> "gotowy · bez klucza"; saved != null -> "gotowy · klucz zapisany"; s.optional -> "działa bez klucza"; else -> "brak klucza" }, color = st.color)
                    Text(s.name, style = MaterialTheme.typography.titleLarge)
                }
                TechButton(if (s.id == null) "Strona" else "Gdzie wziąć klucz", Icons.Rounded.Link) { openUrl(s.keyUrl) }
            }
            Text(s.what, color = C.textVariant)
            TechLabel(s.sends)
            if (s.id != null) {
                TechField(value, { value = it }, "Klucz API", mono = true, password = true) {
                    TechButton(if (saved != null && saved == value.trim()) "Zapisany" else "Zapisz", Icons.Rounded.Check, filled = saved != value.trim() && value.isNotBlank()) {
                        m.store.setApiKey(s.id, value); m.changed(if (value.isBlank()) "Usunięto klucz ${s.name}" else "Zapisano klucz ${s.name}")
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkRulesPage(m: AppModel) {
    @Suppress("UNUSED_VARIABLE") val rev = m.revision
    var domain by remember { mutableStateOf("") }
    val d = Domains.normalizeUserDomain(domain)
    Text("Zaufane domeny są zawsze bezpieczne, zablokowane — zawsze niebezpieczne (z subdomenami). Te same reguły co w telefonie — przenosisz je kopią.", color = C.textVariant)
    TechField(domain, { domain = it }, "Domena albo adres", mono = true, leading = Icons.Rounded.Add) {
        TechButton("Ufaj", Icons.Rounded.Check, enabled = d != null) { m.store.setDomain(d!!, true); domain = ""; m.changed("Zaufana: $d") }
        TechButton("Blokuj", Icons.Rounded.Block, filled = true, color = C.danger, enabled = d != null) { m.store.setDomain(d!!, false); domain = ""; m.changed("Zablokowana: $d") }
    }
    TileRow {
        RuleList("zaufane", m.store.domains(true), C.safe, Modifier.weight(1f)) { m.store.removeDomain(it); m.changed() }
        RuleList("zablokowane", m.store.domains(false), C.danger, Modifier.weight(1f)) { m.store.removeDomain(it); m.changed() }
    }
}

@Composable
private fun MessageRulesPage(m: AppModel) {
    @Suppress("UNUSED_VARIABLE") val rev = m.revision
    var keyword by remember { mutableStateOf("") }
    var sender by remember { mutableStateOf("") }
    Text("Słowo kluczowe w treści = silny sygnał oszustwa. Zaufany nadawca nie jest oceniany.", color = C.textVariant)
    TileRow {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TechField(keyword, { keyword = it }, "Słowo albo fraza", leading = Icons.Rounded.Add, onSubmit = { m.store.addMessageRule("KEYWORD", keyword); keyword = ""; m.changed() }) {
                TechButton("Dodaj", enabled = keyword.isNotBlank()) { m.store.addMessageRule("KEYWORD", keyword); keyword = ""; m.changed() }
            }
            RuleList("słowa kluczowe", m.store.messageRules("KEYWORD").toSet(), C.danger, Modifier.fillMaxWidth()) { m.store.removeMessageRule("KEYWORD", it); m.changed() }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TechField(sender, { sender = it }, "Nadawca (numer albo nazwa)", mono = true, leading = Icons.Rounded.Add, onSubmit = { m.store.addMessageRule("TRUSTED_SENDER", sender); sender = ""; m.changed() }) {
                TechButton("Dodaj", enabled = sender.isNotBlank()) { m.store.addMessageRule("TRUSTED_SENDER", sender); sender = ""; m.changed() }
            }
            RuleList("zaufani nadawcy", m.store.messageRules("TRUSTED_SENDER").toSet(), C.safe, Modifier.fillMaxWidth()) { m.store.removeMessageRule("TRUSTED_SENDER", it); m.changed() }
        }
    }
}

@Composable
private fun DnsPage(m: AppModel) {
    @Suppress("UNUSED_VARIABLE") val rev = m.revision
    var custom by remember { mutableStateOf(m.blocker.customDoh().orEmpty()) }
    val state by m.blocker.state.collectAsState()
    Text("Zapytania, których Tarcza nie blokuje, idą szyfrowanym DNS (DoH) do wybranego serwera — operator ani sieć Wi-Fi nie widzą, o jakie strony pytasz.", color = C.textVariant)
    if (m.protectionOn && state.dnsLink != DnsLink.AS_CONFIGURED) {
        val down = state.dnsLink == DnsLink.ENCRYPTED_DOWN
        Tile(border = C.warn.copy(alpha = 0.5f), tint = C.warn) {
            TechLabel(if (down) "▲ szyfrowany dns nie odpowiada" else "▲ dns chwilowo bez szyfrowania", color = C.warn)
            Text(
                if (down) "Strony mogą się nie otwierać. Tarcza próbuje ponownie co kilka sekund. Możesz wybrać inny serwer albo wyłączyć „Tylko szyfrowany DNS”."
                else "Wybrany serwer nie odpowiada, więc zapytania idą zwykłym DNS. Tarcza wróci do szyfrowania sama, gdy serwer odpowie (sprawdza co 30 s).",
                color = C.textVariant,
            )
        }
    }
    SectionHeader("serwer dns")
    GroupCard(
        rows = Upstream.entries.filter { it != Upstream.CUSTOM }.map<Upstream, @Composable () -> Unit> { u ->
            {
                ListRow(u.label, u.doh, onClick = { m.blocker.setUpstream(u); m.changed("Serwer DNS: ${u.label}") }) {
                    RadioButton(m.blocker.upstream() == u, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = C.accent))
                }
            }
        } + listOf<@Composable () -> Unit>(
            {
                Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Własny adres DoH", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        RadioButton(m.blocker.upstream() == Upstream.CUSTOM, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = C.accent))
                    }
                    TechField(custom, { custom = it }, "https://…/dns-query", mono = true) {
                        TechButton("Użyj", enabled = custom.trim().startsWith("https://")) { m.blocker.setUpstream(Upstream.CUSTOM, custom); m.changed("Serwer DNS: własny") }
                    }
                }
            },
        ),
    )
    SectionHeader("zaawansowana ochrona dns")
    GroupCard(
        rows = listOf(
            {
                ListRow("Tylko szyfrowany DNS", "Gdy serwer nie odpowiada, strony się nie otworzą, zamiast pytać bez szyfrowania. Wyłącz, jeśli nie działa strona logowania do Wi-Fi w hotelu lub pociągu." + if (m.blocker.upstream() == Upstream.CUSTOM) " Przy własnym serwerze zwykłym DNS idzie tylko pytanie o jego adres." else "") {
                    TechSwitch(m.blocker.strictDns()) { m.blocker.setStrictDns(it); m.changed() }
                }
            },
            {
                ListRow("Ochrona przed CNAME cloaking", "Blokuje trackery zamaskowane pod własną subdomeną odwiedzanej strony (np. metrics.strona.pl → CNAME → tracker). Zablokowano dziś: ${m.blocker.cnameHits.get()}.") {
                    TechSwitch(m.blocker.cnameUncloaking()) { m.blocker.setCnameUncloaking(it); m.changed() }
                }
            },
            {
                ListRow("Ochrona przed DNS Rebinding", "Blokuje publiczne domeny rozwiązujące się na prywatne adresy IP (192.168.x.x, 10.x.x.x, 127.x) — chroni domowy router i urządzenia IoT. Zablokowano dziś: ${m.blocker.rebindingHits.get()}.") {
                    TechSwitch(m.blocker.dnsRebinding()) { m.blocker.setDnsRebinding(it); m.changed() }
                }
            },
            {
                ListRow("Blokuj szyfrowany DNS przeglądarek", "Chrome, Edge i Firefox z własnym DoH omijają Tarczę. Zablokowany serwer DoH = przeglądarka wraca do DNS systemu, czyli do Tarczy.") {
                    TechSwitch(m.blocker.blockBrowserDoh()) { m.blocker.setBlockBrowserDoh(it); m.changed() }
                }
            },
            {
                ListRow("Odpowiadaj „domena nie istnieje” (NXDOMAIN)", "Domyślnie 0.0.0.0 — przeglądarka od razu dostaje pustą odpowiedź. NXDOMAIN pomaga, gdy aplikacja ponawia zapytania.") {
                    TechSwitch(m.blocker.nxdomain()) { m.blocker.setNxdomain(it); m.changed() }
                }
            },
        ),
    )
}

@Composable
private fun BackupPage(m: AppModel) {
    var askPassword by remember { mutableStateOf<String?>(null) }
    var exportDialog by remember { mutableStateOf(false) }
    @Suppress("UNUSED_VARIABLE") val rev = m.revision
    val s = m.store.summary()
    Text("Ten sam format co w telefonie (Ochrona → Kopia zapasowa), także szyfrowana hasłem. Reguły linków, słowa kluczowe, listy i domeny blokera przechodzą w obie strony.", color = C.textVariant)
    Tile {
        TechLabel(if (m.store.fromPhone) "● dane z kopii telefonu" else "○ dane tylko z tego komputera", color = if (m.store.fromPhone) C.safe else C.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            listOf("reguły połączeń" to s.callRules, "reguły wiadomości" to s.messageRules, "ustawienia telefonu" to s.settings, "klucze api" to s.apiKeys).forEach { (l, v) ->
                Column {
                    Text(v.toString(), style = T.number)
                    TechLabel(l)
                }
            }
        }
    }
    TileRow {
        ActionTile(Icons.Rounded.Download, "Wczytaj kopię z telefonu", Modifier.weight(1f).fillMaxHeight()) {
            pickFile("Wczytaj kopię Tarczy", save = false)?.let { f ->
                val text = runCatching { Crypto.readFile(f) }.getOrElse { m.message = "Nie udało się odczytać pliku: ${it.message}"; return@let }
                if (Crypto.isEncrypted(text)) askPassword = text else runImport(m, text, null)
            }
        }
        ActionTile(Icons.Rounded.Upload, "Zapisz kopię dla telefonu", Modifier.weight(1f).fillMaxHeight()) { exportDialog = true }
    }
    if (!m.store.fromPhone) {
        Text("Nie wczytano kopii z telefonu: zapisana kopia nie zawiera ustawień, więc przywrócenie w telefonie ich nie zmieni — dopisze tylko reguły i klucze.", color = C.muted, style = MaterialTheme.typography.bodySmall)
    }
    askPassword?.let { text ->
        PasswordDialog("Kopia zaszyfrowana", "Podaj hasło ustawione przy zapisie kopii.", confirm = "Wczytaj", onDismiss = { askPassword = null }) { pwd ->
            askPassword = null
            runImport(m, text, pwd)
        }
    }
    if (exportDialog) {
        PasswordDialog(
            "Zapisz kopię", "Z hasłem (min. 8 znaków) kopia jest szyfrowana i zawiera klucze API. Bez hasła — jawny plik bez kluczy.",
            confirm = "Zapisz", allowEmpty = true, onDismiss = { exportDialog = false },
        ) { pwd ->
            exportDialog = false
            val out = runCatching { m.store.exportBackup(pwd, appVersion) }.getOrElse { m.message = it.message; return@PasswordDialog }
            pickFile("Zapisz kopię Tarczy", save = true, suggested = "tarcza-kopia-windows.json")?.let { f ->
                f.writeText(out)
                m.message = "Zapisano: ${f.name}. W telefonie: Ochrona → Kopia zapasowa → Przywróć."
            }
            pwd?.fill(' ')
        }
    }
}

private fun runImport(m: AppModel, text: String, pwd: CharArray?) {
    val r = runCatching { m.store.importBackup(text, pwd) }
    pwd?.fill(' ')
    m.blocker.rebuild()
    m.changed(r.fold({ "Wczytano: ${it.messageRules} reguł wiadomości, ${it.apiKeys} kluczy API, ustawienia blokera" }, { it.message ?: "Nie udało się wczytać kopii" }))
    if (r.isSuccess) m.io { m.blocker.refresh(all = false); m.changed() }
}

@Composable
private fun UpdatesPage(m: AppModel) {
    val verDisplay = if (appVersion == "dev") "dev" else "v$appVersion"
    Tile(border = C.accent.copy(alpha = 0.4f), tint = C.accent) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TechLabel("zainstalowana wersja", color = C.accent)
                Text("Tarcza dla Windows $verDisplay", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Sprawdzane wyłącznie po Twoim kliknięciu — Tarcza nigdy nie łączy się w tle w sprawie aktualizacji.",
                    color = C.textVariant,
                )
            }
            VGap(16)
            TechButton(
                if (m.updateChecking) "Sprawdzam…" else "Sprawdź aktualizacje",
                Icons.Rounded.Refresh,
                filled = true,
                enabled = !m.updateChecking && !m.updateDownloading,
            ) { m.checkUpdates() }
        }
    }

    if (m.updateChecking) {
        LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent, trackColor = C.line)
        TechLabel("sprawdzam najnowsze wydanie windows na githubie…")
    }

    m.updateError?.let { err ->
        Tile(border = C.danger.copy(alpha = 0.5f), tint = C.danger) {
            TechLabel("● błąd sprawdzania aktualizacji", color = C.danger)
            Text(err, color = C.textVariant)
        }
    }

    val rel = m.updateRelease
    if (m.updateChecked && rel != null) {
        val newer = DesktopUpdater.isNewer(rel.version, appVersion)
        val st = if (newer) Status.ACCENT else Status.ON
        Tile(border = st.color.copy(alpha = 0.5f), tint = st.color) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TechLabel(
                    if (newer) "● dostępna aktualizacja" else "● masz najnowszą wersję",
                    Modifier.weight(1f),
                    color = st.color,
                )
                if (rel.publishedAt.isNotBlank()) TechLabel(rel.publishedAt)
            }
            Text("Tarcza dla Windows v${rel.version}", style = MaterialTheme.typography.headlineSmall, color = st.color)
            if (rel.notes.isNotBlank()) {
                Text(rel.notes, color = C.textVariant, style = MaterialTheme.typography.bodyMedium)
            }
            if (m.updateDownloading) {
                LinearProgressIndicator(progress = { m.updateProgress }, modifier = Modifier.fillMaxWidth(), color = C.accent, trackColor = C.line)
                TechLabel("pobieranie instalatora msi · ${(m.updateProgress * 100).toInt()}%")
            }
            m.updateDownloaded?.let { dl ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.VerifiedUser, null, tint = C.safe, modifier = Modifier.size(18.dp))
                    Text(
                        if (dl.shaVerified) "✓ Suma SHA-256 zweryfikowana (${dl.sha256.take(16)}…)"
                        else "SHA-256: ${dl.sha256.take(16)}…",
                        color = C.safe,
                        style = T.value,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (m.updateDownloaded != null) {
                    TechButton("Zainstaluj aktualizację (MSI)", Icons.Rounded.SystemUpdateAlt, filled = true, color = C.safe) { m.launchDownloadedUpdate() }
                } else if (newer) {
                    TechButton(
                        "Pobierz i zweryfikuj (${mb(rel.msiSize)})",
                        Icons.Rounded.Download,
                        filled = true,
                        enabled = !m.updateDownloading,
                    ) { m.downloadUpdate() }
                }
                TechButton("Otwórz na GitHubie", Icons.Rounded.OpenInNew) { openUrl(rel.htmlUrl) }
            }
        }
    } else if (m.updateChecked && rel == null) {
        Tile {
            TechLabel("● brak wydań windows", color = C.muted)
            Text("Nie znaleziono opublikowanego instalatora Windows na GitHubie.", color = C.textVariant)
        }
    }

    SectionHeader("źródła i weryfikacja")
    GroupCard(
        rows = listOf(
            { ListRow("Wydania GitHub", "Instalator MSI z sumą SHA-256 — aktualizuje poprzednią wersję na miejscu (stały upgradeUuid).", Icons.Rounded.OpenInNew, onClick = { openUrl(DesktopUpdater.RELEASES_PAGE) }) },
            { ListRow("Weryfikacja kryptograficzna", "Każdy pobrany plik .msi jest sprawdzany przed uruchomieniem pod kątem zgodności z plikiem .sha256 wydania.", Icons.Rounded.VerifiedUser, C.safe) },
        ),
    )
}

@Composable
private fun AboutPage(m: AppModel) {
    Tile {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Logo(56)
            Column {
                Text("Tarcza dla Windows", style = MaterialTheme.typography.headlineSmall)
                TechLabel("wersja $appVersion · gpl-3.0-or-later · bez telemetrii")
            }
        }
        Text("Bloker reklam i zagrożeń dla całego systemu (lokalny serwer DNS) oraz sprawdzanie linków, wiadomości i plików tym samym silnikiem co aplikacja na telefon. Bez konta, bez reklam, dane tylko na tym komputerze.", color = C.textVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TechButton("Kod źródłowy", Icons.Rounded.Link) { openUrl("https://github.com/Jack4B/twierdza_telefon") }
            TechButton("Folder danych", Icons.Rounded.FolderOpen) { runCatching { java.awt.Desktop.getDesktop().open(Store.defaultFile().parentFile.apply { mkdirs() }) } }
        }
    }
    if (WinDns.isWindows) Tile(border = C.warn.copy(alpha = 0.4f)) {
        TechLabel("▲ gdy internet nie działa", color = C.warn)
        Text("Np. Tarcza została zamknięta przy włączonej ochronie. Przywraca DNS kart sieciowych z DHCP (okno administratora).", color = C.textVariant)
        TechButton("Przywróć DNS Windows", Icons.Rounded.RestartAlt) {
            m.io {
                val ok = WinDns.disable()
                if (ok) { m.blocker.stop(); m.protectionOn = false }
                m.changed(if (ok) "DNS Windows przywrócony (DHCP)" else "Nie przywrócono — potwierdź okno administratora")
            }
        }
    }
}

/**
 * Pytanie o hasło **na stronie**, nie w oknie dialogowym — na Windows okno otwierane zaraz po systemowym wyborze
 * pliku potrafiło się nie pokazać (zgłoszenie: „przy zaszyfrowanej kopii nie mam pytania o hasło”).
 * Przy zapisie ([allowEmpty]) hasło trzeba powtórzyć, jak w telefonie.
 */
@Composable
fun PasswordDialog(title: String, text: String, confirm: String, allowEmpty: Boolean = false, onDismiss: () -> Unit, onConfirm: (CharArray?) -> Unit) {
    var pwd by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val ok = when {
        allowEmpty -> pwd.isEmpty() || (pwd.length >= 8 && pwd == again)
        else -> pwd.isNotEmpty()
    }
    val submit = { if (ok) onConfirm(pwd.takeIf { it.isNotEmpty() }?.toCharArray()) }
    Tile(border = C.accent.copy(alpha = 0.6f), tint = C.accent) {
        TechLabel("● $title", color = C.accent)
        Text(text, color = C.textVariant)
        TechField(pwd, { pwd = it }, "Hasło", password = true, leading = Icons.Rounded.Lock, onSubmit = if (allowEmpty) null else submit)
        if (allowEmpty && pwd.isNotEmpty()) {
            TechField(again, { again = it }, "Powtórz hasło", password = true, leading = Icons.Rounded.Lock, onSubmit = submit)
            when {
                pwd.length < 8 -> TechLabel("hasło: co najmniej 8 znaków", color = C.warn)
                again.isNotEmpty() && again != pwd -> TechLabel("hasła się różnią", color = C.danger)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TechButton(if (allowEmpty && pwd.isEmpty()) "$confirm bez hasła (bez kluczy API)" else confirm, filled = true, enabled = ok, onClick = submit)
            TechButton("Anuluj", onClick = onDismiss)
        }
    }
}

fun pickFile(title: String, save: Boolean, suggested: String? = null): java.io.File? {
    val d = java.awt.FileDialog(null as java.awt.Frame?, title, if (save) java.awt.FileDialog.SAVE else java.awt.FileDialog.LOAD)
    suggested?.let { d.file = it }
    d.isVisible = true
    return d.file?.let { java.io.File(d.directory, it) }
}
