package io.github.jack4b.shield.data

import android.app.Application
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/**
 * Teksty dla warstwy danych bez Contextu (klienci HTTP, repozytoria): komunikaty błędów i werdykty online.
 * Ustawiane w `ShieldApp.onCreate`; w testach Robolectric — zasoby bieżącej aplikacji.
 */
object AppText {
    @Volatile
    private var res: Resources? = null

    fun init(app: Application) {
        res = app.resources
    }

    private fun resources(): Resources = res ?: runCatching {
        val app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as Application
        app.resources
    }.getOrElse { error("AppText nie zainicjalizowany") }

    fun get(@StringRes id: Int, vararg args: Any): String = resources().getString(id, *args)

    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String = resources().getQuantityString(id, count, *args)
}
