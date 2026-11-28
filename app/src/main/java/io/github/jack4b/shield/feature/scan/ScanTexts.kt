package io.github.jack4b.shield.feature.scan

import io.github.jack4b.shield.engine.scan.ApkCapability

object ScanTexts {
    fun capability(c: ApkCapability): String = when (c) {
        ApkCapability.ACCESSIBILITY -> "Ułatwienia dostępu — może czytać ekran i klikać za Ciebie (typowe dla trojanów bankowych)"
        ApkCapability.DEVICE_ADMIN -> "Administrator urządzenia — utrudnia odinstalowanie"
        ApkCapability.NOTIFICATION_LISTENER -> "Czyta wszystkie powiadomienia, także kody z SMS-ów"
        ApkCapability.READ_SMS -> "Czyta SMS-y (kody jednorazowe, BLIK)"
        ApkCapability.SEND_SMS -> "Wysyła SMS-y (również płatne)"
        ApkCapability.OVERLAY -> "Wyświetla okna nad innymi aplikacjami (fałszywe ekrany logowania)"
        ApkCapability.INSTALL_PACKAGES -> "Instaluje inne aplikacje"
        ApkCapability.VPN -> "Może przechwytywać ruch sieciowy (VPN)"
        ApkCapability.CALL_LOG -> "Czyta rejestr połączeń"
        ApkCapability.CALL_PHONE -> "Dzwoni bez Twojego udziału"
        ApkCapability.CONTACTS -> "Czyta kontakty"
        ApkCapability.MICROPHONE -> "Mikrofon"
        ApkCapability.CAMERA -> "Aparat"
        ApkCapability.LOCATION -> "Lokalizacja"
        ApkCapability.ALL_APPS -> "Widzi listę wszystkich aplikacji"
    }

    fun size(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
        bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
}
