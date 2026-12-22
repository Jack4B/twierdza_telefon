package io.github.jack4b.shield.feature.calls

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.Connection
import android.telecom.TelecomManager
import android.util.Log
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.engine.call.CallDecision
import io.github.jack4b.shield.engine.call.Decision
import io.github.jack4b.shield.engine.call.DecisionReason
import io.github.jack4b.shield.engine.call.IncomingCall
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.engine.call.Verification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Call Shield. Android wywołuje tę usługę przed pierwszym dzwonkiem (rola "Filtrowanie połączeń").
 * Cała decyzja zapada na urządzeniu; odpowiedź musi przyjść w ciągu kilku sekund — przy błędzie
 * lub przekroczeniu czasu połączenie zawsze PRZECHODZI (lepiej przepuścić spam niż zgubić ważny telefon).
 */
class ShieldCallScreeningService : CallScreeningService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onScreenCall(details: Call.Details) {
        if (details.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(details, CallResponse.Builder().build())
            return
        }
        scope.launch {
            val result = try {
                withTimeout(SCREENING_TIMEOUT_MS) { screen(details) }
            } catch (e: Exception) {
                Log.w(TAG, "Screening nieudany — przepuszczam połączenie", e)
                ScreenResult(null, CallDecision(Decision.ALLOW, DecisionReason.NO_MATCH), null)
            }
            respondToCall(details, result.decision.toResponse())
            guard(result.number, result.decision)
            if (result.decision.isBlocked) {
                record(result.number, result.decision)
            } else if (result.number != null) {
                identify(result.number, result.decision, result.live)
            }
        }
    }

    /** Strażnik rozmowy: każde połączenie, które może zostać odebrane (także wyciszone), oprócz kontaktów i zaufanych. */
    private fun guard(number: String?, decision: CallDecision) {
        if (decision.decision == Decision.REJECT || decision.reason == DecisionReason.CONTACT || decision.reason == DecisionReason.ALLOW_RULE) return
        val container = applicationContext.appContainer
        container.applicationScope.launch {
            if (container.settingsRepository.settings.first().callGuard) container.callGuard.start(number)
        }
    }

    private data class ScreenResult(
        val number: String?,
        val decision: CallDecision,
        val live: io.github.jack4b.shield.engine.call.CombinedCallReputation?,
    )

    private suspend fun screen(details: Call.Details): ScreenResult {
        val container = applicationContext.appContainer
        val settings = container.settingsRepository.settings.first()
        val policy = settings.callPolicy

        val raw = details.handle?.schemeSpecificPart
        val hidden = raw.isNullOrBlank() || details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED
        val home = container.countryCodeProvider.current()
        val number = if (hidden) null else PhoneNumbers.normalize(raw, home)

        val call = IncomingCall(
            number = number,
            isContact = !hidden && policy.allowContacts && Contacts.isContact(this, raw.orEmpty()),
            verification = verificationOf(details),
            recentAttempts = number?.let { container.callShieldRepository.recentAttempts(it, policy.repeatedWindowMinutes) } ?: 0,
            homeCountryCode = home,
            neighborSpamCount = number?.let { container.feedRepository.neighborSpamCount(it) } ?: 0,
        )
        val rules = container.callShieldRepository.currentRules()
        val offlineDecision = container.callScreeningEngine.evaluate(call, rules, policy)

        // Sprawdzanie na żywo tylko dla numerów spoza kontaktów, które przeszły reguły lokalne (opt-in).
        if (number != null && offlineDecision.reason == DecisionReason.NO_MATCH && policy.liveLookup) {
            val live = runCatching { container.callLookupService.lookupLive(number) }.getOrNull()
            if (live != null && live.isSpam && policy.liveLookupBlock) {
                val blocked = if (policy.blockAction == io.github.jack4b.shield.engine.call.BlockAction.REJECT) Decision.REJECT else Decision.SILENCE
                val verdict = live.toVerdict()
                return ScreenResult(number, CallDecision(blocked, DecisionReason.REPUTATION, reputation = verdict), live)
            }
            return ScreenResult(number, offlineDecision, live)
        }
        return ScreenResult(number, offlineDecision, null)
    }

    private fun record(number: String?, decision: CallDecision) {
        val container = applicationContext.appContainer
        // Zapis po odpowiedzi — w zakresie aplikacji, bo usługa może zostać zaraz odpięta.
        container.applicationScope.launch {
            val id = container.callShieldRepository.record(number, decision)
            if (container.settingsRepository.settings.first().callNotifications) {
                container.callNotifier.notifyScreened(id, number, decision)
            }
        }
    }

    /** „Kto dzwoni” + Tarcza Anti-Vishing dla nieznanych numerów, które przeszły (nie kontakt, nie zaufany). */
    private fun identify(
        number: String,
        decision: CallDecision,
        live: io.github.jack4b.shield.engine.call.CombinedCallReputation?,
    ) {
        if (decision.reason != DecisionReason.NO_MATCH && decision.reason != DecisionReason.REPEATED_CALL) return
        val container = applicationContext.appContainer
        container.applicationScope.launch(Dispatchers.IO) {
            val s = container.settingsRepository.settings.first()
            // Tarcza przeciw „AnyDesk / TeamViewer”: wyraźne ostrzeżenie przy połączeniu z nieznanego numeru.
            if (s.antiVishingAlert) {
                val remoteTools = io.github.jack4b.shield.data.scan.PermissionAudit(applicationContext).installedRemoteAccessTools()
                if (remoteTools.isNotEmpty()) {
                    container.callNotifier.notifyAntiVishing(number, remoteTools.map { it.displayName })
                }
            }
            if (!s.callerId) return@launch
            val home = container.countryCodeProvider.current()
            val info = io.github.jack4b.shield.engine.call.PhoneNumberInfo.describe(number, home)
            val reputation = live?.toVerdict()
                ?: runCatching { container.feedRepository.numberReputation.lookup(number) }.getOrNull()
            container.callNotifier.notifyCallerId(number, info, reputation, live?.comments?.firstOrNull())
        }
    }

    private fun verificationOf(details: Call.Details): Verification {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return Verification.NOT_VERIFIED
        return when (details.callerNumberVerificationStatus) {
            Connection.VERIFICATION_STATUS_PASSED -> Verification.PASSED
            Connection.VERIFICATION_STATUS_FAILED -> Verification.FAILED
            else -> Verification.NOT_VERIFIED
        }
    }

    private fun CallDecision.toResponse(): CallResponse = when (decision) {
        Decision.ALLOW -> CallResponse.Builder().build()
        Decision.SILENCE -> CallResponse.Builder().setSilenceCall(true).build()
        Decision.REJECT -> CallResponse.Builder()
            .setDisallowCall(true)
            .setRejectCall(true)
            .setSkipNotification(true)
            // Zostawiamy wpis w systemowym rejestrze połączeń — nic nie znika bez śladu.
            .setSkipCallLog(false)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "CallShield"
        const val SCREENING_TIMEOUT_MS = 3_800L
    }
}
