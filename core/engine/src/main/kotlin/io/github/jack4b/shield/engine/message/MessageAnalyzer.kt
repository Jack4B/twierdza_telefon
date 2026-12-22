package io.github.jack4b.shield.engine.message

import io.github.jack4b.shield.engine.link.FindingCode
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.link.LinkReport
import io.github.jack4b.shield.engine.link.Verdict
import java.text.Normalizer

/** Sygnał wykryty w treści wiadomości. */
enum class MessageSignal(val points: Int) {
    /** Reguła użytkownika: słowo kluczowe. */
    USER_KEYWORD(10),

    /** Link oceniony przez Link Shield jako niebezpieczny. */
    DANGEROUS_LINK(10),

    /** Link podejrzany. */
    SUSPICIOUS_LINK(3),

    /** Prośba o kod BLIK / PIN / hasło. */
    CREDENTIALS_REQUEST(5),

    /** Firma lub urząd w nadawcy albo na początku treści, a link prowadzi pod obcy adres (5.1). */
    FOREIGN_LINK(4),

    /** Groźba blokady konta / odłączenia usługi. */
    ACCOUNT_THREAT(3),

    /** "Mamo, to mój nowy numer" i podobne. */
    FAMILY_NEW_NUMBER(3),

    /** Namowa do instalacji aplikacji / pliku APK. */
    APP_INSTALL(3),

    /** Dopłata, zaległa płatność, opłata celna. */
    PAYMENT_REQUEST(2),

    /** Presja czasu. */
    URGENCY(2),

    /** Wygrana, nagroda, zwrot pieniędzy. */
    PRIZE(2),

    /** Inwestycje, kryptowaluty, szybki zysk. */
    INVESTMENT(2),

    /** Treść podaje się za firmę, a przyszła ze zwykłego numeru komórkowego. */
    BRAND_FROM_PHONE_NUMBER(2),

    /** Podszyty nadawca alfanumeryczny (np. InP0st, mBanlk, PK0BP, TSB-Alert) albo kod USSD przekierowania. */
    SPOOFED_SENDER(5),

    /** Oferta pracy lub zarobku od nieznajomego (5.1). */
    JOB_OFFER(2),

    /** Prośba o przejście na inny komunikator lub do nieznanej osoby (5.1). */
    MOVE_TO_MESSENGER(2),

    /** Skrócony link: nie widać, dokąd prowadzi (5.1). */
    SHORT_LINK(1),

    /** Paczka / przesyłka / kurier (samo w sobie neutralne, wzmacnia inne sygnały). */
    PARCEL(1),
}

data class MessageFinding(val signal: MessageSignal, val detail: String? = null)

data class MessageReport(
    val sender: String?,
    val text: String,
    val verdict: Verdict,
    val score: Int,
    val findings: List<MessageFinding>,
    /** Linki znalezione w treści, najgroźniejszy pierwszy. */
    val links: List<LinkReport>,
) {
    val primaryFinding: MessageFinding? get() = findings.maxByOrNull { it.signal.points }
    val isFlagged: Boolean get() = verdict == Verdict.SUSPICIOUS || verdict == Verdict.DANGEROUS
}

/**
 * Heurystyczny analizator wiadomości (SMS, komunikatory). Offline, deterministyczny.
 *
 * Zasady przeciw fałszywym alarmom:
 * - Same słowa (bez groźnego linku i bez prośby o kod) dają najwyżej "Podejrzane".
 * - Paczka/kurier jest tylko wzmacniaczem (1 pkt) — prawdziwe SMS-y kurierów są częste.
 * - Zaufany nadawca → zawsze bezpieczne.
 */
class MessageAnalyzer(private val linkAnalyzer: LinkAnalyzer = LinkAnalyzer()) {

    fun analyze(
        sender: String?,
        text: String,
        userKeywords: List<String> = emptyList(),
        trustedSenders: Set<String> = emptySet(),
    ): MessageReport {
        val links = linkAnalyzer.analyzeText(text)
        if (sender != null && normalizeSender(sender) in trustedSenders.map(::normalizeSender)) {
            return MessageReport(sender, text, Verdict.SAFE, 0, emptyList(), links)
        }

        val normalized = normalizeText(text)
        val findings = mutableListOf<MessageFinding>()

        userKeywords.firstOrNull { it.isNotBlank() && normalizeText(it) in normalized }
            ?.let { findings += MessageFinding(MessageSignal.USER_KEYWORD, it) }

        links.firstOrNull()?.let { worst ->
            when (worst.verdict) {
                Verdict.DANGEROUS -> findings += MessageFinding(MessageSignal.DANGEROUS_LINK, worst.url.unicodeHost)
                Verdict.SUSPICIOUS -> findings += MessageFinding(MessageSignal.SUSPICIOUS_LINK, worst.url.unicodeHost)
                else -> Unit
            }
        }

        BrandMentions.foreignLink(sender, normalized, links)?.let { findings += MessageFinding(MessageSignal.FOREIGN_LINK, it) }
        links.firstOrNull { link -> link.findings.any { it.code == FindingCode.URL_SHORTENER } }
            ?.let { findings += MessageFinding(MessageSignal.SHORT_LINK, it.url.unicodeHost) }

        for ((signal, patterns) in Patterns.ALL) {
            val match = patterns.firstNotNullOfOrNull { it.find(normalized) }
            if (match != null) findings += MessageFinding(signal, match.value.trim())
        }

        if (BrandMentions.onlyOfficialLinks(sender, normalized, links)) {
            findings.removeAll { it.signal in EXPECTED_FROM_COMPANY }
        }

        // Kurier naprawdę pisze z komórki („jestem pod bramą”). Sama nazwa firmy bez linku i innych sygnałów nic nie znaczy.
        val onlyParcel = links.isEmpty() && findings.all { it.signal == MessageSignal.PARCEL }
        if (sender != null && looksLikeMobileNumber(sender) && !onlyParcel && Patterns.BRAND.find(normalized) != null) {
            findings += MessageFinding(MessageSignal.BRAND_FROM_PHONE_NUMBER, Patterns.BRAND.find(normalized)?.value)
        } else if (sender != null && !looksLikeMobileNumber(sender)) {
            detectSpoofedAlphanumericSender(sender)?.let { brand ->
                findings += MessageFinding(MessageSignal.SPOOFED_SENDER, "$sender → $brand")
            }
        }

        io.github.jack4b.shield.engine.security.UssdGuard.inspect(text)?.let { ussd ->
            if (ussd.risk == io.github.jack4b.shield.engine.security.UssdRisk.CALL_FORWARDING) {
                findings += MessageFinding(MessageSignal.SPOOFED_SENDER, "USSD ${ussd.code}")
            }
        }

        val score = findings.sumOf { it.signal.points }
        val strong = findings.any {
            it.signal == MessageSignal.DANGEROUS_LINK || it.signal == MessageSignal.USER_KEYWORD ||
                it.signal == MessageSignal.CREDENTIALS_REQUEST || it.signal == MessageSignal.SPOOFED_SENDER ||
                it.signal == MessageSignal.FOREIGN_LINK
        }
        val verdict = when {
            score >= DANGEROUS_SCORE && strong -> Verdict.DANGEROUS
            score >= SUSPICIOUS_SCORE -> Verdict.SUSPICIOUS
            else -> Verdict.SAFE
        }
        return MessageReport(sender, text, verdict, score, findings.sortedByDescending { it.signal.points }, links)
    }

    /** Wykrywa podszytego nadawcę alfanumerycznego (np. `InP0st`, `mBanlk`, `PK0BP`, `TSB-Security`, `BLlK`). */
    private fun detectSpoofedAlphanumericSender(rawSender: String): String? {
        val trimmed = rawSender.trim()
        if (trimmed.length < 3 || trimmed.none { it.isLetter() }) return null
        val lowerAscii = trimmed.lowercase().filter { it.isLetterOrDigit() }
        // Dokładna oficjalna nazwa nadawcy (bez podmian znaków) — nie alarmujemy.
        if (lowerAscii in OFFICIAL_SENDERS) return null

        val skeleton = io.github.jack4b.shield.engine.link.Confusables.skeleton(trimmed)
            .lowercase()
            .replace('0', 'o')
            .replace('1', 'l')
            .replace("rn", "m")
            .filter { it.isLetterOrDigit() }

        // 1. Homograf lub podmieniona cyfra (np. InP0st → inpost, PK0BP → pkobp, cyrylica „а”)
        if (skeleton != lowerAscii && skeleton in OFFICIAL_SENDERS) {
            return skeleton
        }
        // 2. Podejrzany doklejony sufiks alertowy do znanej marki (np. TSB-Alert, mBank-Verify, InPost-Pay)
        val alertSuffixes = listOf("alert", "verify", "security", "pay", "info", "support", "help", "bonus", "refund", "block")
        for (brand in OFFICIAL_SENDERS) {
            if (brand.length >= 3 && skeleton.startsWith(brand) && skeleton.length > brand.length) {
                val tail = skeleton.removePrefix(brand)
                if (alertSuffixes.any { tail.startsWith(it) }) return brand
            }
        }
        // 3. Literówka 1 znak (np. mBanlk, Inpoost, RevoIut) dla marek ≥ 5 znaków
        if (skeleton.length >= 5) {
            for (brand in OFFICIAL_SENDERS) {
                if (brand.length >= 5 && kotlin.math.abs(skeleton.length - brand.length) <= 1 && isEditDistance1(skeleton, brand)) {
                    return brand
                }
            }
        }
        return null
    }

    private fun isEditDistance1(a: String, b: String): Boolean {
        if (a == b) return false
        var i = 0; var j = 0; var diffs = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) { i++; j++ } else {
                diffs++
                if (diffs > 1) return false
                when {
                    a.length > b.length -> i++
                    b.length > a.length -> j++
                    else -> { i++; j++ }
                }
            }
        }
        if (i < a.length || j < b.length) diffs++
        return diffs == 1
    }

    companion object {
        const val DANGEROUS_SCORE = 8
        const val SUSPICIOUS_SCORE = 3

        /** Zwyczajne w wiadomości od firmy, o ile prowadzi na jej własną stronę. */
        private val EXPECTED_FROM_COMPANY =
            setOf(MessageSignal.ACCOUNT_THREAT, MessageSignal.PAYMENT_REQUEST, MessageSignal.PRIZE, MessageSignal.URGENCY)

        /** Małe litery, bez polskich znaków i nadmiarowych spacji — "Dopłać" i "doplac" pasują tak samo. */
        fun normalizeText(text: String): String {
            val lower = text.lowercase().replace('ł', 'l')
            val stripped = Normalizer.normalize(lower, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            return stripped.replace(Regex("\\s+"), " ")
        }

        fun normalizeSender(sender: String): String {
            val digits = sender.filter { it.isDigit() }
            return if (digits.length >= 6 && sender.none { it.isLetter() }) digits.takeLast(9) else sender.trim().lowercase()
        }

        /** Zwykły numer komórkowy (a nie nadawca alfanumeryczny typu "InPost" czy numer skrócony). */
        fun looksLikeMobileNumber(sender: String): Boolean {
            if (sender.any { it.isLetter() }) return false
            return sender.count { it.isDigit() } >= 9
        }

        private val OFFICIAL_SENDERS = setOf(
            "inpost", "allegro", "olx", "vinted", "pkobp", "ipko", "mbank", "santander",
            "pekao", "millennium", "alior", "aliorbank", "ing", "ingbank", "velobank",
            "bnpparibas", "creditagricole", "nestbank", "revolut", "wise", "blik", "dpd",
            "dhl", "orlen", "pocztapolska", "mobywatel", "mojeikp", "govpl", "zus", "hmrc",
            "tsb", "barclays", "lloyds", "halifax", "hsbc", "natwest", "nationwide", "monzo",
            "starling", "paypal", "apple", "google", "netflix", "amazon",
        )
    }
}

/** Wzorce po normalizacji (bez polskich znaków) — polskie i (od 0.30) angielskie. Celowo konserwatywne. */
internal object Patterns {
    private fun r(pattern: String) = Regex(pattern)

    private const val REQUEST_VERB = "(?<!nie )\\b(podaj|podac|przeslij|przeslac|wyslij|wyslac|przekaz|przekazac|potrzebuje|daj|wpisz)\\b"

    /** Angielskie (od 0.30): „Never share this code” / „Do not share” to ostrzeżenie banku, nie oszustwo. */
    private const val EN_REQUEST_VERB = "(?<!not |never |n't )\\b(send|share|give|tell|forward|reply with|enter|provide)\\b"

    val ALL: List<Pair<MessageSignal, List<Regex>>> = listOf(
        MessageSignal.CREDENTIALS_REQUEST to listOf(
            r("$REQUEST_VERB(?! .{0,6}\\bw (aptece|recepcji|sklepie|kasie|punkcie)\\b).{0,40}\\b(kod\\w*(?! (do|od) (domofonu|bramy|furtki|klatki|drzwi))|blik\\w*|pin\\w*|hasl\\w*|cvv)\\b"),
            r("\\b(kod\\w*|blik)\\b.{0,25}$REQUEST_VERB(?! (go |ten kod )?(w (aptece|recepcji|sklepie|kasie|punkcie)|przy odbiorze|kurierowi))"),
            // „Popros o ten kod doradce, z ktorym rozmawiasz” — fałszywa weryfikacja pracownika banku
            r("\\bweryfikacja pracownika\\b.{0,20}\\bbanku\\b|\\bkod\\w*\\b.{0,30}\\bz ktorym (obecnie |teraz )?rozmawiasz\\b"),
            r("$EN_REQUEST_VERB.{0,40}\\b(code|pin|password|passcode|otp|cvv)\\b"),
        ),
        MessageSignal.ACCOUNT_THREAT to listOf(
            r("\\b(konto|karta|rachunek|profil|usluga|numer)\\b.{0,40}\\b(zostanie|zostal[ao]?|bedzie)\\b.{0,20}\\b(zablokowan\\w*|zawieszon\\w*|usunie\\w*|wylaczon\\w*|dezaktywowan\\w*)"),
            r("\\b(zostan\\w*|zostal[ao]?|bedzie|beda)\\b.{0,20}\\b(zablokowan\\w*|zawieszon\\w*|dezaktywowan\\w*)\\b.{0,30}\\b(z powodu|braku|poniewaz|jesli)\\b"),
            r("\\b(spowoduj\\w*|skutkuj\\w*|grozi|unikn\\w*|zapobie\\w*)\\b.{0,20}\\b(zablok\\w*|blokad\\w*|zawieszeni\\w*|odlaczeni\\w*|egzekucj\\w*|konsekwencj\\w*)"),
            r("\\b(ograniczyl\\w*|zablokowal\\w*|wstrzymal\\w*) dostep\\b"),
            r("\\b(odl[ao]czeni\\w*|odlaczymy|wstrzymani\\w* dostaw\\w*) (pradu|gazu|energii|uslugi)"),
            r("\\b(potwierdz|zweryfikuj|zaktualizuj)\\w* (swoje |twoje )?(dane|konto|tozsamosc)"),
            r("\\b(account|card|service|number|profile)\\b.{0,40}\\b(will be|has been|is|was)\\b.{0,20}\\b(suspended|locked|blocked|deactivated|closed|terminated|disabled)\\b"),
            r("\\b(verify|confirm|update)\\w* (your )?(account|identity|details|information|payment)"),
        ),
        MessageSignal.FAMILY_NEW_NUMBER to listOf(
            r("\\b(mamo|tato|mama|tata|babciu|dziadku|synu|corko)\\b.{0,60}\\b(nowy numer|zgubil\\w*|(zepsul|zespul|popsul)\\w* (mi )?(sie )?telefon|stary telefon|telefon\\b.{0,25}\\b(wpadl|zepsuty|zepsul|utonal|rozbil)\\w*)"),
            r("\\bto (jest )?moj\\w* now\\w* nume?r\\w*"),
            r("\\b(mum|mom|dad|mummy|mommy|daddy|grandma|grandpa)\\b.{0,60}\\b(new number|lost my phone|broke my phone|phone (is )?broken|old phone)"),
        ),
        MessageSignal.APP_INSTALL to listOf(
            r("\\b(zainstaluj|pobierz|instaluj)\\w*\\b.{0,30}\\b(aplikacj\\w*|apk|plik)\\b"),
            r("\\.apk\\b"),
            r("(?<!\\bu |\\byou |\\bi )\\b(install|download)\\w*\\b.{0,30}\\b(app|application|apk|file)\\b"),
        ),
        MessageSignal.PAYMENT_REQUEST to listOf(
            r("\\b(doplat\\w*|doplac\\w*|niedoplat\\w*|oplat\\w* (celn\\w*|manipulacyjn\\w*|za dostaw\\w*|drogow\\w*)|zaleg\\w* (platnos\\w*|oplat\\w*|rachun\\w*|mandat\\w*))"),
            r("\\b(nieuregulowan\\w*|uregulowani\\w*|uregul\\w*|splat\\w*|splac\\w*|wplat\\w*)\\b.{0,20}\\b(naleznos\\w*|zadluzeni\\w*|zaleglosc\\w*)"),
            r("\\b(zadluzeni\\w*|zaleglosc\\w*)\\b.{0,30}\\b\\d+([,.]\\d{2})? ?(zl|pln)\\b"),
            r("\\b(uregulu\\w*|oplac\\w*)\\b.{0,30}\\b\\d+[,.]\\d{2} ?(zl|pln)\\b"),
            r("\\b(kupujacy oplacil|odbierz srodki|potwierdz odbior (pieniedzy|srodkow|platnosci)|mandat karny|nieoplacon\\w* (mandat|przejazd|e-toll))\\b"),
            r("\\b(customs (fee|charge)|redelivery fee|unpaid (toll|bill|invoice|balance|fine)|outstanding (balance|payment)|settle (your|the) (balance|payment))"),
            r("\\b(pay|settle)\\b.{0,30}([$£€] ?\\d+[.,]\\d{2}|\\d+[.,]\\d{2} ?(usd|eur|gbp))"),
        ),
        MessageSignal.URGENCY to listOf(
            r("\\b(pilne|pilnie|natychmiast\\w*|ostatnie (ostrzezenie|wezwanie|przypomnienie)|w ciagu (24|48) ?(h|godz\\w*)|dzisiaj do|jeszcze dzis|wazny \\d+ ?(h|godz\\w*))\\b"),
            r("\\b(konto|profil\\w*|dostep|dan(e|ych)|aplikacj\\w*|punkt\\w*)\\b.{0,45}\\bwygas\\w*"),
            r("\\b(urgent|immediately|final (notice|warning|reminder)|within (24|48) ?(h|hours)|act now|expires today)\\b"),
        ),
        MessageSignal.PRIZE to listOf(
            r("\\b(wygral\\w*|wygrana|nagrod\\w*|gratulacje|zwrot (podatku|srodkow|pieniedzy|z zus|z nfz)|graj (ostro|teraz|lub)|(free|darmowe) spin\\w*|kasyn\\w*|(wymien\\w*|wykorzystaj\\w*).{0,20}punkty|kwota .{0,30}wplacona na twoje konto|darmow\\w* (bon|kupon|iphone)|zaglosuj na (moja |mojego )?(cork\\w*|wnuczk\\w*|syn\\w*|dzieck\\w*))\\b"),
            r("\\b(you (have )?won|congratulations|tax refund|refund (is )?(due|pending|available)|free (gift|iphone|voucher)|vote for my (daughter|son|child))\\b"),
        ),
        MessageSignal.INVESTMENT to listOf(
            r("\\b(inwestycj\\w*|kryptowalut\\w*|bitcoin\\w*|gwarantowan\\w* zysk\\w*|zarabiaj\\w*|pasywn\\w* dochod\\w*)\\b"),
            r("\\b(crypto\\w*|guaranteed (profit|returns?)|passive income)\\b"),
        ),
        MessageSignal.JOB_OFFER to listOf(
            r("\\b(rekrutuj\\w*|oferta pracy|oferty pracy|praca (zdalna|online|dorywcza)|szukamy (osob|pracownikow))\\b"),
            r("\\b\\d+ ?(zl|pln|eur|usd) ?(/|za|na) ?(godz\\w*|h|dzien|dziennie|tydzien|tygodniowo)\\b"),
        ),
        MessageSignal.MOVE_TO_MESSENGER to listOf(
            r("\\b(napisz|napisz\\w*|napisac|napisi|wyslij|wyslac|odezwij sie|skontaktuj\\w*|dodaj|dodac)\\b.{0,40}\\b(whatsapp\\w*|telegram\\w*|tg|signal\\w*)\\b"),
            r("\\bdodaj mnie\\b.{0,15}\\bdo (znajomych|kontaktow)\\b"),
            r("\\b(wa\\.me|t\\.me|wa\\.link)/"),
            r("\\b(text|message|add|contact) me\\b.{0,15}\\b(whatsapp|telegram)\\b"),
        ),
        MessageSignal.PARCEL to listOf(
            r("\\b(paczk\\w*|przesylk\\w*|kurier\\w*|adres dostawy|dostaw\\w* wstrzyman\\w*)\\b"),
            r("\\b(parcel|package|courier|shipment|tracking number|delivery attempt)\\b"),
        ),
    )

    /** Marki, pod które najczęściej podszywają się oszuści w SMS-ach. */
    val BRAND = r("\\b(inpost|dpd|dhl|gls|poczta polska|pocztex|orlen paczka|allegro|olx|vinted|pko|mbank|santander|pekao|ing|millennium|alior|velobank|bnp paribas|pge|tauron|enea|energa|pgnig|mobywatel|mojeikp|e-recepta|pacjent\\.gov|epuap|zus|nfz|e-toll|urzad skarbowy|netflix|revolut|usps|royal mail|evri|fedex|hermes|amazon|paypal|hmrc|irs|apple|microsoft|chase|wells fargo|barclays|hsbc|lloyds|halifax|natwest|nationwide|monzo|starling|sparkasse|deutsche bank|commerzbank|mitid|danske bank|mobilepay|itsme|kbc|belfius)\\b")
}
