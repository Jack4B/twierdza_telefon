package io.github.jack4b.shield.engine.web

/**
 * Poczta, logowanie i konta — nigdy nie odszyfrowywane przez filtrowanie HTTPS (Android i Windows), także gdy leżą
 * pod domeną filtrowanego portalu (poczta.wp.pl, poczta.onet.pl, konto.onet.pl, profil.wp.pl…) albo w trybie BROAD
 * (mail.google.com, login.live.com…). Treść poczty i hasła nie mogą przechodzić przez Tarczę w postaci jawnej.
 *
 * Dwie warstwy:
 * - [isAccountOrMail] — w kodzie, dla każdej domeny (etykieta poczta/mail/login/… gdziekolwiek poza końcówką),
 * - [constraintExclusions] — w certyfikacie pośrednim (Name Constraints `excludedSubtrees`), dla znanych domen:
 *   nawet wykradziony klucz nie wystawi ważnego certyfikatu dla poczty z listy.
 */
object SensitiveHosts {
    /** Etykiety oznaczające pocztę albo logowanie/konto. */
    val ACCOUNT_LABELS: Set<String> = setOf(
        "poczta", "mail", "webmail", "email", "e-mail", "outlook", "owa", "imap", "smtp", "pop", "pop3",
        "konto", "konta", "profil", "login", "logowanie", "1login", "auth", "oauth", "sso", "account", "accounts",
        "passport", "signin", "secure",
    )

    /** Dostawcy poczty i logowania — wyłączeni w całości. */
    val MAIL_AND_IDENTITY_DOMAINS: Set<String> = setOf(
        "gmail.com", "mail.google.com", "outlook.com", "outlook.live.com", "login.live.com", "hotmail.com",
        "login.microsoftonline.com", "office.com", "mail.yahoo.com", "login.yahoo.com", "fastmail.com",
        "zoho.com", "gmx.com", "gmx.net", "mailbox.org", "posteo.de",
    )

    /** Etykiety dopisywane do każdej domeny filtrowanej w Name Constraints (krótka lista — certyfikat ma być mały). */
    private val CONSTRAINT_LABELS = listOf("poczta", "mail", "konto", "profil", "login", "logowanie", "1login", "auth", "account", "accounts")

    /** Czy host to poczta, logowanie albo konto — wtedy nigdy nie odszyfrowujemy. */
    fun isAccountOrMail(host: String): Boolean {
        val h = host.trim().lowercase().trimEnd('.')
        if (MAIL_AND_IDENTITY_DOMAINS.any { h == it || h.endsWith(".$it") }) return true
        val labels = h.split('.')
        // Końcówka (np. „mail” w „mail.ru” jest częścią nazwy, ale to i tak poczta) — sprawdzamy wszystko poza TLD.
        return labels.dropLast(1).any { it in ACCOUNT_LABELS }
    }

    /** Domeny wykluczone w certyfikacie pośrednim: poczta/konto każdej filtrowanej strony + dostawcy poczty. */
    fun constraintExclusions(sites: Collection<String>): List<String> =
        (sites.flatMap { s -> CONSTRAINT_LABELS.map { "$it.$s" } } + MAIL_AND_IDENTITY_DOMAINS).distinct().sorted()
}
