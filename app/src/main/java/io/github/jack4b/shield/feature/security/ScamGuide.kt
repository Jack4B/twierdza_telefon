package io.github.jack4b.shield.feature.security

import androidx.annotation.StringRes
import io.github.jack4b.shield.R
import io.github.jack4b.shield.engine.security.HelplineRegion

/** Co się stało — każda odpowiedź ma własną kolejność kroków. */
enum class ScamCase(@StringRes val title: Int, @StringRes val sub: Int) {
    MONEY(R.string.sg_c_money, R.string.sg_c_money_s),
    CARD(R.string.sg_c_card, R.string.sg_c_card_s),
    LOGIN(R.string.sg_c_login, R.string.sg_c_login_s),
    APP(R.string.sg_c_app, R.string.sg_c_app_s),
    ID(R.string.sg_c_id, R.string.sg_c_id_s),
    LINK(R.string.sg_c_link, R.string.sg_c_link_s),
}

enum class GuideAction(@StringRes val label: Int) {
    BANK_HELPLINES(R.string.sg_a_helplines),
    CALL_159(R.string.sg_a_159),
    CALL_CARDS_PL(R.string.sg_a_828),
    REPORT_FRAUD_UK(R.string.sg_a_fraud),
    BLOCK_PESEL(R.string.sg_a_pesel),
    CANCEL_ID(R.string.sg_a_pesel),
    PANIC(R.string.sg_a_panic),
    AUDIT(R.string.sg_a_audit),
    SCAN(R.string.sg_a_scan),
    TOOLS(R.string.sg_a_tools),
    CHECK_LINK(R.string.sg_a_link),
    REPORT_SITE(R.string.sg_a_report),
}

data class GuideStep(@StringRes val title: Int, @StringRes val text: Int, val action: GuideAction? = null)

/**
 * Kroki po oszustwie (offline). Najpierw to, co ucieka z minuty na minutę: bank, a przy zdalnym dostępie — odcięcie telefonu.
 * Źródła faktów: cert.pl, gov.pl, ZBP (zastrzegam.pl), reportfraud.police.uk, ncsc.gov.uk, stopscamsuk.org.uk (grudzień 2026).
 */
object ScamGuide {
    const val FORM_PL = "https://incydent.cert.pl/"
    const val FORM_UK = "https://www.ncsc.gov.uk/section/about-this-website/report-scam-website"
    const val FRAUD_UK = "https://www.reportfraud.police.uk/"
    const val PESEL = "https://www.gov.pl/gov/zastrzez-swoj-numer-pesel-lub-cofnij-zastrzezenie"
    const val ID_CARD = "https://www.gov.pl/web/gov/zglos-nieuprawnione-wykorzystanie-swoich-danych-osobowych-kradziez-tozsamosci--uniewaznij-dowod"
    const val SMS_PL = "8080"
    const val SMS_UK = "7726"

    fun steps(case: ScamCase, region: HelplineRegion): List<GuideStep> {
        val uk = region == HelplineRegion.UK
        val bank = GuideStep(
            R.string.sg_s_bank_t, if (uk) R.string.sg_s_159_d else R.string.sg_s_bank_d,
            if (uk) GuideAction.CALL_159 else GuideAction.BANK_HELPLINES,
        )
        val claim = GuideStep(R.string.sg_s_claim_t, if (uk) R.string.sg_s_claim_uk else R.string.sg_s_claim_pl)
        val proof = GuideStep(R.string.sg_s_proof_t, R.string.sg_s_proof_d)
        val police = GuideStep(
            R.string.sg_s_police_t, if (uk) R.string.sg_s_police_uk else R.string.sg_s_police_pl,
            if (uk) GuideAction.REPORT_FRAUD_UK else null,
        )
        val report = GuideStep(R.string.sg_s_rep_t, R.string.sg_s_rep_d, GuideAction.REPORT_SITE)
        return when (case) {
            ScamCase.MONEY -> listOf(bank, GuideStep(R.string.sg_s_hang_t, R.string.sg_s_hang_d), claim, proof, police)
            ScamCase.CARD -> listOf(
                GuideStep(
                    R.string.sg_s_card_t, if (uk) R.string.sg_s_card_uk else R.string.sg_s_card_pl,
                    if (uk) GuideAction.CALL_159 else GuideAction.CALL_CARDS_PL,
                ),
                GuideStep(R.string.sg_s_hist_t, R.string.sg_s_hist_d), claim, report, police,
            )
            ScamCase.LOGIN -> listOf(
                GuideStep(R.string.sg_s_pass_t, R.string.sg_s_pass_d, if (uk) GuideAction.CALL_159 else GuideAction.BANK_HELPLINES),
                GuideStep(R.string.sg_s_2fa_t, R.string.sg_s_2fa_d),
                GuideStep(R.string.sg_s_same_t, R.string.sg_s_same_d, GuideAction.TOOLS),
                report,
            )
            ScamCase.APP -> listOf(
                GuideStep(R.string.sg_s_cut_t, R.string.sg_s_cut_d, GuideAction.PANIC),
                GuideStep(R.string.sg_s_other_t, R.string.sg_s_other_d, GuideAction.BANK_HELPLINES),
                GuideStep(R.string.sg_s_remove_t, R.string.sg_s_remove_d, GuideAction.AUDIT),
                GuideStep(R.string.sg_s_newpass_t, R.string.sg_s_newpass_d),
                GuideStep(R.string.sg_s_reset_t, R.string.sg_s_reset_d),
                police,
            )
            ScamCase.ID -> if (uk) {
                listOf(
                    GuideStep(R.string.sg_s_credit_t, R.string.sg_s_credit_uk),
                    GuideStep(R.string.sg_s_doc_t, R.string.sg_s_doc_d), proof, police,
                )
            } else {
                listOf(
                    GuideStep(R.string.sg_s_pesel_t, R.string.sg_s_pesel_d, GuideAction.BLOCK_PESEL),
                    GuideStep(R.string.sg_s_id_t, R.string.sg_s_id_d, GuideAction.CANCEL_ID),
                    GuideStep(R.string.sg_s_credit_t, R.string.sg_s_credit_pl), proof, police,
                )
            }
            ScamCase.LINK -> listOf(
                GuideStep(R.string.sg_s_close_t, R.string.sg_s_close_d),
                GuideStep(R.string.sg_s_chk_t, R.string.sg_s_chk_d, GuideAction.CHECK_LINK),
                GuideStep(R.string.sg_s_scan_t, R.string.sg_s_scan_d, GuideAction.SCAN),
                report,
            )
        }
    }

    /** Kraj sieci/SIM decyduje przed językiem: ktoś z polskim telefonem w UK potrzebuje brytyjskich numerów. */
    fun defaultRegion(simCountry: String?, language: String): HelplineRegion = when (simCountry?.lowercase()) {
        "pl" -> HelplineRegion.PL
        "gb" -> HelplineRegion.UK
        else -> if (language == "pl") HelplineRegion.PL else HelplineRegion.UK
    }
}
