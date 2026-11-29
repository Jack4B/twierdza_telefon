package io.github.jack4b.shield.data.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import androidx.core.content.ContextCompat

/** Rodzaj wpisu w systemowym rejestrze połączeń. */
enum class LogType { INCOMING, OUTGOING, MISSED, REJECTED, BLOCKED, OTHER }

/** Jeden wpis z rejestru połączeń: numer w postaci z systemu (null = ukryty), nazwa kontaktu z pamięci rejestru. */
data class LoggedCall(val raw: String?, val name: String?, val timestamp: Long, val type: LogType)

/**
 * Odczyt systemowego rejestru połączeń (READ_CALL_LOG) — tylko lokalnie, na potrzeby Menedżera połączeń.
 * Nic nie jest zapisywane ani wysyłane; nazwa kontaktu pochodzi z kolumny `CACHED_NAME` (bez uprawnienia do kontaktów).
 */
object CallLogReader {
    const val DAYS = 30
    const val LIMIT = 500

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

    fun read(context: Context, now: Long = System.currentTimeMillis()): List<LoggedCall> {
        if (!hasPermission(context)) return emptyList()
        val since = now - DAYS * 24L * 3600 * 1000
        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.DATE,
            CallLog.Calls.TYPE,
            CallLog.Calls.NUMBER_PRESENTATION,
        )
        val out = ArrayList<LoggedCall>()
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI, projection, "${CallLog.Calls.DATE} >= ?", arrayOf(since.toString()), "${CallLog.Calls.DATE} DESC",
            )?.use { c ->
                while (c.moveToNext() && out.size < LIMIT) {
                    val presentation = c.getInt(4)
                    val number = c.getString(0)?.takeIf { it.isNotBlank() && presentation == CallLog.Calls.PRESENTATION_ALLOWED }
                    out += LoggedCall(number, c.getString(1)?.takeIf { it.isNotBlank() }, c.getLong(2), typeOf(c.getInt(3)))
                }
            }
        }
        return out
    }

    private fun typeOf(type: Int): LogType = when (type) {
        CallLog.Calls.INCOMING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> LogType.INCOMING
        CallLog.Calls.OUTGOING_TYPE -> LogType.OUTGOING
        CallLog.Calls.MISSED_TYPE, CallLog.Calls.VOICEMAIL_TYPE -> LogType.MISSED
        CallLog.Calls.REJECTED_TYPE -> LogType.REJECTED
        CallLog.Calls.BLOCKED_TYPE -> LogType.BLOCKED
        else -> LogType.OTHER
    }
}
