package io.github.jack4b.shield.data.family

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.jack4b.shield.data.secrets.AndroidKeystoreCipher
import io.github.jack4b.shield.data.secrets.SecretCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Bliska osoba, do której dzwoni się w razie wątpliwości, i to, czy hasło rodzinne jest zapisane (nigdy samo hasło). */
data class Family(
    val name: String = "",
    val number: String = "",
    /** Dzwoń od razu (wymaga zgody CALL_PHONE), bez zatrzymywania się w aplikacji Telefon. */
    val directCall: Boolean = false,
    val hasPassword: Boolean = false,
) {
    val hasPerson: Boolean get() = number.isNotBlank()
    val label: String get() = name.ifBlank { number }
}

private val Context.familyDataStore: DataStore<Preferences> by preferencesDataStore(name = "family")

/**
 * Osobny magazyn, celowo poza kopią zapasową: numer bliskiej osoby i hasło rodzinne nie opuszczają telefonu.
 * Hasło zaszyfrowane kluczem z Android Keystore, jak klucze API.
 */
class FamilyStore(private val store: DataStore<Preferences>, private val cipher: SecretCipher) {

    constructor(context: Context) : this(context.applicationContext.familyDataStore, AndroidKeystoreCipher("tarcza_family"))

    val family: Flow<Family> = store.data.map { p ->
        Family(p[NAME].orEmpty(), p[NUMBER].orEmpty(), p[DIRECT] ?: false, p[PASSWORD] != null)
    }

    suspend fun setPerson(name: String, number: String) = store.edit { p ->
        p[NAME] = name.trim()
        p[NUMBER] = number.trim()
    }

    suspend fun removePerson() = store.edit { p ->
        p.remove(NAME)
        p.remove(NUMBER)
        p.remove(DIRECT)
    }

    suspend fun setDirectCall(on: Boolean) = store.edit { it[DIRECT] = on }

    suspend fun setPassword(value: String) {
        val blob = Base64.encodeToString(cipher.encrypt(value.trim().toByteArray()), Base64.NO_WRAP)
        store.edit { it[PASSWORD] = blob }
    }

    suspend fun removePassword() = store.edit { it.remove(PASSWORD) }

    /** Null, gdy hasła nie ma albo nie da się go odszyfrować (np. Keystore wyczyszczony). */
    suspend fun password(): String? =
        store.data.first()[PASSWORD]?.let { runCatching { String(cipher.decrypt(Base64.decode(it, Base64.NO_WRAP))) }.getOrNull() }

    /** Surowy zapis (do testu: nie może zawierać jawnego hasła). */
    internal suspend fun raw(): String? = store.data.first()[PASSWORD]

    private companion object {
        val NAME = stringPreferencesKey("name")
        val NUMBER = stringPreferencesKey("number")
        val DIRECT = booleanPreferencesKey("direct_call")
        val PASSWORD = stringPreferencesKey("password")
    }
}
