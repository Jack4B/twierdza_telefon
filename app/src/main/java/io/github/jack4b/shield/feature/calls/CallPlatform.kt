package io.github.jack4b.shield.feature.calls

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import io.github.jack4b.shield.engine.call.PhoneNumbers

/** Rola "Filtrowanie połączeń" — bez niej Android nie przekaże nam połączeń. */
object CallScreeningRole {
    private fun manager(context: Context) = context.getSystemService(RoleManager::class.java)

    fun isAvailable(context: Context): Boolean = manager(context)?.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) == true

    fun isHeld(context: Context): Boolean = manager(context)?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true

    fun requestIntent(context: Context): Intent = manager(context).createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
}

/** Kod kraju sieci/SIM — potrzebny do normalizacji numerów krajowych. */
class CountryCodeProvider(private val context: Context) {
    fun current(): String {
        val tm = context.getSystemService(TelephonyManager::class.java)
        val iso = tm?.networkCountryIso?.takeIf { it.isNotBlank() } ?: tm?.simCountryIso
        return PhoneNumbers.countryCodeForIso(iso)
    }
}

object Contacts {
    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Czy numer jest w kontaktach. Zapytanie lokalne (ContactsProvider), nic nie opuszcza telefonu. */
    fun isContact(context: Context, rawNumber: String): Boolean {
        if (!hasPermission(context) || rawNumber.isBlank()) return false
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(rawNumber))
        return runCatching {
            context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup._ID), null, null, null)
                ?.use { it.count > 0 } == true
        }.getOrDefault(false)
    }

    /** Nazwa kontaktu dla numeru (lokalnie) albo `null`. */
    fun name(context: Context, rawNumber: String): String? {
        if (!hasPermission(context) || rawNumber.isBlank()) return null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(rawNumber))
        return runCatching {
            context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
    }
}
