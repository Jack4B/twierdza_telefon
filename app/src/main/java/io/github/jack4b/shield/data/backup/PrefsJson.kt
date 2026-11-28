package io.github.jack4b.shield.data.backup

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import org.json.JSONArray
import org.json.JSONObject

/** Ustawienia DataStore ⇄ JSON z typami (kopia zapasowa). */
object PrefsJson {
    fun encode(prefs: Preferences): JSONObject {
        val out = JSONObject()
        prefs.asMap().forEach { (key, value) ->
            val entry = when (value) {
                is Boolean -> JSONObject().put("t", "b").put("v", value)
                is Int -> JSONObject().put("t", "i").put("v", value)
                is Long -> JSONObject().put("t", "l").put("v", value)
                is Float -> JSONObject().put("t", "f").put("v", value.toDouble())
                is Double -> JSONObject().put("t", "d").put("v", value)
                is String -> JSONObject().put("t", "s").put("v", value)
                is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(value.map { it.toString() }))
                else -> null
            }
            entry?.let { out.put(key.name, it) }
        }
        return out
    }

    /** Zastępuje zawartość [prefs] danymi z kopii. Klucze nieznanego typu są pomijane. */
    fun decodeInto(prefs: MutablePreferences, json: JSONObject) {
        prefs.clear()
        json.keys().forEach { name ->
            val e = json.optJSONObject(name) ?: return@forEach
            when (e.optString("t")) {
                "b" -> prefs[booleanPreferencesKey(name)] = e.getBoolean("v")
                "i" -> prefs[intPreferencesKey(name)] = e.getInt("v")
                "l" -> prefs[longPreferencesKey(name)] = e.getLong("v")
                "f" -> prefs[floatPreferencesKey(name)] = e.getDouble("v").toFloat()
                "d" -> prefs[doublePreferencesKey(name)] = e.getDouble("v")
                "s" -> prefs[stringPreferencesKey(name)] = e.getString("v")
                "ss" -> {
                    val arr = e.getJSONArray("v")
                    prefs[stringSetPreferencesKey(name)] = (0 until arr.length()).map { arr.getString(it) }.toSet()
                }
            }
        }
    }
}
