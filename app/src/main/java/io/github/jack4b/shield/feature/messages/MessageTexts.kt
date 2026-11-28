package io.github.jack4b.shield.feature.messages

import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageSignal

object MessageTexts {

    fun headline(verdict: Verdict): String = when (verdict) {
        Verdict.DANGEROUS -> "Niebezpieczna wiadomość"
        Verdict.SUSPICIOUS -> "Podejrzana wiadomość"
        Verdict.SAFE -> "Nie wykryto zagrożeń"
        Verdict.UNKNOWN -> "Nie udało się ocenić"
    }

    fun title(signal: MessageSignal): String = when (signal) {
        MessageSignal.USER_KEYWORD -> "Twoje słowo kluczowe"
        MessageSignal.DANGEROUS_LINK -> "Niebezpieczny link"
        MessageSignal.SUSPICIOUS_LINK -> "Podejrzany link"
        MessageSignal.CREDENTIALS_REQUEST -> "Prośba o kod, PIN lub hasło"
        MessageSignal.ACCOUNT_THREAT -> "Groźba blokady lub odłączenia"
        MessageSignal.FAMILY_NEW_NUMBER -> "„Nowy numer” członka rodziny"
        MessageSignal.APP_INSTALL -> "Namowa do instalacji aplikacji"
        MessageSignal.PAYMENT_REQUEST -> "Żądanie dopłaty"
        MessageSignal.URGENCY -> "Presja czasu"
        MessageSignal.PRIZE -> "Obietnica nagrody lub zwrotu"
        MessageSignal.INVESTMENT -> "Inwestycje i szybki zysk"
        MessageSignal.BRAND_FROM_PHONE_NUMBER -> "Firma pisząca ze zwykłego numeru"
        MessageSignal.PARCEL -> "Temat: przesyłka"
    }

    fun description(signal: MessageSignal, detail: String?): String = when (signal) {
        MessageSignal.USER_KEYWORD -> "Zawiera „$detail” z Twojej listy słów."
        MessageSignal.DANGEROUS_LINK -> "Link do $detail wygląda na oszustwo. Nie otwieraj go."
        MessageSignal.SUSPICIOUS_LINK -> "Link do $detail ma cechy phishingu."
        MessageSignal.CREDENTIALS_REQUEST -> "Nikt uczciwy nie prosi o kod BLIK, PIN ani hasło w wiadomości."
        MessageSignal.ACCOUNT_THREAT -> "Straszenie blokadą to typowy sposób na wywołanie paniki."
        MessageSignal.FAMILY_NEW_NUMBER -> "Zadzwoń na stary numer tej osoby, zanim cokolwiek wyślesz."
        MessageSignal.APP_INSTALL -> "Aplikacje instaluj tylko ze sklepu, nigdy z linku w wiadomości."
        MessageSignal.PAYMENT_REQUEST -> "Kurierzy i urzędy nie proszą o drobne dopłaty przez link."
        MessageSignal.URGENCY -> "„Pilne”, „w ciągu 24 h” — pośpiech ma odebrać czas na zastanowienie."
        MessageSignal.PRIZE -> "Niespodziewana nagroda to zwykle przynęta."
        MessageSignal.INVESTMENT -> "Gwarantowany zysk nie istnieje."
        MessageSignal.BRAND_FROM_PHONE_NUMBER -> "Wiadomość podaje się za ${detail?.uppercase() ?: "firmę"}, ale przyszła z prywatnego numeru."
        MessageSignal.PARCEL -> "Sam temat jest neutralny, ale wzmacnia inne sygnały."
    }
}
