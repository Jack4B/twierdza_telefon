package io.github.jack4b.shield.feature.setup

import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.settings.AppSettings

/** Zgoda albo ustawienie, którego kopia nie przenosi, bo należy do telefonu. */
enum class TransferStep { NOTIFICATIONS, CALLS, CONTACTS, MESSAGES, BLOCKER, HTTPS, GUARD, KEYS, BATTERY, AUTOSTART }

/** [done] = null: Android nie pozwala sprawdzić, czy ustawienie jest włączone. */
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
    val batteryUnrestricted: Boolean = false,
    val autostartOpened: Boolean = false,
    val maker: PhoneMaker = PhoneMaker.OTHER,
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
        if (adblock.enabled && adblock.fullFirewall && adblock.httpsFiltering) add(TransferItem(TransferStep.HTTPS, phone.httpsCertificate))
        if (s.callGuard) add(TransferItem(TransferStep.GUARD, phone.usageAccess))
        if (missingKeys.isNotEmpty()) add(TransferItem(TransferStep.KEYS, false))
        add(TransferItem(TransferStep.BATTERY, phone.batteryUnrestricted))
        if (phone.maker.autostartText != null) add(TransferItem(TransferStep.AUTOSTART, if (phone.autostartOpened) null else false))
    }

    fun left(items: List<TransferItem>): Int = items.count { it.done == false }
}
