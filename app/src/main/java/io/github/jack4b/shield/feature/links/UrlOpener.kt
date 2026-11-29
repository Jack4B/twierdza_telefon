package io.github.jack4b.shield.feature.links

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.core.net.toUri

object UrlOpener {

    /** Przeglądarka wybrana w ustawieniach Link Shield (aktualizowana z ustawień w [io.github.jack4b.shield.ShieldApp]). */
    @Volatile
    var preferredBrowser: String? = null

    /**
     * Aplikacja, w której link otworzy się bez pytania: przeglądarka z ustawień → prawdziwa domyślna
     * (także aplikacja z weryfikowanym linkiem, np. Instagram) → jedyna aplikacja, która obsługuje ten adres.
     * Null = trzeba zapytać (okno wyboru w Tarczy, [OpenWithDialog]).
     */
    fun directTarget(context: Context, url: String): String? {
        val view = viewIntent(url)
        val resolved = context.packageManager.resolveActivity(view, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
        val defaultPackage = resolved?.packageName
        val isRealDefault = defaultPackage != null &&
            defaultPackage != context.packageName &&
            defaultPackage != "android" &&
            !resolved.name.contains("Resolver", ignoreCase = true) &&
            !resolved.name.contains("Chooser", ignoreCase = true)
        return preferredBrowser?.takeIf { BrowserList.isInstalled(context, it) }
            ?: defaultPackage.takeIf { isRealDefault }
            ?: candidates(context, url).singleOrNull()?.packageName
    }

    /**
     * Aplikacje do wyboru: najpierw te, które obsługują właśnie ten adres (np. Instagram, YouTube),
     * potem przeglądarki. Bez Tarczy. Tarcza ma QUERY_ALL_PACKAGES, więc widzi wszystkie.
     */
    fun candidates(context: Context, url: String): List<BrowserApp> {
        val pm = context.packageManager
        val browsers = BrowserList.browsers(context)
        val browserPkgs = browsers.map { it.packageName }.toSet()
        @Suppress("DEPRECATION")
        val handlers = runCatching { pm.queryIntentActivities(viewIntent(url), PackageManager.MATCH_ALL) }.getOrDefault(emptyList())
            .map { it.activityInfo }
            .filter { it.packageName != context.packageName && it.packageName != "android" && it.packageName !in browserPkgs }
            .distinctBy { it.packageName }
            .map { BrowserApp(it.packageName, it.loadLabel(pm).toString(), runCatching { it.loadIcon(pm) }.getOrNull(), isApp = true) }
        return handlers + browsers
    }

    /** Otwiera link we wskazanej aplikacji (jawnie — nigdy nie wraca do Tarczy). */
    fun launch(context: Context, url: String, packageName: String): Boolean {
        val intent = viewIntent(url).setPackage(packageName)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    /**
     * Otwiera bez pytania, jeśli wiadomo gdzie ([directTarget]); inaczej pierwsza przeglądarka.
     * Na ekranach z oknem wyboru używaj [rememberUrlOpener] — zapyta użytkownika.
     * Systemowego okna wyboru nie używamy: na części telefonów (ColorOS/Realme) z wykluczeniem Tarczy było puste.
     */
    fun open(context: Context, url: String) {
        val target = directTarget(context, url) ?: candidates(context, url).firstOrNull()?.packageName
        if (target == null || !launch(context, url, target)) noApp(context, url)
    }

    internal fun noApp(context: Context, url: String) {
        copy(context, url)
        Toast.makeText(context, context.getString(io.github.jack4b.shield.R.string.uo_no_browser), Toast.LENGTH_LONG).show()
    }

    internal fun viewIntent(url: String): Intent {
        val fixed = if (url.contains("://") || url.startsWith("mailto:") || url.startsWith("tel:")) url else "https://$url"
        return Intent(Intent.ACTION_VIEW, fixed.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    }

    fun share(context: Context, url: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
        val chooser = Intent.createChooser(send, context.getString(io.github.jack4b.shield.R.string.uo_share)).putExtra(
            Intent.EXTRA_EXCLUDE_COMPONENTS,
            arrayOf(ComponentName(context, LinkInterceptActivity::class.java)),
        )
        if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
    }

    fun copy(context: Context, url: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("link", url))
        // Android 13+ pokazuje własne potwierdzenie.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, context.getString(io.github.jack4b.shield.R.string.toast_copied), Toast.LENGTH_SHORT).show()
        }
    }
}
