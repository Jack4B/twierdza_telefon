package io.github.jack4b.shield.feature.messages

import android.content.res.Resources
import androidx.annotation.StringRes
import io.github.jack4b.shield.R
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageSignal

/** Teksty sygnałów wiadomości (zasoby PL/EN) — wspólne dla ekranu i powiadomień. */
object MessageTexts {

    fun headline(r: Resources, verdict: Verdict): String = r.getString(
        when (verdict) {
            Verdict.DANGEROUS -> R.string.mt_dangerous
            Verdict.SUSPICIOUS -> R.string.mt_suspicious
            Verdict.SAFE -> R.string.lt_safe
            Verdict.UNKNOWN -> R.string.lt_unknown
        },
    )

    fun title(r: Resources, signal: MessageSignal): String = r.getString(titleRes(signal))

    fun description(r: Resources, signal: MessageSignal, detail: String?): String = when (signal) {
        MessageSignal.BRAND_FROM_PHONE_NUMBER -> r.getString(R.string.ms_brand_from_phone_number_text, detail?.uppercase() ?: r.getString(R.string.ms_company))
        else -> r.getString(descriptionRes(signal), detail.orEmpty())
    }

    @StringRes
    fun titleRes(signal: MessageSignal): Int = when (signal) {
        MessageSignal.USER_KEYWORD -> R.string.ms_user_keyword
        MessageSignal.DANGEROUS_LINK -> R.string.ms_dangerous_link
        MessageSignal.SUSPICIOUS_LINK -> R.string.ms_suspicious_link
        MessageSignal.CREDENTIALS_REQUEST -> R.string.ms_credentials_request
        MessageSignal.ACCOUNT_THREAT -> R.string.ms_account_threat
        MessageSignal.FAMILY_NEW_NUMBER -> R.string.ms_family_new_number
        MessageSignal.APP_INSTALL -> R.string.ms_app_install
        MessageSignal.PAYMENT_REQUEST -> R.string.ms_payment_request
        MessageSignal.URGENCY -> R.string.ms_urgency
        MessageSignal.PRIZE -> R.string.ms_prize
        MessageSignal.INVESTMENT -> R.string.ms_investment
        MessageSignal.BRAND_FROM_PHONE_NUMBER -> R.string.ms_brand_from_phone_number
        MessageSignal.SPOOFED_SENDER -> R.string.ms_spoofed_sender
        MessageSignal.FOREIGN_LINK -> R.string.ms_foreign_link
        MessageSignal.JOB_OFFER -> R.string.ms_job_offer
        MessageSignal.MOVE_TO_MESSENGER -> R.string.ms_move_to_messenger
        MessageSignal.SHORT_LINK -> R.string.ms_short_link
        MessageSignal.PARCEL -> R.string.ms_parcel
    }

    @StringRes
    private fun descriptionRes(signal: MessageSignal): Int = when (signal) {
        MessageSignal.USER_KEYWORD -> R.string.ms_user_keyword_text
        MessageSignal.DANGEROUS_LINK -> R.string.ms_dangerous_link_text
        MessageSignal.SUSPICIOUS_LINK -> R.string.ms_suspicious_link_text
        MessageSignal.CREDENTIALS_REQUEST -> R.string.ms_credentials_request_text
        MessageSignal.ACCOUNT_THREAT -> R.string.ms_account_threat_text
        MessageSignal.FAMILY_NEW_NUMBER -> R.string.ms_family_new_number_text
        MessageSignal.APP_INSTALL -> R.string.ms_app_install_text
        MessageSignal.PAYMENT_REQUEST -> R.string.ms_payment_request_text
        MessageSignal.URGENCY -> R.string.ms_urgency_text
        MessageSignal.PRIZE -> R.string.ms_prize_text
        MessageSignal.INVESTMENT -> R.string.ms_investment_text
        MessageSignal.BRAND_FROM_PHONE_NUMBER -> R.string.ms_brand_from_phone_number_text
        MessageSignal.SPOOFED_SENDER -> R.string.ms_spoofed_sender_text
        MessageSignal.FOREIGN_LINK -> R.string.ms_foreign_link_text
        MessageSignal.JOB_OFFER -> R.string.ms_job_offer_text
        MessageSignal.MOVE_TO_MESSENGER -> R.string.ms_move_to_messenger_text
        MessageSignal.SHORT_LINK -> R.string.ms_short_link_text
        MessageSignal.PARCEL -> R.string.ms_parcel_text
    }
}
