package io.github.jack4b.shield.feature.setup

import androidx.annotation.StringRes
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.data.shizuku.SelfSetting

/**
 * Zgoda albo ustawienie, które należy do telefonu, więc kopia go nie przenosi. [optional] = ochrona działa i bez tego,
 * dlatego nie liczy się do „zostało N” i nie zatrzymuje kogoś, kto nie wie, co to certyfikat albo klucz API.
 */
enum class TransferStep(@StringRes val title: Int, val optional: Boolean = false) {
    NOTIFICATIONS(R.string.onb_perm_notifications),
    CALLS(R.string.module_calls),
    CONTACTS(R.string.mv_contacts),
    MESSAGES(R.string.module_messages),
    BLOCKER(R.string.onb_perm_adblock),
    GUARD(R.string.cg_title),
    BACKGROUND(R.string.ka_title),
    HTTPS(R.string.mv_https, optional = true),
    KEYS(R.string.mv_keys, optional = true),
}

/** [done] = null: Android nie pozwala sprawdzić, czy ustawienie jest włączone, a użytkownik już je otwierał. */
data class TransferItem(val step: TransferStep, val done: Boolean?)

/** Stan telefonu potrzebny do ułożenia listy. */
data class PhoneState(
    val notifications: Boolean = false,
    val callRoleAvailable: Boolean = true,
    val callRole: Boolean = false,
    val contacts: Boolean = false,
    val messageAccess: Boolean = false,
    val blockerRunning: Boolean = false,
    val httpsCertificate: Boolean = false,
    val usageAccess: Boolean = false,
    val keep: KeepState = KeepState(),
    /** Ustawienia producenta, które użytkownik już otworzył (nazwy [SelfSetting]). */
    val opened: Set<String> = emptySet(),
)

object TransferSteps {
    /** Tylko to, czego wymagają moduły włączone w ustawieniach (po wczytaniu kopii: takich jak na starym telefonie). */
    fun of(s: AppSettings, adblock: AdblockSettings, missingKeys: List<ExternalService>, phone: PhoneState): List<TransferItem> = buildList {
        val calls = s.callPolicy.enabled && phone.callRoleAvailable
        add(TransferItem(TransferStep.NOTIFICATIONS, phone.notifications))
        if (calls) add(TransferItem(TransferStep.CALLS, phone.callRole))
        if (calls && s.callPolicy.contactsOnly) add(TransferItem(TransferStep.CONTACTS, phone.contacts))
        if (s.messageShieldEnabled) add(TransferItem(TransferStep.MESSAGES, phone.messageAccess))
        if (adblock.enabled) add(TransferItem(TransferStep.BLOCKER, phone.blockerRunning))
        if (s.callGuard) add(TransferItem(TransferStep.GUARD, phone.usageAccess))
        add(TransferItem(TransferStep.BACKGROUND, background(phone.keep, phone.opened)))
        if (adblock.enabled && adblock.fullFirewall && adblock.httpsFiltering) add(TransferItem(TransferStep.HTTPS, phone.httpsCertificate))
        if (missingKeys.isNotEmpty()) add(TransferItem(TransferStep.KEYS, false))
    }

    private fun background(keep: KeepState, opened: Set<String>): Boolean? = when {
        keep.missing.isNotEmpty() -> false
        keep.unknown.isEmpty() -> true
        keep.unknown.all { it.setting.name in opened } -> null
        else -> false
    }

    fun required(items: List<TransferItem>): List<TransferItem> = items.filterNot { it.step.optional }

    /** Czego jeszcze brakuje, w kolejności, w jakiej prowadzi przycisk „Dalej”. */
    fun missing(items: List<TransferItem>): List<TransferStep> = required(items).filter { it.done == false }.map { it.step }

    /** Co z tej listy umie nadać Shizuku. Zgodę na VPN zostawia oknu Androida, a certyfikat i klucze tylko użytkownikowi. */
    fun byShizuku(items: List<TransferItem>, keep: KeepState): List<SelfSetting> = missing(items).flatMap { step ->
        when (step) {
            TransferStep.NOTIFICATIONS -> listOf(SelfSetting.NOTIFICATIONS)
            TransferStep.CALLS -> listOf(SelfSetting.CALLS)
            TransferStep.CONTACTS -> listOf(SelfSetting.CONTACTS)
            TransferStep.MESSAGES -> listOf(SelfSetting.MESSAGES)
            TransferStep.GUARD -> listOf(SelfSetting.USAGE)
            TransferStep.BACKGROUND -> keep.items.filter { it.ok != true }.map { it.setting }
            TransferStep.BLOCKER, TransferStep.HTTPS, TransferStep.KEYS -> emptyList()
        }
    }
}
