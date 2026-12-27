package io.github.jack4b.shield.feature.setup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import io.github.jack4b.shield.R

/**
 * Producenci, którzy poza optymalizacją baterii mają własny przełącznik autostartu. Bez niego telefon potrafi nie
 * uruchomić Tarczy po restarcie ani po zamknięciu w tle. Odczytuje go i włącza [KeepAlive], o ile telefon na to pozwala.
 */
enum class PhoneMaker(@StringRes val autostartText: Int?) {
    /** Xiaomi, Redmi, POCO (MIUI i HyperOS). */
    XIAOMI(R.string.mv_autostart_xiaomi),

    /** Oppo, Realme, OnePlus (ColorOS, realme UI, OxygenOS). */
    OPLUS(R.string.mv_autostart_oplus),
    OTHER(null),
    ;

    companion object {
        fun current(): PhoneMaker = of(Build.MANUFACTURER, Build.BRAND)

        fun of(manufacturer: String?, brand: String?): PhoneMaker {
            val names = setOf(manufacturer.orEmpty().lowercase(), brand.orEmpty().lowercase())
            return when {
                names.any { it in setOf("xiaomi", "redmi", "poco") } -> XIAOMI
                names.any { it in setOf("oppo", "realme", "oneplus") } -> OPLUS
                else -> OTHER
            }
        }
    }
}

object BackgroundGuide {
    /**
     * Od ekranu autostartu do informacji o aplikacji. Nazwa ekranu Xiaomi nie jest udokumentowana i może zniknąć
     * z nową wersją systemu, dlatego ostatni krok zawsze jest zwykłym ekranem Androida.
     */
    fun autostartIntents(context: Context, maker: PhoneMaker): List<Intent> = buildList {
        if (maker == PhoneMaker.XIAOMI) {
            add(Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
        }
        add(appInfo(context))
    }

    fun appInfo(context: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    /** Otwiera pierwszy ekran, który istnieje na tym telefonie. */
    fun openFirst(context: Context, intents: List<Intent>): Boolean =
        intents.any { runCatching { context.startActivity(it) }.isSuccess }
}
