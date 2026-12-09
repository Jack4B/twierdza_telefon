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
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ChromeReaderMode
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CodeOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.rememberCoroutineScope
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
import io.github.jack4b.shield.data.settings.ThemeMode
import io.github.jack4b.shield.engine.dns.DnsVerdict
import io.github.jack4b.shield.engine.link.ParsedUrl
import io.github.jack4b.shield.engine.link.UrlCleaner
import io.github.jack4b.shield.engine.web.ArticleExtractor
import io.github.jack4b.shield.engine.web.WebFilter
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.TechType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicReference

/**
 * Clean View 2.0 — bezpieczna przeglądarka podglądu stron:
 * - wycinanie reklam, trackerów i ramek ([WebFilter] + [io.github.jack4b.shield.engine.dns.DnsFilter]),
 * - Tryb „Bez JavaScriptu” (No-JS) do bezpiecznego podglądu podejrzanych linków,
 * - Tryb czytania (Reader Mode) działający w 100% offline także bez JavaScriptu,
 * - automatyczne czyszczenie ciasteczek, WebStorage, formularzy i cache po zamknięciu.
 */
class CleanWebActivity : ComponentActivity() {

    private val webFilterRef = AtomicReference<WebFilter>(WebFilter.Builder().build())
    private var webViewRef: WebView? = null
    @Volatile private var noJsEnabled: Boolean = false

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val initialUrl = intent?.getStringExtra(EXTRA_URL)?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
        if (initialUrl == null) {
            finish()
            return
        }
        val forceNoJs = intent?.getBooleanExtra(EXTRA_NO_JS, false) == true
        val settingsFlow = appContainer.settingsRepository.settings

        setContent {
            val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
            var currentUrl by remember { mutableStateOf(initialUrl) }
            var progress by remember { mutableIntStateOf(0) }
            var blockedCount by remember { mutableIntStateOf(0) }
            var filterReady by remember { mutableStateOf(false) }
            var noJs by remember { mutableStateOf(forceNoJs) }
            var readerMode by remember { mutableStateOf(false) }
            var readerLoading by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val (opener, openerDialog) = rememberUrlOpener(onOpened = {})
            val darkTheme = settings.themeMode != ThemeMode.LIGHT

            LaunchedEffect(Unit) {
                val initialSettings = settingsFlow.first()
                if (forceNoJs || initialSettings.cleanViewNoJs) {
                    noJs = true
                    noJsEnabled = true
                }
                webFilterRef.set(appContainer.adblockRepository.buildWebFilter())
                filterReady = true
            }

            fun applyNoJs(enabled: Boolean) {
                noJs = enabled
                noJsEnabled = enabled
                val wv = webViewRef ?: return
                @SuppressLint("SetJavaScriptEnabled")
                wv.settings.javaScriptEnabled = !enabled
                wv.settings.domStorageEnabled = !enabled
                if (!readerMode) wv.reload()
            }

            fun loadReader() {
                val wv = webViewRef ?: return
                if (readerLoading) return
                readerLoading = true
                scope.launch {
                    val html = fetchHtmlSafely(cleanTracking(currentUrl))
                    readerLoading = false
                    if (html.isNullOrBlank()) {
                        android.widget.Toast.makeText(this@CleanWebActivity, getString(R.string.cw_reader_failed), android.widget.Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    val host = runCatching { Uri.parse(currentUrl).host }.getOrNull().orEmpty()
                    val article = ArticleExtractor.extract(html, fallbackTitle = host)
                    val readerHtml = ArticleExtractor.toReaderHtml(article, host, darkTheme)
                    readerMode = true
                    wv.loadDataWithBaseURL(null, readerHtml, "text/html", "utf-8", null)
                }
            }

            fun toggleReader() {
                val wv = webViewRef ?: return
                if (readerMode) {
                    readerMode = false
                    wv.loadUrl(cleanTracking(currentUrl))
                    return
                }
                loadReader()
            }

            BackHandler {
                val wv = webViewRef
                when {
                    readerMode -> {
                        readerMode = false
                        wv?.loadUrl(cleanTracking(currentUrl))
                    }
                    wv != null && wv.canGoBack() -> wv.goBack()
                    else -> finish()
                }
            }

            ShieldTheme(
                themeMode = settings.themeMode,
                palette = settings.themePalette,
                dynamicColor = settings.dynamicColor,
                customAccentColor = settings.customAccentColor,
                amoledBlack = settings.amoledBlack,
            ) {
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
                                    IconButton(onClick = {
                                        if (readerMode) loadReader() else webViewRef?.reload()
                                    }) {
                                        Icon(Icons.Rounded.Refresh, stringResource(R.string.action_refresh))
                                    }
                                    IconButton(onClick = { opener.open(currentUrl) }) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.lr_2))
                                    }
                                },
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.xs),
                            ) {
                                FilterChip(
                                    selected = noJs,
                                    onClick = { applyNoJs(!noJs) },
                                    leadingIcon = { Icon(Icons.Rounded.CodeOff, null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(stringResource(R.string.cw_no_js)) },
                                )
                                FilterChip(
                                    selected = readerMode,
                                    enabled = !readerLoading,
                                    onClick = { toggleReader() },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ChromeReaderMode, null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(stringResource(R.string.cw_reader_mode)) },
                                )
                            }
                            when {
                                !filterReady || readerLoading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                progress in 1..99 -> LinearProgressIndicator(
                                    progress = { progress / 100f },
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
                                        startNoJs = noJs,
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

    private suspend fun fetchHtmlSafely(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = URL(url)
            if (parsed.protocol != "http" && parsed.protocol != "https") return@withContext null
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; Mobile) Tarcza-CleanView/2.0")
                setRequestProperty("Accept", "text/html,application/xhtml+xml")
            }
            try {
                if (conn.responseCode !in 200..299) return@withContext null
                val finalProto = conn.url?.protocol
                if (finalProto != "http" && finalProto != "https") return@withContext null
                val charset = parseCharset(conn.contentType)
                conn.inputStream.use { input ->
                    val buf = ByteArray(512 * 1024)
                    var total = 0
                    while (total < buf.size) {
                        val n = input.read(buf, total, buf.size - total)
                        if (n <= 0) break
                        total += n
                    }
                    String(buf, 0, total, charset)
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun parseCharset(contentType: String?): java.nio.charset.Charset {
        val raw = contentType?.substringAfter("charset=", "")?.substringBefore(';')?.trim()?.trim('"', '\'')
        if (raw.isNullOrBlank()) return Charsets.UTF_8
        return runCatching { java.nio.charset.Charset.forName(raw) }.getOrDefault(Charsets.UTF_8)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createCleanWebView(
        ctx: Context,
        startNoJs: Boolean,
        onUrl: (String) -> Unit,
        onProgress: (Int) -> Unit,
        onBlocked: () -> Unit,
    ): WebView = WebView(ctx).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        settings.apply {
            javaScriptEnabled = !startNoJs
            domStorageEnabled = !startNoJs
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            cacheMode = WebSettings.LOAD_NO_CACHE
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
                if (url != null && url.startsWith("http", ignoreCase = true)) {
                    onUrl(url)
                    pageHost = Uri.parse(url).host.orEmpty().lowercase()
                }
                if (!noJsEnabled) view?.let { injectCosmetics(it, pageHost) }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (url != null && url.startsWith("http", ignoreCase = true)) {
                    onUrl(url)
                    pageHost = Uri.parse(url).host.orEmpty().lowercase()
                }
                if (!noJsEnabled) view?.let { injectCosmetics(it, pageHost) }
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val req = request ?: return null
                if (req.isForMainFrame) return null
                val urlStr = req.url?.toString() ?: return null
                val host = req.url?.host?.lowercase().orEmpty()
                if (host.isEmpty()) return null

                // W trybie Bez JavaScriptu wycinamy dodatkowo żądania skryptów na poziomie sieciowym.
                val type = guessType(req)
                if (noJsEnabled && type == WebFilter.Type.SCRIPT) {
                    onBlocked()
                    return emptyResponse()
                }

                val dnsFilter = appContainer.adblockRepository.filter
                if (dnsFilter.decide(host).verdict == DnsVerdict.BLOCK) {
                    onBlocked()
                    return emptyResponse()
                }
                val wf = webFilterRef.get()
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
            path.endsWith(".js") || path.endsWith(".mjs") || req.requestHeaders["Sec-Fetch-Dest"] == "script" -> WebFilter.Type.SCRIPT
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
            clearFormData()
            clearHistory()
            clearCache(true)
            destroy()
        }
        webViewRef = null
        // Prywatność: pełne czyszczenie ciasteczek i WebStorage po zamknięciu Clean View 2.0.
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
        }
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_URL = "io.github.jack4b.shield.CLEAN_URL"
        private const val EXTRA_NO_JS = "io.github.jack4b.shield.CLEAN_NO_JS"

        fun intent(context: Context, url: String, noJs: Boolean = false): Intent =
            Intent(context, CleanWebActivity::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_NO_JS, noJs)
    }
}
