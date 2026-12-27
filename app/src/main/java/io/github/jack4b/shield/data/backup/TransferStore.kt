package io.github.jack4b.shield.data.backup

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Przenosiny na ten telefon. [open] = kopia została wczytana, a użytkownik nie powiedział jeszcze „Gotowe”
 * (Start pokazuje wtedy przypomnienie). [openedSettings] = ekrany producenta, które już otworzył — Android nie
 * pozwala odczytać, czy przełącznik autostartu jest włączony. Tylko na tym telefonie, poza kopią zapasową.
 */
class TransferStore(context: Context) {
    data class State(val open: Boolean = false, val openedSettings: Set<String> = emptySet())

    private val prefs = context.applicationContext.getSharedPreferences("transfer", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(State(prefs.getBoolean(OPEN, false), prefs.getStringSet(OPENED, null).orEmpty().toSet()))
    val state: StateFlow<State> = _state.asStateFlow()

    fun begin() = save(State(open = true))
    fun finish() = save(_state.value.copy(open = false))
    fun markOpened(id: String) = save(_state.value.let { it.copy(openedSettings = it.openedSettings + id) })

    @Synchronized
    private fun save(s: State) {
        prefs.edit().putBoolean(OPEN, s.open).putStringSet(OPENED, s.openedSettings).apply()
        _state.value = s
    }

    private companion object {
        const val OPEN = "open"
        const val OPENED = "opened"
    }
}
