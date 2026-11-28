package io.github.jack4b.shield.feature.links

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.core.net.toUri

/** [isApp] = aplikacja obsługująca konkretny adres (np. Instagram), nie przeglądarka. */
data class BrowserApp(val packageName: String, val label: String, val icon: Drawable?, val isApp: Boolean = false)

/** Przeglądarki zainstalowane na telefonie (bez Tarczy) — cel dla sprawdzonych linków. */
object BrowserList {

    fun browsers(context: Context): List<BrowserApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_VIEW, "https://example.com/".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        @Suppress("DEPRECATION")
        return pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .map { it.activityInfo }
            .filter { it.packageName != context.packageName && it.packageName != "android" }
            .distinctBy { it.packageName }
            .map { BrowserApp(it.packageName, it.loadLabel(pm).toString(), runCatching { it.loadIcon(pm) }.getOrNull()) }
            .sortedBy { it.label.lowercase() }
    }

    fun isInstalled(context: Context, packageName: String): Boolean =
        runCatching { context.packageManager.getApplicationInfo(packageName, 0) }.isSuccess

    fun label(context: Context, packageName: String): String? = runCatching {
        val pm = context.packageManager
        pm.getApplicationInfo(packageName, 0).loadLabel(pm).toString()
    }.getOrNull()
}
