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
     * Otwiera URL w przeglądarce, z pominięciem samej Tarczy (żeby nie zrobić pętli,
     * gdy Tarcza jest domyślną aplikacją dla linków).
     */
    fun open(context: Context, url: String) {
        val view = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        val resolved = context.packageManager.resolveActivity(view, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
        val defaultPackage = resolved?.packageName
        val isRealDefault = defaultPackage != null &&
            defaultPackage != context.packageName &&
            defaultPackage != "android" &&
            !resolved.name.contains("Resolver", ignoreCase = true)
        // Gdy Tarcza jest domyślną przeglądarką: wybrana przeglądarka, a jeśli jest tylko jedna inna — ta.
        val target = preferredBrowser?.takeIf { BrowserList.isInstalled(context, it) }
            ?: defaultPackage.takeIf { isRealDefault }
            ?: BrowserList.browsers(context).singleOrNull()?.packageName

        val intent = if (target != null) {
            Intent(view).setPackage(target)
        } else {
            Intent.createChooser(view, "Otwórz w").putExtra(
                Intent.EXTRA_EXCLUDE_COMPONENTS,
                arrayOf(ComponentName(context, LinkInterceptActivity::class.java)),
            )
        }
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Brak aplikacji do otwarcia linku", Toast.LENGTH_SHORT).show()
        }
    }

    /** Zawsze pokazuje wybór aplikacji (bez Tarczy) — np. otwarcie w innej przeglądarce. */
    fun openWith(context: Context, url: String) {
        val view = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        val chooser = Intent.createChooser(view, "Otwórz w").putExtra(
            Intent.EXTRA_EXCLUDE_COMPONENTS,
            arrayOf(ComponentName(context, LinkInterceptActivity::class.java)),
        )
        if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
    }

    fun share(context: Context, url: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
        val chooser = Intent.createChooser(send, "Udostępnij link").putExtra(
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
            Toast.makeText(context, "Skopiowano", Toast.LENGTH_SHORT).show()
        }
    }
}
