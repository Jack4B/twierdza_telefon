package io.github.jack4b.shield.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Okno na wierzchu wszystkich programów. „Znam tę osobę” dopiero po chwili: oszust też może kliknąć. */
@Composable
fun RemoteWarningContent(w: RemoteWarning, failed: Boolean, onEnd: () -> Unit, onGuide: () -> Unit, onClose: () -> Unit, wait: Int = CLOSE_AFTER_S) {
    var left by remember(w) { mutableIntStateOf(wait) }
    LaunchedEffect(w) { while (left > 0) { delay(1_000); left-- } }
    Column(
        Modifier.fillMaxSize().background(C.bg).border(2.dp, C.danger).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(Icons.Rounded.GppBad, null, tint = C.danger, modifier = Modifier.size(44.dp))
            Column {
                TechLabel("strażnik zdalnego pulpitu", color = C.danger)
                Text("Nie loguj się teraz do banku", style = MaterialTheme.typography.headlineMedium)
            }
        }
        Text("Na tym komputerze działa ${w.tool}. Osoba po drugiej stronie może widzieć ekran i klikać za Ciebie, a właśnie pojawiła się strona: ${w.bank}.")
        Text("Bank, policja ani ZUS nigdy nie proszą o zdalny pulpit, „bezpieczne konto” czy kod BLIK. Jeśli ktoś właśnie do Ciebie dzwoni i tak mówi, rozłącz się.", color = C.textVariant)
        if (failed) {
            Tile(border = C.danger.copy(alpha = 0.5f), tint = C.danger) {
                Text("Część programu ${w.tool} nadal działa w tle i Tarcza nie może jej zamknąć. Wyjmij kabel sieciowy albo wyłącz Wi-Fi: to od razu przerywa połączenie.")
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            TechButton("Zamknij program ${w.tool}", filled = true, color = C.danger, modifier = Modifier.fillMaxWidth(), onClick = onEnd)
            TechButton("Co zrobić krok po kroku", modifier = Modifier.fillMaxWidth(), onClick = onGuide)
            TechButton(
                if (left > 0) "Znam tę osobę, kontynuuję ($left)" else "Znam tę osobę, kontynuuję",
                color = C.textVariant, enabled = left == 0, modifier = Modifier.fillMaxWidth(), onClick = onClose,
            )
        }
    }
}

const val CLOSE_AFTER_S = 10

/** Ochrona → Strażnik zdalnego pulpitu. */
@Composable
fun RemoteGuardPage(m: AppModel) {
    @Suppress("UNUSED_VARIABLE") val rev = m.revision
    Text(
        "Oszust podaje się za pracownika banku, każe włączyć AnyDesk albo TeamViewer i zalogować się do konta. " +
            "Tarcza pokazuje ostrzeżenie na wierzchu ekranu, gdy taki program działa, a w przeglądarce jest strona banku.",
        color = C.textVariant,
    )
    GroupCard(
        rows = listOf(
            {
                ListRow("Ostrzegaj przy stronie banku", "Co 2 sekundy Tarcza sprawdza działające programy i tytuły okien, także przy wyłączonej ochronie DNS. Zostaje to w pamięci: niczego nie zapisuje ani nie wysyła.") {
                    TechSwitch(m.remoteGuardOn) { m.setRemoteGuard(it) }
                }
            },
            {
                val active = m.remoteActive
                ListRow(
                    if (active == null) "Teraz: żaden zdalny pulpit nie działa" else "Teraz działa: ${active.name}",
                    if (m.remoteGuardOn) "Rozpoznaje ${RemoteTools.ALL.size} programów, między innymi AnyDesk, TeamViewer, RustDesk i Szybką pomoc Windows." else "Strażnik jest wyłączony, więc Tarcza tego nie sprawdza.",
                ) { if (active != null) TechButton("Zamknij", color = C.danger) { m.endRemote() } }
            },
            {
                ListRow("Zobacz, jak wygląda ostrzeżenie", "Przykład, bez zdalnego pulpitu i bez banku.") { TechButton("Pokaż") { m.previewRemoteWarning() } }
            },
        ),
    )
    val ignored = m.remoteIgnored()
    val active = m.remoteActive?.name
    if (ignored.isNotEmpty() || active != null) {
        SectionHeader("bez ostrzeżeń")
        GroupCard(
            rows = ignored.sorted().map<String, @Composable () -> Unit> { t ->
                { ListRow(t, "Tarcza nie ostrzega przy tym programie") { TechButton("Ostrzegaj znowu") { m.setRemoteIgnored(t, false) } } }
            } + listOfNotNull<@Composable () -> Unit>(
                active?.takeIf { it !in ignored }?.let { t ->
                    { ListRow("Używasz $t do pracy?", "Nie będzie ostrzeżeń przy tym programie. Nie rób tego na czyjąś prośbę.") { TechButton("Nie ostrzegaj") { m.setRemoteIgnored(t, true) } } }
                },
            ),
        )
    }
    Text(
        "Czego strażnik nie zobaczy: udostępniania ekranu w Teams, Zoom, WhatsAppie i Discordzie ani mniej znanych programów. " +
            "Zasada jest ta sama: przy nikim, kto do Ciebie zadzwonił, nie loguj się do banku.",
        style = MaterialTheme.typography.bodySmall, color = C.muted,
    )
}
