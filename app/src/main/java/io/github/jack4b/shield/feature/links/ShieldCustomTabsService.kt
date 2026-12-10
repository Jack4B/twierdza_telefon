package io.github.jack4b.shield.feature.links

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel

/**
 * Usługa Custom Tabs (android.support.customtabs.action.CustomTabsService).
 *
 * Dlaczego jest potrzebna: aplikacje takie jak Pepper, Gmail, Reddit, Facebook czy X otwierają
 * linki przez AndroidX `CustomTabsClient.getPackageName()`. Jeśli domyślna przeglądarka (Tarcza)
 * nie deklaruje usługi Custom Tabs, biblioteka AndroidX ignoruje ustawienie domyślnej przeglądarki
 * i wysyła link bezpośrednio do Chrome (`setPackage("com.android.chrome")`), całkowicie omijając
 * Link Shield i czyszczenie linków.
 *
 * Z tą usługą `CustomTabsClient` wybiera Tarczę (gdy jest domyślną przeglądarką), a kliknięty
 * adres trafia prosto do [LinkInterceptActivity], gdzie jest sprawdzany, rozpakowywany i oczyszczany.
 */
class ShieldCustomTabsService : Service() {

    private val binder = CustomTabsStubBinder()

    override fun onBind(intent: Intent?): IBinder = binder

    /**
     * Minimalna implementacja zamrożonego protokołu IPC `android.support.customtabs.ICustomTabsService`
     * (zero zewnętrznych zależności, bez uruchamiania wątków w tle i bez ładowania stron).
     */
    internal class CustomTabsStubBinder : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == INTERFACE_TRANSACTION) {
                reply?.writeString(DESCRIPTOR)
                return true
            }
            if (code !in FIRST_CALL_TRANSACTION..LAST_CALL_TRANSACTION) {
                return super.onTransact(code, data, reply, flags)
            }
            data.enforceInterface(DESCRIPTOR)
            reply?.writeNoException()
            val result = when (code) {
                TRANSACTION_WARMUP,
                TRANSACTION_NEW_SESSION,
                TRANSACTION_MAY_LAUNCH_URL,
                TRANSACTION_UPDATE_VISUALS,
                TRANSACTION_NEW_SESSION_WITH_EXTRAS,
                -> 1
                else -> 0
            }
            reply?.writeInt(result)
            return true
        }
    }

    companion object {
        const val ACTION_CUSTOM_TABS_SERVICE = "android.support.customtabs.action.CustomTabsService"
        internal const val DESCRIPTOR = "android.support.customtabs.ICustomTabsService"
        // Zamrożone kody transakcji z AOSP androidx.browser ICustomTabsService.aidl:
        internal const val TRANSACTION_WARMUP = IBinder.FIRST_CALL_TRANSACTION + 1
        internal const val TRANSACTION_NEW_SESSION = IBinder.FIRST_CALL_TRANSACTION + 2
        internal const val TRANSACTION_MAY_LAUNCH_URL = IBinder.FIRST_CALL_TRANSACTION + 3
        internal const val TRANSACTION_UPDATE_VISUALS = IBinder.FIRST_CALL_TRANSACTION + 5
        internal const val TRANSACTION_NEW_SESSION_WITH_EXTRAS = IBinder.FIRST_CALL_TRANSACTION + 9
    }
}
