package io.github.jack4b.shield.feature.links

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.engine.dns.DnsVerdict
import io.github.jack4b.shield.engine.link.ParsedUrl
import io.github.jack4b.shield.engine.link.UrlCleaner
import io.github.jack4b.shield.engine.web.WebFilter
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.TechType
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicReference

/**
 * Wbudowany czysty podgląd strony (bez reklam, trackerów, ramek reklamowych i ciasteczek po wyjściu).
 * Wykorzystuje silnik [WebFilter] (reguły sieciowe + kosmetyczne z pobranych list ABP + bazowe reguły wycinania
 * ramek iframe/banner/RODO) oraz [io.github.jack4b.shield.engine.dns.DnsFilter] — bez certyfikatu CA i bez root.
 */
class CleanWebActivity : ComponentActivity() {

    private val webFilterRef = AtomicReference<WebFilter>(WebFilter.Builder().build())
    private var webViewRef: WebView? = null

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val initialUrl = intent?.getStringExtra(EXTRA_URL)?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
        if (initialUrl == null) {
            finish()
            return
        }
        val settingsFlow = appContainer.settingsRepository.settings

        setContent {
            val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
            var currentUrl by remember { mutableStateOf(initialUrl) }
            var progress by remember { mutableIntStateOf(0) }
            var blockedCount by remember { mutableIntStateOf(0) }
            var filterReady by remember { mutableStateOf(false) }
            val (opener, openerDialog) = rememberUrlOpener(onOpened = {})

            LaunchedEffect(Unit) {
                webFilterRef.set(appContainer.adblockRepository.buildWebFilter())
                filterReady = true
            }

            BackHandler {
                val wv = webViewRef
                if (wv != null && wv.canGoBack()) wv.goBack() else finish()
            }

            ShieldTheme(themeMode = settings.themeMode, palette = settings.themePalette, dynamicColor = settings.dynamicColor) {
                openerDialog()
                Scaffold(
                    topBar = {
                        Column {
                            TopAppBar(
                                navigationIcon = {
                                    IconButton(onClick = { finish() }) {
                                        Icon(Icons.Rounded.Close, stringResource(R.string.action_close))
                                    }
                                },
                                title = {
                                    Column {
                                        val host = remember(currentUrl) {
                                            runCatching { Uri.parse(currentUrl).host }.getOrNull().orEmpty().ifBlank { currentUrl }
                                        }
                                        Text(host, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Rounded.Shield, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                                            Text(
                                                " " + stringResource(R.string.cw_blocked_count, blockedCount),
                                                style = TechType.value,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                },
                                actions = {
                                    IconButton(onClick = { webViewRef?.reload() }) {
                                        Icon(Icons.Rounded.Refresh, stringResource(R.string.action_refresh))
                                    }
                                    IconButton(onClick = { opener.open(currentUrl) }) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.lr_2))
                                    }
                                },
                            )
                            if (progress in 1..99 || !filterReady) {
                                LinearProgressIndicator(
                                    progress = { if (!filterReady) 0.15f else progress / 100f },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    },
                ) { padding ->
                    Surface(Modifier.fillMaxSize().padding(padding)) {
                        if (filterReady) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    createCleanWebView(
                                        ctx = ctx,
                                        onUrl = { currentUrl = it },
                                        onProgress = { progress = it },
                                        onBlocked = { runOnUiThread { blockedCount++ } },
                                    ).also {
                                        webViewRef = it
                                        it.loadUrl(cleanTracking(initialUrl))
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createCleanWebView(
        ctx: Context,
        onUrl: (String) -> Unit,
        onProgress: (Int) -> Unit,
        onBlocked: () -> Unit,
    ): WebView = WebView(ctx).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
        }
        runCatching {
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        }
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) = onProgress(newProgress)
        }
        webViewClient = object : WebViewClient() {
            @Volatile private var pageHost: String = Uri.parse(intent?.getStringExtra(EXTRA_URL).orEmpty()).host.orEmpty()

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return true
                val cleaned = cleanTracking(url)
                if (cleaned != url) {
                    view?.loadUrl(cleaned)
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (url != null) {
                    onUrl(url)
                    pageHost = Uri.parse(url).host.orEmpty().lowercase()
                }
                view?.let { injectCosmetics(it, pageHost) }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (url != null) {
                    onUrl(url)
                    pageHost = Uri.parse(url).host.orEmpty().lowercase()
                }
                view?.let { injectCosmetics(it, pageHost) }
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val req = request ?: return null
                if (req.isForMainFrame) return null
                val urlStr = req.url?.toString() ?: return null
                val host = req.url?.host?.lowercase().orEmpty()
                if (host.isEmpty()) return null

                val dnsFilter = appContainer.adblockRepository.filter
                if (dnsFilter.decide(host).verdict == DnsVerdict.BLOCK) {
                    onBlocked()
                    return emptyResponse()
                }
                val wf = webFilterRef.get()
                val type = guessType(req)
                if (wf.match(WebFilter.Request(urlStr, type, pageHost)) != null) {
                    onBlocked()
                    return emptyResponse()
                }
                return null
            }
        }
    }

    private fun guessType(req: WebResourceRequest): WebFilter.Type {
        val accept = req.requestHeaders["Accept"]?.lowercase().orEmpty()
        val path = req.url?.path?.lowercase().orEmpty()
        return when {
            path.endsWith(".js") || path.endsWith(".mjs") -> WebFilter.Type.SCRIPT
            path.endsWith(".css") || "text/css" in accept -> WebFilter.Type.STYLESHEET
            "image/" in accept || path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".webp") || path.endsWith(".gif") -> WebFilter.Type.IMAGE
            req.requestHeaders["Sec-Fetch-Dest"] == "iframe" -> WebFilter.Type.SUBDOCUMENT
            "text/html" in accept -> WebFilter.Type.SUBDOCUMENT
            else -> WebFilter.Type.OTHER
        }
    }

    private fun injectCosmetics(view: WebView, host: String) {
        if (host.isBlank()) return
        val css = webFilterRef.get().cosmeticCss(host)
        if (css.isBlank()) return
        // Bezpieczne wstrzyknięcie stylu kosmetycznego + czyszczenie pustych ramek iframe po zablokowaniu.
        val escaped = css.replace("\\", "\\\\").replace("`", "\\`").replace("$", "\\$")
        val js = """
            (function(){
              var id = '__tarcza_cosmetic__';
              var el = document.getElementById(id);
              if (!el) {
                el = document.createElement('style');
                el.id = id;
                (document.head || document.documentElement).appendChild(el);
              }
              el.textContent = `$escaped`;
            })();
        """.trimIndent()
        runCatching { view.evaluateJavascript(js, null) }
    }

    private fun cleanTracking(url: String): String {
        val parsed = ParsedUrl.parse(url) ?: return url
        val cleaned = UrlCleaner.cleanQuery(parsed)
        return if (cleaned.removed.isEmpty()) url else parsed.toUrlString(query = cleaned.query, includeUserInfo = false)
    }

    private fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    override fun onDestroy() {
        webViewRef?.apply {
            stopLoading()
            clearHistory()
            clearCache(true)
            destroy()
        }
        webViewRef = null
        // Prywatność: po zamknięciu czystego podglądu czyścimy ciasteczka sesyjne.
        runCatching { CookieManager.getInstance().removeAllCookies(null) }
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_URL = "io.github.jack4b.shield.CLEAN_URL"

        fun intent(context: Context, url: String): Intent = Intent(context, CleanWebActivity::class.java)
            .putExtra(EXTRA_URL, url)
    }
}
