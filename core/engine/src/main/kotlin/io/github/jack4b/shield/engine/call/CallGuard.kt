package io.github.jack4b.shield.engine.call

import io.github.jack4b.shield.engine.apps.BankingApps
import io.github.jack4b.shield.engine.security.RemoteAccessCatalog

/** Co telefon robi z dźwiękiem: tryb rozmowy mówi, że połączenie trwa — bez uprawnienia do stanu telefonu. */
enum class CallAudio { IDLE, RINGING, IN_CALL }

enum class GuardTarget {
    /** Aplikacja banku, płatności albo mObywatel. */
    BANK,

    /** Zdalny pulpit (AnyDesk, TeamViewer…): rozmówca zobaczy ekran i przejmie telefon. */
    REMOTE,
}

data class GuardWarning(val packageName: String, val appName: String?, val target: GuardTarget)

data class OpenedApp(val packageName: String, val at: Long)

/** Aplikacje, których otwarcie podczas rozmowy z nieznanym numerem jest typowym krokiem oszustwa. */
object CallGuardApps {
    // Zbliżeniowe portfele otwiera się przy kasie, a nie na polecenie rozmówcy.
    private val WALLETS = setOf("com.google.android.apps.walletnfcrel", "com.samsung.android.spay", "com.samsung.android.spaymini", "com.huawei.wallet")
    private val ID_APPS = setOf("pl.nask.mobywatel")

    fun match(packageName: String): GuardWarning? {
        RemoteAccessCatalog.match(packageName)?.let { return GuardWarning(packageName, it.displayName, GuardTarget.REMOTE) }
        if (packageName in WALLETS) return null
        val bank = BankingApps.match(packageName) ?: return null
        // Pozostałe aplikacje urzędowe (mojeIKP, mZUS) bywają potrzebne w zwykłej rozmowie, na przykład z przychodnią.
        if (bank.category == BankingApps.Category.EID_GOV && packageName !in ID_APPS) return null
        return GuardWarning(packageName, bank.displayName, GuardTarget.BANK)
    }
}

sealed interface GuardStep {
    data object Wait : GuardStep
    data class Warn(val warning: GuardWarning) : GuardStep
    data object End : GuardStep
}

/**
 * Jedna rozmowa z nieznanym numerem, od dzwonka do rozłączenia. Czysta logika bez Androida: usługa co sekundę podaje
 * stan dźwięku i ostatnio otwarte aplikacje, a strażnik mówi, czy ostrzec. O każdej aplikacji ostrzega raz na rozmowę.
 */
class CallGuardSession(private val startedAt: Long) {
    private var answeredAt = 0L
    private var idleSince = 0L
    private val warned = HashSet<String>()

    val answered: Boolean get() = answeredAt > 0

    fun step(now: Long, audio: CallAudio, opened: List<OpenedApp>): GuardStep {
        when (audio) {
            CallAudio.IN_CALL -> {
                if (answeredAt == 0L) answeredAt = now
                idleSince = 0L
            }
            else -> {
                if (idleSince == 0L) idleSince = now
                // Chwilowa zmiana trybu (przełączenie na głośnik lub słuchawki) nie kończy rozmowy.
                if (answered && now - idleSince >= HANGUP_GRACE_MS) return GuardStep.End
                if (!answered && now - startedAt >= ANSWER_TIMEOUT_MS) return GuardStep.End
                return GuardStep.Wait
            }
        }
        if (now - answeredAt >= MAX_CALL_MS) return GuardStep.End
        for (app in opened.sortedByDescending { it.at }) {
            if (app.at < answeredAt - ANSWER_SLACK_MS || app.packageName in warned) continue
            val hit = CallGuardApps.match(app.packageName) ?: continue
            warned += app.packageName
            return GuardStep.Warn(hit)
        }
        return GuardStep.Wait
    }

    companion object {
        const val HANGUP_GRACE_MS = 4_000L
        const val ANSWER_TIMEOUT_MS = 90_000L
        const val MAX_CALL_MS = 3 * 60 * 60_000L

        /** Odczyt co sekundę: aplikacja otwarta tuż po odebraniu mogła wyprzedzić pierwszy odczyt rozmowy. */
        const val ANSWER_SLACK_MS = 1_500L
    }
}
