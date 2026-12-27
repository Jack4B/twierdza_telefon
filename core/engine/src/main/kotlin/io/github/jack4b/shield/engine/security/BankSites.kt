package io.github.jack4b.shield.engine.security

/** Strony logowania banków (PL i UK): po nazwie hosta i po tytule karty przeglądarki. */
object BankSites {
    data class Bank(val name: String, val domains: Set<String>, val title: Regex)

    // Wielkość liter ma znaczenie: „ING” to bank, a „ing” to koniec angielskiego słowa.
    private fun bank(name: String, title: String, vararg domains: String) =
        Bank(name, domains.toSet(), Regex("(?<![\\p{L}\\d])(?:$title)(?![\\p{L}\\d])"))

    val ALL: List<Bank> = listOf(
        bank("PKO BP", "iPKO|PKO BP|PKO Bank Polski|Inteligo", "ipko.pl", "pkobp.pl", "pko.pl", "inteligo.pl"),
        bank("mBank", "mBank", "mbank.pl"),
        bank("ING", "Moje ING|ING Bank|ING", "ing.pl", "ingbank.pl"),
        bank("Santander", "Santander", "santander.pl", "santanderconsumer.pl", "santander.co.uk"),
        bank("Pekao", "Pekao|Pekao24|PeoPay", "pekao.com.pl", "pekao24.pl"),
        bank("Bank Millennium", "Bank Millennium|Millenet|Millennet", "bankmillennium.pl"),
        bank("Alior Bank", "Alior|Alior Online|Alior Bank", "aliorbank.pl"),
        bank("BNP Paribas", "BNP Paribas|GOonline", "bnpparibas.pl"),
        bank("VeloBank", "VeloBank", "velobank.pl"),
        bank("Nest Bank", "Nest Bank", "nestbank.pl"),
        bank("Credit Agricole", "Credit Agricole|CA24", "credit-agricole.pl"),
        bank("Citi Handlowy", "Citi Handlowy|Citibank", "citibank.pl", "citihandlowy.pl", "citibankonline.pl"),
        bank("BOŚ", "BOŚ Bank|BOŚBank24|BOSBank24", "bosbank.pl", "bosbank24.pl"),
        bank("Bank Pocztowy", "Bank Pocztowy|Pocztowy24", "pocztowy.pl", "pocztowy24.pl", "bankpocztowy.pl"),
        bank("Bank spółdzielczy", "Bank Spółdzielczy|SGB24|eBankNet", "sgb.pl", "sgb24.pl", "bankbps.pl", "e25.pl"),
        bank("Toyota Bank", "Toyota Bank", "toyotabank.pl"),
        // Tylko panel klienta: przycisk „Revolut Pay” w sklepie to nie logowanie do banku.
        bank("Revolut", "Revolut", "app.revolut.com", "business.revolut.com"),
        bank("Barclays", "Barclays", "barclays.co.uk"),
        bank("HSBC", "HSBC", "hsbc.co.uk"),
        bank("Lloyds Bank", "Lloyds Bank", "lloydsbank.co.uk", "lloydsbank.com"),
        bank("Halifax", "Halifax UK|Halifax Online", "halifax.co.uk", "halifax-online.co.uk"),
        bank("NatWest", "NatWest", "natwest.com", "nwolb.com"),
        bank("TSB", "TSB|TSB Bank", "tsb.co.uk"),
        bank("Nationwide", "Nationwide Building Society", "nationwide.co.uk"),
        bank("Monzo", "Monzo", "monzo.com"),
        bank("Starling Bank", "Starling Bank", "starlingbank.com"),
    )

    private val BY_DOMAIN = ALL.flatMap { b -> b.domains.map { it to b } }.toMap()

    fun byHost(host: String): Bank? {
        var h = host.lowercase().trimEnd('.')
        while (h.contains('.')) {
            BY_DOMAIN[h]?.let { return it }
            h = h.substringAfter('.')
        }
        return null
    }

    fun byTitle(title: String): Bank? = ALL.firstOrNull { it.title.containsMatchIn(title) }
}
