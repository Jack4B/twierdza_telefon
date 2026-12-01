package io.github.jack4b.shield.desktop

import org.json.JSONObject
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupTest {
    private fun store() = Store(File.createTempFile("tarcza", ".json").apply { delete() })

    /** Kopia jak z telefonu (BackupManager v1): ustawienia w formacie PrefsJson, reguły, klucze. */
    private val phone = """{"format":"tarcza-backup","version":1,"createdAt":1,"appVersion":"1.1.0",
        "callRules":[{"list":"BLOCK","kind":"PREFIX","value":"+4839"}],
        "messageRules":[{"type":"KEYWORD","value":"fotowoltaika"}],
        "settings":{"link_trusted_domains":{"t":"ss","v":["mbank.pl"]},"scan_new_apps":{"t":"b","v":true}},
        "adblock":{"enabled":{"t":"b","v":true}},"apiKeys":{"virustotal":"vt-key"}}"""

    @Test
    fun `kopia z telefonu - szyfrowana w obie strony`() {
        val enc = Crypto.encrypt(phone, "haslo1234".toCharArray(), iterations = 10_000)
        val s = store()
        assertFailsWith<PasswordRequiredException> { s.importBackup(enc, null) }
        assertFailsWith<WrongPasswordException> { s.importBackup(enc, "zle-haslo".toCharArray()) }
        val sum = s.importBackup(enc, "haslo1234".toCharArray())
        assertEquals(1, sum.callRules)
        assertEquals(setOf("mbank.pl"), s.domains(true))
        assertEquals(listOf("fotowoltaika"), s.messageRules("KEYWORD"))
        assertEquals("vt-key", s.apiKey("virustotal"))
        assertTrue(s.fromPhone)

        // Odesłanie do telefonu z hasłem: pełny dokument bez znacznika komputera.
        s.setDomain("allegro.pl", trusted = true)
        val back = JSONObject(Crypto.decrypt(s.exportBackup("inne-haslo".toCharArray(), "1.2.0"), "inne-haslo".toCharArray()))
        assertNull(back.optJSONObject("_desktop"))
        assertEquals("vt-key", back.getJSONObject("apiKeys").getString("virustotal"))
        assertEquals(true, back.getJSONObject("adblock").getJSONObject("enabled").getBoolean("v"))
        assertEquals(2, back.getJSONObject("settings").getJSONObject("link_trusted_domains").getJSONArray("v").length())
    }

    @Test
    fun `bez hasla bez kluczy, bez kopii telefonu bez ustawien`() {
        val s = store()
        s.setApiKey("virustotal", "k")
        s.addMessageRule("KEYWORD", "dopłata")
        s.setDomain("bank.pl", trusted = true)
        assertFalse(s.fromPhone)
        val plain = JSONObject(s.exportBackup(null, "1.2.0"))
        assertNull(plain.optJSONObject("apiKeys"))
        assertNull(plain.optJSONObject("settings"), "ustawienia pominięte — telefon zachowa swoje")
        assertEquals(1, plain.getJSONArray("messageRules").length())
        assertEquals("tarcza-backup", plain.getString("format"))
    }
}
