package io.github.jack4b.shield.engine.web

/**
 * Filtr stron (jak uBlock Origin / AdGuard, bez skryptletów): reguły sieciowe ABP/uBO (`||host^`, ścieżki, wyrażenia
 * regularne, opcje `$third-party`, typy zasobów, `domain=`, `important`, wyjątki `@@`) i kosmetyczne (`##selektor`,
 * `domena##selektor`, `#@#`, `$generichide` / `$elemhide`). Używany przez filtrowanie HTTPS Tarczy dla Windows:
 * zablokowane żądania nie wychodzą do serwera, a ukrywane elementy trafiają do arkusza CSS dołączanego do strony.
 *
 * Pomijane (świadomie): skryptlety `##+js`, filtry HTML `##^`, proceduralne selektory (`:has-text`, `:upward`…),
 * wstrzykiwanie CSS (`#$#`), `$csp`, `$removeparam`, `$popup` — wymagałyby wykonywania kodu w stronie.
 */
class WebFilter private constructor(
    private val byToken: Map<String, List<NetRule>>,
    private val untokenized: List<NetRule>,
    private val exceptionsByToken: Map<String, List<NetRule>>,
    private val exceptionsUntokenized: List<NetRule>,
    private val genericHide: List<GenericSelector>,
    private val specificHide: Map<String, List<GenericSelector>>,
    private val specificStyles: Map<String, List<StyleRule>>,
    private val genericExceptions: Set<String>,
    private val specificExceptions: Map<String, Set<String>>,
    private val noGenericHide: List<NetRule>,
    private val noElemHide: List<NetRule>,
    val networkRules: Int,
    val cosmeticRules: Int,
    val skipped: Int,
) {
    /** Typ zasobu (z nagłówka `Sec-Fetch-Dest` przeglądarki). */
    enum class Type { DOCUMENT, SUBDOCUMENT, SCRIPT, IMAGE, STYLESHEET, XHR, MEDIA, FONT, OBJECT, PING, WEBSOCKET, OTHER }

    data class Request(val url: String, val type: Type, val pageHost: String?) {
        internal val lower = url.lowercase()
        internal val host: String = lower.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
        internal val thirdParty: Boolean = pageHost != null && site(host) != site(pageHost.lowercase())
    }

    data class Match(val rule: String)

    /** Czy zablokować żądanie; null = przepuść. */
    fun match(req: Request): Match? {
        val tokens = tokensOf(req.lower)
        var hit: NetRule? = null
        fun scan(rules: List<NetRule>) {
            for (r in rules) if ((hit == null || (r.important && !hit!!.important)) && r.matches(req)) hit = r
        }
        tokens.forEach { t -> byToken[t]?.let(::scan) }
        scan(untokenized)
        val block = hit ?: return null
        if (block.important) return Match(block.text)
        tokens.forEach { t -> exceptionsByToken[t]?.forEach { if (it.matches(req)) return null } }
        exceptionsUntokenized.forEach { if (it.matches(req)) return null }
        return Match(block.text)
    }

    /** Arkusz CSS ukrywający reklamy i nakładki na stronie [host] (każdy selektor osobno — błędny nie psuje pozostałych). */
    fun cosmeticCss(host: String): String {
        val h = host.lowercase()
        val page = Request("https://$h/", Type.DOCUMENT, h)
        if (noElemHide.any { it.matches(page) }) return ""
        val exceptions = genericExceptions + suffixes(h).flatMap { specificExceptions[it].orEmpty() }
        val out = StringBuilder()
        val seen = HashSet<String>()
        fun add(sel: String) {
            if (sel !in exceptions && seen.add(sel)) out.append(sel).append("{display:none!important}\n")
        }
        suffixes(h).forEach { d ->
            specificHide[d]?.forEach { g ->
                if (g.excluded.none { h == it || h.endsWith(".$it") }) add(g.selector)
            }
        }
        if (noGenericHide.none { it.matches(page) }) {
            genericHide.forEach { g -> if (g.excluded.none { h == it || h.endsWith(".$it") }) add(g.selector) }
        }
        val seenStyle = HashSet<String>()
        suffixes(h).forEach { d ->
            specificStyles[d]?.forEach { sr ->
                if (sr.excluded.none { h == it || h.endsWith(".$it") } && seenStyle.add(sr.cssRule)) {
                    out.append(sr.cssRule).append('\n')
                }
            }
        }
        return out.toString()
    }

    // ---------------------------------------------------------------- reguła sieciowa

    internal class NetRule(
        val text: String,
        private val regex: Regex,
        val important: Boolean,
        private val thirdParty: Boolean?,
        private val types: Set<Type>?,
        private val notTypes: Set<Type>,
        private val domains: Set<String>,
        private val notDomains: Set<String>,
    ) {
        fun matches(req: Request): Boolean {
            if (thirdParty != null && req.pageHost != null && thirdParty != req.thirdParty) return false
            if (types != null && req.type !in types) return false
            if (req.type in notTypes) return false
            if (domains.isNotEmpty() || notDomains.isNotEmpty()) {
                val page = req.pageHost?.lowercase() ?: req.host
                if (notDomains.any { page == it || page.endsWith(".$it") }) return false
                if (domains.isNotEmpty() && domains.none { page == it || page.endsWith(".$it") }) return false
            }
            return regex.containsMatchIn(req.lower)
        }
    }

    internal class GenericSelector(val selector: String, val excluded: Set<String>)
    internal class StyleRule(val cssRule: String, val excluded: Set<String>)

    class Builder {
        private val byToken = HashMap<String, MutableList<NetRule>>()
        private val untokenized = mutableListOf<NetRule>()
        private val exByToken = HashMap<String, MutableList<NetRule>>()
        private val exUntokenized = mutableListOf<NetRule>()
        private val generic = mutableListOf<GenericSelector>()
        private val specific = HashMap<String, MutableList<GenericSelector>>()
        private val styles = HashMap<String, MutableList<StyleRule>>()
        private val genericEx = HashSet<String>()
        private val specificEx = HashMap<String, MutableSet<String>>()
        private val noGeneric = mutableListOf<NetRule>()
        private val noElem = mutableListOf<NetRule>()
        private var net = 0
        private var cosmetic = 0
        private var skipped = 0

        fun addList(text: String): Builder = apply { text.lineSequence().forEach(::addLine) }

        fun addLine(raw: String) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith('!') || line.startsWith('[') || line.startsWith('#') && !line.startsWith("##") && !line.startsWith("#@#")) return
            if (cosmeticMarker(line) != null) addCosmetic(line) else addNetwork(line)
        }

        private fun cosmeticMarker(line: String): String? {
            // Reguła kosmetyczna nigdy nie zaczyna się od „/” ani „@@” (domena tak nie wygląda), a sieciowa z „##”
            // w wyrażeniu regularnym — tak.
            if (line.startsWith("/") || line.startsWith("@@")) return null
            return listOf("#@#", "#$#", "#@$#", "#?#", "#@?#", "#%#", "#@%#", "\$\$", "\$@\$", "##").firstOrNull { it in line }
        }

        private fun addCosmetic(line: String) {
            val marker = cosmeticMarker(line)!!
            val domainsPart = line.substringBefore(marker)
            val body = line.substringAfter(marker).trim()
            if (body.isEmpty() || body.startsWith("+js") || body.startsWith("^")) return skip()

            val domains = domainsPart.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            val positive = domains.filterNot { it.startsWith('~') }
            val negative = domains.filter { it.startsWith('~') }.map { it.drop(1) }.toSet()
            if (positive.any { '*' in it || '/' in it }) return skip()

            // 1. Bezpieczne reguły czystego CSS z AdGuard: `domena#$#selektor { deklaracje }` (np. odblokowanie przewijania / rozmycia RODO)
            if (marker == "#$#") {
                if (positive.isEmpty() || '{' !in body || !body.endsWith('}')) return skip()
                val sel = body.substringBefore('{').trim()
                val decl = body.substringAfter('{').dropLast(1).trim()
                if (sel.isEmpty() || decl.isEmpty() || UNSUPPORTED_CSS.any { it in sel } || !isSafeCssDeclaration(decl)) return skip()
                cosmetic++
                val rule = StyleRule("$sel{$decl}", negative)
                positive.forEach { styles.getOrPut(it) { mutableListOf() } += rule }
                return
            }

            if (marker != "##" && marker != "#@#") return skip()

            // 2. Bezpieczne reguły czystego CSS z uBO: `domena##selektor:style(deklaracje)`
            val styleIdx = body.indexOf(":style(")
            if (marker == "##" && styleIdx > 0 && body.endsWith(')')) {
                val sel = body.substring(0, styleIdx).trim()
                val decl = body.substring(styleIdx + 7, body.length - 1).trim()
                if (positive.isEmpty() || sel.isEmpty() || decl.isEmpty() || UNSUPPORTED_CSS.any { it in sel } || !isSafeCssDeclaration(decl)) return skip()
                cosmetic++
                val rule = StyleRule("$sel{$decl}", negative)
                positive.forEach { styles.getOrPut(it) { mutableListOf() } += rule }
                return
            }

            if (UNSUPPORTED_CSS.any { it in body } || ":style(" in body) return skip()
            cosmetic++
            if (marker == "#@#") {
                if (positive.isEmpty()) genericEx += body else positive.forEach { specificEx.getOrPut(it) { HashSet() } += body }
            } else if (positive.isEmpty()) {
                generic += GenericSelector(body, negative)
            } else {
                val entry = GenericSelector(body, negative)
                positive.forEach { specific.getOrPut(it) { mutableListOf() } += entry }
            }
        }

        private fun isSafeCssDeclaration(decl: String): Boolean {
            val lower = decl.lowercase()
            return "url(" !in lower &&
                "@import" !in lower &&
                "expression(" !in lower &&
                "javascript:" !in lower &&
                "behavior:" !in lower &&
                "-moz-binding" !in lower &&
                '{' !in decl &&
                '}' !in decl
        }

        private fun addNetwork(line: String) {
            val exception = line.startsWith("@@")
            var body = if (exception) line.drop(2) else line
            var options = ""
            // Wyrażenie regularne to „/…/” (ewentualnie z opcjami po „$”), a nie każdy wzorzec zaczynający się od „/”
            // (`/p/tm.js?`, `/gpt.js${'$'}script` to zwykłe ścieżki — pomyłka blokowała całe strony).
            val lastSlash = body.lastIndexOf('/')
            val isRegex = body.startsWith('/') && lastSlash > 1 && (lastSlash == body.length - 1 || body[lastSlash + 1] == '$')
            val dollar = if (isRegex) body.indexOf('$', lastSlash) else body.lastIndexOf('$')
            if (dollar >= 0) {
                options = body.substring(dollar + 1)
                body = body.substring(0, dollar)
            }
            var important = false
            var third: Boolean? = null
            var types: MutableSet<Type>? = null
            val notTypes = HashSet<Type>()
            val domains = HashSet<String>()
            val notDomains = HashSet<String>()
            var generichide = false
            var elemhide = false
            for (o in options.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }) {
                val neg = o.startsWith('~')
                val name = o.removePrefix("~")
                when {
                    name == "third-party" || name == "3p" -> third = !neg
                    name == "first-party" || name == "1p" -> third = neg
                    name == "important" -> important = true
                    // Przekierowanie na „pusty” zasób = po prostu blokada; wielkość liter — adres i tak porównywany małymi literami.
                    name == "match-case" || name == "all" || name.startsWith("redirect") -> {}
                    name.startsWith("domain=") || name.startsWith("from=") -> name.substringAfter('=').split('|').forEach { d ->
                        if (d.startsWith('~')) notDomains += d.drop(1) else domains += d
                    }
                    name == "generichide" || name == "ghide" -> generichide = true
                    name == "elemhide" || name == "ehide" -> elemhide = true
                    TYPE_NAMES.containsKey(name) -> {
                        val t = TYPE_NAMES.getValue(name)
                        if (neg) notTypes += t else (types ?: HashSet<Type>().also { types = it }) += t
                    }
                    else -> return skip() // popup, csp, removeparam, denyallow, header, document, specifichide…
                }
            }
            if (body.isEmpty() || body == "*" || body == "|" || body == "||") {
                if (!(exception && (generichide || elemhide))) return skip()
            }
            if (domains.any { '*' in it }) return skip()
            val regex = (if (isRegex) runCatching { Regex(body.substring(1, body.lastIndexOf('/')), RegexOption.IGNORE_CASE) }.getOrNull() else toRegex(body.lowercase())) ?: return skip()
            val rule = NetRule(line, regex, important, third, types, notTypes, domains, notDomains)
            net++
            when {
                exception && generichide -> noGeneric += rule
                exception && elemhide -> noElem += rule
                else -> {
                    val token = if (isRegex) null else tokenFor(body.lowercase())
                    val (map, list) = if (exception) exByToken to exUntokenized else byToken to untokenized
                    if (token == null) list += rule else map.getOrPut(token) { mutableListOf() } += rule
                }
            }
        }

        private fun skip() {
            skipped++
        }

        fun build() = WebFilter(byToken, untokenized, exByToken, exUntokenized, generic, specific, styles, genericEx, specificEx, noGeneric, noElem, net, cosmetic, skipped)
    }

    companion object {
        private val UNSUPPORTED_CSS = listOf(
            ":-abp-", ":has-text(", ":contains(", ":xpath(", ":upward(", ":remove(", ":matches-css", ":min-text-length(",
            ":watch-attr(", ":matches-path(", ":others(", ":if(", ":if-not(", ":nth-ancestor(", ":matches-attr(", ":matches-prop(",
            ":remove-attr(", ":remove-class(", ":matches-media(", ":shadow(", ":spath(",
        )

        private val TYPE_NAMES = mapOf(
            "script" to Type.SCRIPT, "image" to Type.IMAGE, "stylesheet" to Type.STYLESHEET, "css" to Type.STYLESHEET,
            "xmlhttprequest" to Type.XHR, "xhr" to Type.XHR, "subdocument" to Type.SUBDOCUMENT, "frame" to Type.SUBDOCUMENT,
            "media" to Type.MEDIA, "font" to Type.FONT, "object" to Type.OBJECT, "ping" to Type.PING, "beacon" to Type.PING,
            "websocket" to Type.WEBSOCKET, "other" to Type.OTHER,
        )

        /** Typ z nagłówka `Sec-Fetch-Dest`. */
        fun typeFromFetchDest(dest: String?): Type = when (dest?.lowercase()) {
            "document" -> Type.DOCUMENT
            "iframe", "frame", "fencedframe" -> Type.SUBDOCUMENT
            "script", "worker", "sharedworker", "serviceworker", "audioworklet", "paintworklet" -> Type.SCRIPT
            "image" -> Type.IMAGE
            "style" -> Type.STYLESHEET
            "empty" -> Type.XHR
            "audio", "video", "track" -> Type.MEDIA
            "font" -> Type.FONT
            "object", "embed" -> Type.OBJECT
            "report" -> Type.PING
            else -> Type.OTHER
        }

        /** Wzorzec ABP → wyrażenie regularne. */
        internal fun toRegex(p: String): Regex? = runCatching {
            val sb = StringBuilder()
            var i = 0
            var s = p
            if (s.startsWith("||")) {
                sb.append("^[a-z][a-z0-9+.-]*://(?:[^/?#]*\\.)?")
                s = s.drop(2)
            } else if (s.startsWith("|")) {
                sb.append('^')
                s = s.drop(1)
            }
            val endAnchor = s.endsWith("|")
            if (endAnchor) s = s.dropLast(1)
            while (i < s.length) {
                when (val c = s[i]) {
                    '*' -> sb.append(".*")
                    '^' -> sb.append("(?:[^a-z0-9_.%-]|$)")
                    else -> if (c.isLetterOrDigit()) sb.append(c) else sb.append('\\').append(c)
                }
                i++
            }
            if (endAnchor) sb.append('$')
            Regex(sb.toString())
        }.getOrNull()

        private fun isTok(c: Char) = c in 'a'..'z' || c in '0'..'9' || c == '%'

        /** Słowo z wzorca, które na pewno wystąpi w adresie jako całe słowo (indeks jak w uBO/ABP); null = brak. */
        internal fun tokenFor(p: String): String? {
            var best: String? = null
            var i = 0
            while (i < p.length) {
                if (!isTok(p[i])) { i++; continue }
                val start = i
                while (i < p.length && isTok(p[i])) i++
                val tok = p.substring(start, i)
                val before = if (start == 0) null else p[start - 1]
                val after = if (i >= p.length) null else p[i]
                // Słowo ograniczone z obu stron znakiem dosłownym, „^” albo kotwicą „|”. Na brzegu wzorca bez kotwicy
                // albo obok „*” słowo w adresie może być dłuższe — wtedy nie nadaje się do indeksu.
                val bounded = before != null && before != '*' && after != null && after != '*'
                if (tok.length >= 3 && bounded && tok !in COMMON && (best == null || tok.length > best.length)) best = tok
            }
            return best
        }

        private val COMMON = setOf("http", "https", "www", "com")

        internal fun tokensOf(url: String): Set<String> {
            val out = HashSet<String>()
            var i = 0
            while (i < url.length) {
                if (!isTok(url[i])) { i++; continue }
                val s = i
                while (i < url.length && isTok(url[i])) i++
                if (i - s >= 3) out += url.substring(s, i)
            }
            return out
        }

        internal fun suffixes(host: String): List<String> {
            val parts = host.split('.')
            return (0 until parts.size - 1).map { parts.drop(it).joinToString(".") } + host.takeIf { '.' !in it }.let { listOfNotNull(it) }
        }

        /** Domena „strony” do oceny third-party: ostatnie dwie etykiety (lub trzy dla com.pl, co.uk…). */
        internal fun site(host: String): String {
            val p = host.split('.')
            if (p.size <= 2) return host
            val two = p.takeLast(2).joinToString(".")
            return if (p[p.size - 2] in SECOND_LEVEL) p.takeLast(3).joinToString(".") else two
        }

        private val SECOND_LEVEL = setOf("com", "co", "org", "net", "gov", "edu", "ac", "waw", "krakow", "info", "biz")

        /** Dołącza arkusz CSS na początku `<head>` (bajty bez zmian — HTML traktowany jak ISO-8859-1). */
        fun injectStylesheet(html: ByteArray, href: String): ByteArray {
            val s = String(html, Charsets.ISO_8859_1)
            val tag = "<link rel=\"stylesheet\" href=\"$href\">"
            val lower = s.lowercase()
            val head = Regex("<head(\\s[^>]*)?>").find(lower)
            val at = head?.range?.last?.plus(1)
                ?: Regex("<html(\\s[^>]*)?>").find(lower)?.range?.last?.plus(1)
                ?: 0
            return (s.substring(0, at) + tag + s.substring(at)).toByteArray(Charsets.ISO_8859_1)
        }

        /**
         * Zapewnia, że lokalny arkusz `/__tarcza__/c.css` (same-origin `'self'`) nie zostanie zablokowany przez
         * nagłówek `Content-Security-Policy` portalu (bez osłabiania `script-src` ani innych dyrektyw!).
         */
        fun allowSelfStyleInCsp(csp: String): String {
            val rawDirectives = csp.split(';').map { it.trim() }.filter { it.isNotEmpty() }
            if (rawDirectives.isEmpty()) return csp
            var hasStyleSrc = false
            var hasStyleSrcElem = false
            var defaultSrcValues: String? = null
            val patched = rawDirectives.map { dir ->
                val name = dir.substringBefore(' ').lowercase()
                val rest = dir.substringAfter(' ', "").trim()
                val tokens = rest.split(Regex("\\s+")).filter { it.isNotEmpty() }
                when (name) {
                    "style-src" -> {
                        hasStyleSrc = true
                        ensureSelfToken(name, tokens)
                    }
                    "style-src-elem" -> {
                        hasStyleSrcElem = true
                        ensureSelfToken(name, tokens)
                    }
                    "default-src" -> {
                        defaultSrcValues = rest
                        dir
                    }
                    else -> dir
                }
            }.toMutableList()
            val defVal = defaultSrcValues
            if (!hasStyleSrc && !hasStyleSrcElem && defVal != null) {
                val defTokens = defVal.split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (defTokens.none { it.equals("'self'", true) || it == "*" }) {
                    patched += ensureSelfToken("style-src", defTokens)
                }
            }
            return patched.joinToString("; ")
        }

        private fun ensureSelfToken(directive: String, tokens: List<String>): String {
            if (tokens.any { it.equals("'self'", true) || it == "*" }) {
                return if (tokens.isEmpty()) directive else "$directive ${tokens.joinToString(" ")}"
            }
            val cleaned = tokens.filterNot { it.equals("'none'", true) }
            return "$directive 'self'" + if (cleaned.isEmpty()) "" else " ${cleaned.joinToString(" ")}"
        }
    }
}
