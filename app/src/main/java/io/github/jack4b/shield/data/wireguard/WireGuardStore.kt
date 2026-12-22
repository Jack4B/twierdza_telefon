package io.github.jack4b.shield.data.wireguard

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
import io.github.jack4b.shield.engine.wg.WgConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

/** Serwer z listy użytkownika. Bez kluczy: te są tylko w zaszyfrowanym zapisie. */
data class WgServer(
    val id: String,
    val name: String,
    val endpoint: String,
    /** Cały internet idzie przez ten serwer; false = tylko wybrane adresy (np. domowa sieć). */
    val everything: Boolean,
)

data class WireGuardSettings(
    val enabled: Boolean = false,
    val activeId: String? = null,
    val servers: List<WgServer> = emptyList(),
    /** Drukarka, Chromecast i router dostępne wprost, z pominięciem serwera (Android 13+). */
    val lanDirect: Boolean = false,
) {
    val active: WgServer? get() = servers.firstOrNull { it.id == activeId }
    val on: Boolean get() = enabled && active != null
}

private val Context.wireGuardDataStore: DataStore<Preferences> by preferencesDataStore(name = "wireguard")

/**
 * Konfiguracje WireGuard. Cały plik `.conf` jest zaszyfrowany kluczem z Android Keystore, bo zawiera klucz prywatny.
 * Celowo poza kopią zapasową: ta sama konfiguracja na dwóch telefonach naraz zrywałaby oba połączenia.
 */
class WireGuardStore(private val store: DataStore<Preferences>, private val cipher: SecretCipher) {

    constructor(context: Context) : this(context.applicationContext.wireGuardDataStore, AndroidKeystoreCipher("tarcza_wireguard"))

    val settings: Flow<WireGuardSettings> = store.data.map { p ->
        WireGuardSettings(
            enabled = p[ENABLED] ?: false,
            activeId = p[ACTIVE],
            servers = rows(p).map { WgServer(it[0], it[1], it[2], it[3] == "1") },
            lanDirect = p[LAN] ?: false,
        )
    }

    /** Dodaje serwer; pierwszy od razu jest wybrany. Rzuca [io.github.jack4b.shield.engine.wg.WgConfigException]. */
    suspend fun add(name: String, conf: String): WgServer {
        val config = WgConfig.parse(conf)
        val server = WgServer(
            id = UUID.randomUUID().toString().take(8),
            name = clean(name).ifBlank { config.endpointHost },
            endpoint = config.endpoint,
            everything = config.routesEverything,
        )
        val blob = Base64.encodeToString(cipher.encrypt(conf.toByteArray()), Base64.NO_WRAP)
        store.edit { p ->
            val row = listOf(server.id, server.name, server.endpoint, if (server.everything) "1" else "0", blob).joinToString("\t")
            p[SERVERS] = (p[SERVERS].orEmpty().lines().filter(String::isNotBlank) + row).joinToString("\n")
            // Kolejny serwer nie przejmuje działającego połączenia.
            if (rows(p).none { it[0] == p[ACTIVE] }) p[ACTIVE] = server.id
        }
        return server
    }

    suspend fun select(id: String) = store.edit { it[ACTIVE] = id }

    /** Włącza serwer [id] (null = już wybrany) jednym zapisem, żeby tunel nie wstał najpierw z poprzednim. */
    suspend fun connect(id: String?) = store.edit { p ->
        if (id != null && rows(p).any { it[0] == id }) p[ACTIVE] = id
        if (rows(p).any { it[0] == p[ACTIVE] }) p[ENABLED] = true
    }

    suspend fun rename(id: String, name: String) = store.edit { p ->
        p[SERVERS] = rows(p).joinToString("\n") { r ->
            (if (r[0] == id) r.toMutableList().also { it[1] = clean(name).ifBlank { it[1] } } else r).joinToString("\t")
        }
    }

    suspend fun remove(id: String) = store.edit { p ->
        val left = rows(p).filter { it[0] != id }
        p[SERVERS] = left.joinToString("\n") { it.joinToString("\t") }
        if (p[ACTIVE] == id) {
            // Bez cichego przejścia na inny serwer: użytkownik wybiera sam.
            p.remove(ACTIVE)
            p[ENABLED] = false
        }
    }

    suspend fun setEnabled(on: Boolean) = store.edit { it[ENABLED] = on }

    suspend fun setLanDirect(on: Boolean) = store.edit { it[LAN] = on }

    /** Włączona konfiguracja; [Active.Unreadable], gdy Keystore wyczyszczono i klucza nie da się odczytać. */
    suspend fun active(): Active {
        val p = store.data.first()
        if (p[ENABLED] != true) return Active.Off
        val row = rows(p).firstOrNull { it[0] == p[ACTIVE] } ?: return Active.Off
        val config = runCatching { WgConfig.parse(String(cipher.decrypt(Base64.decode(row[4], Base64.NO_WRAP)))) }.getOrNull()
            ?: return Active.Unreadable(row[1])
        return Active.On(row[1], config, p[LAN] ?: false)
    }

    sealed interface Active {
        data object Off : Active
        data class Unreadable(val name: String) : Active
        class On(val name: String, val config: WgConfig, val lanDirect: Boolean) : Active
    }

    /** Surowy zapis (do testu: nie może zawierać klucza). */
    internal suspend fun raw(): String = store.data.first()[SERVERS].orEmpty()

    private fun rows(p: Preferences): List<List<String>> =
        p[SERVERS].orEmpty().lines().map { it.split('\t') }.filter { it.size == 5 }

    private fun clean(name: String) = name.replace(Regex("[\\t\\r\\n]"), " ").trim().take(40)

    private companion object {
        val ENABLED = booleanPreferencesKey("enabled")
        val ACTIVE = stringPreferencesKey("active")
        val SERVERS = stringPreferencesKey("servers")
        val LAN = booleanPreferencesKey("lan_direct")
    }
}
