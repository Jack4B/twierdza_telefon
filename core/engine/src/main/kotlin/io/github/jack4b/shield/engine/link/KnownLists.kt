package io.github.jack4b.shield.engine.link

/**
 * Wbudowane, małe listy heurystyczne. Duże bazy (OpenPhish, URLhaus, StevenBlack)
 * trafiają do lokalnej bazy jako feedy — patrz [DomainReputation].
 */
internal object KnownLists {

    val SHORTENERS = setOf(
        "bit.ly", "bitly.com", "tinyurl.com", "t.co", "goo.gl", "ow.ly", "is.gd", "buff.ly", "rebrand.ly",
        "cutt.ly", "shorturl.at", "rb.gy", "t.ly", "tiny.cc", "s.id", "v.gd", "qr.ae", "lnkd.in", "trib.al",
        "shorturl.com", "short.io", "bl.ink", "clck.ru", "u.to", "x.co", "urlz.fr", "y2u.be", "surl.li",
        "tiny.pl", "skr.pl", "linkd.pl", "bit.do", "snip.ly", "qrco.de", "wa.link", "a.co", "amzn.eu",
        "tiny.one", "otworz.to", "yt.sv", "wa.sv", "vo.la",
    )

    /** TLD nieproporcjonalnie często nadużywane (raporty Spamhaus / Interisle). */
    val SUSPICIOUS_TLDS = setOf(
        "zip", "mov", "top", "xyz", "click", "icu", "cfd", "sbs", "rest", "cyou", "lol", "quest", "monster",
        "buzz", "tk", "ml", "ga", "cf", "gq", "work", "support", "live", "shop", "online", "site", "fun",
        "bond", "pics", "beauty", "hair", "mom", "autos", "boats", "yachts", "makeup", "skin", "today",
        "vip", "cc", "lat", "cam", "xin", "fit", "bid",
        // 5.1: najczęstsze na Liście Ostrzeżeń CERT Polska, rzadkie w polskich serwisach
        "casa", "digital", "homes", "surf", "win", "help", "ink",
    )

    /** Rozszerzenia, których nie powinno się pobierać z linków w SMS/wiadomościach. */
    val EXECUTABLE_EXTENSIONS = setOf("apk", "xapk", "apks", "exe", "scr", "msi", "bat", "cmd", "jar", "vbs", "ps1", "dex")

    /**
     * Marki często podrabiane w Polsce: słowo kluczowe → oficjalne domeny rejestrowalne.
     * Host zawierający słowo kluczowe, który NIE jest (sub)domeną żadnej z oficjalnych → podszywanie.
     */
    val BRANDS: Map<String, Set<String>> = mapOf(
        "inpost" to setOf("inpost.pl", "inpost.eu", "inpost.co.uk", "inpost.it", "inpost.es", "inpost.fr"),
        "paczkomat" to setOf("inpost.pl", "inpost.eu", "paczkomaty.pl"),
        "allegro" to setOf("allegro.pl", "allegrolokalnie.pl", "allegro.cz", "allegro.sk", "allegro.hu", "allegro.tech"),
        "olx" to setOf("olx.pl", "olx.ua", "olx.ro", "olx.pt", "olx.bg", "olx.kz", "olxgroup.com", "olx.com"),
        "vinted" to setOf("vinted.pl", "vinted.com", "vinted.fr", "vinted.de", "vinted.co.uk"),
        "pkobp" to setOf("pkobp.pl", "pko.pl", "ipko.pl"),
        "ipko" to setOf("ipko.pl", "pkobp.pl"),
        "mbank" to setOf("mbank.pl", "mbank.cz", "mbank.sk"),
        "santander" to setOf("santander.pl", "santander.com", "santanderconsumer.pl", "santander.co.uk", "santander.es"),
        "pekao" to setOf("pekao.com.pl", "pekao24.pl", "pekaobh.pl"),
        "millennium" to setOf("bankmillennium.pl"),
        "aliorbank" to setOf("aliorbank.pl"),
        "ingbank" to setOf("ing.pl", "ing.com"),
        "velobank" to setOf("velobank.pl"),
        "bnpparibas" to setOf("bnpparibas.pl", "bnpparibas.com"),
        "creditagricole" to setOf("credit-agricole.pl", "credit-agricole.com"),
        "nestbank" to setOf("nestbank.pl"),
        "revolut" to setOf("revolut.com", "revolut.me"),
        "wise" to setOf("wise.com", "transferwise.com"),
        "blik" to setOf("blik.com"),
        "pocztapolska" to setOf("poczta-polska.pl", "pocztapolska.pl", "envelo.pl"),
        "dpd" to setOf("dpd.com", "dpd.pl", "dpd.com.pl", "dpdgroup.com"),
        "dhl" to setOf("dhl.com", "dhl.pl", "dhl.de", "dhlparcel.pl", "dhl24.com.pl"),
        "gls" to setOf("gls-group.eu", "gls-poland.com", "gls-group.com"),
        "fedex" to setOf("fedex.com"),
        "orlen" to setOf("orlen.pl", "orlenpaczka.pl"),
        "mobywatel" to setOf("gov.pl", "mobywatel.gov.pl"),
        "mojeikp" to setOf("pacjent.gov.pl", "gov.pl"),
        "pacjent" to setOf("pacjent.gov.pl", "gov.pl"),
        "erecepta" to setOf("pacjent.gov.pl", "gov.pl"),
        "epuap" to setOf("gov.pl", "epuap.gov.pl"),
        "podatki" to setOf("gov.pl", "podatki.gov.pl"),
        "zus" to setOf("zus.pl", "gov.pl"),
        "etoll" to setOf("etoll.gov.pl", "gov.pl"),
        "hmrc" to setOf("gov.uk"),
        "mitid" to setOf("mitid.dk"),
        "itsme" to setOf("itsme-id.com", "itsme.be"),
        "tsb" to setOf("tsb.co.uk", "tsb.co.nz"),
        "tsbbank" to setOf("tsb.co.uk", "tsb.co.nz"),
        "barclays" to setOf("barclays.co.uk", "barclays.com", "barclaycard.co.uk"),
        "lloyds" to setOf("lloydsbank.com", "lloydsbank.co.uk"),
        "halifax" to setOf("halifax.co.uk"),
        "hsbc" to setOf("hsbc.co.uk", "hsbc.com"),
        "natwest" to setOf("natwest.com"),
        "nationwide" to setOf("nationwide.co.uk"),
        "monzo" to setOf("monzo.com"),
        "starling" to setOf("starlingbank.com"),
        "sparkasse" to setOf("sparkasse.de"),
        "danskebank" to setOf("danskebank.dk", "danskebank.com"),
        "belfius" to setOf("belfius.be"),
        "pge" to setOf("pge.pl", "gkpge.pl", "pge-obrot.pl"),
        "tauron" to setOf("tauron.pl", "tauron-dystrybucja.pl"),
        "orange" to setOf("orange.pl", "orange.com", "orange.fr"),
        "ing" to setOf("ing.pl", "ing.com"),
        "alebilet" to setOf("alebilet.pl"),
        "playstation" to setOf("playstation.com", "playstation.net"),
        "gov" to setOf("gov.pl", "gov.uk", "gov"),
        "energa" to setOf("energa.pl"),
        "enea" to setOf("enea.pl"),
        "pgnig" to setOf("pgnig.pl", "orlen.pl"),
        "biedronka" to setOf("biedronka.pl", "home.biedronka.pl"),
        "zabka" to setOf("zabka.pl"),
        "mediaexpert" to setOf("mediaexpert.pl"),
        "netflix" to setOf("netflix.com", "netflix.net"),
        "paypal" to setOf("paypal.com", "paypal.me", "paypalobjects.com"),
        "apple" to setOf("apple.com", "icloud.com", "apple.news", "appleiphonecell.com"),
        "icloud" to setOf("icloud.com", "apple.com"),
        "microsoft" to setOf(
            "microsoft.com", "live.com", "office.com", "microsoftonline.com", "azure.com",
            "microsofttranslator.com", "s-microsoft.com", "microsoft365.com",
        ),
        "facebook" to setOf("facebook.com", "fb.com", "fb.me", "facebookmail.com", "facebook.net"),
        "instagram" to setOf("instagram.com"),
        "whatsapp" to setOf("whatsapp.com", "whatsapp.net", "wa.me"),
        "google" to setOf(
            "google.com", "google.pl", "googleusercontent.com", "googleapis.com", "googlevideo.com",
            "googlesyndication.com", "googletagmanager.com", "googleadservices.com", "goo.gl", "g.co", "withgoogle.com",
            "google-analytics.com", "googletagservices.com", "googlecode.com", "googlemail.com", "googledrive.com",
            "googlecommerce.com", "googlehosted.com", "googlezip.net", "googleblog.com", "googlesource.com",
        ),
        "amazon" to setOf(
            "amazon.com", "amazon.pl", "amazon.de", "amazon.co.uk", "amazonaws.com", "amzn.to", "amazon-adsystem.com",
            "images-amazon.com", "ssl-images-amazon.com", "media-amazon.com", "assoc-amazon.com", "amazonlocal.com",
            "amazonsupply.com", "amazontrust.com",
        ),
        "binance" to setOf("binance.com"),
        "booking" to setOf("booking.com"),
    )

    /**
     * Parametry śledzące usuwane z URL (własna lista inspirowana regułami ClearURLs).
     * Wpisy kończące się `*` to prefiksy.
     */
    val TRACKING_PARAMS = listOf(
        "utm_*", "fbclid", "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "msclkid", "mc_cid", "mc_eid",
        "yclid", "ysclid", "igshid", "igsh", "_ga", "_gl", "_hsenc", "_hsmi", "__hssc", "__hstc", "__hsfp",
        "hsctatracking", "mkt_tok", "oly_anon_id", "oly_enc_id", "rb_clickid", "s_cid", "vero_conv",
        "vero_id", "wickedid", "twclid", "ttclid", "li_fat_id", "epik", "pk_*", "piwik_*", "mtm_*",
        "matomo_*", "ref_src", "ref_url", "spm", "scm", "si", "feature", "trk", "trkCampaign", "sc_campaign",
        "zanpid", "cmpid", "ncid", "srsltid", "awc", "tduid", "irgwc", "cjevent", "gad_source", "gad_campaignid", "wep_id",
    )

    /** `si` i `feature` to trackery tylko w kontekście tych serwisów (gdzie indziej mogą być znaczące). */
    val HOST_SCOPED_PARAMS: Map<String, Set<String>> = mapOf(
        "si" to setOf("youtube.com", "youtu.be", "spotify.com"),
        "feature" to setOf("youtube.com", "youtu.be"),
        "spm" to setOf("aliexpress.com", "taobao.com", "alibaba.com"),
        "scm" to setOf("aliexpress.com", "taobao.com", "alibaba.com"),
    )

    /** Zwykłe słowa i nazwy o jedną literę od znanej marki: to nie literówka oszusta. */
    val NOT_TYPOS = setOf("cooking", "looking", "hooking", "cloud", "ccloud", "jcloud", "qcloud", "zcloud", "vcloud", "sterling", "ilpost", "impost")

    /** Firmy, które same trzymają swoją nazwę w domenach krajowych (google.de, amazon.co.jp). */
    private val COUNTRY_BRANDS = setOf("google", "amazon", "dhl", "vinted", "olx", "santander", "ing", "playstation")

    /** Końcówki krajowe rozdawane za darmo albo sprzedawane jak zwykłe — nie dowodzą niczego. */
    private val OPEN_COUNTRY_TLDS = setOf("tk", "ml", "ga", "cf", "gq", "cc", "me", "co", "io", "la", "ws", "to", "vu", "su", "pw", "ly", "sh")

    /** Popularne serwisy, do których linkują zwykli ludzie i firmy: sama obecność takiego linku nic nie znaczy. */
    private val KNOWN_SERVICES = setOf(
        "google.com", "goo.gl", "youtube.com", "youtu.be", "facebook.com", "fb.com", "messenger.com", "instagram.com",
        "whatsapp.com", "wa.me", "t.me", "telegram.org", "x.com", "twitter.com", "linkedin.com", "tiktok.com",
        "wikipedia.org", "github.com", "apple.com", "microsoft.com", "spotify.com", "onet.pl", "wp.pl", "interia.pl",
        "gazeta.pl", "wyborcza.pl", "tvn24.pl", "tvp.info", "polsatnews.pl", "rmf24.pl", "radiozet.pl", "money.pl",
        "bankier.pl", "businessinsider.com.pl", "spidersweb.pl", "antyweb.pl", "telepolis.pl", "niebezpiecznik.pl",
        "zaufanatrzeciastrona.pl", "sekurak.pl", "gov.pl", "filmweb.pl", "ceneo.pl", "allegro.pl", "olx.pl", "otomoto.pl",
        "otodom.pl", "empik.com", "mediaexpert.pl", "x-kom.pl", "wykop.pl", "pepper.pl", "booking.com", "inpost.pl",
    )

    fun isKnownService(host: String): Boolean = KNOWN_SERVICES.any { Domains.isSameOrSubdomain(host, it) }

    /** Host należy do firmy: jest na jej liście albo to jej nazwa w domenie krajowej. */
    fun isOfficial(host: String, official: Set<String>): Boolean {
        if (official.any { Domains.isSameOrSubdomain(host, it) }) return true
        val registrable = Domains.registrableDomain(host)
        val name = registrable.substringBefore('.')
        val tld = registrable.substringAfterLast('.')
        // Urzędy innych krajów: gov.tr, gov.br… (te końcówki przydziela państwo)
        if ("gov.pl" in official && registrable.split('.').let { it.size >= 2 && it[it.size - 2] == "gov" && it.last().length == 2 && it.last() !in OPEN_COUNTRY_TLDS }) return true
        return name in COUNTRY_BRANDS && tld.length == 2 && tld !in OPEN_COUNTRY_TLDS && official.any { it.startsWith("$name.") }
    }
}
