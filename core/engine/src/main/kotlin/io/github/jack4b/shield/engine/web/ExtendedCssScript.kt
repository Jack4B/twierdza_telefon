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

    private const val MAX_RULES_PER_HOST = 80

    private const val SCRIPT_PREFIX = "(function(){'use strict';if(window.__tarczaExt)return;window.__tarczaExt=1;var R="

    private const val SCRIPT_SUFFIX = """;
var AD_LABELS=/^(reklama|og\u0142oszenie|ogloszenie|materia\u0142 reklamowy|material reklamowy|materia\u0142 sponsorowany|material sponsorowany|autopromocja|advertisement|sponsored|ad|ads|promo|promocja)$/i;
var AD_BOX_SEL='ins.adsbygoogle,[id^="google_ads_iframe"],[id^="div-gpt-ad"],[data-ad-slot],[data-google-query-id],[data-st-area*="reklam"],[data-ad-container],.pub-slot-wrapper,.pub-slot,[class*="pub-slot"]';
var LABEL_TAGS={SPAN:1,DIV:1,P:1,SMALL:1,LABEL:1};
var SKIP_TAGS={SCRIPT:1,STYLE:1,LINK:1,META:1,SVG:1,PATH:1,NOSCRIPT:1,TEMPLATE:1,HEAD:1};
var RX={},WS=typeof WeakSet==='function',SEEN=WS?new WeakSet():null;
var now=function(){return window.performance&&performance.now?performance.now():Date.now();};
function rx(p,i){var k=(i?'i:':'s:')+p;if(RX[k]===undefined){try{RX[k]=new RegExp(p,i?'i':'');}catch(e){RX[k]=null;}}return RX[k];}
function matchVal(v,p,r,i){if(v==null)return false;v=''+v;if(r){var re=rx(p,i);return re?re.test(v):false;}return i?v.toLowerCase().indexOf(p.toLowerCase())!==-1:v.indexOf(p)!==-1;}
function isElVisible(el){
 var c=el,d=0;
 while(c&&c.nodeType===1&&d<4){
  if(c.hidden||(c.dataset&&c.dataset.tarczaH)||c.style.display==='none')return false;
  c=c.parentElement;d++;
 }
 return true;
}
function isEditorialWrapper(p){
 if(!p||p.nodeType!==1)return true;
 var t=p.tagName;
 if(t==='BODY'||t==='HTML'||t==='MAIN'||t==='HEADER'||t==='FOOTER'||t==='NAV'||t==='FORM')return true;
 if(p.childElementCount>20)return true;
 if(p.querySelector('article,h1,h2,h3,nav,form,video,audio,input,textarea'))return true;
 var links=p.querySelectorAll('a[href]');
 for(var i=0;i<links.length;i++){var lk=links[i];if(!isElVisible(lk))continue;var lt=(lk.textContent||'').trim();if(lt.length>2&&!AD_LABELS.test(lt))return true;}
 var txt=(p.textContent||'').replace(/\s+/g,' ').trim();
 if(txt.length>0&&!AD_LABELS.test(txt))return true;
 var imgs=p.querySelectorAll('img');
 for(var j=0;j<imgs.length;j++){var im=imgs[j];if(isElVisible(im)&&im.naturalWidth>24&&im.naturalHeight>24)return true;}
 return false;
}
function applyHideStyle(el){
 if(el.dataset)el.dataset.tarczaH='1';
 el.style.setProperty('display','none','important');
 el.style.setProperty('height','0','important');
 el.style.setProperty('min-height','0','important');
 el.style.setProperty('margin','0','important');
 el.style.setProperty('padding','0','important');
}
function collapseEmptyParents(p,depth){
 while(p&&depth>0){
  if(p.dataset&&p.dataset.tarczaH)break;
  if(isEditorialWrapper(p))break;
  var next=p.parentElement;
  applyHideStyle(p);
  p=next;depth--;
 }
}
function hideEl(el){
 if(!el||el.nodeType!==1||el===document.body||el===document.documentElement)return;
 if(el.dataset&&el.dataset.tarczaH)return;
 applyHideStyle(el);
 collapseEmptyParents(el.parentElement,3);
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
var lastRulesRun=0;
function runRules(isFull,deadline,toHide,toRemove,toStyle){
 if(!R.length)return;
 var tNow=now();
 if(!isFull&&tNow-lastRulesRun<3500)return;
 lastRulesRun=tNow;
 for(var i=0;i<R.length;i++){
  if((i&3)===3&&now()>deadline)break;
  var r=R[i],els;
  if(WS&&!r._s)r._s=new WeakSet();
  try{els=document.querySelectorAll(r.b);}catch(e){continue;}
  for(var j=0;j<els.length;j++){
   if((j&15)===15&&now()>deadline)break;
   var el=els[j];
   if(r.a!==2&&el.dataset&&el.dataset.tarczaH)continue;
   if(!isFull&&r._s&&r._s.has(el))continue;
   var cur=el;
   for(var s=0;s<r.s.length&&cur;s++)cur=evalStep(cur,r.s[s]);
   if(!cur){if(r._s)r._s.add(el);continue;}
   if(r.a!==2&&cur.dataset&&cur.dataset.tarczaH)continue;
   if(r._s)r._s.add(el);
   if(r.a===1){toRemove.push(cur);}
   else if(r.a===2&&r.st){toStyle.push([cur,r.st]);}
   else{toHide.push(cur);}
  }
 }
}
function scanRoot(root,deadline,maxLabelNodes,toHide){
 if(!root||(root.nodeType!==1&&root.nodeType!==9))return;
 var boxes;
 try{boxes=root.querySelectorAll(AD_BOX_SEL);}catch(e){boxes=[];}
 if(root.nodeType===1&&root.matches){try{if(root.matches(AD_BOX_SEL))boxes=[root].concat(Array.prototype.slice.call(boxes));}catch(e){}}
 for(var i=0;i<boxes.length;i++){
  if((i&15)===15&&now()>deadline)break;
  var b=boxes[i];
  if((b.dataset&&b.dataset.tarczaH)||(SEEN&&SEEN.has(b)))continue;
  if(SEEN)SEEN.add(b);
  if(!isEditorialWrapper(b))toHide.push(b);
 }
 var frames=root.nodeType===1&&root.tagName==='IFRAME'?[root]:root.querySelectorAll('iframe');
 for(var f=0;f<frames.length;f++){
  var fr=frames[f];
  if(fr.dataset&&fr.dataset.tarczaH)continue;
  var blockedStub=false;
  try{blockedStub=!!(fr.contentDocument&&fr.contentDocument.querySelector('meta[name="tarcza-blocked"]'));}catch(e){}
  if(blockedStub){toHide.push(fr);continue;}
  var src=(fr.getAttribute('src')||'').toLowerCase();
  var fid=(fr.id||'')+' '+(fr.className||'');
  if(/doubleclick|googlesyndication|adnxs|criteo|taboola|outbrain|gemius|smartadserver|pubmatic|rubicon|onetad|wpads/.test(src)||/google_ads|div-gpt-ad|reklam|adframe|ad_slot/i.test(fid)){
   toHide.push(fr);
  }
 }
 if(now()>deadline)return;
 var svgs=root.querySelectorAll?root.querySelectorAll('svg'):[];
 for(var g=0;g<svgs.length&&g<80;g++){
  if((g&15)===15&&now()>deadline)break;
  var sv=svgs[g];
  if((sv.dataset&&sv.dataset.tarczaH)||(SEEN&&SEEN.has(sv)))continue;
  if(SEEN)SEEN.add(sv);
  var stxt=((sv.textContent||'')+' '+(sv.getAttribute('aria-label')||'')).replace(/\s+/g,' ').trim();
  if(stxt.length>=2&&stxt.length<=28&&AD_LABELS.test(stxt)){
   var spar=sv.parentElement;
   if(spar&&!isEditorialWrapper(spar))toHide.push(spar);
  }
 }
 if(now()>deadline)return;
 var walkerRoot=root.nodeType===9?(document.body||document.documentElement):root;
 if(!walkerRoot)return;
 var tw=document.createTreeWalker(walkerRoot,1,null,false);
 var visited=0,el=walkerRoot;
 while(el&&visited<maxLabelNodes){
  visited++;
  if((visited&63)===63&&now()>deadline)break;
  if(LABEL_TAGS[el.tagName]&&el.childElementCount===0&&!(el.dataset&&el.dataset.tarczaH)&&(!SEEN||!SEEN.has(el))){
   if(SEEN)SEEN.add(el);
   var fc=el.firstChild;
   var rawTxt=(fc&&fc.nodeType===3&&!fc.nextSibling)?fc.nodeValue:(el.textContent||'');
   if(rawTxt.length>=2&&rawTxt.length<=48){
    var t=rawTxt.replace(/\s+/g,' ').trim();
    if(t.length>=2&&t.length<=28&&AD_LABELS.test(t)){
     var par=el.parentElement;
     if(par&&!isEditorialWrapper(par))toHide.push(par);
    }
   }
  }
  el=tw.nextNode();
 }
}
var scheduled=0,dirtyHidden=0,fullScan=1,pendingRoots=[],mo=null,observing=0,rootEl=document.documentElement||document;
function observeDom(){if(mo&&rootEl&&!observing&&!document.hidden){mo.observe(rootEl,{childList:true,subtree:true});observing=1;}}
function pauseDom(){if(mo&&observing){mo.disconnect();observing=0;}}
function sweep(){
 scheduled=0;
 if(document.hidden){dirtyHidden=1;pendingRoots.length=0;pauseDom();return;}
 dirtyHidden=0;
 var isFull=fullScan;
 fullScan=0;
 var roots=isFull?(pendingRoots.length=0,[document]):pendingRoots.splice(0,pendingRoots.length);
 var deadline=now()+5;
 var toHide=[],toRemove=[],toStyle=[];
 runRules(isFull,deadline,toHide,toRemove,toStyle);
 var labelBudget=isFull?800:180;
 for(var i=0;i<roots.length&&now()<=deadline;i++){
  var rt=roots[i];
  if(rt!==document&&!rt.isConnected)continue;
  scanRoot(rt,deadline,labelBudget,toHide);
 }
 if(toHide.length||toRemove.length||toStyle.length){
  pauseDom();
  try{
   for(var h=0;h<toHide.length;h++)hideEl(toHide[h]);
   for(var r=0;r<toRemove.length;r++){var rm=toRemove[r];var par=rm.parentElement;rm.remove();collapseEmptyParents(par,3);}
   for(var st=0;st<toStyle.length;st++)applyStyle(toStyle[st][0],toStyle[st][1]);
  }finally{observeDom();}
 }
}
var ric=window.requestIdleCallback;
function schedule(){
 if(document.hidden){dirtyHidden=1;pendingRoots.length=0;pauseDom();return;}
 if(scheduled)return;
 scheduled=1;
 setTimeout(function(){
  if(document.hidden){scheduled=0;dirtyHidden=1;pendingRoots.length=0;pauseDom();return;}
  if(ric)ric(sweep,{timeout:1500});else setTimeout(sweep,0);
 },650);
}
document.addEventListener('visibilitychange',function(){
 if(document.hidden){
  dirtyHidden=1;
  pendingRoots.length=0;
  pauseDom();
 }else{
  observeDom();
  if(dirtyHidden){dirtyHidden=0;schedule();}
 }
});
document.addEventListener('error',function(ev){
 var t=ev.target;
 if(!t||t.nodeType!==1)return;
 if(t.tagName==='IFRAME'||t.tagName==='IMG'){
  var s=(t.getAttribute('src')||'').toLowerCase();
  if(t.tagName==='IFRAME'||/ad|banner|promo|track|pixel|doubleclick|gemius|reklam/.test(s)){
   pauseDom();
   try{hideEl(t);}finally{observeDom();}
  }
 }
},true);
mo=new MutationObserver(function(muts){
 if(document.hidden){pauseDom();pendingRoots.length=0;dirtyHidden=1;return;}
 var added=0;
 for(var i=0;i<muts.length&&pendingRoots.length<24;i++){
  var nl=muts[i].addedNodes;
  for(var j=0;j<nl.length&&pendingRoots.length<24;j++){
   var n=nl[j];
   if(n.nodeType===1&&!SKIP_TAGS[n.tagName]&&!(n.dataset&&n.dataset.tarczaH)){
    added=1;
    pendingRoots.push(n);
   }
  }
 }
 if(added)schedule();
});
if(document.readyState==='loading'){document.addEventListener('DOMContentLoaded',function(){if(!document.hidden){sweep();observeDom();}else{dirtyHidden=1;}},{once:true});}else{if(!document.hidden){sweep();observeDom();}else{dirtyHidden=1;}}
window.addEventListener('load',function(){if(!document.hidden){fullScan=1;schedule();}else{dirtyHidden=1;}},{once:true});
})();"""
}
