package io.github.jack4b.shield.engine.web

/**
 * Lekki, w 100% lokalny generator skryptu Extended CSS + Element Collapser (`/__tarcza__/e.js`)
 * dla Lokalnej Tarczy HTTPS (Tarcza 3.1.0).
 *
 * Zapewnia poziom „dopieszczenia” strony znany z AdGuard / uBlock Origin na polskich portalach
 * (`wp.pl`, `onet.pl`, `interia.pl`, `gazeta.pl`, `pudelek.pl`):
 * 1. Wykonuje reguły proceduralne z Polskich Filtrów / AdGuard Mobile / EasyList:
 *    `:has-text(...)`, `:-abp-contains(...)`, `:contains(...)`, `:upward(...)`, `:nth-ancestor(...)`,
 *    `:matches-css(...)`, `:matches-css-before(...)`, `:matches-css-after(...)`, `:matches-attr(...)`,
 *    `:min-text-length(...)`, `:remove()` oraz `:style(...)`.
 * 2. **Element Collapser:** zwija do 0 px puste ramki po zablokowanych `<iframe>`/`<img>` oraz puste
 *    kontenery z samym napisem „REKLAMA” / „OGŁOSZENIE” / „ADVERTISEMENT” i wymuszonym `min-height`,
 *    NIGDY nie ruszając prawdziwej treści artykułu ani nawigacji.
 * 3. **Zero `eval()` / `new Function()` / zapytań sieciowych** — wyłącznie czysty DOM + `MutationObserver`.
 */
object ExtendedCssScript {

    sealed interface Step {
        /** Dopasowanie tekstu elementu (zwykły podciąg albo `/regex/i`). */
        data class HasText(val pattern: String, val isRegex: Boolean, val ignoreCase: Boolean) : Step

        /** Dopasowanie pod-elementu przez CSS (`querySelector`) lub tekstowo (`subText`). */
        data class Has(val subSelector: String, val subText: HasText? = null) : Step

        /** Wejście w górę DOM o [levels] poziomów albo do najbliższego przodka [selector] (`closest`). */
        data class Upward(val levels: Int = 0, val selector: String? = null) : Step

        /** Dopasowanie stylu obliczonego (`getComputedStyle(el, pseudo)`). */
        data class MatchesCss(
            val prop: String,
            val value: String,
            val isRegex: Boolean,
            val ignoreCase: Boolean,
            val pseudo: String? = null,
        ) : Step

        /** Dopasowanie atrybutu HTML (`name` lub `name=val`). */
        data class MatchesAttr(val name: String, val value: String?, val isRegex: Boolean, val ignoreCase: Boolean) : Step

        /** Minimalna długość tekstu elementu. */
        data class MinTextLength(val min: Int) : Step
    }

    enum class ActionKind { HIDE, REMOVE, STYLE }

    data class ProceduralRule(
        val baseSelector: String,
        val steps: List<Step>,
        val action: ActionKind = ActionKind.HIDE,
        val styleDecl: String? = null,
        val excluded: Array<String>? = null,
    ) {
        fun isExcluded(host: String): Boolean {
            val ex = excluded ?: return false
            for (d in ex) {
                if (host == d || (host.length > d.length && host.endsWith(d) && host[host.length - d.length - 1] == '.')) {
                    return true
                }
            }
            return false
        }
    }

    /**
     * Parsuje selektor proceduralny (np. `div.box:has-text(/^REKLAMA$/i):upward(2)` lub
     * `section:has(span:has-text(Sponsorowane))` lub `div:-abp-contains(Reklama):remove()`).
     * Zwraca `null`, jeśli selektor jest pusty, niebezpieczny lub nieobsługiwany.
     */
    fun parseProcedural(rawBody: String, excluded: Array<String>?, isSafeStyle: (String) -> Boolean): ProceduralRule? {
        var body = rawBody.trim()
        if (body.isEmpty() || body.length > 512) return null

        var action = ActionKind.HIDE
        var styleDecl: String? = null

        // Końcowe `:style(...)`
        val stylePos = body.lastIndexOf(":style(")
        if (stylePos > 0 && body.endsWith(')')) {
            val decl = body.substring(stylePos + 7, body.length - 1).trim()
            if (decl.isEmpty() || !isSafeStyle(decl)) return null
            action = ActionKind.STYLE
            styleDecl = decl
            body = body.substring(0, stylePos).trim()
        } else if (body.endsWith(":remove()")) {
            action = ActionKind.REMOVE
            body = body.removeSuffix(":remove()").trim()
        }

        // Znajdź pierwszy operator proceduralny poza nawiasami.
        val splitIdx = findFirstProceduralOp(body)
        if (splitIdx < 0) return null

        val base = body.substring(0, splitIdx).trim().ifEmpty { return null }
        // Odrzucamy zbyt szerokie selektory bazowe typu `*` — chroni wydajność telefonu.
        if (base == "*" || base == "body *" || base == "html *") return null

        val opsPart = body.substring(splitIdx)
        val steps = parseSteps(opsPart) ?: return null
        if (steps.isEmpty()) return null

        return ProceduralRule(
            baseSelector = base,
            steps = steps,
            action = action,
            styleDecl = styleDecl,
            excluded = excluded,
        )
    }

    /** Konwertuje `:-abp-has(...)` na natywne CSS `:has(...)` (jeśli w środku nie ma operatorów proceduralnych). */
    fun tryNormalizeToNativeCss(selector: String): String? {
        if (":-abp-has(" !in selector) return selector
        val converted = selector.replace(":-abp-has(", ":has(")
        return converted
    }

    private val PROCEDURAL_OPS = listOf(
        ":has-text(",
        ":-abp-contains(",
        ":contains(",
        ":upward(",
        ":nth-ancestor(",
        ":matches-css(",
        ":matches-css-before(",
        ":matches-css-after(",
        ":matches-attr(",
        ":min-text-length(",
        ":has(",
        ":-abp-has(",
    )

    private fun findFirstProceduralOp(s: String): Int {
        var depth = 0
        var inQuote: Char? = null
        for (i in s.indices) {
            val c = s[i]
            if (inQuote != null) {
                if (c == inQuote && (i == 0 || s[i - 1] != '\\')) inQuote = null
                continue
            }
            when (c) {
                '"', '\'' -> inQuote = c
                '(', '[' -> depth++
                ')', ']' -> if (depth > 0) depth--
                ':' -> if (depth == 0) {
                    val tail = s.substring(i)
                    if (PROCEDURAL_OPS.any { tail.startsWith(it) }) {
                        // Natywne `:has(...)` bez proceduralnych operatorów w środku zostawiamy w bazie CSS!
                        if ((tail.startsWith(":has(") || tail.startsWith(":-abp-has(")) && !containsProceduralInside(tail)) {
                            continue
                        }
                        return i
                    }
                }
            }
        }
        return -1
    }

    private fun containsProceduralInside(opCall: String): Boolean {
        val inner = extractParenArg(opCall, opCall.indexOf('('))?.first ?: return false
        return ":has-text(" in inner || ":-abp-contains(" in inner || ":contains(" in inner ||
            ":matches-css" in inner || ":matches-attr(" in inner || ":min-text-length(" in inner
    }

    private fun parseSteps(ops: String): List<Step>? {
        val out = ArrayList<Step>(3)
        var i = 0
        while (i < ops.length) {
            while (i < ops.length && ops[i].isWhitespace()) i++
            if (i >= ops.length) break
            if (ops[i] != ':') return null
            val paren = ops.indexOf('(', i)
            if (paren <= i) return null
            val name = ops.substring(i, paren + 1)
            val extracted = extractParenArg(ops, paren) ?: return null
            val arg = extracted.first.trim()
            i = extracted.second
            when (name) {
                ":has-text(", ":-abp-contains(", ":contains(" -> {
                    out += parseTextPattern(arg) ?: return null
                }
                ":upward(", ":nth-ancestor(" -> {
                    val n = arg.toIntOrNull()
                    if (n != null && n in 1..12) {
                        out += Step.Upward(levels = n)
                    } else if (arg.isNotEmpty() && arg.length <= 160 && name == ":upward(") {
                        out += Step.Upward(selector = arg)
                    } else {
                        return null
                    }
                }
                ":matches-css(", ":matches-css-before(", ":matches-css-after(" -> {
                    val colon = arg.indexOf(':')
                    if (colon <= 0) return null
                    val prop = arg.substring(0, colon).trim().lowercase()
                    val valRaw = arg.substring(colon + 1).trim()
                    if (prop.isEmpty() || valRaw.isEmpty()) return null
                    val tp = parseTextPattern(valRaw) ?: return null
                    val pseudo = when (name) {
                        ":matches-css-before(" -> "::before"
                        ":matches-css-after(" -> "::after"
                        else -> null
                    }
                    out += Step.MatchesCss(prop, tp.pattern, tp.isRegex, tp.ignoreCase, pseudo)
                }
                ":matches-attr(" -> {
                    val eq = arg.indexOf('=')
                    if (eq < 0) {
                        val attrName = arg.trim().trim('"', '\'')
                        if (attrName.isEmpty()) return null
                        out += Step.MatchesAttr(attrName, null, false, false)
                    } else {
                        val attrName = arg.substring(0, eq).trim().trim('"', '\'')
                        val valRaw = arg.substring(eq + 1).trim().trim('"', '\'')
                        if (attrName.isEmpty()) return null
                        val tp = parseTextPattern(valRaw) ?: return null
                        out += Step.MatchesAttr(attrName, tp.pattern, tp.isRegex, tp.ignoreCase)
                    }
                }
                ":min-text-length(" -> {
                    val n = arg.toIntOrNull() ?: return null
                    if (n !in 1..50_000) return null
                    out += Step.MinTextLength(n)
                }
                ":has(", ":-abp-has(" -> {
                    val innerSplit = findFirstProceduralOp(arg)
                    if (innerSplit < 0) {
                        val clean = arg.replace(":-abp-has(", ":has(")
                        if (clean.isEmpty()) return null
                        out += Step.Has(clean)
                    } else {
                        val subSel = arg.substring(0, innerSplit).trim().ifEmpty { "*" }
                        val subOps = parseSteps(arg.substring(innerSplit)) ?: return null
                        val txt = subOps.singleOrNull() as? Step.HasText ?: return null
                        out += Step.Has(subSel, txt)
                    }
                }
                else -> return null
            }
        }
        return out
    }

    private fun extractParenArg(s: String, openIdx: Int): Pair<String, Int>? {
        if (openIdx < 0 || openIdx >= s.length || s[openIdx] != '(') return null
        var depth = 0
        var inQuote: Char? = null
        var inRegex = false
        for (i in openIdx until s.length) {
            val c = s[i]
            if (inQuote != null) {
                if (c == inQuote && s[i - 1] != '\\') inQuote = null
                continue
            }
            if (inRegex) {
                if (c == '/' && s[i - 1] != '\\') inRegex = false
                continue
            }
            when (c) {
                '"', '\'' -> inQuote = c
                '/' -> if (i == openIdx + 1) inRegex = true
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return s.substring(openIdx + 1, i) to (i + 1)
                }
            }
        }
        return null
    }

    private fun parseTextPattern(raw: String): Step.HasText? {
        if (raw.isEmpty() || raw.length > 240) return null
        if (raw.startsWith('/')) {
            val lastSlash = raw.lastIndexOf('/')
            if (lastSlash > 1) {
                val flags = raw.substring(lastSlash + 1)
                if (flags.all { it == 'i' || it == 'm' || it == 's' }) {
                    val pat = raw.substring(1, lastSlash)
                    // Walidacja składni regexu po stronie JVM, żeby zły wzorzec nigdy nie popsuł skryptu w przeglądarce.
                    if (runCatching { Regex(pat) }.isFailure) return null
                    return Step.HasText(pat, isRegex = true, ignoreCase = 'i' in flags)
                }
            }
        }
        return Step.HasText(raw, isRegex = false, ignoreCase = false)
    }

    /** Generuje kompletny, bezpieczny skrypt `/__tarcza__/e.js` dla danego hosta (reguły proceduralne + Element Collapser). */
    fun buildScript(rules: List<ProceduralRule>): String {
        val json = buildRulesJson(rules.take(MAX_RULES_PER_HOST))
        return SCRIPT_PREFIX + json + SCRIPT_SUFFIX
    }

    private fun buildRulesJson(rules: List<ProceduralRule>): String {
        val sb = StringBuilder(rules.size * 96 + 16)
        sb.append('[')
        rules.forEachIndexed { idx, r ->
            if (idx > 0) sb.append(',')
            sb.append("{\"b\":").append(jsStr(r.baseSelector)).append(",\"s\":[")
            r.steps.forEachIndexed { si, st ->
                if (si > 0) sb.append(',')
                when (st) {
                    is Step.HasText -> sb.append("{\"t\":\"txt\",\"p\":").append(jsStr(st.pattern))
                        .append(",\"r\":").append(if (st.isRegex) 1 else 0)
                        .append(",\"i\":").append(if (st.ignoreCase) 1 else 0).append('}')
                    is Step.Has -> {
                        sb.append("{\"t\":\"has\",\"q\":").append(jsStr(st.subSelector))
                        if (st.subText != null) {
                            sb.append(",\"p\":").append(jsStr(st.subText.pattern))
                                .append(",\"r\":").append(if (st.subText.isRegex) 1 else 0)
                                .append(",\"i\":").append(if (st.subText.ignoreCase) 1 else 0)
                        }
                        sb.append('}')
                    }
                    is Step.Upward -> {
                        sb.append("{\"t\":\"up\"")
                        if (st.levels > 0) sb.append(",\"n\":").append(st.levels)
                        if (st.selector != null) sb.append(",\"q\":").append(jsStr(st.selector))
                        sb.append('}')
                    }
                    is Step.MatchesCss -> {
                        sb.append("{\"t\":\"css\",\"k\":").append(jsStr(st.prop))
                            .append(",\"p\":").append(jsStr(st.value))
                            .append(",\"r\":").append(if (st.isRegex) 1 else 0)
                            .append(",\"i\":").append(if (st.ignoreCase) 1 else 0)
                        if (st.pseudo != null) sb.append(",\"ps\":").append(jsStr(st.pseudo))
                        sb.append('}')
                    }
                    is Step.MatchesAttr -> {
                        sb.append("{\"t\":\"attr\",\"k\":").append(jsStr(st.name))
                        if (st.value != null) {
                            sb.append(",\"p\":").append(jsStr(st.value))
                                .append(",\"r\":").append(if (st.isRegex) 1 else 0)
                                .append(",\"i\":").append(if (st.ignoreCase) 1 else 0)
                        }
                        sb.append('}')
                    }
                    is Step.MinTextLength -> sb.append("{\"t\":\"len\",\"n\":").append(st.min).append('}')
                }
            }
            sb.append("],\"a\":").append(
                when (r.action) {
                    ActionKind.HIDE -> 0
                    ActionKind.REMOVE -> 1
                    ActionKind.STYLE -> 2
                },
            )
            if (r.styleDecl != null) sb.append(",\"st\":").append(jsStr(r.styleDecl))
            sb.append('}')
        }
        sb.append(']')
        return sb.toString()
    }

    private fun jsStr(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (c in s) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '<' -> sb.append("\\u003c")
                '>' -> sb.append("\\u003e")
                '\u2028' -> sb.append("\\u2028")
                '\u2029' -> sb.append("\\u2029")
                else -> sb.append(c)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private const val MAX_RULES_PER_HOST = 250

    private const val SCRIPT_PREFIX = "(function(){'use strict';if(window.__tarczaExt)return;window.__tarczaExt=1;var R="

    private const val SCRIPT_SUFFIX = """;
var AD_LABELS=/^(reklama|og\u0142oszenie|ogloszenie|materia\u0142 reklamowy|material reklamowy|materia\u0142 sponsorowany|material sponsorowany|autopromocja|advertisement|sponsored|ad|ads|promo|promocja)$/i;
var AD_BOX_SEL='ins.adsbygoogle,[id^="google_ads_iframe"],[id^="div-gpt-ad"],[data-ad-slot],[data-google-query-id],[data-st-area*="reklam" i],[data-ad-container],[class*="ad-slot" i],[class*="ad-banner" i],[class*="ad-wrapper" i],[class*="ad-container" i],[class*="ads-container" i],[class*="ad-placeholder" i],[class*="reklama" i],[id*="reklama" i]';
var RX={};
function rx(p,i){var k=(i?'i:':'s:')+p;if(RX[k]===undefined){try{RX[k]=new RegExp(p,i?'i':'');}catch(e){RX[k]=null;}}return RX[k];}
function matchVal(v,p,r,i){if(v==null)return false;v=''+v;if(r){var re=rx(p,i);return re?re.test(v):false;}return i?v.toLowerCase().indexOf(p.toLowerCase())!==-1:v.indexOf(p)!==-1;}
function hideEl(el){
 if(!el||el.nodeType!==1||el===document.body||el===document.documentElement)return;
 if(el.dataset&&el.dataset.tarczaH)return;
 if(el.dataset)el.dataset.tarczaH='1';
 el.style.setProperty('display','none','important');
 el.style.setProperty('height','0','important');
 el.style.setProperty('min-height','0','important');
 el.style.setProperty('margin','0','important');
 el.style.setProperty('padding','0','important');
 collapseEmptyParents(el.parentElement,3);
}
function isEditorialWrapper(p){
 if(!p||p.nodeType!==1)return true;
 var t=p.tagName;
 if(t==='BODY'||t==='HTML'||t==='MAIN'||t==='HEADER'||t==='FOOTER'||t==='NAV'||t==='FORM')return true;
 if(p.querySelector('article,h1,h2,h3,nav,form,video,audio,input,textarea'))return true;
 var links=p.querySelectorAll('a[href]');
 for(var i=0;i<links.length;i++){var lt=(links[i].textContent||'').trim();if(links[i].offsetParent!==null&&lt.length>2&&!AD_LABELS.test(lt))return true;}
 var txt=(p.textContent||'').replace(/\s+/g,' ').trim();
 if(txt.length>0&&!AD_LABELS.test(txt))return true;
 var imgs=p.querySelectorAll('img');
 for(var j=0;j<imgs.length;j++){var im=imgs[j];if(im.offsetParent!==null&&im.naturalWidth>24&&im.naturalHeight>24&&!im.dataset.tarczaH)return true;}
 return false;
}
function collapseEmptyParents(p,depth){
 while(p&&depth>0){
  if(isEditorialWrapper(p))break;
  var next=p.parentElement;
  if(p.dataset)p.dataset.tarczaH='1';
  p.style.setProperty('display','none','important');
  p.style.setProperty('height','0','important');
  p.style.setProperty('min-height','0','important');
  p.style.setProperty('margin','0','important');
  p.style.setProperty('padding','0','important');
  p=next;depth--;
 }
}
function applyStyle(el,decl){
 if(!el||el.nodeType!==1)return;
 var parts=decl.split(';');
 for(var i=0;i<parts.length;i++){
  var kv=parts[i].trim();if(!kv)continue;
  var c=kv.indexOf(':');if(c<=0)continue;
  var prop=kv.slice(0,c).trim();
  var val=kv.slice(c+1).trim();
  var imp=val.toLowerCase().endsWith('!important');
  if(imp)val=val.slice(0,-10).trim();
  el.style.setProperty(prop,val,imp?'important':'');
 }
}
function evalStep(el,st){
 if(!el||el.nodeType!==1)return null;
 if(st.t==='txt')return matchVal(el.textContent||'',st.p,st.r,st.i)?el:null;
 if(st.t==='len')return (el.textContent||'').trim().length>=st.n?el:null;
 if(st.t==='attr'){
  if(!el.hasAttribute(st.k))return null;
  return st.p==null?el:(matchVal(el.getAttribute(st.k),st.p,st.r,st.i)?el:null);
 }
 if(st.t==='css'){
  var cs=window.getComputedStyle(el,st.ps||null);
  return cs&&matchVal(cs.getPropertyValue(st.k),st.p,st.r,st.i)?el:null;
 }
 if(st.t==='has'){
  var list;try{list=el.querySelectorAll(st.q);}catch(e){return null;}
  if(!list.length)return null;
  if(st.p==null)return el;
  for(var i=0;i<list.length;i++){if(matchVal(list[i].textContent||'',st.p,st.r,st.i))return el;}
  return null;
 }
 if(st.t==='up'){
  if(st.n){var cur=el;for(var k=0;k<st.n&&cur;k++)cur=cur.parentElement;return cur;}
  if(st.q){try{return el.closest(st.q);}catch(e){return null;}}
 }
 return null;
}
function runRules(){
 for(var i=0;i<R.length;i++){
  var r=R[i],els;
  try{els=document.querySelectorAll(r.b);}catch(e){continue;}
  for(var j=0;j<els.length;j++){
   var cur=els[j];
   for(var s=0;s<r.s.length&&cur;s++)cur=evalStep(cur,r.s[s]);
   if(!cur)continue;
   if(r.a===1){var par=cur.parentElement;cur.remove();collapseEmptyParents(par,3);}
   else if(r.a===2&&r.st){applyStyle(cur,r.st);}
   else{hideEl(cur);}
  }
 }
}
function collapseAdBoxes(){
 var boxes;
 try{boxes=document.querySelectorAll(AD_BOX_SEL);}catch(e){boxes=[];}
 for(var i=0;i<boxes.length;i++){
  var b=boxes[i];
  if(b.dataset&&b.dataset.tarczaH)continue;
  if(!isEditorialWrapper(b))hideEl(b);
 }
 var frames=document.querySelectorAll('iframe');
 for(var f=0;f<frames.length;f++){
  var fr=frames[f];
  if(fr.dataset&&fr.dataset.tarczaH)continue;
  var blockedStub=false;
  try{blockedStub=!!(fr.contentDocument&&fr.contentDocument.querySelector('meta[name="tarcza-blocked"]'));}catch(e){}
  if(blockedStub){hideEl(fr);continue;}
  var src=(fr.getAttribute('src')||'').toLowerCase();
  var fid=(fr.id||'')+' '+(fr.className||'');
  if(/doubleclick|googlesyndication|adnxs|criteo|taboola|outbrain|gemius|smartadserver|pubmatic|rubicon|onetad|wpads/.test(src)||/google_ads|div-gpt-ad|reklam|adframe|ad_slot/i.test(fid)){
   hideEl(fr);
  }
 }
 var lbls=document.querySelectorAll('span,div,p,small,label');
 for(var l=0;l<lbls.length;l++){
  var el=lbls[l];
  if((el.dataset&&el.dataset.tarczaH)||el.childElementCount>0)continue;
  var t=(el.textContent||'').replace(/\s+/g,' ').trim();
  if(t.length>=2&&t.length<=28&&AD_LABELS.test(t)){
   var par=el.parentElement;
   if(par&&!isEditorialWrapper(par))hideEl(par);
  }
 }
}
var scheduled=0;
function sweep(){scheduled=0;runRules();collapseAdBoxes();}
function schedule(){if(!scheduled){scheduled=1;setTimeout(function(){requestAnimationFrame(sweep);},120);}}
document.addEventListener('error',function(ev){
 var t=ev.target;
 if(!t||t.nodeType!==1)return;
 if(t.tagName==='IFRAME'||t.tagName==='IMG'){
  var s=(t.getAttribute('src')||'').toLowerCase();
  if(t.tagName==='IFRAME'||/ad|banner|promo|track|pixel|doubleclick|gemius|reklam/.test(s)){hideEl(t);}
 }
},true);
if(document.readyState==='loading'){document.addEventListener('DOMContentLoaded',sweep,{once:true});}else{sweep();}
window.addEventListener('load',schedule,{once:true});
var mo=new MutationObserver(schedule);
var root=document.documentElement||document;
if(root)mo.observe(root,{childList:true,subtree:true});
})();"""
}
