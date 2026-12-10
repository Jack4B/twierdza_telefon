package io.github.jack4b.shield.engine.web

import io.github.jack4b.shield.engine.link.PublicSuffixList
import java.util.concurrent.ConcurrentHashMap

/**
 * Lekki i ultra-oszczędny pamięciowo filtr stron (jak uBlock Origin / AdGuard):
 * - reguły sieciowe ABP/uBO (`||host^`, ścieżki, wyrażenia regularne, opcje `$third-party`, typy zasobów, `domain=`,
 *   `important`, wyjątki `@@`, surogaty `$redirect=` i `$redirect-rule=`) bez kompilowania `java.util.regex.Pattern`
 *   dla 99,7% reguł (zamiast tego zbiór czystych domen O(1) oraz dopasowanie glob/kotwic w czystym Kotlinie —
 *   20–40× mniejsze zużycie RAM na Androidzie!),
 * - reguły kosmetyczne (`##selektor`, `domena##selektor`, `#@#`, `:style(...)`, `#$#`, `$generichide` / `$elemhide`),
 * - reguły proceduralne Extended CSS, skryptlety `##+js` / `#%#//scriptlet` oraz filtrowanie HTML (`##^` / `$$`).
 */
class WebFilter private constructor(
    private val blockedDomains: Set<String>,
    private val allowedDomains: Set<String>,
    private val importantRules: List<NetRule>,
    private val redirectByToken: Map<String, List<NetRule>>,
    private val redirectByPageDomain: Map<String, List<NetRule>>,
    private val redirectUntokenized: List<NetRule>,
    private val redirectOnlyByToken: Map<String, List<NetRule>>,
    private val redirectOnlyByPageDomain: Map<String, List<NetRule>>,
    private val redirectOnlyUntokenized: List<NetRule>,
    private val byToken: Map<String, List<NetRule>>,
    private val byPageDomain: Map<String, List<NetRule>>,
    private val untokenized: List<NetRule>,
    private val exceptionsByToken: Map<String, List<NetRule>>,
    private val exceptionsByPageDomain: Map<String, List<NetRule>>,
    private val exceptionsUntokenized: List<NetRule>,
    private val genericHide: List<GenericSelector>,
    private val specificHide: Map<String, List<GenericSelector>>,
    private val specificStyles: Map<String, List<StyleRule>>,
    private val specificProcedural: Map<String, List<ExtendedCssScript.ProceduralRule>>,
    private val specificScriptlets: Map<String, List<ScriptletEngine.ScriptletCall>>,
    private val scriptletExceptions: Map<String, Set<String>>,
    private val specificHtmlScripts: Map<String, List<HtmlScriptRule>>,
    private val genericExceptions: Set<String>,
    private val specificExceptions: Map<String, Set<String>>,
    private val noGenericHide: List<NetRule>,
    private val noSpecificHide: List<NetRule>,
    private val noElemHide: List<NetRule>,
    private val noFilterDocument: List<NetRule>,
    private val removeParamList: List<RemoveParamRule>,
    private val removeParamExceptions: List<RemoveParamRule>,
    val networkRules: Int,
    val cosmeticRules: Int,
    val proceduralRules: Int,
    val scriptletRules: Int,
    val htmlScriptRules: Int,
    val removeParamRules: Int,
    val skipped: Int,
) {
    /** Typ zasobu (z nagłówka `Sec-Fetch-Dest` przeglądarki). */
    enum class Type { DOCUMENT, SUBDOCUMENT, SCRIPT, IMAGE, STYLESHEET, XHR, MEDIA, FONT, OBJECT, PING, WEBSOCKET, OTHER }

    data class Request(val url: String, val type: Type, val pageHost: String?) {
        internal val lower = url.lowercase()
        internal val host: String = lower.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
        internal val pageLower: String = pageHost?.lowercase() ?: host
        internal val thirdParty: Boolean = pageHost != null && site(host) != site(pageLower)
    }

    data class Match(val rule: String, val redirect: String? = null)

    /** Czy strona [host] jest całkowicie wyłączona z filtrowania wyjątkiem `@@||domena^$document`. */
    fun isDocumentExempt(host: String): Boolean {
        if (noFilterDocument.isEmpty()) return false
        val h = host.lowercase()
        val page = Request("https://$h/", Type.DOCUMENT, h)
        return noFilterDocument.any { it.matches(page) }
    }

    /** Czy zablokować żądanie; null = przepuść. Early-exit, leniwa tokenizacja, surogaty `$redirect=` / `$redirect-rule=` i indeks domenowy. */
    fun match(req: Request): Match? {
        // 0. Wyjątek `@@||strona^$document` wyłącza filtrowanie na całej stronie.
        if (noFilterDocument.isNotEmpty() && isDocumentExempt(req.pageLower)) return null

        var tokens: Set<String>? = null
        fun getTokens(): Set<String> = tokens ?: tokensOf(req.lower).also { tokens = it }

        fun findRedirectOnly(): String? {
            if (redirectOnlyByToken.isEmpty() && redirectOnlyByPageDomain.isEmpty() && redirectOnlyUntokenized.isEmpty()) return null
            return findInBuckets(req, redirectOnlyByToken, redirectOnlyByPageDomain, redirectOnlyUntokenized, ::getTokens)?.redirect
        }

        // 1. Reguły `$important` mają najwyższy priorytet — zawsze wygrywają z wyjątkami `@@`.
        for (r in importantRules) {
            if (r.matches(req)) return Match(r.text, r.redirect ?: findRedirectOnly())
        }

        // 2. Reguły `$redirect=` (blokują + zwracają surogat) mają pierwszeństwo przed twardą blokadą 403,
        //    aby np. `adsbygoogle.js$redirect=googlesyndication_adsbygoogle.js` zwróciło atrapę 200 OK mimo `||googlesyndication.com^`.
        var matchedRuleText: String? = null
        var matchedRedirect: String? = null
        if (redirectByToken.isNotEmpty() || redirectByPageDomain.isNotEmpty() || redirectUntokenized.isNotEmpty()) {
            val redHit = findInBuckets(req, redirectByToken, redirectByPageDomain, redirectUntokenized, ::getTokens)
            if (redHit != null) {
                matchedRuleText = redHit.text
                matchedRedirect = redHit.redirect
            }
        }

        // 3. Szybkie sprawdzenie czystych reguł domenowych O(1) — bez alokacji tokenów URL!
        if (matchedRuleText == null) {
            matchedRuleText = findMatchingDomain(req.host, blockedDomains)?.let { "||$it^" }
        }
        if (matchedRuleText == null) {
            val netHit = findInBuckets(req, byToken, byPageDomain, untokenized, ::getTokens)
            if (netHit != null) {
                matchedRuleText = netHit.text
                matchedRedirect = netHit.redirect
            }
        }
        val blockText = matchedRuleText ?: return null

        // 4. Wyjątki `@@`
        if (findMatchingDomain(req.host, allowedDomains) != null) return null
        if (exceptionsByToken.isNotEmpty()) {
            for (t in getTokens()) {
                val bucket = exceptionsByToken[t] ?: continue
                for (r in bucket) if (r.matches(req)) return null
            }
        }
        if (exceptionsByPageDomain.isNotEmpty() && matchByPageDomain(req, exceptionsByPageDomain) != null) return null
        for (r in exceptionsUntokenized) if (r.matches(req)) return null

        // 5. Reguły `$redirect-rule=` NIE blokują same — doczepiają surogat wyłącznie, gdy żądanie zostało zablokowane!
        val finalRedirect = matchedRedirect ?: findRedirectOnly()
        return Match(blockText, finalRedirect)
    }

    private inline fun findInBuckets(
        req: Request,
        tokenMap: Map<String, List<NetRule>>,
        pageMap: Map<String, List<NetRule>>,
        untok: List<NetRule>,
        getTokens: () -> Set<String>,
    ): NetRule? {
        if (tokenMap.isNotEmpty()) {
            for (t in getTokens()) {
                val bucket = tokenMap[t] ?: continue
                for (r in bucket) if (r.matches(req)) return r
            }
        }
        if (pageMap.isNotEmpty()) {
            matchByPageDomain(req, pageMap)?.let { return it }
        }
        for (r in untok) if (r.matches(req)) return r
        return null
    }

    private fun matchByPageDomain(req: Request, map: Map<String, List<NetRule>>): NetRule? {
        val page = req.pageLower
        if (page.isEmpty()) return null
        var start = 0
        while (true) {
            val sub = if (start == 0) page else page.substring(start)
            val bucket = map[sub]
            if (bucket != null) {
                for (r in bucket) if (r.matches(req)) return r
            }
            val dot = page.indexOf('.', start)
            if (dot < 0 || dot + 1 >= page.length) return null
            start = dot + 1
        }
    }

    /**
     * Usuwa parametry śledzące dopasowane przez reguły `$removeparam=...` (AdGuard / uBO) z [url].
     * Zwraca `null`, jeśli nic nie usunięto; w przeciwnym razie `oczyszczonyUrl to liczbaUsuniętych`.
     */
    fun removeParams(url: String, pageHost: String?): Pair<String, Int>? {
        if (removeParamList.isEmpty()) return null
        val qIdx = url.indexOf('?')
        if (qIdx < 0) return null
        val hashIdx = url.indexOf('#', qIdx + 1)
        val query = if (hashIdx >= 0) url.substring(qIdx + 1, hashIdx) else url.substring(qIdx + 1)
        if (query.isEmpty()) return null
        val req = Request(url, Type.DOCUMENT, pageHost)
        var matchedRules: ArrayList<RemoveParamRule>? = null
        for (r in removeParamList) {
            if (r.appliesTo(req)) {
                (matchedRules ?: ArrayList<RemoveParamRule>(2).also { matchedRules = it }) += r
            }
        }
        val active = matchedRules ?: return null
        var matchedEx: ArrayList<RemoveParamRule>? = null
        for (ex in removeParamExceptions) {
            if (ex.appliesTo(req)) {
                if (ex.isWildcard) return null
                (matchedEx ?: ArrayList<RemoveParamRule>(2).also { matchedEx = it }) += ex
            }
        }
        val parts = query.split('&')
        val kept = ArrayList<String>(parts.size)
        var removed = 0
        for (seg in parts) {
            if (seg.isEmpty()) {
                kept += seg
                continue
            }
            val eq = seg.indexOf('=')
            val key = if (eq >= 0) seg.substring(0, eq) else seg
            val hit = active.any { it.shouldStrip(key, seg) }
            val exempted = hit && matchedEx?.any { it.shouldStrip(key, seg) } == true
            if (hit && !exempted) {
                removed++
            } else {
                kept += seg
            }
        }
        if (removed == 0) return null
        val base = url.substring(0, qIdx)
        val frag = if (hashIdx >= 0) url.substring(hashIdx) else ""
        val rebuilt = if (kept.isEmpty()) "$base$frag" else "$base?${kept.joinToString("&")}$frag"
        return rebuilt to removed
    }

    /**
     * Arkusz CSS ukrywający reklamy i nakładki na stronie [host] (każdy selektor osobno — błędny nie psuje pozostałych).
     * Gdy [includeGeneric] == false (np. dla ramek `iframe` / `SUBDOCUMENT`), zwraca wyłącznie lekkie reguły domenowe
     * i `:style()`, bez tysięcy ogólnych selektorów — znacząco zmniejsza zużycie RAM i CPU w Chrome przy wielu kartach.
     */
    fun cosmeticCss(host: String, includeGeneric: Boolean = true): String {
        val h = host.lowercase()
        val page = Request("https://$h/", Type.DOCUMENT, h)
        if (noFilterDocument.any { it.matches(page) } || noElemHide.any { it.matches(page) }) return ""
        val skipSpecific = noSpecificHide.any { it.matches(page) }
        val hostSuffixes = suffixes(h)
        val hasSpecEx = hostSuffixes.any { it in specificExceptions }
        val exceptions = if (!hasSpecEx) {
            genericExceptions
        } else {
            HashSet<String>(genericExceptions.size + 16).apply {
                addAll(genericExceptions)
                hostSuffixes.forEach { specificExceptions[it]?.let(::addAll) }
            }
        }
        val out = StringBuilder(if (includeGeneric) 4096 else 512)
        val seen = HashSet<String>(if (includeGeneric) 256 else 32)
        fun add(sel: String) {
            if (sel !in exceptions && seen.add(sel)) out.append(sel).append("{display:none!important}\n")
        }
        if (!skipSpecific) {
            hostSuffixes.forEach { d ->
                specificHide[d]?.forEach { g ->
                    if (!g.isExcluded(h)) add(g.selector)
                }
            }
        }
        if (includeGeneric && noGenericHide.none { it.matches(page) }) {
            genericHide.forEach { g -> if (!g.isExcluded(h)) add(g.selector) }
        }
        if (!skipSpecific) {
            val seenStyle = HashSet<String>(16)
            hostSuffixes.forEach { d ->
                specificStyles[d]?.forEach { sr ->
                    if (!sr.isExcluded(h) && seenStyle.add(sr.cssRule)) {
                        out.append(sr.cssRule).append('\n')
                    }
                }
            }
        }
        return out.toString()
    }

    /** Lista domenowych reguł proceduralnych Extended CSS dla [host] (pusta jeśli `$document`, `$elemhide` lub `$specifichide`). */
    fun proceduralRulesFor(host: String): List<ExtendedCssScript.ProceduralRule> {
        val h = host.lowercase()
        val page = Request("https://$h/", Type.DOCUMENT, h)
        if (noFilterDocument.any { it.matches(page) } || noElemHide.any { it.matches(page) } || noSpecificHide.any { it.matches(page) }) return emptyList()
        val out = ArrayList<ExtendedCssScript.ProceduralRule>()
        suffixes(h).forEach { d ->
            specificProcedural[d]?.forEach { r ->
                if (!r.isExcluded(h)) out += r
            }
        }
        return out
    }

    /**
     * Zwraca lekki, lokalny skrypt Extended CSS + Element Collapser (`/__tarcza__/e.js`) dla [host]
     * (pusty łańcuch, jeśli dla domeny obowiązuje wyjątek `$document` lub `$elemhide`).
     */
    fun extendedScript(host: String): String {
        val h = host.lowercase()
        val page = Request("https://$h/", Type.DOCUMENT, h)
        if (noFilterDocument.any { it.matches(page) } || noElemHide.any { it.matches(page) }) return ""
        return ExtendedCssScript.buildScript(proceduralRulesFor(h))
    }

    /** Lista domenowych skryptletów anty-adblockowych (`##+js` / `#%#//scriptlet`) dla [host]. */
    fun scriptletsFor(host: String): List<ScriptletEngine.ScriptletCall> {
        if (specificScriptlets.isEmpty()) return emptyList()
        val h = host.lowercase()
        val page = Request("https://$h/", Type.DOCUMENT, h)
        if (noFilterDocument.any { it.matches(page) }) return emptyList()
        val hostSuffixes = suffixes(h)
        var exKeys: HashSet<String>? = null
        for (d in hostSuffixes) {
            val set = scriptletExceptions[d] ?: continue
            if ("*" in set) return emptyList()
            (exKeys ?: HashSet<String>(set.size).also { exKeys = it }).addAll(set)
        }
        val ex = exKeys
        val out = ArrayList<ScriptletEngine.ScriptletCall>()
        val seen = HashSet<String>()
        for (d in hostSuffixes) {
            val list = specificScriptlets[d] ?: continue
            for (c in list) {
                if (c.excludedDomains != null && matchesAnyDomain(h, c.excludedDomains)) continue
                val key = c.key()
                if (ex != null && (key in ex || c.name in ex)) continue
                if (seen.add(key)) out += c
            }
        }
        return out
    }

    /**
     * Zwraca synchroniczny skrypt anty-adblockowy (`/__tarcza__/a.js`, uruchamiany PRZED skryptami strony)
     * dla [host], obejmujący lekki Stealth Anti-Bait Shim oraz skryptlety `##+js` / `#%#//scriptlet`.
     */
    fun antiAdblockScript(host: String, includeStealthShim: Boolean = true): String {
        val h = host.lowercase()
        val page = Request("https://$h/", Type.DOCUMENT, h)
        if (noFilterDocument.any { it.matches(page) }) return ""
        return ScriptletEngine.buildScript(scriptletsFor(h), includeStealthShim = includeStealthShim)
    }

    /**
     * Wycina inline-skrypty dopasowane przez reguły filtrowania HTML (`##^script:has-text(...)`,
     * `$$script[tag-content="..."]`) jeszcze po stronie proxy — zero kosztu gdy brak reguł dla [host].
     */
    fun filterHtml(host: String, html: ByteArray): ByteArray {
        if (specificHtmlScripts.isEmpty() || html.isEmpty()) return html
        val h = host.lowercase()
        val page = Request("https://$h/", Type.DOCUMENT, h)
        if (noFilterDocument.any { it.matches(page) }) return html
        val rules = ArrayList<HtmlScriptRule>()
        for (d in suffixes(h)) {
            specificHtmlScripts[d]?.forEach { r ->
                if (!r.isExcluded(h)) rules += r
            }
        }
        if (rules.isEmpty()) return html
        val text = String(html, Charsets.UTF_8)
        var changed = false
        val stripped = INLINE_SCRIPT_TAG_REGEX.replace(text) { m ->
            val openTag = m.groupValues[1]
            // Nie dotykamy zewnętrznych `<script src="...">` ani naszego własnego skryptu Tarczy.
            if (openTag.contains("src=", ignoreCase = true)) return@replace m.value
            val body = m.groupValues[2]
            if (body.isNotEmpty() && rules.any { it.matches(body) }) {
                changed = true
                ""
            } else {
                m.value
            }
        }
        return if (changed) stripped.toByteArray(Charsets.UTF_8) else html
    }

    // ---------------------------------------------------------------- dopasowanie wzorców (zero Regex dla 99,7% reguł)

    internal sealed interface UrlMatcher {
        fun matches(req: Request): Boolean
    }

    internal class HostOnlyMatcher(private val domain: String) : UrlMatcher {
        override fun matches(req: Request): Boolean =
            req.host == domain || (req.host.length > domain.length && req.host.endsWith(domain) && req.host[req.host.length - domain.length - 1] == '.')
    }

    internal class SubstringMatcher(private val needle: String) : UrlMatcher {
        override fun matches(req: Request): Boolean = req.lower.contains(needle)
    }

    internal class AbpPatternMatcher(
        private val pattern: String,
        private val startDomain: Boolean,
        private val startAnchor: Boolean,
        private val endAnchor: Boolean,
    ) : UrlMatcher {
        private val literalPrefix: String = run {
            var end = 0
            while (end < pattern.length && pattern[end] != '*' && pattern[end] != '^') end++
            pattern.substring(0, end)
        }

        override fun matches(req: Request): Boolean {
            val url = req.lower
            if (startAnchor) return matchFrom(url, 0, pattern, endAnchor)
            if (startDomain) {
                val schemeIdx = url.indexOf("://")
                if (schemeIdx <= 0) return false
                val hostStart = schemeIdx + 3
                var hostEnd = hostStart
                while (hostEnd < url.length) {
                    val c = url[hostEnd]
                    if (c == '/' || c == '?' || c == '#') break
                    hostEnd++
                }
                var pos = hostStart
                while (pos < hostEnd) {
                    if (matchFrom(url, pos, pattern, endAnchor)) return true
                    val dot = url.indexOf('.', pos)
                    if (dot < 0 || dot + 1 >= hostEnd) break
                    pos = dot + 1
                }
                return false
            }
            if (literalPrefix.isNotEmpty()) {
                var pos = url.indexOf(literalPrefix)
                while (pos >= 0) {
                    if (matchFrom(url, pos, pattern, endAnchor)) return true
                    pos = url.indexOf(literalPrefix, pos + 1)
                }
                return false
            }
            for (i in 0..url.length) {
                if (matchFrom(url, i, pattern, endAnchor)) return true
            }
            return false
        }
    }

    internal class RegexMatcher(private val regex: Regex) : UrlMatcher {
        override fun matches(req: Request): Boolean = regex.containsMatchIn(req.lower)
    }

    internal data object MatchAllMatcher : UrlMatcher {
        override fun matches(req: Request): Boolean = true
    }

    // ---------------------------------------------------------------- kompaktowa reguła sieciowa

    internal class NetRule(
        val text: String,
        private val matcher: UrlMatcher,
        private val flags: Byte,
        private val typesMask: Int,
        private val notTypesMask: Int,
        private val domains: Array<String>?,
        private val notDomains: Array<String>?,
        private val denyAllow: Array<String>? = null,
        val redirect: String? = null,
    ) {
        val important: Boolean get() = (flags.toInt() and FLAG_IMPORTANT) != 0

        fun matches(req: Request): Boolean {
            val f = flags.toInt()
            if (req.pageHost != null) {
                if ((f and FLAG_THIRD_PARTY) != 0 && !req.thirdParty) return false
                if ((f and FLAG_FIRST_PARTY) != 0 && req.thirdParty) return false
            }
            val typeBit = 1 shl req.type.ordinal
            if (typesMask != 0 && (typesMask and typeBit) == 0) return false
            if (notTypesMask != 0 && (notTypesMask and typeBit) != 0) return false
            if (denyAllow != null && matchesAnyDomain(req.host, denyAllow)) return false
            if (domains != null || notDomains != null) {
                val page = req.pageLower
                if (notDomains != null && matchesAnyDomain(page, notDomains)) return false
                if (domains != null && !matchesAnyDomain(page, domains)) return false
            }
            return matcher.matches(req)
        }
    }

    internal class RemoveParamRule(
        private val matcher: UrlMatcher?,
        private val paramName: String?,
        private val paramRegex: Regex?,
        private val domains: Array<String>?,
        private val notDomains: Array<String>?,
        private val flags: Byte,
    ) {
        val isWildcard: Boolean get() = paramName == null && paramRegex == null

        fun appliesTo(req: Request): Boolean {
            val f = flags.toInt()
            if (req.pageHost != null) {
                if ((f and FLAG_THIRD_PARTY) != 0 && !req.thirdParty) return false
                if ((f and FLAG_FIRST_PARTY) != 0 && req.thirdParty) return false
            }
            if (domains != null || notDomains != null) {
                val page = req.pageLower
                if (notDomains != null && matchesAnyDomain(page, notDomains)) return false
                if (domains != null && !matchesAnyDomain(page, domains)) return false
            }
            return matcher == null || matcher.matches(req)
        }

        fun shouldStrip(key: String, pair: String): Boolean = when {
            paramName != null -> key == paramName
            paramRegex != null -> paramRegex.containsMatchIn(pair)
            else -> false
        }
    }

    internal class GenericSelector(val selector: String, private val excluded: Array<String>?) {
        fun isExcluded(host: String): Boolean = excluded != null && matchesAnyDomain(host, excluded)
    }

    internal class StyleRule(val cssRule: String, private val excluded: Array<String>?) {
        fun isExcluded(host: String): Boolean = excluded != null && matchesAnyDomain(host, excluded)
    }

    internal class HtmlScriptRule(
        private val literal: String?,
        private val regex: Regex?,
        private val excluded: Array<String>?,
    ) {
        fun isExcluded(host: String): Boolean = excluded != null && matchesAnyDomain(host, excluded)
        fun matches(scriptBody: String): Boolean = when {
            literal != null -> scriptBody.contains(literal, ignoreCase = false)
            regex != null -> regex.containsMatchIn(scriptBody)
            else -> false
        }
    }

    class Builder(private val maxGenericSelectors: Int = Int.MAX_VALUE) {
        private val blockedDomains = HashSet<String>()
        private val allowedDomains = HashSet<String>()
        private val importantRules = mutableListOf<NetRule>()
        private val redirectByToken = HashMap<String, MutableList<NetRule>>()
        private val redirectByPageDomain = HashMap<String, MutableList<NetRule>>()
        private val redirectUntokenized = mutableListOf<NetRule>()
        private val redirectOnlyByToken = HashMap<String, MutableList<NetRule>>()
        private val redirectOnlyByPageDomain = HashMap<String, MutableList<NetRule>>()
        private val redirectOnlyUntokenized = mutableListOf<NetRule>()
        private val byToken = HashMap<String, MutableList<NetRule>>()
        private val byPageDomain = HashMap<String, MutableList<NetRule>>()
        private val untokenized = mutableListOf<NetRule>()
        private val exByToken = HashMap<String, MutableList<NetRule>>()
        private val exByPageDomain = HashMap<String, MutableList<NetRule>>()
        private val exUntokenized = mutableListOf<NetRule>()
        private val generic = mutableListOf<GenericSelector>()
        private val seenGeneric = HashSet<String>()
        private val specific = HashMap<String, MutableList<GenericSelector>>()
        private val styles = HashMap<String, MutableList<StyleRule>>()
        private val procedural = HashMap<String, MutableList<ExtendedCssScript.ProceduralRule>>()
        private val scriptlets = HashMap<String, MutableList<ScriptletEngine.ScriptletCall>>()
        private val scriptletEx = HashMap<String, MutableSet<String>>()
        private val htmlScripts = HashMap<String, MutableList<HtmlScriptRule>>()
        private val genericEx = HashSet<String>()
        private val specificEx = HashMap<String, MutableSet<String>>()
        private val noGeneric = mutableListOf<NetRule>()
        private val noSpecific = mutableListOf<NetRule>()
        private val noElem = mutableListOf<NetRule>()
        private val noDocument = mutableListOf<NetRule>()
        private val removeParams = mutableListOf<RemoveParamRule>()
        private val removeParamEx = mutableListOf<RemoveParamRule>()
        private var net = 0
        private var cosmetic = 0
        private var proceduralCount = 0
        private var scriptletCount = 0
        private var htmlScriptCount = 0
        private var removeParamCount = 0
        private var skipped = 0
        private var regexCount = 0
        private var removeParamRegexCount = 0
        private var htmlRegexCount = 0

        fun addList(text: String): Builder = apply { text.lineSequence().forEach(::addLine) }

        fun addLine(raw: String) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith('!') || line.startsWith('[') || line.startsWith('#') && !line.startsWith("##") && !line.startsWith("#@#") && !line.startsWith("#?#")) return
            val marker = cosmeticMarker(line)
            if (marker != null) addCosmetic(line, marker) else addNetwork(line)
        }

        private fun cosmeticMarker(line: String): String? {
            // Reguła kosmetyczna nigdy nie zaczyna się od „/” ani „@@” (domena tak nie wygląda), a sieciowa z „##”
            // w wyrażeniu regularnym — tak.
            if (line.startsWith("/") || line.startsWith("@@")) return null
            if ('#' !in line && "$$" !in line && "$@" !in line) return null
            return COSMETIC_MARKERS.firstOrNull { it in line }
        }

        private fun addCosmetic(line: String, marker: String) {
            val idx = line.indexOf(marker)
            val domainsPart = line.substring(0, idx)
            val body = line.substring(idx + marker.length).trim()
            if (body.isEmpty()) return skip()

            val positive: List<String>
            val negativeArr: Array<String>?
            if (domainsPart.isEmpty()) {
                positive = emptyList()
                negativeArr = null
            } else {
                val pos = ArrayList<String>(4)
                var neg: ArrayList<String>? = null
                for (rawDom in domainsPart.split(',')) {
                    val d = rawDom.trim().lowercase()
                    if (d.isEmpty()) continue
                    if (d.startsWith('~')) {
                        val nd = d.drop(1)
                        if (nd.isNotEmpty()) (neg ?: ArrayList<String>(2).also { neg = it }) += nd
                    } else {
                        if ('*' in d || '/' in d) return skip()
                        pos += d
                    }
                }
                positive = pos
                negativeArr = neg?.toTypedArray()
            }

            // 0a. Skryptlety anty-adblockowe uBlock Origin (`domena##+js(...)` / `domena#@#+js(...)`)
            if ((marker == "##" || marker == "#@#") && body.startsWith("+js(")) {
                if (positive.isEmpty()) return skip()
                if (marker == "#@#") {
                    if (body == "+js()") {
                        positive.forEach { scriptletEx.getOrPut(it) { HashSet() } += "*" }
                        cosmetic++
                        return
                    }
                    val ex = ScriptletEngine.parseUbo(body, negativeArr) ?: return skip()
                    positive.forEach { scriptletEx.getOrPut(it) { HashSet() } += ex.key() }
                    cosmetic++
                    return
                }
                val call = ScriptletEngine.parseUbo(body, negativeArr) ?: return skip()
                scriptletCount++
                cosmetic++
                positive.forEach { scriptlets.getOrPut(it) { mutableListOf() } += call }
                return
            }

            // 0b. Skryptlety anty-adblockowe AdGuard (`domena#%#//scriptlet(...)` / `domena#@%#//scriptlet(...)`)
            if (marker == "#%#" || marker == "#@%#") {
                if (positive.isEmpty() || !body.startsWith("//scriptlet(")) return skip()
                if (marker == "#@%#") {
                    if (body == "//scriptlet()") {
                        positive.forEach { scriptletEx.getOrPut(it) { HashSet() } += "*" }
                        cosmetic++
                        return
                    }
                    val ex = ScriptletEngine.parseAdGuard(body, negativeArr) ?: return skip()
                    positive.forEach { scriptletEx.getOrPut(it) { HashSet() } += ex.key() }
                    cosmetic++
                    return
                }
                val call = ScriptletEngine.parseAdGuard(body, negativeArr) ?: return skip()
                scriptletCount++
                cosmetic++
                positive.forEach { scriptlets.getOrPut(it) { mutableListOf() } += call }
                return
            }

            // 0c. Filtrowanie inline `<script>` z HTML po stronie proxy (`domena##^script:has-text(...)` i `domena$$script[tag-content="..."]`)
            if (marker == "##" && body.startsWith("^")) {
                if (positive.isEmpty()) return skip()
                val rule = parseUboHtmlScriptRule(body, negativeArr) ?: return skip()
                htmlScriptCount++
                cosmetic++
                positive.forEach { htmlScripts.getOrPut(it) { mutableListOf() } += rule }
                return
            }
            if (marker == "$$") {
                if (positive.isEmpty()) return skip()
                val rule = parseAdGuardHtmlScriptRule(body, negativeArr) ?: return skip()
                htmlScriptCount++
                cosmetic++
                positive.forEach { htmlScripts.getOrPut(it) { mutableListOf() } += rule }
                return
            }

            if (body.startsWith("+js") || body.startsWith("^")) return skip()

            // 1. Bezpieczne reguły czystego CSS z AdGuard: `domena#$#selektor { deklaracje }` (np. odblokowanie przewijania / rozmycia RODO)
            if (marker == "#$#") {
                if (positive.isEmpty() || '{' !in body || !body.endsWith('}')) return skip()
                val sel = ExtendedCssScript.tryNormalizeToNativeCss(body.substringBefore('{').trim()) ?: return skip()
                val decl = body.substringAfter('{').dropLast(1).trim()
                if (sel.isEmpty() || decl.isEmpty() || UNSUPPORTED_CSS.any { it in sel } || !isSafeCssDeclaration(decl)) return skip()
                cosmetic++
                val rule = StyleRule("$sel{$decl}", negativeArr)
                positive.forEach { styles.getOrPut(it) { mutableListOf() } += rule }
                return
            }

            if (marker != "##" && marker != "#@#" && marker != "#?#") return skip()

            // Normalizacja `:-abp-has(...)` → natywne CSS `:has(...)` (obsługiwane sprzętowo w Brave/Chrome/Firefox!).
            val normalizedBody = ExtendedCssScript.tryNormalizeToNativeCss(body) ?: body
            val hasProceduralOp = UNSUPPORTED_CSS.any { it in normalizedBody }

            // 2. Bezpieczne reguły czystego CSS z uBO: `domena##selektor:style(deklaracje)` (bez operatorów proceduralnych)
            val styleIdx = normalizedBody.indexOf(":style(")
            if ((marker == "##" || marker == "#?#") && !hasProceduralOp && styleIdx > 0 && normalizedBody.endsWith(')')) {
                val sel = normalizedBody.substring(0, styleIdx).trim()
                val decl = normalizedBody.substring(styleIdx + 7, normalizedBody.length - 1).trim()
                if (positive.isEmpty() || sel.isEmpty() || decl.isEmpty() || !isSafeCssDeclaration(decl)) return skip()
                cosmetic++
                val rule = StyleRule("$sel{$decl}", negativeArr)
                positive.forEach { styles.getOrPut(it) { mutableListOf() } += rule }
                return
            }

            // 3. Reguły proceduralne Extended CSS (`:has-text`, `:-abp-contains`, `:upward`, `:matches-css`, `:remove`...)
            //    Wykonywane per-domena w lokalnym `/__tarcza__/e.js` (kluczowe na wp.pl, onet.pl, interia.pl!).
            if (hasProceduralOp) {
                if (marker == "#@#" || positive.isEmpty()) return skip()
                val parsed = ExtendedCssScript.parseProcedural(body, negativeArr, ::isSafeCssDeclaration) ?: return skip()
                cosmetic++
                proceduralCount++
                positive.forEach { procedural.getOrPut(it) { mutableListOf() } += parsed }
                return
            }

            if (":style(" in normalizedBody) return skip()
            if (marker == "#@#") {
                cosmetic++
                if (positive.isEmpty()) genericEx += normalizedBody else positive.forEach { specificEx.getOrPut(it) { HashSet() } += normalizedBody }
            } else if (positive.isEmpty()) {
                // Budżet selektorów ogólnych (chroni przeglądarkę mobilną przed 35 tys. globalnych reguł CSS z EasyList).
                if (generic.size >= maxGenericSelectors) return skip()
                // Deduplikacja ogólnych selektorów z wielu nakładających się list (oszczędza RAM i rozmiar CSS).
                if (negativeArr == null && !seenGeneric.add(normalizedBody)) return
                cosmetic++
                generic += GenericSelector(normalizedBody, negativeArr)
            } else {
                cosmetic++
                val entry = GenericSelector(normalizedBody, negativeArr)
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

        private fun splitOptions(options: String): List<String> {
            if ('/' !in options) return options.split(',')
            val out = ArrayList<String>(4)
            var start = 0
            var inRegex = false
            for (i in options.indices) {
                val c = options[i]
                if (inRegex) {
                    if (c == '/' && (i == 0 || options[i - 1] != '\\')) inRegex = false
                } else if (c == '/' && i > start && options[i - 1] == '=') {
                    inRegex = true
                } else if (c == ',') {
                    out += options.substring(start, i)
                    start = i + 1
                }
            }
            out += options.substring(start)
            return out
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
            var flags = 0
            var typesMask = 0
            var notTypesMask = 0
            var domains: ArrayList<String>? = null
            var notDomains: ArrayList<String>? = null
            var denyAllow: ArrayList<String>? = null
            var generichide = false
            var specifichide = false
            var elemhide = false
            var hasDocumentOpt = false
            var hasRemoveParam = false
            var removeParamRaw: String? = null
            var redirectToken: String? = null
            var isRedirectRuleOnly = false
            if (options.isNotEmpty()) {
                for (rawOpt in splitOptions(options)) {
                    val trimmed = rawOpt.trim()
                    if (trimmed.isEmpty()) continue
                    val o = trimmed.lowercase()
                    val neg = o.startsWith('~')
                    val name = if (neg) o.drop(1) else o
                    when {
                        name == "third-party" || name == "3p" -> {
                            flags = (flags and (FLAG_THIRD_PARTY or FLAG_FIRST_PARTY).inv()) or if (!neg) FLAG_THIRD_PARTY else FLAG_FIRST_PARTY
                        }
                        name == "first-party" || name == "1p" -> {
                            flags = (flags and (FLAG_THIRD_PARTY or FLAG_FIRST_PARTY).inv()) or if (!neg) FLAG_FIRST_PARTY else FLAG_THIRD_PARTY
                        }
                        name == "important" -> flags = flags or FLAG_IMPORTANT
                        name == "match-case" || name == "all" -> {}
                        name.startsWith("redirect=") || name.startsWith("redirect-rule=") -> {
                            if (neg) return skip()
                            val only = name.startsWith("redirect-rule=")
                            val rawTok = trimmed.substringAfter('=')
                            val norm = RedirectSurrogates.normalizeToken(rawTok)
                            if (RedirectSurrogates.resolve(norm) != null) {
                                redirectToken = norm
                                isRedirectRuleOnly = only
                            } else if (only) {
                                // Reguła `$redirect-rule=` z nieobsługiwanym surogatem NIE może stać się zwykłą regułą blokującą!
                                return skip()
                            }
                        }
                        name.startsWith("redirect") -> {}
                        name.startsWith("domain=") || name.startsWith("from=") -> name.substringAfter('=').split('|').forEach { d ->
                            if (d.startsWith('~')) {
                                val nd = d.drop(1)
                                if (nd.isNotEmpty()) (notDomains ?: ArrayList<String>(2).also { notDomains = it }) += nd
                            } else if (d.isNotEmpty()) {
                                if ('*' in d) return skip()
                                (domains ?: ArrayList<String>(2).also { domains = it }) += d
                            }
                        }
                        name.startsWith("denyallow=") -> {
                            if (neg) return skip()
                            val vals = name.substringAfter('=').split('|')
                            for (d in vals) {
                                if (d.isEmpty()) continue
                                if ('*' in d || d.startsWith('~')) return skip()
                                (denyAllow ?: ArrayList<String>(2).also { denyAllow = it }) += d
                            }
                        }
                        name == "generichide" || name == "ghide" -> generichide = true
                        name == "specifichide" || name == "shide" -> specifichide = true
                        name == "elemhide" || name == "ehide" -> elemhide = true
                        name == "document" || name == "doc" -> {
                            if (neg) return skip()
                            hasDocumentOpt = true
                        }
                        name == "removeparam" -> {
                            if (!exception) return skip() // Gołe $removeparam bez nazwy parametru — pomijamy dla bezpieczeństwa stron
                            hasRemoveParam = true
                        }
                        name.startsWith("removeparam=") -> {
                            if (neg) return skip()
                            hasRemoveParam = true
                            removeParamRaw = trimmed.substringAfter('=')
                        }
                        TYPE_NAMES.containsKey(name) -> {
                            val bit = 1 shl TYPE_NAMES.getValue(name).ordinal
                            if (neg) notTypesMask = notTypesMask or bit else typesMask = typesMask or bit
                        }
                        else -> return skip() // popup, csp, header, badfilter…
                    }
                }
            }

            if (hasRemoveParam) {
                addRemoveParamRule(
                    body = body,
                    isRegex = isRegex,
                    exception = exception,
                    rawSpec = removeParamRaw,
                    flags = flags.toByte(),
                    domains = domains?.toTypedArray(),
                    notDomains = notDomains?.toTypedArray(),
                )
                return
            }

            // Blokujące `||domena^$document` pomijamy w proxy HTTPS (całe domeny blokuje DNS),
            // ale wyjątki `@@||domena^$document` (białe listy stron w Polskich Filtrach/EasyList) honorujemy!
            if (hasDocumentOpt && !exception) return skip()
            if (isRedirectRuleOnly && exception) return skip()

            val isWildcardBody = body.isEmpty() || body == "*"
            if (isWildcardBody || body == "|" || body == "||") {
                val allowedCosmeticEx = exception && (generichide || specifichide || elemhide || hasDocumentOpt)
                val allowedScopedWildcard = isWildcardBody && domains != null && (typesMask != 0 || (flags and FLAG_THIRD_PARTY) != 0 || denyAllow != null)
                if (!allowedCosmeticEx && !allowedScopedWildcard) return skip()
            }

            val lowerBody = body.lowercase()
            val plainDomain = if (!isRegex) extractPureDomain(lowerBody) else null
            // Szybka ścieżka O(1) dla czystych reguł domenowych `||domena^` bez opcji (60–75% wszystkich reguł na listach!).
            if (plainDomain != null && redirectToken == null && flags == 0 && typesMask == 0 && notTypesMask == 0 && domains == null && notDomains == null && denyAllow == null && !generichide && !specifichide && !elemhide && !hasDocumentOpt) {
                val target = if (exception) allowedDomains else blockedDomains
                if (target.add(plainDomain)) net++
                return
            }

            val matcher: UrlMatcher = when {
                isWildcardBody -> MatchAllMatcher
                isRegex -> {
                    if (regexCount >= MAX_REGEX_RULES) return skip()
                    val rx = runCatching { Regex(body.substring(1, body.lastIndexOf('/')), RegexOption.IGNORE_CASE) }.getOrNull() ?: return skip()
                    regexCount++
                    RegexMatcher(rx)
                }
                plainDomain != null -> HostOnlyMatcher(plainDomain)
                else -> buildPatternMatcher(lowerBody)
            }

            val domainsArr = domains?.toTypedArray()
            val rule = NetRule(
                text = line,
                matcher = matcher,
                flags = flags.toByte(),
                typesMask = typesMask,
                notTypesMask = notTypesMask,
                domains = domainsArr,
                notDomains = notDomains?.toTypedArray(),
                denyAllow = denyAllow?.toTypedArray(),
                redirect = if (exception) null else redirectToken,
            )
            net++
            if (exception && (generichide || specifichide || elemhide || hasDocumentOpt)) {
                // Reguły łączone (np. `@@||portal.pl^$generichide,specifichide` lub `$document`) rejestrujemy niezależnie!
                if (generichide) noGeneric += rule
                if (specifichide) noSpecific += rule
                if (elemhide) noElem += rule
                if (hasDocumentOpt) noDocument += rule
                return
            }
            val token = if (isRegex) null else tokenFor(lowerBody)
            if (!exception && isRedirectRuleOnly && rule.redirect != null) {
                if (token != null) {
                    redirectOnlyByToken.getOrPut(token) { mutableListOf() } += rule
                } else if (domainsArr != null && domainsArr.isNotEmpty()) {
                    for (d in domainsArr) redirectOnlyByPageDomain.getOrPut(d) { mutableListOf() } += rule
                } else {
                    redirectOnlyUntokenized += rule
                }
                return
            }
            if (!exception && rule.important) {
                importantRules += rule
                return
            }
            if (!exception && rule.redirect != null) {
                if (token != null) {
                    redirectByToken.getOrPut(token) { mutableListOf() } += rule
                } else if (domainsArr != null && domainsArr.isNotEmpty()) {
                    for (d in domainsArr) redirectByPageDomain.getOrPut(d) { mutableListOf() } += rule
                } else {
                    redirectUntokenized += rule
                }
                return
            }
            if (token != null) {
                val map = if (exception) exByToken else byToken
                map.getOrPut(token) { mutableListOf() } += rule
            } else if (domainsArr != null && domainsArr.isNotEmpty()) {
                // Reguły z `domain=...` bez tokenu URL (np. `*$third-party,script,domain=fakt.pl`) indeksujemy po domenie
                // strony zamiast skanować je liniowo w `untokenized` na każdym żądaniu w całym internecie!
                val pageMap = if (exception) exByPageDomain else byPageDomain
                for (d in domainsArr) pageMap.getOrPut(d) { mutableListOf() } += rule
            } else {
                val list = if (exception) exUntokenized else untokenized
                list += rule
            }
        }

        /** Parsuje uBlock HTML filtering: `^script:has-text(wzorzec)` lub `^script:has-text(/regex/i)`. */
        private fun parseUboHtmlScriptRule(body: String, excluded: Array<String>?): HtmlScriptRule? {
            if (!body.startsWith("^script:has-text(") || !body.endsWith(")")) return null
            val arg = body.substring(17, body.length - 1).trim()
            return buildHtmlScriptRule(arg, excluded)
        }

        /** Parsuje AdGuard HTML filtering: `script[tag-content="wzorzec"]`. */
        private fun parseAdGuardHtmlScriptRule(body: String, excluded: Array<String>?): HtmlScriptRule? {
            if (!body.startsWith("script[tag-content=\"") || !body.endsWith("\"]")) return null
            val arg = body.substring(20, body.length - 2).replace("\\\"", "\"").trim()
            return buildHtmlScriptRule(arg, excluded)
        }

        private fun buildHtmlScriptRule(raw: String, excluded: Array<String>?): HtmlScriptRule? {
            if (raw.length < 3 || raw.length > 256) return null
            if (raw.startsWith('/')) {
                val last = raw.lastIndexOf('/')
                if (last <= 1 || htmlRegexCount >= MAX_REGEX_RULES) return null
                val flags = raw.substring(last + 1)
                if (!flags.all { it == 'i' || it == 'm' || it == 's' }) return null
                val opts = buildSet {
                    if ('i' in flags) add(RegexOption.IGNORE_CASE)
                    if ('m' in flags) add(RegexOption.MULTILINE)
                    if ('s' in flags) add(RegexOption.DOT_MATCHES_ALL)
                }
                val rx = runCatching { Regex(raw.substring(1, last), opts) }.getOrNull() ?: return null
                htmlRegexCount++
                return HtmlScriptRule(literal = null, regex = rx, excluded = excluded)
            }
            return HtmlScriptRule(literal = raw, regex = null, excluded = excluded)
        }

        private fun addRemoveParamRule(
            body: String,
            isRegex: Boolean,
            exception: Boolean,
            rawSpec: String?,
            flags: Byte,
            domains: Array<String>?,
            notDomains: Array<String>?,
        ) {
            var paramName: String? = null
            var paramRegex: Regex? = null
            if (rawSpec != null) {
                if (rawSpec.isEmpty() || rawSpec.startsWith('~')) return skip()
                if (rawSpec.startsWith('/')) {
                    val last = rawSpec.lastIndexOf('/')
                    if (last <= 1 || removeParamRegexCount >= MAX_REGEX_RULES) return skip()
                    val rxFlags = rawSpec.substring(last + 1)
                    if (!rxFlags.all { it == 'i' || it == 'm' }) return skip()
                    val opts = if ('i' in rxFlags) setOf(RegexOption.IGNORE_CASE) else emptySet()
                    paramRegex = runCatching { Regex(rawSpec.substring(1, last), opts) }.getOrNull() ?: return skip()
                    removeParamRegexCount++
                } else {
                    paramName = rawSpec
                }
            } else if (!exception) {
                return skip()
            }

            val matcher: UrlMatcher? = if (body.isEmpty() || body == "*" || body == "|" || body == "||") {
                null
            } else {
                val lowerBody = body.lowercase()
                val plainDomain = if (!isRegex) extractPureDomain(lowerBody) else null
                when {
                    isRegex -> {
                        if (regexCount >= MAX_REGEX_RULES) return skip()
                        val rx = runCatching { Regex(body.substring(1, body.lastIndexOf('/')), RegexOption.IGNORE_CASE) }.getOrNull() ?: return skip()
                        regexCount++
                        RegexMatcher(rx)
                    }
                    plainDomain != null -> HostOnlyMatcher(plainDomain)
                    else -> buildPatternMatcher(lowerBody)
                }
            }

            val rule = RemoveParamRule(
                matcher = matcher,
                paramName = paramName,
                paramRegex = paramRegex,
                domains = domains,
                notDomains = notDomains,
                flags = flags,
            )
            if (exception) {
                removeParamEx += rule
            } else {
                removeParams += rule
            }
            removeParamCount++
            net++
        }

        private fun skip() {
            skipped++
        }

        fun build(): WebFilter {
            seenGeneric.clear()
            return WebFilter(
                blockedDomains = blockedDomains,
                allowedDomains = allowedDomains,
                importantRules = importantRules,
                redirectByToken = redirectByToken,
                redirectByPageDomain = redirectByPageDomain,
                redirectUntokenized = redirectUntokenized,
                redirectOnlyByToken = redirectOnlyByToken,
                redirectOnlyByPageDomain = redirectOnlyByPageDomain,
                redirectOnlyUntokenized = redirectOnlyUntokenized,
                byToken = byToken,
                byPageDomain = byPageDomain,
                untokenized = untokenized,
                exceptionsByToken = exByToken,
                exceptionsByPageDomain = exByPageDomain,
                exceptionsUntokenized = exUntokenized,
                genericHide = generic,
                specificHide = specific,
                specificStyles = styles,
                specificProcedural = procedural,
                specificScriptlets = scriptlets,
                scriptletExceptions = scriptletEx,
                specificHtmlScripts = htmlScripts,
                genericExceptions = genericEx,
                specificExceptions = specificEx,
                noGenericHide = noGeneric,
                noSpecificHide = noSpecific,
                noElemHide = noElem,
                noFilterDocument = noDocument,
                removeParamList = removeParams,
                removeParamExceptions = removeParamEx,
                networkRules = net,
                cosmeticRules = cosmetic,
                proceduralRules = proceduralCount,
                scriptletRules = scriptletCount,
                htmlScriptRules = htmlScriptCount,
                removeParamRules = removeParamCount,
                skipped = skipped,
            )
        }
    }

    companion object {
        private const val FLAG_IMPORTANT = 1
        private const val FLAG_THIRD_PARTY = 2
        private const val FLAG_FIRST_PARTY = 4
        private const val MAX_REGEX_RULES = 250

        private val COSMETIC_MARKERS = listOf("#@#", "#$#", "#@$#", "#?#", "#@?#", "#%#", "#@%#", "\$\$", "\$@\$", "##")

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

        /** Typ zasobu z nagłówków `Sec-Fetch-Dest` oraz `Upgrade` (dla WebSocket). */
        fun typeFromFetchDest(dest: String?, upgrade: String? = null): Type {
            if (upgrade != null && upgrade.equals("websocket", ignoreCase = true)) return Type.WEBSOCKET
            return when (dest?.lowercase()) {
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
        }

        private fun isDomainChar(c: Char): Boolean = c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '.'

        /** Wyciąga czystą domenę z reguły `||example.com^` (null jeśli zawiera ścieżkę, port lub wildcard). */
        internal fun extractPureDomain(lowerBody: String): String? {
            if (!lowerBody.startsWith("||") || !lowerBody.endsWith("^") || lowerBody.length < 5) return null
            val host = lowerBody.substring(2, lowerBody.length - 1)
            if ('.' !in host || host.startsWith('.') || host.endsWith('.')) return null
            for (c in host) if (!isDomainChar(c)) return null
            return host
        }

        internal fun buildPatternMatcher(lowerBody: String): UrlMatcher {
            var s = lowerBody
            val startDomain = s.startsWith("||")
            val startAnchor = !startDomain && s.startsWith('|')
            if (startDomain) s = s.drop(2) else if (startAnchor) s = s.drop(1)
            val endAnchor = s.endsWith('|')
            if (endAnchor) s = s.dropLast(1)
            if (!startDomain && !startAnchor && !endAnchor && '*' !in s && '^' !in s) {
                return SubstringMatcher(s)
            }
            return AbpPatternMatcher(s, startDomain, startAnchor, endAnchor)
        }

        private fun isSep(c: Char): Boolean =
            !(c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '.' || c == '%' || c == '-')

        /** Liniowy matcher wzorców ABP (`*` oraz separator `^`) bez silnika Regex i bez wykładniczego backtrackingu. */
        internal fun matchFrom(url: String, start: Int, pat: String, endAnchor: Boolean): Boolean {
            var ui = start
            var pi = 0
            var starPi = -1
            var starUi = 0
            val uLen = url.length
            val pLen = pat.length
            while (pi < pLen) {
                val pc = pat[pi]
                if (pc == '*') {
                    starPi = pi++
                    starUi = ui
                } else if (pc == '^') {
                    if (ui < uLen && isSep(url[ui])) {
                        ui++
                        pi++
                    } else if (ui == uLen) {
                        pi++
                    } else if (starPi >= 0 && starUi < uLen) {
                        starUi++
                        ui = starUi
                        pi = starPi + 1
                    } else {
                        return false
                    }
                } else if (ui < uLen && url[ui] == pc) {
                    ui++
                    pi++
                } else if (starPi >= 0 && starUi < uLen) {
                    starUi++
                    ui = starUi
                    pi = starPi + 1
                } else {
                    return false
                }
            }
            if (!endAnchor || ui == uLen) return true
            if (starPi >= 0) {
                if (starPi == pLen - 1) return true
                val tail = pat.substring(starPi + 1)
                while (starUi < uLen) {
                    starUi++
                    if (matchFrom(url, starUi, tail, true)) return true
                }
            }
            return false
        }

        private fun matchesAnyDomain(host: String, domains: Array<String>): Boolean {
            for (d in domains) {
                if (host == d || (host.length > d.length && host.endsWith(d) && host[host.length - d.length - 1] == '.')) {
                    return true
                }
            }
            return false
        }

        private fun findMatchingDomain(host: String, set: Set<String>): String? {
            if (set.isEmpty() || host.isEmpty()) return null
            if (host in set) return host
            var idx = host.indexOf('.')
            while (idx >= 0 && idx + 1 < host.length) {
                val sub = host.substring(idx + 1)
                if (sub in set) return sub
                idx = host.indexOf('.', idx + 1)
            }
            return null
        }

        /** Wzorzec ABP → wyrażenie regularne (pomocniczo dla testów i diagnostyki). */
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

        private val SITE_CACHE = ConcurrentHashMap<String, String>(128)
        private const val SITE_CACHE_MAX = 512

        /** Domena „strony” (eTLD+1) do oceny third-party z użyciem Public Suffix List + lekkiego cache'u O(1). */
        internal fun site(host: String): String {
            if (host.isEmpty() || '.' !in host) return host
            SITE_CACHE[host]?.let { return it }
            val resolved = PublicSuffixList.DEFAULT?.registrable(host) ?: fallbackSite(host)
            if (SITE_CACHE.size >= SITE_CACHE_MAX) SITE_CACHE.clear()
            SITE_CACHE.putIfAbsent(host, resolved)
            return resolved
        }

        private fun fallbackSite(host: String): String {
            val lastDot = host.lastIndexOf('.')
            if (lastDot <= 0) return host
            val prevDot = host.lastIndexOf('.', lastDot - 1)
            if (prevDot < 0) return host
            val secondLevel = host.substring(prevDot + 1, lastDot)
            if (secondLevel in SECOND_LEVEL) {
                val thirdDot = host.lastIndexOf('.', prevDot - 1)
                return if (thirdDot < 0) host else host.substring(thirdDot + 1)
            }
            return host.substring(prevDot + 1)
        }

        private val SECOND_LEVEL = setOf("com", "co", "org", "net", "gov", "edu", "ac", "waw", "krakow", "info", "biz")

        private val HEAD_TAG_REGEX = Regex("<head(\\s[^>]*)?>")
        private val HTML_TAG_REGEX = Regex("<html(\\s[^>]*)?>")
        private val CSP_NONCE_REGEX = Regex("""'nonce-([A-Za-z0-9+/=_-]{6,128})'""")
        private val INLINE_SCRIPT_TAG_REGEX = Regex(
            "<script(\\b[^>]*)>([\\s\\S]*?)</script\\s*>",
            setOf(RegexOption.IGNORE_CASE),
        )

        /** Dołącza arkusz CSS na początku `<head>` (skanuje tylko pierwsze 8 KB HTML — zero kopiowania całego dokumentu!). */
        fun injectStylesheet(html: ByteArray, href: String): ByteArray =
            injectAssets(html, cssHref = href, jsHref = null, scriptNonce = null)

        /**
         * Dołącza lokalny arkusz CSS (`/__tarcza__/c.css`), synchroniczny skrypt anty-adblockowy (`/__tarcza__/a.js` —
         * uruchamiany PRZED skryptami strony, bez `defer`) i opcjonalnie skrypt Extended CSS (`/__tarcza__/e.js`)
         * na początku `<head>`, z poszanowaniem istniejącego `nonce` CSP strony.
         */
        fun injectAssets(
            html: ByteArray,
            cssHref: String?,
            jsHref: String?,
            scriptNonce: String? = null,
            antiAdblockJsHref: String? = null,
        ): ByteArray {
            if (cssHref == null && jsHref == null && antiAdblockJsHref == null) return html
            val probeLen = minOf(html.size, 8_192)
            val probeLower = String(html, 0, probeLen, Charsets.ISO_8859_1).lowercase()
            val at = HEAD_TAG_REGEX.find(probeLower)?.range?.last?.plus(1)
                ?: HTML_TAG_REGEX.find(probeLower)?.range?.last?.plus(1)
                ?: 0
            val tags = buildString {
                if (cssHref != null) append("<link rel=\"stylesheet\" href=\"").append(cssHref).append("\">")
                if (antiAdblockJsHref != null) {
                    append("<script src=\"").append(antiAdblockJsHref).append("\"")
                    if (!scriptNonce.isNullOrBlank()) append(" nonce=\"").append(scriptNonce).append("\"")
                    append("></script>")
                }
                if (jsHref != null) {
                    append("<script defer src=\"").append(jsHref).append("\"")
                    if (!scriptNonce.isNullOrBlank()) append(" nonce=\"").append(scriptNonce).append("\"")
                    append("></script>")
                }
            }
            val tagBytes = tags.toByteArray(Charsets.ISO_8859_1)
            val out = ByteArray(html.size + tagBytes.size)
            html.copyInto(out, 0, 0, at)
            tagBytes.copyInto(out, at)
            html.copyInto(out, at + tagBytes.size, at, html.size)
            return out
        }

        /** Czy strona całkowicie blokuje JavaScript (`script-src 'none'` / `script-src-elem 'none'`) — wtedy nie wstrzykujemy `/__tarcza__/e.js`. */
        fun isScriptBlockedByCsp(csp: String?): Boolean {
            if (csp.isNullOrBlank()) return false
            for (rawDir in csp.split(';')) {
                val dir = rawDir.trim()
                if (dir.isEmpty()) continue
                val name = dir.substringBefore(' ').lowercase()
                if (name == "script-src" || name == "script-src-elem") {
                    val tokens = dir.substringAfter(' ', "").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                    if (tokens.size == 1 && tokens[0].equals("'none'", true)) return true
                }
            }
            return false
        }

        /** Wyciąga istniejący token `'nonce-...'` z dyrektywy `script-src` / `script-src-elem` (jeśli strona go używa). */
        fun extractScriptNonce(csp: String?): String? {
            if (csp.isNullOrBlank()) return null
            for (rawDir in csp.split(';')) {
                val dir = rawDir.trim()
                val name = dir.substringBefore(' ').lowercase()
                if (name == "script-src-elem" || name == "script-src") {
                    CSP_NONCE_REGEX.find(dir)?.groupValues?.getOrNull(1)?.let { return it }
                }
            }
            return null
        }

        /**
         * Zapewnia, że lokalny arkusz `/__tarcza__/c.css` (same-origin `'self'`) nie zostanie zablokowany przez
         * nagłówek `Content-Security-Policy` portalu (bez osłabiania `script-src` ani innych dyrektyw!).
         */
        fun allowSelfStyleInCsp(csp: String): String =
            allowSelfAssetsInCsp(csp, allowStyle = true, allowScript = false)

        /**
         * Bezpiecznie dopisuje `'self'` (nigdy `'unsafe-inline'` ani `'unsafe-eval'`) do dyrektyw `style-src`
         * i (gdy [allowScript] = true oraz strona nie ma `script-src 'none'` ani nonca) do `script-src`.
         */
        fun allowSelfAssetsInCsp(csp: String, allowStyle: Boolean, allowScript: Boolean): String {
            val rawDirectives = csp.split(';').map { it.trim() }.filter { it.isNotEmpty() }
            if (rawDirectives.isEmpty()) return csp
            var hasStyleSrc = false
            var hasStyleSrcElem = false
            var hasScriptSrc = false
            var hasScriptSrcElem = false
            var defaultSrcValues: String? = null
            val patched = rawDirectives.map { dir ->
                val name = dir.substringBefore(' ').lowercase()
                val rest = dir.substringAfter(' ', "").trim()
                val tokens = rest.split(Regex("\\s+")).filter { it.isNotEmpty() }
                when (name) {
                    "style-src" -> {
                        hasStyleSrc = true
                        if (allowStyle) ensureSelfToken(name, tokens) else dir
                    }
                    "style-src-elem" -> {
                        hasStyleSrcElem = true
                        if (allowStyle) ensureSelfToken(name, tokens) else dir
                    }
                    "script-src" -> {
                        hasScriptSrc = true
                        if (allowScript && !isNoneOnly(tokens) && CSP_NONCE_REGEX.find(dir) == null) ensureSelfToken(name, tokens) else dir
                    }
                    "script-src-elem" -> {
                        hasScriptSrcElem = true
                        if (allowScript && !isNoneOnly(tokens) && CSP_NONCE_REGEX.find(dir) == null) ensureSelfToken(name, tokens) else dir
                    }
                    "default-src" -> {
                        defaultSrcValues = rest
                        dir
                    }
                    else -> dir
                }
            }.toMutableList()
            val defVal = defaultSrcValues
            if (defVal != null) {
                val defTokens = defVal.split(Regex("\\s+")).filter { it.isNotEmpty() }
                val defAllowsSelf = defTokens.any { it.equals("'self'", true) || it == "*" }
                if (allowStyle && !hasStyleSrc && !hasStyleSrcElem && !defAllowsSelf) {
                    patched += ensureSelfToken("style-src", defTokens)
                }
                if (allowScript && !hasScriptSrc && !hasScriptSrcElem && !defAllowsSelf && !isNoneOnly(defTokens)) {
                    patched += ensureSelfToken("script-src", defTokens)
                }
            }
            return patched.joinToString("; ")
        }

        private fun isNoneOnly(tokens: List<String>): Boolean =
            tokens.size == 1 && tokens[0].equals("'none'", true)

        private fun ensureSelfToken(directive: String, tokens: List<String>): String {
            if (tokens.any { it.equals("'self'", true) || it == "*" }) {
                return if (tokens.isEmpty()) directive else "$directive ${tokens.joinToString(" ")}"
            }
            val cleaned = tokens.filterNot { it.equals("'none'", true) }
            return "$directive 'self'" + if (cleaned.isEmpty()) "" else " ${cleaned.joinToString(" ")}"
        }
    }
}
