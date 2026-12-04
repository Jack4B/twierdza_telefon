package io.github.jack4b.shield.engine.call

/** Poziom oceny numeru z zewnętrznych baz opinii. */
enum class CallVerdictLevel { SPAM, SUSPICIOUS, NEUTRAL, SAFE }

/** Wynik z pojedynczego źródła reputacji numeru. */
data class CallSourceResult(
    val sourceId: String,
    val sourceName: String,
    val level: CallVerdictLevel,
    val negativeCount: Int = 0,
    val positiveCount: Int = 0,
    /** Skala 1..9 dla Tellows (7..9 = spam). */
    val score: Int? = null,
    val searches: Int = 0,
    val category: String? = null,
    val operatorHint: String? = null,
    val comments: List<String> = emptyList(),
)

/** Zbiorcza ocena numeru ze wszystkich odpytanych źródeł (zapisywana w cache). */
data class CombinedCallReputation(
    val number: String,
    val level: CallVerdictLevel,
    val totalReports: Int,
    val primaryCategory: String?,
    val primarySource: String?,
    val operatorHint: String?,
    val sources: List<CallSourceResult>,
    val comments: List<String>,
    val checkedAt: Long = 0L,
) {
    val isSpam: Boolean get() = level == CallVerdictLevel.SPAM
    val isWarning: Boolean get() = level == CallVerdictLevel.SPAM || level == CallVerdictLevel.SUSPICIOUS

    /** Przelicza wynik na [ReputationVerdict] dla silnika [CallScreeningEngine]. */
    fun toVerdict(): ReputationVerdict? {
        if (sources.isEmpty() || (level == CallVerdictLevel.NEUTRAL && totalReports == 0)) return null
        val src = primarySource ?: sources.first().sourceName
        return ReputationVerdict(
            source = src,
            spam = level == CallVerdictLevel.SPAM,
            votes = totalReports.coerceAtLeast(if (level == CallVerdictLevel.SPAM) 4 else 0),
            category = primaryCategory,
        )
    }
}

/**
 * Czyste parsery polskich baz reputacji numerów (OdebraćTelefon.pl / Should I Answer,
 * Nieznany-Numer.pl, Tellows.pl) oraz agregator wyników. Zero zależności Androida.
 */
object PolishCallReputation {

    const val SOURCE_ODEBRAC = "odebractelefon"
    const val SOURCE_NIEZNANY = "nieznany_numer"
    const val SOURCE_TELLOWS = "tellows"
    const val SOURCE_PHONEBLOCK = "phoneblock"

    /** Zwraca 9-cyfrowy polski numer krajowy dla `+48XXXXXXXXX`, albo `null` dla zagranicznych. */
    fun nationalPl(e164: String): String? {
        val digits = e164.filter(Char::isDigit)
        return when {
            e164.startsWith("+48") && digits.length == 11 -> digits.drop(2)
            !e164.startsWith("+") && digits.length == 9 -> digits
            else -> null
        }
    }

    /**
     * Parser strony `odebractelefon.pl/numer-telefonu/<9cyfr>` (oraz `shouldianswer.net`).
     * Wyciąga ocenę ogólną, liczbę ocen negatywnych/pozytywnych, wiodącą kategorię oraz krótkie opinie.
     */
    fun parseOdebracTelefon(html: String): CallSourceResult? {
        if (html.isBlank()) return null
        val text = htmlToText(html)
        val lower = text.lowercase()
        if ("nie znaleziono" in lower && "recenzje" !in lower) return null

        val neg = ODEBRAC_NEG.find(lower)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val pos = ODEBRAC_POS.find(lower)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val neu = ODEBRAC_NEU.find(lower)?.groupValues?.get(1)?.toIntOrNull() ?: 0

        val overallNeg = ODEBRAC_OVERALL_NEG.containsMatchIn(text) ||
            "ma negatywne opinie" in lower ||
            "negative rating" in lower
        val overallPos = ODEBRAC_OVERALL_POS.containsMatchIn(text) ||
            "ma pozytywne opinie" in lower ||
            "positive rating" in lower

        // Kategorie: np. "159x Oszustwo 46x Usługi finansowe 40x Telemarketer"
        val categories = ODEBRAC_CATEGORY.findAll(text)
            .mapNotNull { m ->
                val count = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                val rawCat = m.groupValues[2].trim()
                if (rawCat.lowercase() in IGNORED_CATEGORY_LABELS) null else count to rawCat
            }
            .sortedByDescending { it.first }
            .toList()
        val topCategory = categories.firstOrNull()?.second ?: detectCategoryKeyword(lower)

        val effectiveNeg = maxOf(neg, if (overallNeg && categories.isNotEmpty()) categories.sumOf { it.first } else 0)
        if (effectiveNeg == 0 && pos == 0 && neu == 0 && !overallNeg && !overallPos) {
            return CallSourceResult(
                sourceId = SOURCE_ODEBRAC,
                sourceName = "OdebraćTelefon.pl",
                level = CallVerdictLevel.NEUTRAL,
            )
        }

        val scamCategory = topCategory?.lowercase()?.let { c ->
            SCAM_CATEGORY_HINTS.any { it in c }
        } == true

        val level = when {
            (overallNeg || effectiveNeg >= 3) && (effectiveNeg >= 3 || (overallNeg && (effectiveNeg >= 2 || scamCategory))) -> CallVerdictLevel.SPAM
            overallNeg || effectiveNeg in 1..2 -> CallVerdictLevel.SUSPICIOUS
            overallPos && pos >= 2 && effectiveNeg == 0 -> CallVerdictLevel.SAFE
            else -> CallVerdictLevel.NEUTRAL
        }

        val comments = extractOdebracComments(html)
        return CallSourceResult(
            sourceId = SOURCE_ODEBRAC,
            sourceName = "OdebraćTelefon.pl",
            level = level,
            negativeCount = effectiveNeg,
            positiveCount = pos,
            category = topCategory,
            comments = comments,
        )
    }

    /**
     * Parser strony `nieznany-numer.pl/Numer/<9cyfr>`.
     * Wyciąga reputację, liczbę wyszukań i komentarzy, intensywność, operatora i ostatnie komentarze.
     */
    fun parseNieznanyNumer(html: String): CallSourceResult? {
        if (html.isBlank()) return null
        val text = htmlToText(html)
        val lower = text.lowercase()
        if ("nieznany-numer" !in lower && "reputacja numeru" !in lower && "liczba wyszukań" !in lower) return null

        val rep = NIEZNANY_REP.find(text)?.groupValues?.get(1)?.trim()?.lowercase()
        val searches = NIEZNANY_SEARCHES.find(text)?.groupValues?.get(1)?.digitsToInt() ?: 0
        val commentsCount = NIEZNANY_COMMENTS.find(text)?.groupValues?.get(1)?.digitsToInt() ?: 0
        val intensity = NIEZNANY_INTENSITY.find(text)?.groupValues?.get(1)?.trim()?.lowercase()
        val operatorHint = (NIEZNANY_OPERATOR_HTML.find(html)?.groupValues?.get(1)
            ?: NIEZNANY_OPERATOR.find(text)?.groupValues?.get(1))
            ?.trim()
            ?.takeIf { it.length in 2..30 }

        val isNeg = rep != null && ("negatyw" in rep || "irytuj" in rep || "niebezpiecz" in rep || "oszust" in rep)
        val isPos = rep != null && ("pozytyw" in rep || "bezpiecz" in rep)
        val highIntensity = intensity != null && ("wysoka" in intensity || "bardzo" in intensity)
        val fraudBanner = "kojarzony z oszustwami" in lower || "może być niebezpieczny" in lower

        val category = when {
            "kojarzony z oszustwami" in lower -> "Oszustwo"
            "telemarketing" in lower || "telemarketer" in lower -> "Telemarketer"
            "windykac" in lower || "dług" in lower -> "Windykacja"
            "ankiet" in lower -> "Ankieta / call center"
            rep != null && "irytuj" in rep -> "Irytujący / spam"
            else -> detectCategoryKeyword(lower)
        }

        val level = when {
            isNeg && (commentsCount >= 2 || searches >= 200 || highIntensity || fraudBanner) -> CallVerdictLevel.SPAM
            fraudBanner && (commentsCount >= 1 || searches >= 100) -> CallVerdictLevel.SPAM
            isNeg || (highIntensity && commentsCount >= 1 && !isPos) -> CallVerdictLevel.SUSPICIOUS
            isPos && commentsCount >= 2 && !isNeg -> CallVerdictLevel.SAFE
            else -> CallVerdictLevel.NEUTRAL
        }

        val comments = extractNieznanyComments(html)
        return CallSourceResult(
            sourceId = SOURCE_NIEZNANY,
            sourceName = "Nieznany-Numer.pl",
            level = level,
            negativeCount = if (isNeg || fraudBanner) commentsCount.coerceAtLeast(if (fraudBanner) 2 else 1) else 0,
            positiveCount = if (isPos) commentsCount.coerceAtLeast(1) else 0,
            searches = searches,
            category = if (level == CallVerdictLevel.SPAM || level == CallVerdictLevel.SUSPICIOUS) category else null,
            operatorHint = operatorHint,
            comments = comments,
        )
    }

    /**
     * Parser Tellows — obsługuje zarówno JSON API (`/basic/num/<n>?json=1`), jak i stronę HTML `tellows.pl/num/<n>`.
     */
    fun parseTellows(body: String): CallSourceResult? {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("{")) parseTellowsJson(trimmed) else parseTellowsHtml(trimmed)
    }

    private fun parseTellowsJson(json: String): CallSourceResult? {
        val score = TELLOWS_JSON_SCORE.find(json)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val comments = TELLOWS_JSON_COMMENTS.find(json)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val searches = TELLOWS_JSON_SEARCHES.find(json)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val callerName = TELLOWS_JSON_CALLER.find(json)?.groupValues?.get(1)?.unescapeJson()?.takeIf { it.isNotBlank() && it != "null" }
        val callerType = TELLOWS_JSON_TYPE.find(json)?.groupValues?.get(1)?.unescapeJson()?.takeIf { it.isNotBlank() && it != "null" }
        val category = callerName ?: callerType
        return buildTellowsResult(score, comments, searches, category, emptyList())
    }

    private fun parseTellowsHtml(html: String): CallSourceResult? {
        val score = TELLOWS_HTML_SCORE_IMG.find(html)?.groupValues?.get(1)?.toIntOrNull()
            ?: TELLOWS_HTML_SCORE_TEXT.find(htmlToText(html))?.groupValues?.get(1)?.toIntOrNull()
            ?: return null
        val text = htmlToText(html)
        val comments = TELLOWS_HTML_COMMENTS.find(text)?.groupValues?.get(1)?.digitsToInt() ?: 0
        val searches = TELLOWS_HTML_SEARCHES.find(text)?.groupValues?.get(1)?.digitsToInt() ?: 0
        val category = TELLOWS_HTML_TYPE.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.length in 3..45 }
            ?: detectCategoryKeyword(text.lowercase())
        return buildTellowsResult(score, comments, searches, category, emptyList())
    }

    private fun buildTellowsResult(
        score: Int,
        commentsCount: Int,
        searches: Int,
        category: String?,
        comments: List<String>,
    ): CallSourceResult {
        val clamped = score.coerceIn(1, 9)
        val level = when {
            clamped >= 7 -> CallVerdictLevel.SPAM
            clamped == 6 -> CallVerdictLevel.SUSPICIOUS
            clamped <= 3 && commentsCount >= 1 -> CallVerdictLevel.SAFE
            else -> CallVerdictLevel.NEUTRAL
        }
        return CallSourceResult(
            sourceId = SOURCE_TELLOWS,
            sourceName = "Tellows.pl",
            level = level,
            negativeCount = if (clamped >= 6) commentsCount.coerceAtLeast(if (clamped >= 7) 3 else 1) else 0,
            positiveCount = if (clamped <= 3) commentsCount.coerceAtLeast(1) else 0,
            score = clamped,
            searches = searches,
            category = category,
            comments = comments,
        )
    }

    /** Łączy wyniki z wielu baz w jeden czytelny werdykt. */
    fun combine(number: String, results: List<CallSourceResult>, checkedAt: Long = 0L): CombinedCallReputation {
        if (results.isEmpty()) {
            return CombinedCallReputation(
                number = number,
                level = CallVerdictLevel.NEUTRAL,
                totalReports = 0,
                primaryCategory = null,
                primarySource = null,
                operatorHint = null,
                sources = emptyList(),
                comments = emptyList(),
                checkedAt = checkedAt,
            )
        }
        val spamSources = results.filter { it.level == CallVerdictLevel.SPAM }
        val suspiciousSources = results.filter { it.level == CallVerdictLevel.SUSPICIOUS }
        val safeSources = results.filter { it.level == CallVerdictLevel.SAFE }

        val level = when {
            spamSources.isNotEmpty() -> CallVerdictLevel.SPAM
            suspiciousSources.size >= 2 -> CallVerdictLevel.SPAM
            suspiciousSources.isNotEmpty() -> CallVerdictLevel.SUSPICIOUS
            safeSources.isNotEmpty() -> CallVerdictLevel.SAFE
            else -> CallVerdictLevel.NEUTRAL
        }

        val ranked = results.sortedWith(
            compareByDescending<CallSourceResult> {
                when (it.level) {
                    CallVerdictLevel.SPAM -> 3
                    CallVerdictLevel.SUSPICIOUS -> 2
                    CallVerdictLevel.SAFE -> 1
                    CallVerdictLevel.NEUTRAL -> 0
                }
            }.thenByDescending { it.negativeCount }.thenByDescending { it.searches },
        )

        val totalReports = results.sumOf {
            when (it.level) {
                CallVerdictLevel.SPAM, CallVerdictLevel.SUSPICIOUS -> it.negativeCount
                CallVerdictLevel.SAFE -> it.positiveCount
                CallVerdictLevel.NEUTRAL -> 0
            }
        }
        val primary = ranked.firstOrNull { it.level == level } ?: ranked.first()
        val primaryCategory = ranked.firstNotNullOfOrNull { it.category?.takeIf(String::isNotBlank) }
        val operatorHint = results.firstNotNullOfOrNull { it.operatorHint?.takeIf(String::isNotBlank) }
        val comments = linkedSetOf<String>()
        ranked.forEach { src ->
            src.comments.forEach { c ->
                if (comments.size < 4 && c.length >= 8) comments += c
            }
        }
        return CombinedCallReputation(
            number = number,
            level = level,
            totalReports = totalReports,
            primaryCategory = primaryCategory,
            primarySource = primary.sourceName,
            operatorHint = operatorHint,
            sources = ranked,
            comments = comments.toList(),
            checkedAt = checkedAt,
        )
    }

    /**
     * Mapuje polską kategorię i komentarze na kod oceny PhoneBlock (`G_FRAUD`, `E_ADVERTISING`,
     * `C_PING`, `D_POLL`, `F_GAMBLE`, `B_MISSED`) — do 1-tap lub automatycznego zgłoszenia.
     */
    fun suggestPhoneBlockRating(category: String?, comments: List<String> = emptyList()): String {
        val blob = buildString {
            category?.let { append(it).append(' ') }
            comments.take(3).forEach { append(it).append(' ') }
        }.lowercase()
        return when {
            listOf("oszust", "wyłudz", "scam", "fraud", "phish", "bank", "pesel", "blik", "kredyt", "bitcoin", "krypto").any { it in blob } -> "G_FRAUD"
            listOf("głuch", "ping", "wangiri", "automat", "bot", "rozłącz", "1 sygnał").any { it in blob } -> "C_PING"
            listOf("ankiet", "sondaż", "badani", "poll").any { it in blob } -> "D_POLL"
            listOf("loteri", "wygran", "kasyno", "konkurs", "gamble").any { it in blob } -> "F_GAMBLE"
            listOf("telemarket", "reklam", "ofert", "fotowoltaik", "call center", "sprzedaż", "staw", "pokaz", "ubezpiecz", "finans").any { it in blob } -> "E_ADVERTISING"
            else -> "B_MISSED"
        }
    }

    internal fun htmlToText(html: String): String = html
        .replace(SCRIPT_OR_STYLE, " ")
        .replace(HTML_TAG, " ")
        .let(::decodeEntities)
        .replace(MULTI_SPACE, " ")
        .trim()

    private fun decodeEntities(s: String): String = s
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace(NUMERIC_ENTITY) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 32..0x10FFFF) String(Character.toChars(code)) else " "
        }

    private fun extractOdebracComments(html: String): List<String> {
        val out = linkedSetOf<String>()
        ODEBRAC_COMMENT_HTML.findAll(html).forEach { m ->
            val clean = cleanComment(htmlToText(m.groupValues[1]))
            if (clean != null) out += clean
            if (out.size >= 3) return out.toList()
        }
        return out.toList()
    }

    private fun extractNieznanyComments(html: String): List<String> {
        val out = linkedSetOf<String>()
        NIEZNANY_COMMENT_HTML.findAll(html).forEach { m ->
            val clean = cleanComment(htmlToText(m.groupValues[1]))
            if (clean != null) out += clean
            if (out.size >= 3) return out.toList()
        }
        return out.toList()
    }

    private fun cleanComment(raw: String): String? {
        val s = raw.trim()
        if (s.length < 10) return null
        val lower = s.lowercase()
        if (COMMENT_NOISE.any { it in lower }) return null
        return if (s.length > 160) s.take(157).trimEnd() + "…" else s
    }

    private fun detectCategoryKeyword(lower: String): String? = when {
        "oszustwo" in lower || "wyłudzen" in lower || "scam" in lower -> "Oszustwo"
        "telemarketer" in lower || "telemarketing" in lower -> "Telemarketer"
        "call center" in lower -> "Call center"
        "automat" in lower || "spam bot" in lower -> "Automat / bot"
        "windykac" in lower || "ściąganie długów" in lower -> "Windykacja"
        "usługi finansowe" in lower -> "Usługi finansowe"
        "głuchy telefon" in lower -> "Głuchy telefon"
        "niechciany telefon" in lower -> "Niechciany telefon"
        else -> null
    }

    private fun String.digitsToInt(): Int = filter(Char::isDigit).toIntOrNull() ?: 0

    private fun String.unescapeJson(): String = replace("\\\"", "\"").replace("\\/", "/")

    private val SCRIPT_OR_STYLE = Regex("<(script|style|noscript)[^>]*>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE)
    private val HTML_TAG = Regex("<[^>]+>")
    private val MULTI_SPACE = Regex("\\s+")
    private val NUMERIC_ENTITY = Regex("&#(\\d+);")

    private val ODEBRAC_NEG = Regex("""(\d+)\s*x\s*(?:negatywn\w*|negative)""")
    private val ODEBRAC_POS = Regex("""(\d+)\s*x\s*(?:pozytywn\w*|positive)""")
    private val ODEBRAC_NEU = Regex("""(\d+)\s*x\s*(?:neutraln\w*|neutral)""")
    private val ODEBRAC_OVERALL_NEG = Regex("""\b(?:NEGATYWNA|NEGATIVE)\b""")
    private val ODEBRAC_OVERALL_POS = Regex("""\b(?:POZYTYWNA|POSITIVE)\b""")
    private val ODEBRAC_CATEGORY = Regex("""(\d+)\s*x\s*([A-ZĄĆĘŁŃÓŚŹŻ][a-ząćęłńóśźżA-ZĄĆĘŁŃÓŚŹŻ ]{2,26})""")
    private val IGNORED_CATEGORY_LABELS = setOf("negatywna", "pozytywna", "neutralna", "negative", "positive", "neutral", "inne", "other")
    private val SCAM_CATEGORY_HINTS = listOf("oszustw", "scam", "fraud", "automat", "telemarket", "niechcian", "call center", "złoś", "głuch")

    private val NIEZNANY_REP = Regex("""Reputacja\s+numeru\s*:\s*([A-Za-zĄĆĘŁŃÓŚŹŻąćęłńóśźż ]{3,24})""", RegexOption.IGNORE_CASE)
    private val NIEZNANY_SEARCHES = Regex("""(?:Liczba\s+wyszukań|wyszukiwany\s+by[łl])\s*:?\s*([\d\s\u00A0]{1,12})""", RegexOption.IGNORE_CASE)
    private val NIEZNANY_COMMENTS = Regex("""(?:Liczba\s+komentarzy|posiada)\s*:?\s*([\d\s\u00A0]{1,8})(?:\s*komentarz)?""", RegexOption.IGNORE_CASE)
    private val NIEZNANY_INTENSITY = Regex("""Intensywność\s+połączeń\s*:\s*([A-Za-zĄĆĘŁŃÓŚŹŻąćęłńóśźż ]{3,24})""", RegexOption.IGNORE_CASE)
    private val NIEZNANY_OPERATOR_HTML = Regex("""w\s+sieci\s+([^<.\r\n]{2,28})""", RegexOption.IGNORE_CASE)
    private val NIEZNANY_OPERATOR = Regex("""w\s+sieci\s+([A-Z0-9][A-Za-z0-9._-]{1,18}(?:\s+[A-Z0-9][A-Za-z0-9._-]{1,14})?)""")

    private val TELLOWS_JSON_SCORE = Regex(""""score"\s*:\s*"?(\d+)"?""")
    private val TELLOWS_JSON_COMMENTS = Regex(""""comments"\s*:\s*"?(\d+)"?""")
    private val TELLOWS_JSON_SEARCHES = Regex(""""searches"\s*:\s*"?(\d+)"?""")
    private val TELLOWS_JSON_CALLER = Regex(""""callerName"\s*:\s*"([^"]*)"""")
    private val TELLOWS_JSON_TYPE = Regex(""""name"\s*:\s*"([^"]{3,40})"""")

    private val TELLOWS_HTML_SCORE_IMG = Regex("""score[/_-](\d)\.(?:png|jpg|svg|webp)""", RegexOption.IGNORE_CASE)
    private val TELLOWS_HTML_SCORE_TEXT = Regex("""tellows\s+score\s*(?:dla\s+\d+\s*)?:?\s*(\d)""", RegexOption.IGNORE_CASE)
    private val TELLOWS_HTML_COMMENTS = Regex("""(\d[\d\s]{0,6})\s*(?:komentarz|opinii|comments)""", RegexOption.IGNORE_CASE)
    private val TELLOWS_HTML_SEARCHES = Regex("""(\d[\d\s]{0,8})\s*(?:wyszuka|search)""", RegexOption.IGNORE_CASE)
    private val TELLOWS_HTML_TYPE = Regex("""Rodzaj\s+połączenia\s*:\s*([A-Za-zĄĆĘŁŃÓŚŹŻąćęłńóśźż /]{3,40})""", RegexOption.IGNORE_CASE)

    private val ODEBRAC_COMMENT_HTML = Regex("""<div[^>]*class="[^"]*(?:review_comment|comment_body|review-text|review_text)[^"]*"[^>]*>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
    private val NIEZNANY_COMMENT_HTML = Regex("""<(?:p|div)[^>]*class="[^"]*(?:comment[-_]?text|comment[-_]?body|comment[-_]?content|komentarz)[^"]*"[^>]*>([\s\S]*?)</(?:p|div)>""", RegexOption.IGNORE_CASE)

    private val COMMENT_NOISE = listOf("polityka prywatności", "ciasteczka", "cookies", "wszelkie prawa zastrzeżone", "zostaw komentarz", "akceptuję reguły")
}
