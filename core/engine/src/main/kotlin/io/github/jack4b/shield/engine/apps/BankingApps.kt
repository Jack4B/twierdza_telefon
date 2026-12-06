package io.github.jack4b.shield.engine.apps

/**
 * Wbudowany profil zgodności aplikacji bankowych, płatniczych, zdrowotnych i eID
 * (Polska, Wielka Brytania, Niemcy, Dania, Belgia oraz główne banki EU/globalne).
 *
 * Aplikacje z tego profilu domyślnie omijają lokalny tunel VPN blokera reklam (`addDisallowedApplication`),
 * żeby mechanizmy silnego uwierzytelniania (SCA), antyfraudu (ThreatMetrix, iovation, BioCatch) oraz
 * logowania rządowego (mObywatel, mojeIKP, MitID, itsme) działały bez zakłóceń.
 * Ochrona antyphishingowa (Link Shield, Message Shield, Skaner APK) pozostaje dla nich w pełni aktywna.
 */
object BankingApps {

    enum class Region { PL, UK, DE, DK, BE, EU, GLOBAL }

    enum class Category { BANK, EID_GOV, PAYMENTS, AUTH_2FA }

    data class Entry(
        val packageName: String,
        val name: String,
        val region: Region,
        val category: Category = Category.BANK,
    )

    /** Dopasowanie aplikacji — dokładne z katalogu albo z bezpiecznej heurystyki nazwy pakietu. */
    data class Match(
        val packageName: String,
        val displayName: String?,
        val region: Region,
        val category: Category,
        val heuristic: Boolean = false,
    )

    val CATALOG: List<Entry> = listOf(
        // ---------- POLSKA (PL): eID / Rząd / Zdrowie ----------
        Entry("pl.nask.mobywatel", "mObywatel", Region.PL, Category.EID_GOV),
        Entry("pl.gov.cez.mojeikp", "mojeIKP", Region.PL, Category.EID_GOV),
        Entry("pl.gov.mf.eus", "e-Urząd Skarbowy", Region.PL, Category.EID_GOV),
        Entry("pl.gov.mf.etoll", "e-TOLL PL", Region.PL, Category.EID_GOV),
        Entry("pl.gov.mf.etollbilet", "e-TOLL PL Bilet", Region.PL, Category.EID_GOV),
        Entry("pl.zus.mzus", "mZUS", Region.PL, Category.EID_GOV),
        Entry("pl.zus.mzus_dla_lekarza", "mZUS dla Lekarza", Region.PL, Category.EID_GOV),
        Entry("pl.pwpw.edoapp", "eDO App (e-Dowód)", Region.PL, Category.EID_GOV),
        Entry("pl.kir.mszafir", "mSzafir", Region.PL, Category.AUTH_2FA),
        Entry("pl.asseco.simplysign", "SimplySign", Region.PL, Category.AUTH_2FA),

        // ---------- POLSKA (PL): Banki i płatności ----------
        Entry("pl.pkobp.iko", "IKO (PKO BP)", Region.PL),
        Entry("pl.pkobp.ipkobiznes", "iPKO biznes", Region.PL),
        Entry("eu.eleader.mobilebanking.pekao", "PeoPay (Bank Pekao)", Region.PL),
        Entry("eu.eleader.mobilebanking.pekao.firm", "PeoPay Biznes", Region.PL),
        Entry("pl.mbank", "mBank", Region.PL),
        Entry("pl.mbank.companynet", "mBank CompanyMobile", Region.PL),
        Entry("pl.ing.mojeing", "Moje ING", Region.PL),
        Entry("pl.ing.ingbusiness", "ING Business", Region.PL),
        Entry("pl.bzwbk.bzwbk24", "Santander mobile", Region.PL),
        Entry("pl.santander.ibiznes24", "Santander iBiznes24", Region.PL),
        Entry("wit.android.bcpBankingApp.millenniumPL", "Bank Millennium", Region.PL),
        Entry("pl.aliorbank.aib", "Alior Mobile", Region.PL),
        Entry("pl.bnpparibas.gomobile", "GOmobile (BNP Paribas)", Region.PL),
        Entry("pl.bnpparibas.gonline", "GOnext / BNP Paribas", Region.PL),
        Entry("pl.velobank.mobile", "VeloBank", Region.PL),
        Entry("com.getinbank.mobile", "VeloBank / Getin", Region.PL),
        Entry("pl.creditagricole.ca24mobile", "CA24 Mobile (Credit Agricole)", Region.PL),
        Entry("pl.nestbank.mobile", "Nest Bank", Region.PL),
        Entry("com.citi.mobile.pl", "Citi Mobile PL", Region.PL),
        Entry("pl.bosbank.mobile", "BOŚBank24", Region.PL),
        Entry("pl.pocztowy.mobile", "Bank Pocztowy", Region.PL),
        Entry("pl.toyotabank.mobile", "Toyota Bank", Region.PL),
        Entry("pl.sgb.mobile", "SGB Mobile", Region.PL),
        Entry("pl.bps.mobile", "Nasz Bank (BPS)", Region.PL),
        Entry("pl.autopay.android", "Autopay", Region.PL, Category.PAYMENTS),
        Entry("com.skycash.beta", "SkyCash", Region.PL, Category.PAYMENTS),

        // ---------- WIELKA BRYTANIA (UK) ----------
        Entry("com.barclays.android.barclaysmobilebanking", "Barclays", Region.UK),
        Entry("com.barclays.kepler", "Barclays Pingit / Private", Region.UK),
        Entry("com.barclaycard.uk", "Barclaycard UK", Region.UK),
        Entry("com.grppl.android.shell.CMBlloydsTSB73", "Lloyds Bank", Region.UK),
        Entry("com.grppl.android.shell.halifax", "Halifax", Region.UK),
        Entry("com.grppl.android.shell.BOS", "Bank of Scotland", Region.UK),
        Entry("com.grppl.android.shell.mbna", "MBNA UK", Region.UK),
        Entry("uk.co.hsbc.hsbcukmobilebanking", "HSBC UK", Region.UK),
        Entry("com.htsu.hsbcpersonalbanking", "HSBC", Region.UK),
        Entry("uk.co.firstdirect.bankingonthego", "first direct", Region.UK),
        Entry("com.rbs.mobile.android.natwest", "NatWest", Region.UK),
        Entry("com.rbs.mobile.android.rbs", "Royal Bank of Scotland", Region.UK),
        Entry("com.rbs.mobile.android.ubn", "Ulster Bank", Region.UK),
        Entry("com.rbs.mobile.android.coutts", "Coutts", Region.UK),
        Entry("uk.co.santander.santanderuk", "Santander UK", Region.UK),
        Entry("uk.co.santander.businessuk", "Santander Business UK", Region.UK),
        Entry("co.uk.Nationwide.Mobile", "Nationwide", Region.UK),
        Entry("uk.co.tsb.newmobilebank", "TSB Mobile Banking", Region.UK),
        Entry("uk.co.tsb.businessmobilebank", "TSB Business Mobile", Region.UK),
        Entry("uk.co.tsb.mobilebank", "TSB Mobile Banking (legacy)", Region.UK),
        Entry("uk.co.metrobankonline.mobile.android.production", "Metro Bank", Region.UK),
        Entry("uk.co.virginmoney.mobile", "Virgin Money", Region.UK),
        Entry("com.clydesdalebank.mobile", "Virgin / Clydesdale Bank", Region.UK),
        Entry("com.yorkshirebank.mobile", "Virgin / Yorkshire Bank", Region.UK),
        Entry("com.co_opbank.android.mobilebanking", "The Co-operative Bank", Region.UK),
        Entry("com.starlingbank.android", "Starling Bank", Region.UK),
        Entry("com.jpmorgan.chase.uk", "Chase UK", Region.UK),
        Entry("co.uk.getmondo", "Monzo", Region.UK),
        Entry("com.kroo.android", "Kroo", Region.UK),
        Entry("uk.co.atombank.app", "Atom Bank", Region.UK),
        Entry("com.zopa.mobile", "Zopa", Region.UK),
        Entry("com.tescobank.mobile", "Tesco Bank", Region.UK),
        Entry("uk.co.mandsbank.mobile", "M&S Bank", Region.UK),
        Entry("uk.co.sainsburysbank.mobile", "Sainsbury’s Bank", Region.UK),
        Entry("uk.gov.hmrc.ptcalc", "HMRC", Region.UK, Category.EID_GOV),
        Entry("uk.gov.account.idcheck", "GOV.UK ID Check", Region.UK, Category.EID_GOV),

        // ---------- NIEMCY (DE) ----------
        Entry("com.starfinanz.smob.android.sfinanzstatus", "Sparkasse", Region.DE),
        Entry("com.starfinanz.mobile.android.pushtan", "S-pushTAN", Region.DE, Category.AUTH_2FA),
        Entry("de.fiducia.smartphone.android.banking.vr", "VR Banking", Region.DE),
        Entry("de.fiducia.smartphone.android.securego.vr", "VR SecureGo plus", Region.DE, Category.AUTH_2FA),
        Entry("com.db.pwcc.dbmobile", "Deutsche Bank Mobile", Region.DE),
        Entry("com.db.mm.deutschebank", "Deutsche Bank photoTAN", Region.DE, Category.AUTH_2FA),
        Entry("de.postbank.finanzassistent", "Postbank", Region.DE),
        Entry("de.postbank.bestsign", "Postbank BestSign", Region.DE, Category.AUTH_2FA),
        Entry("de.commerzbanking.mobil", "Commerzbank", Region.DE),
        Entry("de.commerzbank.photoTAN", "Commerzbank photoTAN", Region.DE, Category.AUTH_2FA),
        Entry("de.comdirect.android", "comdirect", Region.DE),
        Entry("de.comdirect.phototan", "comdirect photoTAN", Region.DE, Category.AUTH_2FA),
        Entry("com.ing.diba.mbbr2", "ING Deutschland", Region.DE),
        Entry("com.dkbcodefactory.banking", "DKB", Region.DE),
        Entry("de.dkb.portalapp", "DKB Banking", Region.DE),
        Entry("de.number26.android", "N26", Region.DE),
        Entry("de.targobank.mobile.android", "TARGOBANK", Region.DE),
        Entry("de.consorsbank", "Consorsbank", Region.DE),
        Entry("de.consorsbank.secureplus", "Consorsbank SecurePlus", Region.DE, Category.AUTH_2FA),
        Entry("de.hvb.mobilebanking", "HypoVereinsbank (HVB)", Region.DE),
        Entry("de.traderepublic.app", "Trade Republic", Region.DE),
        Entry("de.check24.bank", "C24 Bank", Region.DE),
        Entry("com.tomorrow.app", "Tomorrow", Region.DE),
        Entry("com.governikus.ausweisapp2", "AusweisApp (eID)", Region.DE, Category.EID_GOV),

        // ---------- DANIA (DK) ----------
        Entry("dk.mitid.app.android", "MitID", Region.DK, Category.EID_GOV),
        Entry("dk.mitid.erhverv.app.android", "MitID Erhverv", Region.DK, Category.EID_GOV),
        Entry("dk.eboks.android", "e-Boks", Region.DK, Category.EID_GOV),
        Entry("dk.digst.digitalpost", "Digital Post", Region.DK, Category.EID_GOV),
        Entry("dk.digst.sundhedskort", "Sundhedskortet", Region.DK, Category.EID_GOV),
        Entry("dk.digst.koerekort", "Kørekort", Region.DK, Category.EID_GOV),
        Entry("dk.danskebank.mobilepay", "MobilePay", Region.DK, Category.PAYMENTS),
        Entry("com.danskebank.mobilebank3.dk", "Danske Bank", Region.DK),
        Entry("dk.danskebank.mobilbank", "Danske Mobilbank", Region.DK),
        Entry("com.nordea.mobilebank.dk", "Nordea Mobile DK", Region.DK),
        Entry("com.nordea.codes", "Nordea ID", Region.DK, Category.AUTH_2FA),
        Entry("dk.jyskebank.mobilbank", "Jyske Bank", Region.DK),
        Entry("dk.sydbank.mobilbank", "Sydbank", Region.DK),
        Entry("dk.sparnord.mobilbank", "Spar Nord", Region.DK),
        Entry("dk.albank.mobilbank", "Arbejdernes Landsbank", Region.DK),
        Entry("dk.nykredit.mobilbank", "Nykredit", Region.DK),
        Entry("dk.lunarway.app", "Lunar", Region.DK),
        Entry("dk.lsb.mobilbank", "Lån & Spar", Region.DK),
        Entry("com.saxobank.saxoinvestor", "SaxoInvestor", Region.DK),

        // ---------- BELGIA (BE) ----------
        Entry("be.bmid.itsme", "itsme", Region.BE, Category.EID_GOV),
        Entry("mobi.inthepocket.bcmc.bancontact", "Payconiq by Bancontact", Region.BE, Category.PAYMENTS),
        Entry("com.kbc.mobile.android.phone.kbc", "KBC Mobile", Region.BE),
        Entry("com.kbc.mobile.android.phone.cbc", "CBC Mobile", Region.BE),
        Entry("com.kbc.mobile.android.phone.brussels", "KBC Brussels Mobile", Region.BE),
        Entry("be.belfius.directmobile.android", "Belfius Mobile", Region.BE),
        Entry("com.bnpp.easybanking", "Easy Banking (BNP Paribas Fortis)", Region.BE),
        Entry("com.bnpp.hellobank", "Hello bank! BE", Region.BE),
        Entry("com.ing.mobile", "ING Banking", Region.BE),
        Entry("be.argenta.bankieren", "Argenta", Region.BE),
        Entry("be.keytradebank.mobile", "Keytrade Bank", Region.BE),
        Entry("be.axabank.mobile", "AXA Bank BE", Region.BE),
        Entry("be.crelan.mobile", "Crelan Mobile", Region.BE),
        Entry("be.beobank.mobile", "Beobank", Region.BE),

        // ---------- POZOSTAŁA EUROPA (EU: NL, FR, ES, IT, AT, CZ, SK, SE, NO, FI, CH, IE, PT) ----------
        Entry("nl.rabomobiel", "Rabobank", Region.EU),
        Entry("com.abnamro.nl.mobile.payments", "ABN AMRO", Region.EU),
        Entry("com.bunq.android", "bunq", Region.EU),
        Entry("nl.rijksoverheid.digid.pub", "DigiD", Region.EU, Category.EID_GOV),
        Entry("net.bnpparibas.mescomptes", "Mes Comptes (BNP Paribas FR)", Region.EU),
        Entry("mobi.societegenerale.mobile.lappli", "SG (Société Générale)", Region.EU),
        Entry("fr.creditagricole.androidapp", "Ma Banque (Crédit Agricole FR)", Region.EU),
        Entry("com.boursorama.android.clients", "BoursoBank", Region.EU),
        Entry("com.lbp.android", "La Banque Postale", Region.EU),
        Entry("fr.gouv.franceidentite", "France Identité", Region.EU, Category.EID_GOV),
        Entry("com.bbva.bbvacontigo", "BBVA", Region.EU),
        Entry("es.lacaixa.mobile.android.newwapicon", "CaixaBankNow", Region.EU),
        Entry("es.bancosantander.apps", "Santander ES", Region.EU),
        Entry("com.latuabancaperandroid", "Intesa Sanpaolo", Region.EU),
        Entry("com.unicredit", "UniCredit", Region.EU),
        Entry("posteitaliane.posteapp.appposteid", "PosteID", Region.EU, Category.EID_GOV),
        Entry("it.pagopa.io.app", "IO (PagoPA)", Region.EU, Category.EID_GOV),
        Entry("at.erstebank.george", "George Austria", Region.EU),
        Entry("cz.csas.georgego", "George Česká spořitelna", Region.EU),
        Entry("sk.slsp.georgego", "George Slovensko", Region.EU),
        Entry("cz.csob.smart", "ČSOB Smart", Region.EU),
        Entry("cz.kb.mba", "KB+ / Mobilní banka", Region.EU),
        Entry("at.raiffeisen.elba", "Mein ELBA (Raiffeisen)", Region.EU),
        Entry("sk.tatrabanka.tb", "Tatra banka", Region.EU),
        Entry("at.gv.oe.app", "Digitales Amt / ID Austria", Region.EU, Category.EID_GOV),
        Entry("com.bankid.bus", "BankID (SE)", Region.EU, Category.EID_GOV),
        Entry("se.bankgirot.swish", "Swish", Region.EU, Category.PAYMENTS),
        Entry("no.dnb.vipps", "Vipps", Region.EU, Category.PAYMENTS),
        Entry("com.ubs.swidK2Y.android", "UBS Access / Banking", Region.EU),
        Entry("ch.twint.payment", "TWINT", Region.EU, Category.PAYMENTS),
        Entry("com.bankofireland.mobilebanking", "Bank of Ireland", Region.EU),
        Entry("aib.ibank.android", "AIB Mobile", Region.EU),

        // ---------- GLOBAL / FINTECH / PORTFELE / 2FA ----------
        Entry("com.revolut.revolut", "Revolut", Region.GLOBAL),
        Entry("com.transferwise.android", "Wise", Region.GLOBAL, Category.PAYMENTS),
        Entry("com.paypal.android.p2pmobile", "PayPal", Region.GLOBAL, Category.PAYMENTS),
        Entry("com.imaginecurve.curve.prd", "Curve", Region.GLOBAL, Category.PAYMENTS),
        Entry("com.myklarnapayments", "Klarna", Region.GLOBAL, Category.PAYMENTS),
        Entry("com.google.android.apps.walletnfcrel", "Google Wallet", Region.GLOBAL, Category.PAYMENTS),
        Entry("com.samsung.android.spay", "Samsung Wallet", Region.GLOBAL, Category.PAYMENTS),
    )

    private val BY_PACKAGE: Map<String, Entry> = CATALOG.associateBy { it.packageName.lowercase() }

    /**
     * Sprawdza, czy [packageName] należy do profilu aplikacji bankowych / eID / płatniczych.
     * Najpierw szuka dokładnego ID w [CATALOG], potem stosuje konserwatywną heurystykę segmentów pakietu
     * (np. polskie banki spółdzielcze `pl.bs.*`, `*.mobilebanking.*`, `*pushtan*`, `*phototan*`).
     */
    fun match(packageName: String): Match? {
        val pkg = packageName.trim().lowercase()
        if (pkg.isEmpty()) return null
        BY_PACKAGE[pkg]?.let {
            return Match(packageName, it.name, it.region, it.category, heuristic = false)
        }
        val segments = pkg.split('.')
        if (segments.size < 2) return null
        if (segments.any { it in HEURISTIC_EXCLUSIONS }) return null

        val region = guessRegion(segments)

        // Precyzyjne tokeny bankowości / autoryzacji / eID (bardzo niskie ryzyko fałszywego trafienia)
        if (segments.any { seg -> BANKING_EXACT_TOKENS.any { it == seg || (it.length >= 6 && seg.contains(it)) } }) {
            val cat = when {
                segments.any { it.contains("tan") || it.contains("securego") || it.contains("bankid") || it.contains("mitid") } -> Category.AUTH_2FA
                segments.any { it.contains("mobywatel") || it.contains("mojeikp") || it.contains("gov") || it.contains("eid") } -> Category.EID_GOV
                else -> Category.BANK
            }
            return Match(packageName, null, region, cat, heuristic = true)
        }

        // Polskie banki spółdzielcze i oficjalne apki rządowe (np. pl.bs.*, pl.gov.*)
        if (segments[0] == "pl" && segments[1] in setOf("gov", "bs", "sgb", "bps")) {
            val cat = if (segments[1] == "gov") Category.EID_GOV else Category.BANK
            return Match(packageName, null, Region.PL, cat, heuristic = true)
        }

        // Brytyjskie oficjalne aplikacje rządowe (`uk.gov.*`)
        if (segments[0] == "uk" && segments[1] == "gov") {
            return Match(packageName, null, Region.UK, Category.EID_GOV, heuristic = true)
        }

        return null
    }

    fun isBankingOrEid(packageName: String): Boolean = match(packageName) != null

    private fun guessRegion(segments: List<String>): Region = when (segments.firstOrNull()) {
        "pl" -> Region.PL
        "uk" -> Region.UK
        "co" -> if (segments.getOrNull(1) == "uk") Region.UK else Region.EU
        "de" -> Region.DE
        "dk" -> Region.DK
        "be" -> Region.BE
        "nl", "fr", "es", "it", "cz", "sk", "at", "se", "no", "fi", "ch", "pt", "ie", "eu" -> Region.EU
        else -> Region.GLOBAL
    }

    private val BANKING_EXACT_TOKENS = setOf(
        "mobilebanking",
        "mobilebank",
        "onlinebanking",
        "mbanking",
        "ibanking",
        "ebanking",
        "smartbanking",
        "mobilbank",
        "bankieren",
        "pushtan",
        "phototan",
        "securego",
        "bestsign",
        "bankid",
        "mitid",
        "mobywatel",
        "mojeikp",
    )

    private val HEURISTIC_EXCLUSIONS = setOf(
        "game", "games", "tycoon", "simulator", "wallpaper", "theme", "iconpack", "sound", "music", "calc",
    )
}
