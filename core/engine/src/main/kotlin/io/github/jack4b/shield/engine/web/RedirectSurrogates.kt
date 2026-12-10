package io.github.jack4b.shield.engine.web

/**
 * Surogaty (bezpieczne atrapy zasobów) dla modyfikatorów `$redirect=` / `$redirect-rule=` z list uBlock Origin i AdGuard.
 *
 * Zamiast zwracać `403 Forbidden` (co natychmiast odpala `script.onerror` / `fetch().catch()` w skryptach anty-adblockowych
 * na portalach typu donald.pl, wykop.pl, wp.pl, onet.pl), proxy HTTPS zwraca `200 OK` z lekką atrapą zgodną z API
 * oczekiwanym przez stronę — zero reklam, zero połączeń z trackerami i brak alarmu wykrycia blokera.
 */
object RedirectSurrogates {

    data class Surrogate(
        val contentType: String,
        val bytes: ByteArray,
    )

    private val TRANSPARENT_GIF_1X1 = byteArrayOf(
        0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00, 0x80.toByte(), 0x00, 0x00,
        0x00, 0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x21, 0xF9.toByte(), 0x04,
        0x01, 0x00, 0x00, 0x00, 0x00, 0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
        0x02, 0x02, 0x44, 0x01, 0x00, 0x3B,
    )

    private val NOOP_JS = Surrogate(
        "application/javascript; charset=utf-8",
        "(() => {})();\n".toByteArray(Charsets.UTF_8),
    )

    private val NOOP_CSS = Surrogate(
        "text/css; charset=utf-8",
        "/* tarcza */\n".toByteArray(Charsets.UTF_8),
    )

    private val NOOP_TXT = Surrogate(
        "text/plain; charset=utf-8",
        ByteArray(0),
    )

    private val NOOP_JSON = Surrogate(
        "application/json; charset=utf-8",
        "{}".toByteArray(Charsets.UTF_8),
    )

    private val NOOP_HTML = Surrogate(
        "text/html; charset=utf-8",
        "<!doctype html><html><head><meta charset=\"utf-8\"></head><body></body></html>".toByteArray(Charsets.UTF_8),
    )

    private val NOOP_VMAP_XML = Surrogate(
        "application/xml; charset=utf-8",
        """<?xml version="1.0" encoding="UTF-8"?><vmap:VMAP xmlns:vmap="http://www.iab.net/videosuite/vmap" version="1.0"/>""".toByteArray(Charsets.UTF_8),
    )

    // Minimalna poprawna cisza MPEG-1 Layer 3 (1 ramka 128 kbps 44.1 kHz, 417 B) — nie psuje dekoderów audio/video.
    private val NOOP_MP3 = Surrogate(
        "audio/mpeg",
        ByteArray(417).apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xFB.toByte()
            this[2] = 0x90.toByte()
            this[3] = 0x00
        },
    )

    // Minimalny nagłówek ISO BMFF ftyp dla pustego strumienia MP4 (nie zwraca JS jako video/mp4!).
    private val NOOP_MP4 = Surrogate(
        "video/mp4",
        byteArrayOf(
            0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70, 0x69, 0x73, 0x6F, 0x6D,
            0x00, 0x00, 0x02, 0x00, 0x69, 0x73, 0x6F, 0x6D, 0x6D, 0x70, 0x34, 0x31,
        ),
    )

    private val GIF_1X1 = Surrogate("image/gif", TRANSPARENT_GIF_1X1)

    private val ADSBYGOOGLE_JS = Surrogate(
        "application/javascript; charset=utf-8",
        """
        (function(){
          'use strict';
          var p = { loaded: true, push: function(){ return 0; } };
          var q = window.adsbygoogle;
          if (Array.isArray(q)) { p.length = q.length; }
          try { window.adsbygoogle = p; } catch(_) {}
          try {
            var els = document.querySelectorAll('ins.adsbygoogle');
            for (var i = 0; i < els.length; i++) {
              els[i].setAttribute('data-adsbygoogle-status', 'done');
              els[i].setAttribute('data-ad-status', 'unfilled');
            }
          } catch(_) {}
        })();
        """.trimIndent().toByteArray(Charsets.UTF_8),
    )

    private val GPT_JS = Surrogate(
        "application/javascript; charset=utf-8",
        """
        (function(){
          'use strict';
          var noop = function(){};
          var noopThis = function(){ return this; };
          var noopNull = function(){ return null; };
          var noopArr = function(){ return []; };
          var noopStr = function(){ return ''; };
          var slot = {
            addService: noopThis, clearCategoryExclusions: noopThis, clearTargeting: noopThis,
            defineSizeMapping: noopThis, get: noopNull, getAdUnitPath: noopStr, getAttributeKeys: noopArr,
            getCategoryExclusions: noopArr, getDomId: noopStr, getSlotElementId: noopStr, getSlotId: noopThis,
            getTargeting: noopArr, getTargetingKeys: noopArr, set: noopThis, setCategoryExclusion: noopThis,
            setClickUrl: noopThis, setCollapseEmptyDiv: noopThis, setForceSafeFrame: noopThis,
            setSafeFrameConfig: noopThis, setTargeting: noopThis, updateTargetingFromMap: noopThis
          };
          var pubads = {
            addEventListener: noopThis, clear: noop, clearCategoryExclusions: noopThis, clearTagForChildDirectedTreatment: noopThis,
            clearTargeting: noopThis, collapseEmptyDivs: noop, defineOutOfPagePassback: function(){ return slot; },
            definePassback: function(){ return slot; }, disableInitialLoad: noop, display: noop,
            enableAsyncRendering: noop, enableLazyLoad: noop, enableSingleRequest: noop, enableSyncRendering: noop,
            enableVideoAds: noop, get: noopNull, getAttributeKeys: noopArr, getSlots: noopArr, getTargeting: noopArr,
            getTargetingKeys: noopArr, isInitialLoadDisabled: function(){ return false; }, refresh: noop,
            removeEventListener: noop, set: noopThis, setCategoryExclusion: noopThis, setCentering: noop,
            setCookieOptions: noopThis, setForceSafeFrame: noopThis, setLocation: noopThis, setPrivacySettings: noopThis,
            setPublisherProvidedId: noopThis, setRequestNonPersonalizedAds: noopThis, setSafeFrameConfig: noopThis,
            setTagForChildDirectedTreatment: noopThis, setTagForUnderAgeOfConsent: noopThis, setTargeting: noopThis,
            setVideoContent: noopThis, updateCorrelator: noop
          };
          var gt = window.googletag = window.googletag || {};
          var prevCmd = Array.isArray(gt.cmd) ? gt.cmd.slice() : [];
          gt.apiReady = true;
          gt.pubadsReady = true;
          gt.cmd = {
            push: function(fn){ if (typeof fn === 'function') { try { fn(); } catch(_) {} } return 1; }
          };
          gt.companionAds = function(){ return { addEventListener: noopThis, enableSyncLoading: noop, setRefreshUnfilledSlots: noop }; };
          gt.content = function(){ return { addEventListener: noopThis, setContent: noop }; };
          gt.defineOutOfPageSlot = function(){ return slot; };
          gt.defineSlot = function(){ return slot; };
          gt.destroySlots = noop;
          gt.disablePublisherConsole = noop;
          gt.display = noop;
          gt.enableServices = noop;
          gt.getVersion = function(){ return '2026010101'; };
          gt.openConsole = noop;
          gt.pubads = function(){ return pubads; };
          gt.setAdIframeTitle = noop;
          gt.sizeMapping = function(){ return { addSize: noopThis, build: noopArr }; };
          for (var i = 0; i < prevCmd.length; i++) { gt.cmd.push(prevCmd[i]); }
        })();
        """.trimIndent().toByteArray(Charsets.UTF_8),
    )

    private val GTM_JS = Surrogate(
        "application/javascript; charset=utf-8",
        """
        (function(){
          'use strict';
          var noop = function(){};
          var w = window;
          w.ga = w.ga || noop;
          var dl = w.dataLayer;
          if (dl && typeof dl.push === 'function') {
            var orig = dl.push.bind(dl);
            dl.push = function(o){
              if (o && typeof o.eventCallback === 'function') {
                setTimeout(o.eventCallback, 1);
              }
              return orig(o);
            };
            if (Array.isArray(dl)) {
              for (var i = 0; i < dl.length; i++) {
                if (dl[i] && typeof dl[i].eventCallback === 'function') setTimeout(dl[i].eventCallback, 1);
              }
            }
          }
        })();
        """.trimIndent().toByteArray(Charsets.UTF_8),
    )

    private val GA_JS = Surrogate(
        "application/javascript; charset=utf-8",
        """
        (function(){
          'use strict';
          var noop = function(){};
          var ga = function(){
            var last = arguments[arguments.length - 1];
            if (last && typeof last.hitCallback === 'function') setTimeout(last.hitCallback, 1);
          };
          ga.q = []; ga.l = Date.now(); ga.loaded = true;
          ga.create = function(){ return { get: noop, set: noop, send: noop }; };
          ga.getByName = function(){ return null; };
          ga.getAll = function(){ return []; };
          ga.remove = noop;
          window.ga = ga;
          window._gaq = window._gaq || { push: function(a){ if (typeof a === 'function') try { a(); } catch(_) {} } };
        })();
        """.trimIndent().toByteArray(Charsets.UTF_8),
    )

    private val NOFAB_JS = Surrogate(
        "application/javascript; charset=utf-8",
        """
        (function(){
          'use strict';
          var Fab = function(){};
          Fab.prototype.check = function(){ return false; };
          Fab.prototype.clearEvent = function(){ return this; };
          Fab.prototype.emitEvent = function(){ return this; };
          Fab.prototype.on = function(detected, fn){ if (!detected && typeof fn === 'function') setTimeout(fn, 1); return this; };
          Fab.prototype.onDetected = function(){ return this; };
          Fab.prototype.onNotDetected = function(fn){ if (typeof fn === 'function') setTimeout(fn, 1); return this; };
          Fab.prototype.setOption = function(){ return this; };
          var inst = new Fab();
          try { window.FuckAdBlock = window.BlockAdBlock = window.SniffAdBlock = Fab; } catch(_) {}
          try { window.fuckAdBlock = window.blockAdBlock = window.sniffAdBlock = inst; } catch(_) {}
          try { window.canRunAds = true; window.isAdBlockActive = false; } catch(_) {}
        })();
        """.trimIndent().toByteArray(Charsets.UTF_8),
    )

    private val PREBID_ADS_JS = Surrogate(
        "application/javascript; charset=utf-8",
        "window.canRunAds=true;window.isAdBlockActive=false;window.adblock=false;\n".toByteArray(Charsets.UTF_8),
    )

    private val SCORECARD_JS = Surrogate(
        "application/javascript; charset=utf-8",
        "window.COMSCORE=window.COMSCORE||{beacon:function(){},purge:function(){}};\n".toByteArray(Charsets.UTF_8),
    )

    /** Normalizuje nazwę zasobu `$redirect=nazwa:priorytet` → kanoniczny klucz (małe litery, bez priorytetu). */
    fun normalizeToken(raw: String): String {
        val clean = raw.trim().lowercase()
        val colon = clean.indexOf(':')
        return if (colon > 0) clean.substring(0, colon) else clean
    }

    /** Zwraca bezpieczny surogat dla modyfikatora `$redirect=` / `$redirect-rule=` lub `null`, jeśli nieznany. */
    fun resolve(rawToken: String?): Surrogate? {
        if (rawToken.isNullOrBlank()) return null
        return when (normalizeToken(rawToken)) {
            "noopjs", "noop.js", "empty", "blank-js" -> NOOP_JS
            "noop-0.1s.mp3", "noopmp3-0.1s", "blank-mp3" -> NOOP_MP3
            "noop-1s.mp4", "noopmp4-1s", "blank-mp4" -> NOOP_MP4
            "noopvmap-1.0", "noopvmap-1.0.xml", "noopvast-2.0", "noopvast-3.0" -> NOOP_VMAP_XML
            "noopcss", "noop.css", "blank-css" -> NOOP_CSS
            "nooptxt", "noop.txt", "nooptext", "blank-text" -> NOOP_TXT
            "noopjson", "empty.json" -> NOOP_JSON
            "noopframe", "noop.html", "blank-html", "click2load.html" -> NOOP_HTML
            "1x1.gif", "1x1-transparent.gif", "2x2.png", "2x2-transparent.png",
            "3x2.png", "3x2-transparent.png", "32x32.png", "32x32-transparent.png" -> GIF_1X1
            "googlesyndication_adsbygoogle.js", "googlesyndication-adsbygoogle", "adsbygoogle.js",
            "googlesyndication.com/adsbygoogle.js" -> ADSBYGOOGLE_JS
            "googletagservices_gpt.js", "googletagservices-gpt", "gpt.js",
            "googletagservices.com/gpt.js" -> GPT_JS
            "googletagmanager_gtm.js", "googletagmanager-gtm", "gtm.js" -> GTM_JS
            "google-analytics_analytics.js", "google-analytics-analytics",
            "google-analytics_ga.js", "google-analytics-ga", "google-analytics_cx_api.js" -> GA_JS
            "fuckadblock.js-3.2.0", "nofab", "bab-defuser", "prevent-bab" -> NOFAB_JS
            "prebid-ads.js", "prebid-ads", "hd-main.js", "nobab2" -> PREBID_ADS_JS
            "scorecardresearch_beacon.js", "scorecardresearch-beacon" -> SCORECARD_JS
            else -> null
        }
    }
}
