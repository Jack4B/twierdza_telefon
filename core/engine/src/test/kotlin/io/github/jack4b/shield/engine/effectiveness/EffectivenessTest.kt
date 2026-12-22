package io.github.jack4b.shield.engine.effectiveness

import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Jawny test skuteczności: te same reguły co w aplikacji, na publicznych przykładach z `resources/effectiveness`.
 * Wynik = `docs/SKUTECZNOSC.md`. Test pilnuje, żeby plik zgadzał się z kodem; po zmianie reguł:
 * `UPDATE_EFFECTIVENESS=1 ./gradlew :core:engine:test --tests '*EffectivenessTest'`.
 */
class EffectivenessTest {
    private val messages = MessageAnalyzer()
    private val links = LinkAnalyzer()

    private class Row(val sender: String?, val text: String, val part: String)

    private class Score(val total: Int, val dangerous: Int, val suspicious: Int, val missed: List<String>) {
        val flagged get() = dangerous + suspicious
        val percent get() = if (total == 0) 0.0 else flagged * 100.0 / total
    }

    private fun lines(name: String): List<String> =
        checkNotNull(javaClass.getResource("/effectiveness/$name")) { name }.readText().lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }

    private fun rows(name: String): List<Row> = lines(name).map { line ->
        val p = line.split('\t')
        check(p.size >= 2) { "$name: $line" }
        Row(p[0].takeIf { it.isNotBlank() && it != "?" }, p[1], p.getOrElse(3) { "" })
    }

    private fun score(rows: List<Row>): Score = tally(rows.map { it.text to messages.analyze(it.sender, it.text).verdict })

    private fun domains(hosts: List<String>): Score =
        tally(hosts.map { it to (links.analyze("https://$it/")?.verdict ?: Verdict.SAFE) })

    private fun tally(results: List<Pair<String, Verdict>>) = Score(
        total = results.size,
        dangerous = results.count { it.second == Verdict.DANGEROUS },
        suspicious = results.count { it.second == Verdict.SUSPICIOUS },
        missed = results.filter { it.second != Verdict.DANGEROUS && it.second != Verdict.SUSPICIOUS }.map { it.first },
    )

    @Test
    fun `wyniki zgadzaja sie z opublikowanymi`() {
        // Wiadomości z jednego ostrzeżenia są zawsze w tej samej części. Pomyłek z kontrolnej nie wolno używać do poprawiania reguł.
        val scam = rows("scam-pl.tsv")
        val tuning = score(scam.filter { it.part == "robocza" })
        val control = score(scam.filter { it.part == "kontrolna" })
        val legit = rows("legit-pl.tsv")
        val legitScore = score(legit)
        val hard = rows("legit-pl-hard.tsv")
        val ham = rows("legit-en.tsv")
        val hardScore = score(hard)
        val hamScore = score(ham)
        val hamControl = score(rows("legit-en-control.tsv"))
        val bad = domains(lines("scam-domains-cert.txt"))
        val good = domains(lines("popular-domains.txt"))
        val goodControl = domains(lines("popular-domains-control.txt"))

        // Do poprawek: tylko część robocza i fałszywe alarmy. Z części kontrolnej celowo sama liczba.
        tuning.missed.forEach { println("PRZEPUSZCZONE (robocza): $it") }
        (legit + hard + ham).filter { messages.analyze(it.sender, it.text).isFlagged }.forEach { r ->
            println("FAŁSZYWY ALARM: ${r.text} ← ${messages.analyze(r.sender, r.text).findings.map { it.signal to it.detail }}")
        }
        lines("popular-domains.txt").filter { it !in good.missed }.forEach { println("FAŁSZYWY ALARM (domena): $it") }

        val report = report(tuning, control, legitScore, hardScore, hamScore, hamControl, bad, good, goodControl)
        println(report)
        val file = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "docs/SKUTECZNOSC.md") }.first { it.parentFile.isDirectory && File(it.parentFile, "THIRD_PARTY.md").exists() }
        if (System.getenv("UPDATE_EFFECTIVENESS") == "1") file.writeText(report)
        assertEquals(file.readText(), report, "docs/SKUTECZNOSC.md jest nieaktualny")
        // Dolna granica jakości: gorszego wyniku nie wydajemy.
        assertTrue(control.percent >= MIN_SCAM_PERCENT, "oszustwa: ${control.percent}")
        assertTrue(listOf(legitScore, hardScore, hamScore, hamControl, good, goodControl).all { it.percent <= MAX_FALSE_PERCENT }, "fałszywe alarmy")
        assertEquals(0, listOf(legitScore, hardScore, hamScore, hamControl, good, goodControl).sumOf { it.dangerous }, "zwykła treść uznana za niebezpieczną")
    }

    private fun report(
        tuning: Score, control: Score, legit: Score, hard: Score, ham: Score, hamControl: Score,
        bad: Score, good: Score, goodControl: Score,
    ): String {
        fun row(name: String, s: Score) = "| $name | ${s.total} | ${s.dangerous} | ${s.suspicious} | ${"%.1f".format(Locale.ROOT, s.percent)}% |"
        return """
# Test skuteczności Tarczy

Ten plik powstaje z testu (`EffectivenessTest`), a nie ręcznie. Test liczy te same reguły, które działają w aplikacji.
Wydanie nie przejdzie, gdy wyniki różnią się od opisanych tutaj. Dane testowe: 22.12.2026.

## Oszustwa: ile Tarcza zatrzymuje

Im więcej, tym lepiej. „Razem” to niebezpieczne i podejrzane.

| Zbiór | Liczba | Niebezpieczne | Podejrzane | Razem |
|---|---|---|---|---|
${row("Fałszywe SMS-y po polsku, część kontrolna", control)}
${row("Fałszywe SMS-y po polsku, część robocza", tuning)}
${row("1000 najnowszych stron z listy CERT Polska, bez pobranych baz", bad)}

## Zwykłe treści: ile razy Tarcza myli się

Im mniej, tym lepiej.

| Zbiór | Liczba | Niebezpieczne | Podejrzane | Razem |
|---|---|---|---|---|
${row("Zwykłe wiadomości po polsku", legit)}
${row("Trudne zwykłe wiadomości po polsku", hard)}
${row("Zwykłe SMS-y po angielsku, część kontrolna", hamControl)}
${row("Zwykłe SMS-y po angielsku, część robocza", ham)}
${row("Popularne strony, część kontrolna", goodControl)}
${row("Popularne strony, część robocza", good)}

## Jak to czytać

- **Część kontrolna jest ważniejsza.** Reguły poprawiamy tylko na części roboczej. Test nie wypisuje, które wiadomości kontrolne przeszły. Nie jest to jednak próba w pełni ślepa: te same osoby zbierały wiadomości i pisały reguły, więc na zupełnie nowych oszustwach wynik może być gorszy.
- **Przed poprawkami w 5.1** część kontrolna miała 56.8%, a z listy CERT Tarcza rozpoznawała 49.0% stron. Na polskich zwykłych wiadomościach myliła się w 3.0% przypadków.
- **Strony z listy CERT sprawdzamy celowo bez baz.** Po pobraniu bazy CERT Polska w aplikacji wszystkie te adresy są blokowane, więc taki wynik nic by nie mówił. Liczba w tabeli mówi, ile rozpoznaje sam wygląd adresu, zanim strona trafi na jakąkolwiek listę. Większość fałszywych sklepów i „inwestycji” ma zwyczajne nazwy, dlatego bazy są potrzebne. Listę podejrzanych końcówek (.digital, .casa) uzupełniliśmy na podstawie starszych wpisów z tej samej listy, dlatego świeże kampanie z innymi końcówkami wypadną słabiej.
- **Wiadomości oceniamy bez baz**, czyli tak, jak na telefonie, na którym nic nie pobrano.

## Skąd są dane

- **Fałszywe SMS-y**: treści pokazane w publicznych ostrzeżeniach CERT Orange Polska, policji i mediów. Adres źródła jest przy każdej wiadomości w `scam-pl.tsv`. Część przepisano ze zrzutów ekranu.
- **Strony wyłudzające dane**: Lista Ostrzeżeń CERT Polska (hole.cert.pl).
- **Zwykłe wiadomości po polsku**: napisane przez autorów na wzór prawdziwych powiadomień. „Trudne” mają nazwy firm, linki, kwoty i terminy, a dwie pomyłki z tej grupy posłużyły do poprawek. Nie znaleźliśmy publicznego zbioru polskich SMS-ów, więc to najsłabsza część testu.
- **Zwykłe SMS-y po angielsku**: SMS Spam Collection, T. Almeida i J. Hidalgo, UCI (CC BY 4.0), co piąta zwykła wiadomość w każdej części.
- **Popularne strony**: polskie serwisy wybrane przez autorów i 2000 pierwszych domen z OpenDNS Top Domains. Część kontrolna to miejsca 2001–4000. Ta lista ma już swoje lata, więc brakuje na niej nowych końcówek, takich jak .shop czy .digital. Zwykła strona z taką końcówką może dostać ocenę „podejrzana”.

## Czego ten test nie mówi

- Zbiór wiadomości jest mały i pokazuje oszustwa, które ktoś już opisał. Nowe mogą wyglądać inaczej.
- Nie obejmuje połączeń, skanera aplikacji ani blokera reklam.

Dane: `core/engine/src/test/resources/effectiveness/`. Powtórz u siebie: `./gradlew :core:engine:test --tests '*EffectivenessTest'`.
""".trimStart()
    }

    private companion object {
        const val MIN_SCAM_PERCENT = 80.0
        const val MAX_FALSE_PERCENT = 3.0
    }
}
