package io.github.jack4b.shield.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.engine.link.Domains

/** Ochrona → Filtrowanie stron (HTTPS): przełącznik, model bezpieczeństwa, strony, listy reguł, certyfikat. */
@Composable
fun WebPage(m: AppModel) {
    @Suppress("UNUSED_VARIABLE") val rev = m.revision
    val s by m.web.state.collectAsState()
    val on = m.web.enabled()
    val st = when { !on -> Status.OFF; s.running -> Status.ON; else -> Status.WARN }
    Tile(border = st.color.copy(alpha = 0.45f), tint = st.color) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TechLabel("${st.glyph} " + when (st) { Status.ON -> "filtrowanie aktywne · port ${s.port}"; Status.WARN -> "serwer nie działa"; else -> "wyłączone" }, color = st.color)
                Text(if (on) "Reklamy na stronach są wycinane" else "Usuń reklamy, których DNS nie zatrzyma", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Portale takie jak wp.pl podają reklamy ze swoich domen — razem z treścią. Tarcza odszyfrowuje tylko strony z listy poniżej, " +
                        "blokuje w nich żądania reklam i ukrywa ich miejsca (reguły Polskich Filtrów i EasyList).",
                    color = C.textVariant,
                )
            }
            VGap(16)
            if (m.webBusy) CircularProgressIndicator(Modifier.size(32.dp), color = C.accent, strokeWidth = 3.dp)
            else TechSwitch(on) { m.setWeb(it) }
        }
        if (on) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            listOf(
                fmt(s.blockedToday) to "zablokowane dziś",
                fmt(s.pagesToday) to "stron oczyszczonych",
                fmt(s.paramsCleanedToday) to "ClearURLs",
                fmt(s.networkRules) to "reguł sieciowych",
                fmt(s.cosmeticRules) to "reguł ukrywania",
                fmt(s.scriptletRules) to "skryptletów",
            ).forEach { (v, l) ->
                Column {
                    Text(v, style = T.number)
                    TechLabel(l)
                }
            }
        }
    }

    // Ochrona w locie (ClearURLs)
    Tile {
        ListRow(
            "ClearURLs w locie (także przekierowania 3xx)",
            "Usuwa parametry śledzące (fbclid, gclid, utm_*, reguły \$removeparam) z adresów i przekierowań.",
        ) {
            TechSwitch(m.web.clearUrlsEnabled()) {
                m.web.setClearUrlsEnabled(it)
                m.changed()
            }
        }
    }

    // Ochrona bankowości, mObywatel, mojeIKP i eID
    Tile(border = C.safe.copy(alpha = 0.45f), tint = C.safe) {
        TechLabel("● banki, mobywatel, mojeikp i eid — poza proxy", color = C.safe)
        Text(
            "Tarcza na stałe blokuje dodanie domen bankowych i rządowych (PL: gov.pl, pacjent.gov.pl, mObywatel, PKO, Pekao, mBank, ING, Santander, Millennium, Alior, BNP, VeloBank; UK: Barclays, Lloyds, Halifax, HSBC, NatWest, Nationwide; DE/DK/BE/EU: Sparkasse, MitID, itsme, Revolut) do filtrowania HTTPS — ruch bankowy zawsze idzie bezpośrednio do banku.",
            color = C.textVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }

    // Model bezpieczeństwa — wprost, bez drobnego druku.
    Tile {
        TechLabel("jak to działa i czego nie robi")
        listOf(
            "Odszyfrowywane są tylko strony z listy. Banki, poczta, sklepy i cała reszta idą bezpośrednio — Tarcza ich nie widzi.",
            "Certyfikat powstaje na tym komputerze i jest ograniczony do domen z listy (Name Constraints) — nie da się nim podszyć pod bank.",
            "Certyfikat prawdziwej strony jest zawsze sprawdzany; nieprawidłowy = strona błędu, nigdy przepuszczenie.",
            "Gdy Tarcza nie działa, przeglądarka łączy się sama — internet się nie psuje.",
            "Nic nie jest zapisywane ani wysyłane — poza licznikami zablokowanych elementów.",
        ).forEach { Text("· $it", color = C.textVariant, style = MaterialTheme.typography.bodyMedium) }
    }

    // Strony
    var site by remember { mutableStateOf("") }
    val d = Domains.normalizeUserDomain(site)?.let { Domains.registrableDomain(it) }
    val isProtectedBank = d != null && WebShield.isProtectedBankingDomain(d)
    SectionHeader("filtrowane strony · ${m.web.sites().size}")
    TechField(site, { site = it }, "Dodaj stronę, np. pudelek.pl", mono = true, leading = Icons.Rounded.Add) {
        TechButton("Dodaj", filled = d != null && !isProtectedBank, enabled = d != null && !isProtectedBank && !m.webBusy) {
            m.setWebSites(m.web.sites() + d!!)
            site = ""
        }
    }
    if (isProtectedBank) {
        TechLabel("▲ domena bankowa / rządowa ($d) jest trwale chroniona i nie może być filtrowana przez proxy", color = C.safe)
    } else if (on) {
        TechLabel("zmiana listy = nowy certyfikat — windows zapyta ponownie o zgodę")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WebShield.SITE_PRESETS.forEach { (presetName, presetDomains) ->
            val allIn = presetDomains.all { it in m.web.sites() }
            TechButton(
                if (allIn) "✓ $presetName" else "+ $presetName",
                filled = allIn,
                enabled = !m.webBusy,
            ) {
                val next = if (allIn) m.web.sites() - presetDomains else m.web.sites() + presetDomains
                if (next.isNotEmpty()) m.setWebSites(next)
            }
        }
    }
    GroupCard(
        rows = m.web.sites().sorted().chunked(3).map { row ->
            {
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { h ->
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Text(h, style = T.mono, modifier = Modifier.weight(1f).padding(start = 8.dp))
                            IconTile(Icons.Rounded.Delete, "Usuń $h") { m.setWebSites(m.web.sites() - h) }
                        }
                    }
                    repeat(3 - row.size) { Row(Modifier.weight(1f)) {} }
                }
            }
        },
    )
    TechButton("Przywróć domyślną listę", Icons.Rounded.RestartAlt, enabled = m.web.sites() != WebShield.DEFAULT_SITES && !m.webBusy) { m.setWebSites(WebShield.DEFAULT_SITES) }

    // 1-tap wykluczenia domen (bez przebudowy certyfikatu CA!)
    var bypassInput by remember { mutableStateOf("") }
    val bypassDomain = Domains.normalizeUserDomain(bypassInput)
    val bypassList = m.web.bypassSites().sorted()
    SectionHeader("1-tap wykluczenia domen (bez nowego certyfikatu) · ${bypassList.size}")
    TechField(bypassInput, { bypassInput = it }, "Pomiń filtrowanie dla domeny, np. login.wp.pl", mono = true, leading = Icons.Rounded.Add) {
        TechButton("Pomiń", filled = bypassDomain != null, enabled = bypassDomain != null) {
            m.web.setBypassSites(m.web.bypassSites() + bypassDomain!!)
            bypassInput = ""
            m.changed("Pominięto ${bypassDomain}")
        }
    }
    if (bypassList.isNotEmpty()) {
        GroupCard(
            rows = bypassList.map { h ->
                {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(h, style = T.mono, modifier = Modifier.weight(1f))
                        IconTile(Icons.Rounded.Delete, "Usuń wykluczenie $h") {
                            m.web.setBypassSites(m.web.bypassSites() - h)
                            m.changed()
                        }
                    }
                }
            },
        )
    }

    // Własne reguły kosmetyczne i filtrujące (uBO / AdGuard)
    var userRuleInput by remember { mutableStateOf("") }
    val validRule = userRuleInput.trim().let { it.isNotEmpty() && !it.startsWith('!') }
    val userRules = m.web.userRules().sorted()
    SectionHeader("własne reguły kosmetyczne i filtrujące · ${userRules.size}")
    TechField(userRuleInput, { userRuleInput = it }, "np. wykop.pl##.moj-boks albo @@||strona.pl^", mono = true, leading = Icons.Rounded.Add) {
        TechButton("Dodaj", filled = validRule, enabled = validRule) {
            val r = userRuleInput.trim()
            userRuleInput = ""
            m.io {
                m.web.setUserRules(m.web.userRules() + r)
                m.changed("Dodano regułę i przeładowano filtr")
            }
        }
    }
    if (userRules.isNotEmpty()) {
        GroupCard(
            rows = userRules.map { r ->
                {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(r, style = T.mono, modifier = Modifier.weight(1f))
                        IconTile(Icons.Rounded.Delete, "Usuń regułę $r") {
                            m.io {
                                m.web.setUserRules(m.web.userRules() - r)
                                m.changed()
                            }
                        }
                    }
                }
            },
        )
    }

    // Listy reguł
    var busy by remember { mutableStateOf<String?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionHeader("listy reguł · ${m.web.lists().size}")
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        TechButton("Odśwież listy", Icons.Rounded.Refresh, enabled = busy == null) {
            busy = "Pobieram listy…"
            m.io { val e = m.web.refresh(all = true); busy = null; m.changed(if (e.isEmpty()) "Listy reguł odświeżone" else e.joinToString("\n")) }
        }
    }
    busy?.let { LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.accent, trackColor = C.line) }
    GroupCard(
        rows = WebShield.CATALOG.map { l ->
            {
                val f = m.web.listFile(l)
                ListRow(l.name, l.note + if (f.exists()) " · ${mb(f.length())}" else " · niepobrana") {
                    TechSwitch(l.id in m.web.lists(), enabled = busy == null) { enable ->
                        m.web.setList(l.id, enable)
                        busy = if (enable && !f.exists()) "Pobieram ${l.name}…" else "Przebudowuję filtr…"
                        m.io {
                            val msg = if (enable && !f.exists()) m.web.download(l).fold({ "${l.name}: ${fmt(it)} reguł" }, { "${l.name}: ${it.message}" }) else null
                            m.web.rebuild()
                            busy = null
                            m.changed(msg)
                        }
                    }
                }
            }
        },
    )

    // Certyfikat
    SectionHeader("certyfikat")
    Tile {
        val thumb = m.web.ca.thumbprint()
        if (thumb == null) {
            Text("Jeszcze nie utworzony — powstanie przy włączeniu filtrowania.", color = C.textVariant)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TechLabel("odcisk sha-1")
                Text(thumb, style = T.value, color = C.textVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TechLabel("ważny do")
                Text(java.text.SimpleDateFormat("dd.MM.yyyy").format(m.web.ca.cert!!.notAfter), style = T.value, color = C.textVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TechLabel("tylko dla")
                Text(m.web.ca.sites().sorted().joinToString(", "), style = T.value, color = C.textVariant)
            }
            TechButton("Wyłącz i usuń certyfikat", Icons.Rounded.Delete, color = C.danger, enabled = !m.webBusy) { m.removeWebCert() }
        }
    }
    Text(
        "Filtrowanie obejmuje reguły sieciowe (z surogatami \$redirect= i \$redirect-rule=), ClearURLs w locie, " +
            "ukrywanie elementów ## / Extended CSS, filtrowanie HTML oraz bezpieczne skryptlety anty-adblockowe (##+js / #%#//scriptlet).",
        color = C.muted, style = MaterialTheme.typography.bodySmall,
    )
}
