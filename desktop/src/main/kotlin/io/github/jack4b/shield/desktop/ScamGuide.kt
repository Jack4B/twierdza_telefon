package io.github.jack4b.shield.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.engine.security.HelplineRegion
import io.github.jack4b.shield.engine.security.OfficialHelplines
import java.util.Locale

private fun g(key: String): String = Texts.guide.getValue(key)

/** Co się stało — te same sytuacje co w telefonie; „zdalny dostęp” dotyczy tu komputera. */
enum class ScamCase(val title: String, val subtitle: String, val icon: ImageVector) {
    MONEY(g("c_money"), g("c_money_s"), Icons.Rounded.Payments),
    CARD(g("c_card"), g("c_card_s"), Icons.Rounded.CreditCard),
    LOGIN(g("c_login"), g("c_login_s"), Icons.Rounded.Password),
    REMOTE("Zdalny dostęp do komputera", "AnyDesk, TeamViewer albo inny program zainstalowany na czyjąś prośbę", Icons.Rounded.ScreenShare),
    ID(g("c_id"), g("c_id_s"), Icons.Rounded.Badge),
    LINK(g("c_link"), g("c_link_s"), Icons.Rounded.Link),
}

enum class GuideAction(val label: String) {
    HELPLINES(g("a_helplines")),
    FRAUD_UK(g("a_fraud")),
    PESEL(g("a_pesel")),
    ID_CARD(g("a_pesel")),
    REPORT_SITE(g("a_report")),
    CHECK_LINK(g("a_link")),
    CHECK_FILE("Sprawdź plik"),
    CHECK_PASSWORD("Sprawdź hasło"),
    APPS("Otwórz listę programów"),
    DEFENDER("Otwórz Zabezpieczenia Windows"),
    RECOVERY("Otwórz Odzyskiwanie"),
}

/** Krok przewodnika; [phone] = numer do wybrania w telefonie (komputer nie dzwoni). */
data class GuideStep(val title: String, val text: String, val action: GuideAction? = null, val phone: String? = null)

/**
 * Kroki po oszustwie (offline), w kolejności jak w telefonie: najpierw to, co ucieka z minuty na minutę.
 * Treść wspólnych kroków pochodzi z telefonu ([Texts.guide]); źródła faktów są opisane w `ScamGuide` aplikacji na Androida.
 */
object ScamGuide {
    const val FORM_PL = "https://incydent.cert.pl/"
    const val FORM_UK = "https://www.ncsc.gov.uk/section/about-this-website/report-scam-website"
    const val FRAUD_UK = "https://www.reportfraud.police.uk/"
    const val PESEL = "https://www.gov.pl/gov/zastrzez-swoj-numer-pesel-lub-cofnij-zastrzezenie"
    const val ID_CARD = "https://www.gov.pl/web/gov/zglos-nieuprawnione-wykorzystanie-swoich-danych-osobowych-kradziez-tozsamosci--uniewaznij-dowod"

    private fun step(key: String, text: String = "${key}_d", action: GuideAction? = null, phone: String? = null) =
        GuideStep(g("s_${key}_t"), g("s_$text"), action, phone)

    fun steps(case: ScamCase, region: HelplineRegion, remoteTools: List<String> = emptyList()): List<GuideStep> {
        val uk = region == HelplineRegion.UK
        val bank = if (uk) step("bank", "159_d", phone = "159") else step("bank", action = GuideAction.HELPLINES)
        val claim = step("claim", if (uk) "claim_uk" else "claim_pl")
        val proof = step("proof")
        val police = step("police", if (uk) "police_uk" else "police_pl", if (uk) GuideAction.FRAUD_UK else null)
        val report = step("rep", action = GuideAction.REPORT_SITE)
        return when (case) {
            ScamCase.MONEY -> listOf(bank, step("hang"), claim, proof, police)
            ScamCase.CARD -> listOf(
                step("card", if (uk) "card_uk" else "card_pl", phone = if (uk) "159" else "+48 828 828 828"),
                step("hist"), claim, report, police,
            )
            ScamCase.LOGIN -> listOf(
                step("pass", action = if (uk) null else GuideAction.HELPLINES, phone = if (uk) "159" else null),
                step("2fa"),
                GuideStep(g("s_same_t"), "Zmień je wszędzie, zaczynając od poczty. Tarcza sprawdzi, czy hasło wyciekło, bez wysyłania go.", GuideAction.CHECK_PASSWORD),
                report,
            )
            ScamCase.REMOTE -> listOf(
                GuideStep("Odłącz komputer od internetu", "Wyjmij kabel sieciowy albo wyłącz Wi-Fi. Oszust od razu straci podgląd ekranu. Ten przewodnik działa bez internetu."),
                GuideStep(
                    "Zadzwoń do banku", "Nie loguj się do banku na tym komputerze. Powiedz, że ktoś miał do niego dostęp, i poproś o blokadę konta.",
                    if (uk) null else GuideAction.HELPLINES, if (uk) "159" else null,
                ),
                GuideStep(
                    "Odinstaluj program do zdalnego dostępu",
                    (if (remoteTools.isEmpty()) "" else "Na tym komputerze jest: ${remoteTools.joinToString(", ")}. ") +
                        "Usuń też wszystko inne, co kazano Ci zainstalować. Posortuj listę według daty instalacji.",
                    GuideAction.APPS,
                ),
                GuideStep(
                    "Przeskanuj komputer",
                    "Zabezpieczenia Windows → Ochrona przed wirusami i zagrożeniami → Opcje skanowania → Microsoft Defender (skanowanie w trybie offline).",
                    GuideAction.DEFENDER,
                ),
                GuideStep(g("s_newpass_t"), "Najpierw bank i poczta. Na tym komputerze dopiero po usunięciu programu i skanowaniu."),
                GuideStep("Nie masz pewności, że jest czysto?", "Skopiuj dokumenty i zdjęcia na zewnętrzny dysk i przywróć Windows do stanu początkowego.", GuideAction.RECOVERY),
                police,
            )
            ScamCase.ID -> if (uk) {
                listOf(step("credit", "credit_uk"), step("doc"), proof, police)
            } else {
                listOf(step("pesel", action = GuideAction.PESEL), step("id", action = GuideAction.ID_CARD), step("credit", "credit_pl"), proof, police)
            }
            ScamCase.LINK -> listOf(
                step("close"),
                step("chk", action = GuideAction.CHECK_LINK),
                GuideStep(g("s_scan_t"), "Nie otwieraj tego pliku. Sprawdź go w Tarczy albo od razu usuń.", GuideAction.CHECK_FILE),
                report,
            )
        }
    }

    fun region(store: Store, locale: Locale = Locale.getDefault()): HelplineRegion = when (store.str("settings", "help_region")) {
        "UK" -> HelplineRegion.UK
        "PL" -> HelplineRegion.PL
        else -> if (locale.country == "GB") HelplineRegion.UK else HelplineRegion.PL
    }

    fun formUrl(region: HelplineRegion) = if (region == HelplineRegion.UK) FORM_UK else FORM_PL

    /** Tarcza kopiuje adres i otwiera formularz. Zgłoszenie wysyła użytkownik. */
    fun reportSite(m: AppModel, url: String? = null) {
        val region = region(m.store)
        url?.let { Clipboard.copy(it) }
        openUrl(formUrl(region))
        if (url != null) m.message = "Skopiowano adres. Wklej go w formularzu ${if (region == HelplineRegion.UK) "NCSC" else "CERT Polska"} i wyślij."
    }

    /** Strona ustawień Windows (`ms-settings:`, `windowsdefender:`). */
    fun openWindows(uri: String) {
        if (WinDns.isWindows) runCatching { ProcessBuilder("explorer.exe", uri).start() }
    }
}

@Composable
fun ScamGuidePage(m: AppModel) {
    var region by remember { mutableStateOf(ScamGuide.region(m.store)) }
    var helplines by remember(m.scamCase) { mutableStateOf(false) }
    val uk = region == HelplineRegion.UK
    val case = m.scamCase
    TechTabs(listOf(g("region_pl"), g("region_uk")), if (uk) 1 else 0) {
        region = if (it == 1) HelplineRegion.UK else HelplineRegion.PL
        m.store.setStr("settings", "help_region", region.name)
    }
    if (case == null) {
        Text(g("q"), style = MaterialTheme.typography.headlineSmall)
        GroupCard(rows = ScamCase.entries.map { c -> { ListRow(c.title, c.subtitle, c.icon, onClick = { m.scamCase = c }) { Arrow() } } })
        SectionHeader(g("report"))
        GroupCard(
            rows = buildList<@Composable () -> Unit> {
                add { ListRow(g(if (uk) "report_sms_uk" else "report_sms_pl"), g(if (uk) "report_sms_uk_s" else "report_sms_pl_s") + " z telefonu, na który przyszła.", Icons.AutoMirrored.Rounded.Send) }
                add { ListRow(g(if (uk) "report_web_uk" else "report_web_pl"), g(if (uk) "report_web_uk_s" else "report_web_pl_s"), Icons.Rounded.Language, onClick = { ScamGuide.reportSite(m) }) { Arrow() } }
                if (uk) add { ListRow(g("report_mail_uk"), g("report_mail_uk_s"), Icons.Rounded.Mail, onClick = { Clipboard.copy("report@phishing.gov.uk"); m.message = "Skopiowano adres report@phishing.gov.uk" }) }
            },
        )
        Text(g("offline"), style = MaterialTheme.typography.bodySmall, color = C.muted)
    } else {
        val tools = remember(case) { if (case == ScamCase.REMOTE) Diagnostics.detectRemoteDesktopTools() else emptyList() }
        Text(case.title, style = MaterialTheme.typography.headlineSmall)
        GroupCard(
            rows = ScamGuide.steps(case, region, tools).mapIndexed { i, s ->
                {
                    StepRow(i + 1, s) { a ->
                        when (a) {
                            GuideAction.HELPLINES -> helplines = !helplines
                            GuideAction.FRAUD_UK -> openUrl(ScamGuide.FRAUD_UK)
                            GuideAction.PESEL -> openUrl(ScamGuide.PESEL)
                            GuideAction.ID_CARD -> openUrl(ScamGuide.ID_CARD)
                            GuideAction.REPORT_SITE -> ScamGuide.reportSite(m)
                            GuideAction.CHECK_LINK -> { m.check = CheckRequest.Link(""); m.go(Screen.CHECK) }
                            GuideAction.CHECK_PASSWORD -> { m.check = CheckRequest.Password(); m.go(Screen.CHECK) }
                            GuideAction.CHECK_FILE -> pickFile("Wybierz plik do sprawdzenia", save = false)?.let { m.check = CheckRequest.FileCheck(it); m.go(Screen.CHECK) }
                            GuideAction.APPS -> ScamGuide.openWindows("ms-settings:appsfeatures")
                            GuideAction.DEFENDER -> ScamGuide.openWindows("windowsdefender://threat")
                            GuideAction.RECOVERY -> ScamGuide.openWindows("ms-settings:recovery")
                        }
                    }
                    if (s.action == GuideAction.HELPLINES && helplines) Helplines(region)
                }
            },
        )
    }
    Text(g(if (uk) "note_uk" else "note_pl"), style = MaterialTheme.typography.bodySmall, color = C.muted)
}

@Composable
private fun Arrow() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.muted)

@Composable
private fun StepRow(number: Int, step: GuideStep, onAction: (GuideAction) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(if (number == 1) C.dangerContainer else C.tileHigh),
            contentAlignment = Alignment.Center,
        ) { Text(number.toString(), style = MaterialTheme.typography.titleSmall, color = if (number == 1) C.danger else C.textVariant) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(step.title, style = MaterialTheme.typography.titleMedium)
            Text(step.text, color = C.textVariant, style = MaterialTheme.typography.bodyMedium)
        }
        step.phone?.let { SelectionContainer { Text(it, style = T.number, color = if (number == 1) C.danger else C.text) } }
        step.action?.let { a -> TechButton(a.label, filled = number == 1) { onAction(a) } }
    }
}

/** Numery z bazy offline w silniku — do przepisania do telefonu. */
@Composable
private fun Helplines(region: HelplineRegion) {
    Column(Modifier.fillMaxWidth().padding(start = 62.dp, end = 18.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OfficialHelplines.ALL.filter { it.region == region && !it.emergency }.forEach { h ->
            Row(Modifier.fillMaxWidth()) {
                Text(h.institution, Modifier.weight(1f), color = C.textVariant)
                SelectionContainer { Text(h.numberDisplay, style = T.mono) }
            }
        }
    }
}
