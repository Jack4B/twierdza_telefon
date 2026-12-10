package io.github.jack4b.shield.engine.web

/**
 * Silnik bezpiecznych skryptletów anty-adblockowych (uBlock Origin `##+js(...)` + AdGuard `#%#//scriptlet(...)`)
 * oraz synchronicznego shimu „Stealth Anti-Bait” (`/__tarcza__/a.js`, uruchamianego jako pierwszy skrypt w `<head>`
 * PRZED skryptami strony).
 *
 * Bezpieczeństwo:
 * - Z list filtrów NIGDY nie jest wykonywany surowy JavaScript (reguły typu `#%#window.x = ...` bez `//scriptlet(...)`
 *   są odrzucane).
 * - Akceptowana jest wyłącznie zamknięta biała lista zweryfikowanych skryptletów, a wszystkie argumenty są bezpiecznie
 *   serializowane jako literały JSON.
 * - Zero ciężkich `MutationObserverów` w tle: czyszczenie nakładek typu Google Funding Choices działa wyłącznie przez
 *   krótkie, samowyłączające się sprawdzenie po załadowaniu strony (0% CPU w kartach w tle).
 */
object ScriptletEngine {

    /** Maksymalna liczba skryptletów kompilowanych dla jednej domeny. */
    const val MAX_SCRIPTLETS_PER_DOMAIN = 60

    /** Kanoniczne nazwy obsługiwanych skryptletów. */
    private val ALIASES: Map<String, String> = mapOf(
        // set-constant
        "set" to "set-constant",
        "set-constant" to "set-constant",
        "set-constant.js" to "set-constant",
        "trusted-set-constant" to "set-constant",
        // abort-on-property-read
        "aopr" to "abort-on-property-read",
        "abort-on-property-read" to "abort-on-property-read",
        "abort-on-property-read.js" to "abort-on-property-read",
        // abort-on-property-write
        "aopw" to "abort-on-property-write",
        "abort-on-property-write" to "abort-on-property-write",
        "abort-on-property-write.js" to "abort-on-property-write",
        // abort-current-inline-script
        "acis" to "abort-current-inline-script",
        "abort-current-script" to "abort-current-inline-script",
        "abort-current-inline-script" to "abort-current-inline-script",
        "abort-current-inline-script.js" to "abort-current-inline-script",
        // no-setTimeout-if
        "nostif" to "no-setTimeout-if",
        "settimeout-defuser" to "no-setTimeout-if",
        "no-settimeout-if" to "no-setTimeout-if",
        "no-settimeout-if.js" to "no-setTimeout-if",
        "prevent-settimeout" to "no-setTimeout-if",
        // no-setInterval-if
        "nosiif" to "no-setInterval-if",
        "setinterval-defuser" to "no-setInterval-if",
        "no-setinterval-if" to "no-setInterval-if",
        "no-setinterval-if.js" to "no-setInterval-if",
        "prevent-setinterval" to "no-setInterval-if",
        // no-fetch-if
        "no-fetch-if" to "no-fetch-if",
        "no-fetch-if.js" to "no-fetch-if",
        "prevent-fetch" to "no-fetch-if",
        // no-xhr-if
        "no-xhr-if" to "no-xhr-if",
        "no-xhr-if.js" to "no-xhr-if",
        "prevent-xhr" to "no-xhr-if",
        // prevent-bab / FuckAdBlock / BlockAdBlock
        "bab" to "prevent-bab",
        "nobab" to "prevent-bab",
        "bab-defuser" to "prevent-bab",
        "bab-defuser.js" to "prevent-bab",
        "prevent-bab" to "prevent-bab",
        "nofab" to "prevent-bab",
        "fuckadblock" to "prevent-bab",
        // json-prune
        "json-prune" to "json-prune",
        "json-prune.js" to "json-prune",
        "json-prune-fetch-response" to "json-prune-fetch-response",
        "json-prune-fetch-response.js" to "json-prune-fetch-response",
        // remove-attr / remove-class / set-attr
        "ra" to "remove-attr",
        "remove-attr" to "remove-attr",
        "remove-attr.js" to "remove-attr",
        "rc" to "remove-class",
        "remove-class" to "remove-class",
        "remove-class.js" to "remove-class",
        "set-attr" to "set-attr",
        "set-attr.js" to "set-attr",
        "trusted-set-attr" to "set-attr",
        // storage & cookie
        "set-local-storage-item" to "set-local-storage-item",
        "set-session-storage-item" to "set-session-storage-item",
        "set-cookie" to "set-cookie",
        "set-cookie-reload" to "set-cookie",
        // window.open / eval / addEventListener
        "nowoif" to "nowoif",
        "no-window-open-if" to "nowoif",
        "window.open-defuser" to "nowoif",
        "prevent-window-open" to "nowoif",
        "noeval-if" to "noeval-if",
        "prevent-eval-if" to "noeval-if",
        "aeld" to "addEventListener-defuser",
        "addeventlistener-defuser" to "addEventListener-defuser",
        "prevent-addeventlistener" to "addEventListener-defuser",
    )

    data class ScriptletCall(
        val name: String,
        val args: List<String>,
        val excludedDomains: Array<String>? = null,
    ) {
        fun key(): String = if (args.isEmpty()) name else "$name|${args.joinToString("\u0000")}"
    }

    /** Parsuje składnię uBlock Origin: `+js(nazwa, arg1, arg2)`. */
    fun parseUbo(body: String, excludedDomains: Array<String>? = null): ScriptletCall? {
        if (!body.startsWith("+js(") || !body.endsWith(")")) return null
        val inner = body.substring(4, body.length - 1).trim()
        if (inner.isEmpty()) return null
        val parts = splitArgs(inner, isAdGuard = false)
        if (parts.isEmpty()) return null
        val canonical = ALIASES[parts[0].trim().lowercase()] ?: return null
        val args = parts.drop(1).map { unquote(it.trim()) }
        if (args.size > 6 || args.any { it.length > 512 }) return null
        return ScriptletCall(canonical, args, excludedDomains)
    }

    /** Parsuje składnię AdGuard: `//scriptlet('nazwa', 'arg1', 'arg2')`. */
    fun parseAdGuard(body: String, excludedDomains: Array<String>? = null): ScriptletCall? {
        if (!body.startsWith("//scriptlet(") || !body.endsWith(")")) return null
        val inner = body.substring(12, body.length - 1).trim()
        if (inner.isEmpty()) return null
        val parts = splitArgs(inner, isAdGuard = true)
        if (parts.isEmpty()) return null
        val canonical = ALIASES[unquote(parts[0].trim()).lowercase()] ?: return null
        val args = parts.drop(1).map { unquote(it.trim()) }
        if (args.size > 6 || args.any { it.length > 512 }) return null
        return ScriptletCall(canonical, args, excludedDomains)
    }

    private fun splitArgs(s: String, isAdGuard: Boolean): List<String> {
        val out = ArrayList<String>(4)
        val cur = StringBuilder()
        var quote: Char? = null
        var escape = false
        for (i in s.indices) {
            val c = s[i]
            if (escape) {
                cur.append(c)
                escape = false
                continue
            }
            if (c == '\\') {
                if (quote != null || !isAdGuard) {
                    if (i + 1 < s.length && (s[i + 1] == ',' || s[i + 1] == '\'' || s[i + 1] == '"' || s[i + 1] == '\\')) {
                        escape = true
                        continue
                    }
                }
                cur.append(c)
                continue
            }
            if (quote != null) {
                if (c == quote) {
                    quote = null
                } else {
                    cur.append(c)
                }
                continue
            }
            if ((c == '\'' || c == '"') && cur.isEmpty()) {
                quote = c
                continue
            }
            if (c == ',') {
                out += cur.toString()
                cur.setLength(0)
                continue
            }
            cur.append(c)
        }
        if (cur.isNotEmpty() || out.isNotEmpty()) out += cur.toString()
        return out
    }

    private fun unquote(s: String): String {
        if (s.length >= 2 && ((s.startsWith('\'') && s.endsWith('\'')) || (s.startsWith('"') && s.endsWith('"')))) {
            return s.substring(1, s.length - 1)
        }
        return s
    }

    /**
     * Buduje lekki, synchroniczny skrypt `/__tarcza__/a.js` dla danej strony.
     * Gdy [includeStealthShim] = true, dołącza uniwersalny Stealth Anti-Bait Shim (chroni przed detekcją
     * zablokowanych w DNS przynęt reklamowych, Google Funding Choices i BlockAdBlock na donald.pl, wykop.pl itp.).
     */
    fun buildScript(calls: List<ScriptletCall>, includeStealthShim: Boolean = true): String {
        val limited = if (calls.size <= MAX_SCRIPTLETS_PER_DOMAIN) calls else calls.take(MAX_SCRIPTLETS_PER_DOMAIN)
        if (!includeStealthShim && limited.isEmpty()) return ""
        return buildString(2_400 + limited.size * 64) {
            append("(function(){\n'use strict';\n")
            if (includeStealthShim) {
                append(STEALTH_ANTI_BAIT_SHIM)
            }
            if (limited.isNotEmpty()) {
                append(SCRIPTLET_RUNTIME)
                append("var C=[")
                limited.forEachIndexed { idx, c ->
                    if (idx > 0) append(',')
                    append('[')
                    appendJson(this, c.name)
                    for (a in c.args) {
                        append(',')
                        appendJson(this, a)
                    }
                    append(']')
                }
                append("];\nfor(var i=0;i<C.length;i++){try{R(C[i]);}catch(_){}}\n")
            }
            append("})();\n")
        }
    }

    private fun appendJson(sb: StringBuilder, s: String) {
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
    }

    /**
     * Uniwersalny Stealth Anti-Bait Shim:
     * 1. Przechwytuje `fetch()`, `XMLHttpRequest` i dynamiczne `<script src="...">` kierowane na znane adresy-przynęty
     *    reklamowe (które DNS Tarczy blokuje przez 0.0.0.0) i zwraca syntetyczny sukces 200 OK / `onload` + atrapy
     *    `window.adsbygoogle`, `window.googletag`, `window.googlefc`, `window.canRunAds = true`.
     * 2. Neutralizuje pełnoekranowe ściany Google Funding Choices (`.fc-ab-root`, `.fc-monetization-dialog-container`)
     *    oraz przywraca zablokowany scroll strony (`overflow: auto`), bez stałego MutationObservera (zero CPU w tle).
     */
    private val STEALTH_ANTI_BAIT_SHIM = """
var W=window,D=document;
var BAIT_RE=/(^|\/\/|\.)(pagead2\.googlesyndication\.com\/pagead\/(js\/(adsbygoogle|f\.txt)|show_ads)|securepubads\.g\.doubleclick\.net\/tag\/js\/gpt\.js|googletagservices\.com\/tag\/js\/gpt\.js|fundingchoicesmessages\.google\.com\/|adservice\.google\.com\/|static\.ads-twitter\.com\/|static\.criteo\.net\/)|\/(prebid-ads|adframe|adsense|fuckadblock|blockadblock)\.js(\?|$)/i;
var GPT_RE=/\/gpt\.js(\?|$)/i;
var ABG_RE=/\/(adsbygoogle|show_ads)\.js(\?|$)/i;
function ensureAbg(){
  if(!W.adsbygoogle||!W.adsbygoogle.loaded){
    var p={loaded:true,push:function(){return 0;}};
    try{W.adsbygoogle=p;}catch(_){}
  }
}
function ensureGpt(){
  if(W.googletag&&W.googletag.apiReady)return;
  var n=function(){},nt=function(){return this;},nn=function(){return null;},na=function(){return [];};
  var sl={addService:nt,clearCategoryExclusions:nt,clearTargeting:nt,defineSizeMapping:nt,get:nn,getAdUnitPath:function(){return '';},getAttributeKeys:na,getCategoryExclusions:na,getDomId:function(){return '';},getSlotElementId:function(){return '';},getSlotId:nt,getTargeting:na,getTargetingKeys:na,set:nt,setCategoryExclusion:nt,setClickUrl:nt,setCollapseEmptyDiv:nt,setForceSafeFrame:nt,setSafeFrameConfig:nt,setTargeting:nt,updateTargetingFromMap:nt};
  var pa={addEventListener:nt,clear:n,clearCategoryExclusions:nt,clearTagForChildDirectedTreatment:nt,clearTargeting:nt,collapseEmptyDivs:n,defineOutOfPagePassback:function(){return sl;},definePassback:function(){return sl;},disableInitialLoad:n,display:n,enableAsyncRendering:n,enableLazyLoad:n,enableSingleRequest:n,enableSyncRendering:n,enableVideoAds:n,get:nn,getAttributeKeys:na,getSlots:na,getTargeting:na,getTargetingKeys:na,isInitialLoadDisabled:function(){return false;},refresh:n,removeEventListener:n,set:nt,setCategoryExclusion:nt,setCentering:n,setCookieOptions:nt,setForceSafeFrame:nt,setLocation:nt,setPrivacySettings:nt,setPublisherProvidedId:nt,setRequestNonPersonalizedAds:nt,setSafeFrameConfig:nt,setTagForChildDirectedTreatment:nt,setTagForUnderAgeOfConsent:nt,setTargeting:nt,setVideoContent:nt,updateCorrelator:n};
  var gt=W.googletag=W.googletag||{};
  var prev=Array.isArray(gt.cmd)?gt.cmd.slice():[];
  gt.apiReady=true;gt.pubadsReady=true;
  gt.cmd={push:function(f){if(typeof f==='function'){try{f();}catch(_){}}return 1;}};
  gt.companionAds=function(){return {addEventListener:nt,enableSyncLoading:n,setRefreshUnfilledSlots:n};};
  gt.content=function(){return {addEventListener:nt,setContent:n};};
  gt.defineOutOfPageSlot=gt.defineSlot=function(){return sl;};
  gt.destroySlots=gt.disablePublisherConsole=gt.display=gt.enableServices=gt.openConsole=gt.setAdIframeTitle=n;
  gt.getVersion=function(){return '2026010101';};
  gt.pubads=function(){return pa;};
  gt.sizeMapping=function(){return {addSize:nt,build:na};};
  for(var i=0;i<prev.length;i++)gt.cmd.push(prev[i]);
}
function stubForUrl(u){
  if(ABG_RE.test(u))ensureAbg();
  if(GPT_RE.test(u))ensureGpt();
}
try{if(W.canRunAds===undefined)W.canRunAds=true;}catch(_){}
try{if(W.isAdBlockActive===undefined)W.isAdBlockActive=false;}catch(_){}
try{
  if(typeof W.fetch==='function'){
    var _f=W.fetch;
    W.fetch=function(input,init){
      var u=typeof input==='string'?input:(input&&typeof input.url==='string'?input.url:'');
      if(u&&BAIT_RE.test(u)){
        stubForUrl(u);
        return Promise.resolve(new Response('/* ok */',{status:200,statusText:'OK',headers:{'content-type':'application/javascript'}}));
      }
      return _f.apply(this,arguments);
    };
  }
}catch(_){}
try{
  var XO=XMLHttpRequest.prototype.open,XS=XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.open=function(m,u){
    this.__tb=typeof u==='string'&&BAIT_RE.test(u)?u:'';
    return XO.apply(this,arguments);
  };
  XMLHttpRequest.prototype.send=function(){
    if(this.__tb){
      var x=this,u=x.__tb;
      stubForUrl(u);
      setTimeout(function(){
        try{
          Object.defineProperty(x,'readyState',{value:4,configurable:true});
          Object.defineProperty(x,'status',{value:200,configurable:true});
          Object.defineProperty(x,'statusText',{value:'OK',configurable:true});
          Object.defineProperty(x,'responseText',{value:'',configurable:true});
          Object.defineProperty(x,'response',{value:'',configurable:true});
          if(typeof x.onreadystatechange==='function')x.onreadystatechange(new Event('readystatechange'));
          if(typeof x.onload==='function')x.onload(new Event('load'));
          x.dispatchEvent(new Event('load'));
          x.dispatchEvent(new Event('loadend'));
        }catch(_){}
      },1);
      return;
    }
    return XS.apply(this,arguments);
  };
}catch(_){}
try{
  function patchScriptNode(el){
    if(!el||el.nodeType!==1||el.tagName!=='SCRIPT')return false;
    var src=el.getAttribute&&el.getAttribute('src')||el.src||'';
    if(!src||!BAIT_RE.test(src))return false;
    stubForUrl(src);
    try{el.removeAttribute('src');}catch(_){}
    setTimeout(function(){
      try{
        if(typeof el.onload==='function')el.onload(new Event('load'));
        el.dispatchEvent(new Event('load'));
      }catch(_){}
    },1);
    return true;
  }
  var _ac=Node.prototype.appendChild,_ib=Node.prototype.insertBefore;
  Node.prototype.appendChild=function(n){if(patchScriptNode(n))return n;return _ac.apply(this,arguments);};
  Node.prototype.insertBefore=function(n,r){if(patchScriptNode(n))return n;return _ib.apply(this,arguments);};
  if(typeof Element!=='undefined'&&Element.prototype){
    ['append','prepend','after'].forEach(function(fn){
      var orig=Element.prototype[fn];
      if(typeof orig!=='function')return;
      Element.prototype[fn]=function(){
        var args=[];
        for(var i=0;i<arguments.length;i++){
          if(!patchScriptNode(arguments[i]))args.push(arguments[i]);
        }
        return args.length?orig.apply(this,args):undefined;
      };
    });
  }
}catch(_){}
function clearFcWall(){
  try{
    var walls=D.querySelectorAll('.fc-ab-root,.fc-monetization-dialog-container,.fc-dialog-overlay');
    if(!walls.length)return false;
    for(var i=0;i<walls.length;i++)walls[i].remove();
    if(D.body){D.body.style.setProperty('overflow','auto','important');}
    if(D.documentElement){D.documentElement.style.setProperty('overflow','auto','important');}
    return true;
  }catch(_){return false;}
}
var fcChecks=0;
function scheduleFcSweep(){
  if(D.hidden)return;
  clearFcWall();
  if(++fcChecks<8)setTimeout(scheduleFcSweep,fcChecks*400);
}
if(D.readyState==='loading'){D.addEventListener('DOMContentLoaded',scheduleFcSweep,{once:true});}
else{setTimeout(scheduleFcSweep,50);}
"""

    /** Kompaktowy runtime kanonicznych skryptletów (uBO + AdGuard). */
    private val SCRIPTLET_RUNTIME = """
var ABORT_TOK='tarczaAbort_'+Math.random().toString(36).slice(2,10);
var _origErr=W.onerror;
W.onerror=function(m,s,l,c,e){
  if((typeof m==='string'&&m.indexOf(ABORT_TOK)>=0)||(e&&typeof e.message==='string'&&e.message.indexOf(ABORT_TOK)>=0))return true;
  return typeof _origErr==='function'?_origErr.apply(this,arguments):false;
};
try{
  W.addEventListener('error',function(ev){
    var msg=(ev&&ev.message)||(ev&&ev.error&&ev.error.message)||'';
    if(typeof msg==='string'&&msg.indexOf(ABORT_TOK)>=0){ev.preventDefault();ev.stopImmediatePropagation();}
  },true);
}catch(_){}
var _xhrRes=[],_xhrHooked=false;
function mkRe(s){
  if(!s)return null;
  var neg=false;
  if(s.charAt(0)==='!'){neg=true;s=s.slice(1);}
  var m=/^\/(.+)\/([gimsuy]*)$/.exec(s);
  var re=m?new RegExp(m[1],m[2]):new RegExp(s.replace(/[.*+?^${'$'}{}()|[\]\\]/g,'\\${'$'}&'));
  return {test:function(v){var r=re.test(String(v||''));return neg?!r:r;}};
}
function constVal(v){
  if(v==='undefined')return undefined;
  if(v==='false')return false;
  if(v==='true')return true;
  if(v==='null')return null;
  if(v==='emptyObj')return {};
  if(v==='emptyArr')return [];
  if(v==='emptyStr'||v==='')return '';
  if(v==='noopFunc')return function(){};
  if(v==='trueFunc')return function(){return true;};
  if(v==='falseFunc')return function(){return false;};
  if(v==='throwFunc')return function(){throw new ReferenceError(ABORT_TOK);};
  if(/^-?\d+(\.\d+)?$/.test(v)){var n=Number(v);if(isFinite(n)&&n>=-32768&&n<=32767)return n;}
  return v;
}
function setProp(chain,val,mode){
  var parts=chain.split('.').filter(Boolean);
  if(!parts.length)return;
  function trap(obj,idx){
    if(!obj||(typeof obj!=='object'&&typeof obj!=='function'))return;
    var k=parts[idx];
    if(idx===parts.length-1){
      var d=Object.getOwnPropertyDescriptor(obj,k);
      if(d&&d.configurable===false)return;
      if(mode==='set'){
        Object.defineProperty(obj,k,{configurable:true,get:function(){return val;},set:function(){}});
      }else if(mode==='aopr'){
        Object.defineProperty(obj,k,{configurable:true,get:function(){throw new ReferenceError(ABORT_TOK);},set:function(){}});
      }else if(mode==='aopw'){
        var cur=obj[k];
        Object.defineProperty(obj,k,{configurable:true,get:function(){return cur;},set:function(){throw new ReferenceError(ABORT_TOK);}});
      }
      return;
    }
    var next=obj[k];
    if(next&&typeof next==='object'){trap(next,idx+1);return;}
    var cur=next;
    var d=Object.getOwnPropertyDescriptor(obj,k);
    if(d&&d.configurable===false)return;
    Object.defineProperty(obj,k,{configurable:true,get:function(){return cur;},set:function(nv){cur=nv;if(nv&&typeof nv==='object')trap(nv,idx+1);}});
  }
  trap(W,0);
}
function hasPath(o,path){
  var segs=path.split('.'),cur=o;
  for(var i=0;i<segs.length;i++){
    if(!cur||typeof cur!=='object'||!(segs[i] in cur))return false;
    cur=cur[segs[i]];
  }
  return true;
}
function pruneObj(o,paths){
  if(!o||typeof o!=='object')return o;
  for(var i=0;i<paths.length;i++){
    var segs=paths[i].split('.');
    (function del(cur,idx){
      if(!cur||typeof cur!=='object')return;
      var k=segs[idx];
      if(k==='*'){for(var p in cur){if(Object.prototype.hasOwnProperty.call(cur,p))del(cur[p],idx+1);}}
      else if(idx===segs.length-1){try{delete cur[k];}catch(_){}}
      else if(cur[k])del(cur[k],idx+1);
    })(o,0);
  }
  return o;
}
function R(c){
  var n=c[0],a1=c[1]||'',a2=c[2]||'',a3=c[3]||'';
  if(n==='set-constant'&&a1){setProp(a1,constVal(a2),'set');return;}
  if(n==='abort-on-property-read'&&a1){setProp(a1,undefined,'aopr');return;}
  if(n==='abort-on-property-write'&&a1){setProp(a1,undefined,'aopw');return;}
  if(n==='abort-current-inline-script'&&a1){
    var re=a2?mkRe(a2):null;
    var parts=a1.split('.').filter(Boolean),obj=W;
    for(var i=0;i<parts.length-1&&obj;i++)obj=obj[parts[i]];
    var k=parts[parts.length-1];
    if(obj&&k){
      var cur=obj[k],desc=Object.getOwnPropertyDescriptor(obj,k);
      if(!desc||desc.configurable!==false){
        Object.defineProperty(obj,k,{configurable:true,get:function(){
          var cs=D.currentScript;
          if(cs&&(!re||re.test(cs.textContent||'')))throw new ReferenceError(ABORT_TOK);
          return cur;
        },set:function(v){cur=v;}});
      }
    }
    return;
  }
  if(n==='no-setTimeout-if'||n==='no-setInterval-if'){
    var fnName=n==='no-setTimeout-if'?'setTimeout':'setInterval';
    var re=a1?mkRe(a1):null;
    var delayMatch=a2?a2.trim():'';
    var orig=W[fnName];
    if(typeof orig==='function'){
      W[fnName]=function(cb,ms){
        var s=typeof cb==='function'?Function.prototype.toString.call(cb):String(cb||'');
        var dm=!delayMatch||(delayMatch.charAt(0)==='!'?String(ms)!==delayMatch.slice(1):String(ms)===delayMatch);
        if(dm&&(!re||re.test(s)))return 0;
        return orig.apply(this,arguments);
      };
    }
    return;
  }
  if(n==='no-fetch-if'&&a1){
    var re=mkRe(a1),orig=W.fetch;
    if(typeof orig==='function'){
      W.fetch=function(inp){
        var u=typeof inp==='string'?inp:(inp&&inp.url||'');
        if(re&&re.test(u))return Promise.resolve(new Response('',{status:200,statusText:'OK'}));
        return orig.apply(this,arguments);
      };
    }
    return;
  }
  if(n==='no-xhr-if'&&a1){
    var re=mkRe(a1);
    if(re)_xhrRes.push(re);
    if(!_xhrHooked){
      _xhrHooked=true;
      var xo=XMLHttpRequest.prototype.open,xs=XMLHttpRequest.prototype.send;
      XMLHttpRequest.prototype.open=function(m,u){
        var hit=false;
        if(typeof u==='string'){
          for(var i=0;i<_xhrRes.length;i++){if(_xhrRes[i].test(u)){hit=true;break;}}
        }
        this.__tx=hit;
        return xo.apply(this,arguments);
      };
      XMLHttpRequest.prototype.send=function(){
        if(this.__tx){
          var x=this;
          setTimeout(function(){
            try{
              Object.defineProperty(x,'readyState',{value:4,configurable:true});
              Object.defineProperty(x,'status',{value:200,configurable:true});
              Object.defineProperty(x,'statusText',{value:'OK',configurable:true});
              Object.defineProperty(x,'responseText',{value:'',configurable:true});
              Object.defineProperty(x,'response',{value:'',configurable:true});
              if(typeof x.onreadystatechange==='function')x.onreadystatechange(new Event('readystatechange'));
              if(typeof x.onload==='function')x.onload(new Event('load'));
              x.dispatchEvent(new Event('load'));
              x.dispatchEvent(new Event('loadend'));
            }catch(_){}
          },1);
          return;
        }
        return xs.apply(this,arguments);
      };
    }
    return;
  }
  if(n==='prevent-bab'){
    var Fab=function(){};
    Fab.prototype.check=function(){return false;};
    Fab.prototype.clearEvent=Fab.prototype.emitEvent=Fab.prototype.onDetected=Fab.prototype.setOption=function(){return this;};
    Fab.prototype.on=function(d,f){if(!d&&typeof f==='function')setTimeout(f,1);return this;};
    Fab.prototype.onNotDetected=function(f){if(typeof f==='function')setTimeout(f,1);return this;};
    var inst=new Fab();
    try{W.FuckAdBlock=W.BlockAdBlock=W.SniffAdBlock=Fab;W.fuckAdBlock=W.blockAdBlock=W.sniffAdBlock=inst;}catch(_){}
    return;
  }
  if(n==='json-prune'&&a1){
    var paths=a1.split(/\s+/).filter(Boolean),reqProps=a2?a2.split(/\s+/).filter(Boolean):[],jp=JSON.parse;
    JSON.parse=function(){
      var r=jp.apply(this,arguments);
      if(reqProps.length){for(var i=0;i<reqProps.length;i++){if(!hasPath(r,reqProps[i]))return r;}}
      return pruneObj(r,paths);
    };
    return;
  }
  if(n==='json-prune-fetch-response'&&a1){
    var paths=a1.split(/\s+/).filter(Boolean),reqProps=a2?a2.split(/\s+/).filter(Boolean):[],urlRe=a3?mkRe(a3):null,origF=W.fetch;
    if(typeof origF==='function'){
      W.fetch=function(inp){
        var u=typeof inp==='string'?inp:(inp&&inp.url||'');
        if(urlRe&&!urlRe.test(u))return origF.apply(this,arguments);
        return origF.apply(this,arguments).then(function(res){
          var ct=(res&&res.headers&&res.headers.get('content-type'))||'';
          if(!res||!res.ok||(ct&&ct.indexOf('json')<0&&ct.indexOf('text')<0))return res;
          return res.clone().text().then(function(txt){
            try{
              var j=JSON.parse(txt);
              if(reqProps.length){for(var i=0;i<reqProps.length;i++){if(!hasPath(j,reqProps[i]))return res;}}
              pruneObj(j,paths);
              var h=new Headers(res.headers);
              h.delete('content-length');
              return new Response(JSON.stringify(j),{status:res.status,statusText:res.statusText,headers:h});
            }catch(_){return res;}
          },function(){return res;});
        });
      };
    }
    return;
  }
  if(n==='set-attr'&&a1&&a2){
    var sel=a1,attr=a2,val=a3;
    var runSet=function(){
      try{
        var list=D.querySelectorAll(sel);
        for(var i=0;i<list.length;i++)list[i].setAttribute(attr,val);
      }catch(_){}
    };
    var scnt=0;
    var sstep=function(){if(D.hidden)return;runSet();if(++scnt<6)setTimeout(sstep,scnt*350);};
    if(D.readyState==='loading')D.addEventListener('DOMContentLoaded',sstep,{once:true});else setTimeout(sstep,10);
    return;
  }
  if((n==='remove-attr'||n==='remove-class')&&a1){
    var tokens=a1.split('|').filter(Boolean),sel=a2||(n==='remove-class'?'.'+tokens.join(',.'):'['+tokens.join('],[')+']');
    var run=function(){
      try{
        var list=D.querySelectorAll(sel);
        for(var i=0;i<list.length;i++){
          for(var j=0;j<tokens.length;j++){
            if(n==='remove-attr')list[i].removeAttribute(tokens[j]);
            else list[i].classList.remove(tokens[j]);
          }
        }
      }catch(_){}
    };
    var cnt=0;
    var step=function(){if(D.hidden)return;run();if(++cnt<6)setTimeout(step,cnt*350);};
    if(D.readyState==='loading')D.addEventListener('DOMContentLoaded',step,{once:true});else setTimeout(step,10);
    return;
  }
  if(n==='set-local-storage-item'&&a1){try{W.localStorage.setItem(a1,a2);}catch(_){}return;}
  if(n==='set-session-storage-item'&&a1){try{W.sessionStorage.setItem(a1,a2);}catch(_){}return;}
  if(n==='set-cookie'&&a1){try{D.cookie=a1+'='+a2+'; path=/; max-age=86400; SameSite=Lax';}catch(_){}return;}
  if(n==='nowoif'){
    var re=a1?mkRe(a1):null,ow=W.open;
    W.open=function(u){if(!re||re.test(String(u||'')))return null;return ow.apply(this,arguments);};
    return;
  }
  if(n==='noeval-if'){
    var re=a1?mkRe(a1):null,oe=W.eval;
    W.eval=function(s){if(!re||re.test(String(s||'')))return undefined;return oe.apply(this,arguments);};
    return;
  }
  if(n==='addEventListener-defuser'){
    var tr=a1?mkRe(a1):null,hr=a2?mkRe(a2):null,oa=EventTarget.prototype.addEventListener;
    EventTarget.prototype.addEventListener=function(t,h){
      var hs=typeof h==='function'?Function.prototype.toString.call(h):String(h||'');
      if((!tr||tr.test(t))&&(!hr||hr.test(hs)))return;
      return oa.apply(this,arguments);
    };
    return;
  }
}
"""
}
