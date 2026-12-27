package io.github.jack4b.shield.data.shizuku

import androidx.annotation.StringRes
import io.github.jack4b.shield.R

/**
 * Co Shizuku może ustawić **samej Tarczy**: wyjątki od zamykania w tle i zgody, które inaczej trzeba klikać po kolei.
 * Zamknięta lista stałych poleceń; użytkownik widzi [label] każdego, zanim się zgodzi.
 *
 * Autostart i okna z tła na Xiaomi to numery spoza Androida (10008, 10021, 10053), znane z projektów społeczności,
 * a nie z dokumentacji. Na innym telefonie system odrzuca polecenie i nic się nie zmienia.
 */
enum class SelfSetting(@StringRes val label: Int) {
    BATTERY(R.string.ka_battery),
    BACKGROUND(R.string.ka_background),
    UNUSED(R.string.ka_unused),
    AUTOSTART(R.string.mv_autostart),
    POPUPS(R.string.ka_popups),
    NOTIFICATIONS(R.string.onb_perm_notifications),
    CALLS(R.string.module_calls),
    CONTACTS(R.string.mv_contacts),
    MESSAGES(R.string.ka_messages),
    USAGE(R.string.cg_p_usage),
    ;

    fun commands(pkg: String): List<List<String>> = when (this) {
        BATTERY -> listOf(listOf("cmd", "deviceidle", "whitelist", "+$pkg"))
        BACKGROUND -> listOf(op(pkg, "RUN_ANY_IN_BACKGROUND"), op(pkg, "RUN_IN_BACKGROUND"))
        UNUSED -> listOf(op(pkg, "AUTO_REVOKE_PERMISSIONS_IF_UNUSED", "ignore"))
        AUTOSTART -> listOf(op(pkg, "$OP_AUTOSTART"), op(pkg, "$OP_AUTOSTART_SWITCH"))
        POPUPS -> listOf(op(pkg, "$OP_POPUPS"))
        NOTIFICATIONS -> listOf(listOf("pm", "grant", pkg, "android.permission.POST_NOTIFICATIONS"))
        CALLS -> listOf(listOf("cmd", "role", "add-role-holder", "android.app.role.CALL_SCREENING", pkg))
        CONTACTS -> listOf(listOf("pm", "grant", pkg, "android.permission.READ_CONTACTS"))
        MESSAGES -> listOf(listOf("cmd", "notification", "allow_listener", "$pkg/$LISTENER"))
        USAGE -> listOf(op(pkg, "GET_USAGE_STATS"))
    }

    private fun op(pkg: String, op: String, mode: String = "allow") = listOf("cmd", "appops", "set", pkg, op, mode)

    companion object {
        const val OP_AUTOSTART = 10008
        /** Przełącznik pokazywany w ustawieniach nowszych wersji HyperOS; w starszych go nie ma. */
        const val OP_AUTOSTART_SWITCH = 10053
        const val OP_POPUPS = 10021
        val READABLE_OPS = setOf(OP_AUTOSTART, OP_AUTOSTART_SWITCH, OP_POPUPS)
        const val LISTENER = "io.github.jack4b.shield.feature.messages.ShieldNotificationListener"

        /** Wyjątki od zamykania w tle, w odróżnieniu od zgód — tylko te Tarcza może powtórzyć po restarcie telefonu. */
        val KEEP_ALIVE = setOf(BATTERY, BACKGROUND, UNUSED, AUTOSTART, POPUPS)

        /** Odpowiedź `cmd appops get`: „MIUIOP(10008): allow; time=…”. */
        fun parseOp(output: String, op: Int): Boolean? {
            val line = output.lineSequence().firstOrNull { "$op" in it } ?: return null
            return when (line.substringAfter(':', "").trim().substringBefore(';').substringBefore(' ').lowercase()) {
                "allow" -> true
                "ignore", "deny", "errored" -> false
                else -> null
            }
        }
    }
}
