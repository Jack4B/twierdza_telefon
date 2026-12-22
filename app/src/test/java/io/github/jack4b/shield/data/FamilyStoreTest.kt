package io.github.jack4b.shield.data

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.family.FamilyStore
import io.github.jack4b.shield.data.secrets.SecretCipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class FamilyStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Zamiast Keystore: odwracalna zamiana bajtów; [broken] udaje wyczyszczony Keystore. */
    private class FakeCipher : SecretCipher {
        var broken = false
        override fun encrypt(plain: ByteArray) = plain.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        override fun decrypt(blob: ByteArray) = if (broken) error("brak klucza") else encrypt(blob)
    }

    @Test
    fun `osoba i haslo, usuwanie osobno`() = runBlocking<Unit> {
        val cipher = FakeCipher()
        val store = FamilyStore(
            PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + SupervisorJob())) { tmp.root.resolve("f.preferences_pb") },
            cipher,
        )
        assertFalse(store.family.first().hasPerson)

        store.setPerson(" Mama ", "+48 601 222 333")
        store.setDirectCall(true)
        store.setPassword(" zielony rower ")
        with(store.family.first()) {
            assertEquals("Mama", label)
            assertTrue(hasPerson && directCall && hasPassword)
        }
        assertEquals("zielony rower", store.password())
        assertFalse(store.raw()!!.contains("zielony"))

        store.removePerson()
        with(store.family.first()) {
            assertFalse(hasPerson || directCall)
            assertTrue(hasPassword)
        }

        cipher.broken = true
        assertNull(store.password())
        store.removePassword()
        assertFalse(store.family.first().hasPassword)
    }
}
