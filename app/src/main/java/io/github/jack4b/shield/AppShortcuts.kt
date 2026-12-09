package io.github.jack4b.shield

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * Skróty po przytrzymaniu ikony aplikacji (3.5.0):
 * 1. Tryb Bankowy 5 min (czyste wstrzymanie VPN z auto-powrotem)
 * 2. Sprawdź schowek (link / SMS / IBAN)
 * 3. Wyczyść schowek (1-tap)
 * 4. Skanuj kod QR
 * Dynamiczne (nie `shortcuts.xml`), bo pakiet różni się między wariantami (.debug/.preview);
 * publikowane przy każdym starcie — etykiety nadążają za językiem systemu.
 */
object AppShortcuts {
    fun publish(context: Context) {
        fun intent(vararg flags: String) = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            flags.forEach { putExtra(it, true) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        fun shortcut(id: String, label: Int, long: Int, icon: Int, intent: Intent) =
            ShortcutInfoCompat.Builder(context, id)
                .setShortLabel(context.getString(label))
                .setLongLabel(context.getString(long))
                .setIcon(IconCompat.createWithResource(context, icon))
                .setIntent(intent)
                .build()
        val list = listOf(
            shortcut("banking", R.string.sc_banking, R.string.sc_banking_long, R.drawable.ic_stat_shield, intent(MainActivity.EXTRA_START_BANKING)),
            shortcut("check_clipboard", R.string.sc_clipboard_check, R.string.sc_clipboard_check_long, R.drawable.ic_shortcut_dialpad, intent(MainActivity.EXTRA_OPEN_TOOLS)),
            shortcut("wipe_clipboard", R.string.sc_clipboard_wipe, R.string.sc_clipboard_wipe_long, R.drawable.ic_stat_shield, intent(MainActivity.EXTRA_WIPE_CLIPBOARD)),
            shortcut("qr", R.string.sc_qr, R.string.sc_qr_long, R.drawable.ic_shortcut_qr, intent(MainActivity.EXTRA_OPEN_QR)),
        )
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, list) }
    }
}
