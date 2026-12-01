package io.github.jack4b.shield.desktop

import io.github.jack4b.shield.data.backup.BackupCrypto
import org.json.JSONObject
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Zgodność zaszyfrowanej kopii z PRAWDZIWYM kodem telefonu (`BackupCrypto` z aplikacji, nie kopia z Windows):
 * telefon → Windows (przywracanie na komputerze) i Windows → telefon (przywracanie w telefonie).
 */
class PhoneBackupCompatTest {
    private fun store() = Store(File.createTempFile("tarcza", ".json").apply { delete() })

    /** Kopia o kształcie z `BackupManager.export` telefonu (ustawienia w PrefsJson, reguły, blokery, klucze). */
    private val phonePlain = JSONObject()
        .put("format", "tarcza-backup").put("version", 1).put("createdAt", 1764590000000).put("appVersion", "1.3.1")
        .put("callRules", org.json.JSONArray().put(JSONObject().put("list", "BLOCK").put("kind", "PREFIX").put("value", "+4839")))
        .put("messageRules", org.json.JSONArray().put(JSONObject().put("type", "KEYWORD").put("value", "fotowoltaika"))
            .put(JSONObject().put("type", "TRUSTED_SENDER").put("value", "mBank")))
        .put("settings", JSONObject()
            .put("link_trusted_domains", JSONObject().put("t", "ss").put("v", org.json.JSONArray().put("mbank.pl")))
            .put("link_blocked_domains", JSONObject().put("t", "ss").put("v", org.json.JSONArray().put("inpost-doplata.top")))
            .put("theme", JSONObject().put("t", "s").put("v", "DARK")))
        .put("adblock", JSONObject()
            .put("lists", JSONObject().put("t", "ss").put("v", org.json.JSONArray().put("majkiit_ads").put("hagezi_light")))
            .put("user_blocked", JSONObject().put("t", "ss").put("v", org.json.JSONArray().put("tiktok.com")))
            .put("upstream", JSONObject().put("t", "s").put("v", "CLOUDFLARE")))
        .put("apiKeys", JSONObject().put("virustotal", "vt-klucz-123").put("kaspersky_opentip", "kasp-456"))
        .toString()

    @Test
    fun `kopia zaszyfrowana w telefonie otwiera sie na Windows`() {
        // Pełne 310 000 iteracji, jak w telefonie.
        val enc = BackupCrypto.encrypt(phonePlain, "Haslo-Testowe-2026".toCharArray())
        assertTrue(Crypto.isEncrypted(enc), "Windows rozpoznaje kopię jako szyfrowaną")
        val s = store()
        assertFailsWith<PasswordRequiredException> { s.importBackup(enc, null) }
        assertFailsWith<WrongPasswordException> { s.importBackup(enc, "zle-haslo".toCharArray()) }
        val sum = s.importBackup(enc, "Haslo-Testowe-2026".toCharArray())
        assertEquals(1, sum.callRules)
        assertEquals(2, sum.messageRules)
        assertEquals(2, sum.apiKeys)
        assertEquals(setOf("mbank.pl"), s.domains(true))
        assertEquals(setOf("inpost-doplata.top"), s.domains(false))
        assertEquals(listOf("fotowoltaika"), s.messageRules("KEYWORD"))
        assertEquals("vt-klucz-123", s.apiKey("virustotal"))
        assertEquals("kasp-456", s.apiKey("kaspersky_opentip"))
        assertTrue(s.fromPhone)
        // Ustawienia blokera z telefonu działają w blokerze Windows.
        val b = Blocker(s, File.createTempFile("lists", "").apply { delete(); mkdirs() }, port = 0)
        assertEquals(setOf("majkiit_ads", "hagezi_light"), b.enabledLists())
        assertEquals(setOf("tiktok.com"), b.userBlocked())
        assertEquals(Upstream.CLOUDFLARE, b.upstream())
        // Zapis do pliku i ponowny odczyt (restart aplikacji).
        val again = Store(File(s.let { val f = File.createTempFile("tarcza", ".json"); f.writeText(it.doc.toString()); f }.path))
        assertEquals("vt-klucz-123", again.apiKey("virustotal"))
    }

    @Test
    fun `kopia zaszyfrowana na Windows otwiera sie w telefonie`() {
        val s = store()
        s.importBackup(phonePlain, null) // jak po wczytaniu jawnej kopii z telefonu
        s.setApiKey("virustotal", "nowy-klucz")
        s.addMessageRule("KEYWORD", "blik")
        s.setDomain("allegro-lokalnie.top", false)
        val enc = s.exportBackup("Inne-Haslo-99".toCharArray(), "1.3.2")
        assertTrue(BackupCrypto.isEncrypted(enc), "telefon rozpoznaje kopię jako szyfrowaną")
        val plain = JSONObject(BackupCrypto.decrypt(enc, "Inne-Haslo-99".toCharArray()))
        // To, czego wymaga BackupManager.restore w telefonie.
        assertEquals("tarcza-backup", plain.getString("format"))
        assertEquals(1, plain.getInt("version"))
        assertEquals("nowy-klucz", plain.getJSONObject("apiKeys").getString("virustotal"))
        assertTrue(plain.getJSONArray("messageRules").toString().contains("blik"))
        assertTrue(plain.getJSONObject("settings").getJSONObject("link_blocked_domains").getJSONArray("v").toString().contains("allegro-lokalnie.top"))
        assertFalse(plain.has("_desktop"), "znacznik Windows nie trafia do telefonu")
        assertTrue(plain.has("adblock"))
        // Złe hasło w telefonie → WrongPasswordException (nie śmieci).
        assertFailsWith<io.github.jack4b.shield.data.backup.WrongPasswordException> { BackupCrypto.decrypt(enc, "zle".toCharArray()) }
        // Uszkodzony plik → też błąd hasła/uwierzytelnienia, nie częściowe dane.
        val broken = JSONObject(enc).let { j -> val d = j.getString("data"); j.put("data", (if (d[5] == 'A') 'B' else 'A') + d.drop(1)) }.toString()
        assertFailsWith<io.github.jack4b.shield.data.backup.WrongPasswordException> { BackupCrypto.decrypt(broken, "Inne-Haslo-99".toCharArray()) }
    }

    @Test
    fun `jawna kopia z Windows bez kopii z telefonu nie nadpisze ustawien telefonu`() {
        val s = store()
        s.setDomain("x.top", false)
        s.setApiKey("virustotal", "k")
        val plain = JSONObject(BackupCrypto.decrypt(s.exportBackup("Haslo-12345".toCharArray(), "1.3.2"), "Haslo-12345".toCharArray()))
        assertFalse(plain.has("settings"), "telefon zastąpiłby swoje ustawienia")
        assertFalse(plain.has("adblock"))
        assertEquals("k", plain.getJSONObject("apiKeys").getString("virustotal"))
    }
}

class BackupFileAndSecretsTest {
    private val plain = """{"format":"tarcza-backup","version":1,"messageRules":[],"apiKeys":{"virustotal":"tajny-klucz"}}"""

    @Test
    fun `zaszyfrowana kopia rozpoznana takze z BOM i w UTF-16`() {
        val enc = io.github.jack4b.shield.data.backup.BackupCrypto.encrypt(plain, "Haslo-123456".toCharArray(), iterations = 10_000)
        val bom = File.createTempFile("kopia", ".json").apply { writeBytes(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + enc.toByteArray()) }
        val utf16 = File.createTempFile("kopia", ".json").apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + enc.toByteArray(Charsets.UTF_16LE)) }
        for (f in listOf(bom, utf16)) {
            val text = Crypto.readFile(f)
            assertTrue(Crypto.isEncrypted(text), "rozpoznana: ${f.name}")
            val s = Store(File.createTempFile("tarcza", ".json").apply { delete() })
            s.importBackup(text, "Haslo-123456".toCharArray())
            assertEquals("tajny-klucz", s.apiKey("virustotal"))
        }
        // Surowy tekst z BOM (bez readFile) też rozpoznany.
        assertTrue(Crypto.isEncrypted("﻿" + enc))
    }

    /** Udaje DPAPI: „szyfruje” odwracając bajty — wystarczy, by sprawdzić, że klucz nie trafia jawnie na dysk. */
    private object FakeDpapi : SecretProtector {
        override fun protect(plain: ByteArray) = plain.reversedArray()
        override fun unprotect(data: ByteArray) = data.reversedArray()
    }

    @Test
    fun `klucze API na dysku tylko zaszyfrowane, po ponownym uruchomieniu wracaja`() {
        val f = File.createTempFile("tarcza", ".json").apply { delete() }
        val s = Store(f, FakeDpapi)
        s.setApiKey("virustotal", "tajny-klucz")
        assertFalse("tajny-klucz" in f.readText(), "klucz nie leży jawnie w pliku")
        assertTrue("_apiKeysDpapi" in f.readText())
        assertEquals("tajny-klucz", Store(f, FakeDpapi).apiKey("virustotal"), "po ponownym uruchomieniu")
        // Kopia z hasłem nadal zawiera klucz (zaszyfrowany hasłem), znacznik DPAPI nie trafia do kopii.
        val exported = io.github.jack4b.shield.data.backup.BackupCrypto.decrypt(Store(f, FakeDpapi).exportBackup("Haslo-123456".toCharArray(), "t"), "Haslo-123456".toCharArray())
        assertTrue("tajny-klucz" in exported && "_apiKeysDpapi" !in exported)
    }
}
