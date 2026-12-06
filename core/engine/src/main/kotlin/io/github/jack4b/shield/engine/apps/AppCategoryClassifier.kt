package io.github.jack4b.shield.engine.apps

/**
 * Kategorie tematyczne aplikacji do szybkiego filtrowania i hurtowego blokowania
 * (np. „Blokuj wszystkie aplikacje zakupowe przy zgaszonym ekranie”).
 * 100% offline — na podstawie nazwy pakietu, wyświetlanej nazwy i kategorii Androida (`ApplicationInfo.category`).
 * Rozbudowane do 16 kategorii dla telefonów z dużą liczbą aplikacji (150–300+).
 */
enum class AppGroup {
    SHOPPING,
    DELIVERY_FOOD,
    SOCIAL,
    MESSAGING,
    MEDIA,
    GAMES,
    NEWS,
    TRAVEL_MAPS,
    BANKING,
    FINANCE_CRYPTO,
    BROWSERS_EMAIL,
    SMART_HOME,
    WORK_CLOUD,
    HEALTH_SPORT,
    PHOTO_TOOLS,
    OTHER,
}

object AppCategoryClassifier {

    // Android ApplicationInfo.CATEGORY_* stałe (unikamy zależności od Android SDK w :core:engine).
    const val ANDROID_CATEGORY_UNDEFINED = -1
    const val ANDROID_CATEGORY_GAME = 0
    const val ANDROID_CATEGORY_AUDIO = 1
    const val ANDROID_CATEGORY_VIDEO = 2
    const val ANDROID_CATEGORY_IMAGE = 3
    const val ANDROID_CATEGORY_SOCIAL = 4
    const val ANDROID_CATEGORY_NEWS = 5
    const val ANDROID_CATEGORY_MAPS = 6
    const val ANDROID_CATEGORY_PRODUCTIVITY = 7

    private val MESSAGING_PREFIXES = listOf(
        "com.whatsapp",
        "com.facebook.orca",
        "com.facebook.mlite",
        "org.thoughtcrime.securesms", // Signal
        "org.telegram.messenger",
        "org.thunderdog.challegram", // Telegram X
        "com.viber.voip",
        "com.discord",
        "com.slack",
        "com.microsoft.teams",
        "com.skype.raider",
        "im.vector.app", // Element
        "ch.threema.app",
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.session.messenger",
        "network.loki.messenger",
        "com.wire",
        "jp.naver.line.android",
        "com.tencent.mm", // WeChat
        "com.kakao.talk",
        "pl.gg.android",
        "com.beeper",
    )

    private val DELIVERY_FOOD_PREFIXES = listOf(
        "pl.inpost",
        "pl.orlen.paczka",
        "com.dpd.",
        "de.dpd.",
        "com.dhl.",
        "com.gls.",
        "com.ups.mobile",
        "com.fedex.",
        "pl.pocztapolska",
        "pl.pyszne",
        "com.takeaway",
        "com.glovo",
        "com.wolt",
        "com.ubercab.eats",
        "com.bolt.deliveryclient",
        "com.mcdonalds.",
        "com.kfc.",
        "com.amrest.",
        "com.starbucks.",
        "com.app.tgtg", // Too Good To Go
        "pl.lisek",
        "pl.frisco",
        "com.deliveroo",
        "com.justeat",
        "com.doordash",
        "pl.qpony",
    )

    private val DELIVERY_FOOD_TOKENS = listOf(
        "inpost", "paczkomat", "kurier", "pyszne", "glovo", "wolt", "ubereats",
        "deliveroo", "mcdonalds", "starbucks", "parcel", "delivery",
    )

    private val SHOPPING_PREFIXES = listOf(
        "com.alibaba.aliexpress",
        "com.aliexpress",
        "pl.allegro",
        "com.einnovation.temu",
        "com.zzkko", // Shein
        "fr.vinted",
        "pl.tablica", // OLX PL
        "com.olx",
        "com.amazon.mshop",
        "in.amazon.mshop",
        "de.zalando",
        "pl.empik",
        "pl.rossmann",
        "pl.zabka",
        "pl.biedronka",
        "com.lidl.eci.lidlplus",
        "de.kaufland",
        "pl.dino",
        "eu.pepco",
        "com.action",
        "pl.mediaexpert",
        "pl.euro.rtveuroagd",
        "pl.xkom",
        "pl.morele",
        "pl.ceneo",
        "pl.pepper",
        "com.pepper.",
        "com.decathlon",
        "com.ingka.ikea",
        "pl.castorama",
        "pl.leroymerlin",
        "pl.obi.",
        "pl.modivo",
        "pl.eobuwie",
        "pl.ccc",
        "com.lpp.", // Reserved, Sinsay, House, Cropp, Mohito
        "com.hm.goe",
        "com.inditex.zara",
        "com.ebay",
        "com.etsy",
        "com.shopee",
        "com.contextlogic.wish",
        "com.dhgate",
        "com.banggood",
        "pl.carrefour",
        "pl.auchan",
        "pl.netto",
        "pl.stokrotka",
        "pl.hebe",
        "com.sephora",
        "com.notino",
        "com.taobao",
        "com.jd.global",
        "com.mercadolibre",
        "com.tesco",
        "com.sainsburys",
        "com.asda",
        "com.argos",
        "com.asos",
        "uk.co.boots",
        "pl.blix",
        "pl.gazetka",
        "pl.otomoto",
        "pl.otodom",
        "pl.gratka",
    )

    private val SHOPPING_TOKENS = listOf(
        "aliexpress", "allegro", "temu", "shein", "vinted", "olx", "zalando",
        "biedronka", "zabka", "żabka", "lidl", "rossmann", "empik", "ceneo",
        "eobuwie", "modivo", "mediaexpert", "decathlon", "castorama", "leroymerlin",
        "kaufland", "pepco", "carrefour", "auchan", "hebe", "notino", "sephora",
        "sinsay", "reserved", "amazon", "ebay", "shopee", "shopping", "shop",
        "pepper", "blix", "otomoto", "otodom",
    )

    private val BROWSERS_EMAIL_PREFIXES = listOf(
        "com.android.chrome",
        "com.chrome.",
        "org.mozilla.firefox",
        "org.mozilla.fenix",
        "org.mozilla.focus",
        "com.brave.browser",
        "com.microsoft.emmx", // Edge
        "com.opera.browser",
        "com.opera.mini",
        "com.opera.gx",
        "com.vivaldi.browser",
        "com.sec.android.app.sbrowser", // Samsung Internet
        "com.duckduckgo.mobile.android",
        "com.kiwibrowser.browser",
        "org.torproject.torbrowser",
        "org.cromite.cromite",
        "net.mullvad.mullvadbrowser",
        "com.google.android.gm", // Gmail
        "com.microsoft.office.outlook",
        "ch.protonmail.android",
        "net.thunderbird.android",
        "com.fsck.k9",
        "eu.faircode.email",
        "me.bluemail.mail",
        "org.kman.AquaMail",
        "pl.wp.poczta",
        "pl.onet.poczta",
        "pl.interia.poczta",
        "pl.o2.poczta",
        "com.yahoo.mobile.client.android.mail",
        "de.tutao.tutanota",
    )

    private val BROWSERS_EMAIL_TOKENS = listOf(
        "browser", "poczta", "webmail", "email", "mail", "firefox", "chrome",
    )

    private val FINANCE_CRYPTO_PREFIXES = listOf(
        "com.binance.dev",
        "com.coinbase.android",
        "com.kraken.invest.app",
        "com.bybit.app",
        "com.okinc.okex",
        "com.kubi.kucoin",
        "com.xtb.xstation",
        "com.avuscapital.trading212",
        "com.etoro.openbook",
        "at.interactivebrokers.",
        "io.metamask",
        "com.wallet.crypto.trustapp",
        "com.ledger.live",
        "exodusmovement.exodus",
        "com.paypal.android.p2pmobile",
        "pl.paypo",
        "com.myklarnamobile",
        "com.Splitwise.SplitwiseMobile",
        "org.tricount.android",
        "com.droid4you.application.wallet",
        "pl.cinkciarz",
        "pl.walutomat",
        "pl.zus.",
        "pl.mf.eurzad",
        "com.wise.",
        "com.transferwise.android",
        "com.curve.",
        "com.zen.android",
    )

    private val FINANCE_CRYPTO_TOKENS = listOf(
        "crypto", "bitcoin", "binance", "coinbase", "metamask", "wallet", "trading", "forex", "kantor",
    )

    private val TRAVEL_MAPS_PREFIXES = listOf(
        "com.google.android.apps.maps",
        "pl.neptis.yanosik",
        "com.waze",
        "com.here.app.maps",
        "net.osmand",
        "cz.seznam.mapy",
        "pl.aqurat.automapa",
        "com.citynav.jakdojade",
        "pl.astarium.koleo",
        "pl.intercity.",
        "pl.pkp.",
        "pl.bilkom",
        "com.ubercab",
        "ee.mtakso.client", // Bolt
        "taxi.android.client", // FreeNow
        "com.booking",
        "com.airbnb.android",
        "com.ryanair.cheapflights",
        "com.wizzair.WizzAirApp",
        "com.lot.mobile",
        "net.skyscanner.android.main",
        "com.tripadvisor.tripadvisor",
        "de.flixbus.app",
        "com.skycash.beta",
        "pl.mobilet.app",
        "pl.mpay.app",
        "pl.orlen.vitay",
        "com.shell.sitibv.motorist",
        "pl.anwim.moya",
        "com.bp.bpme",
        "pl.autopay",
        "pl.gov.mf.etoll",
        "com.limebike",
        "com.tier.app",
        "com.ridedott.rider",
        "pl.nextbike",
        "com.flightradar24free",
        "com.trivago",
        "com.expedia",
    )

    private val TRAVEL_MAPS_TOKENS = listOf(
        "yanosik", "jakdojade", "koleo", "booking", "airbnb", "ryanair", "wizzair",
        "flixbus", "skycash", "navigation", "parking", "bilet", "transit",
    )

    private val SMART_HOME_PREFIXES = listOf(
        "com.xiaomi.smarthome",
        "com.tuya.smart",
        "com.tuya.smartlife",
        "com.google.android.apps.chromecast.app", // Google Home
        "com.samsung.android.oneconnect", // SmartThings
        "com.philips.lighting.hue2",
        "com.tplink.iot", // Tapo
        "com.tplink.tether",
        "com.tplink.tpm5", // Deco
        "com.lumiunited.aqarahome",
        "com.coolkit", // eWeLink
        "io.homeassistant.companion.android",
        "com.roborock.smart",
        "com.dreame.smartlife",
        "com.yeelight.cherry",
        "cloud.shelly.smartcontrol",
        "com.garmin.android.apps.connectmobile",
        "com.huami.watch.hmwatchmanager", // Zepp
        "com.xiaomi.wearable", // Mi Fitness
        "com.fitbit.FitbitMobile",
        "com.huawei.health",
        "com.samsung.android.app.watchmanager", // Galaxy Wearable
        "com.suunto.movescountandroid",
        "fi.polar.polarflow",
        "com.ringapp",
        "com.immediasemi.android.blink",
        "com.mcu.reolink",
        "com.ezviz",
        "com.connect.enduser", // Hik-Connect
        "com.sonos.acr2",
        "com.lg.thinq",
        "com.bshg.homeconnect",
        "pl.supla.",
        "com.ikea.kompis",
    )

    private val SMART_HOME_TOKENS = listOf(
        "smarthome", "smartlife", "smartthings", "tuya", "roborock", "dreame",
        "garmin", "wearable", "zigbee", "homeassistant", "supla", "tapo", "aqara",
    )

    private val HEALTH_SPORT_PREFIXES = listOf(
        "com.strava",
        "de.komoot.android",
        "com.alltrails.alltrails",
        "com.nike.plusgps",
        "com.runtastic.android",
        "com.fitatu.tracker",
        "com.yazio.android",
        "com.myfitnesspal.android",
        "com.sec.android.app.shealth", // Samsung Health
        "com.google.android.apps.fitness",
        "pl.luxmed.",
        "pl.medicover.",
        "com.znanylekarz",
        "pl.pzu.zdrowie",
        "pl.enel.enelmed",
        "pl.diag.",
        "org.iggymedia.periodtracker", // Flo
        "com.clue.android",
        "com.getsomeheadspace.android",
        "com.calm.android",
        "com.urbandroid.sleep",
        "com.endomondo",
        "com.mapmyrun",
        "pl.benefit.multisport",
    )

    private val HEALTH_SPORT_TOKENS = listOf(
        "fitness", "workout", "strava", "komoot", "fitatu", "luxmed", "medicover",
        "znanylekarz", "zdrowie", "health", "multisport", "kalorie", "bieganie",
    )

    private val WORK_CLOUD_PREFIXES = listOf(
        "com.google.android.apps.docs",
        "com.google.android.keep",
        "com.google.android.calendar",
        "com.google.android.apps.meetings",
        "com.microsoft.skydrive", // OneDrive
        "com.microsoft.office.",
        "com.dropbox.android",
        "mega.privacy.android.app",
        "com.nextcloud.client",
        "me.proton.android.drive",
        "notion.id",
        "md.obsidian",
        "com.evernote",
        "com.todoist",
        "com.ticktick.task",
        "com.trello",
        "com.asana.app",
        "com.atlassian.android.jira",
        "us.zoom.videomeetings",
        "com.adobe.reader",
        "com.intsig.camscanner",
        "com.x8bit.bitwarden",
        "com.kunzisoft.keepass",
        "com.onepassword.android",
        "proton.android.pass",
        "com.authy.authy",
        "com.google.android.apps.authenticator2",
        "com.azure.authenticator",
        "com.openai.chatgpt",
        "com.anthropic.claude",
        "ai.perplexity.app.android",
        "com.google.android.apps.bard", // Gemini
        "com.microsoft.copilot",
        "com.github.android",
        "com.termux",
        "com.duolingo",
        "pl.librus.",
        "pl.vulcan.",
        "com.google.android.apps.classroom",
    )

    private val WORK_CLOUD_TOKENS = listOf(
        "authenticator", "bitwarden", "keepass", "nextcloud", "onedrive", "dropbox",
        "notion", "obsidian", "chatgpt", "claude", "perplexity", "librus", "vulcan",
        "scanner", "office", "calendar", "notes", "notatki",
    )

    private val PHOTO_TOOLS_PREFIXES = listOf(
        "com.google.android.apps.photos",
        "com.niksoftware.snapseed",
        "com.adobe.lrmobile",
        "com.adobe.psmobile",
        "com.canva.editor",
        "com.lemon.lvoverseas", // CapCut
        "com.camerasideas.instashot", // InShot
        "com.vsco.cam",
        "com.shazam.android",
        "com.google.android.apps.translate",
        "com.deepl.mobiletranslator",
        "com.google.android.apps.nbu.files",
        "pl.solidexplorer2",
        "com.ghisler.android.TotalCommander",
        "com.cxinventor.file.explorer",
        "com.mixplorer",
        "org.zwanoo.android.speedtest",
        "com.ubnt.usurvey", // WiFiman
        "com.overlook.android.fing",
        "com.accuweather.android",
        "com.windyty.android",
        "no.nrk.yr",
        "pl.interia.pogoda",
        "pl.icm.meteo",
        "com.sec.android.gallery3d",
    )

    private val PHOTO_TOOLS_TOKENS = listOf(
        "weather", "pogoda", "meteo", "speedtest", "translate", "tlumacz", "tłumacz",
        "lightroom", "snapseed", "canva", "capcut", "gallery", "galeria", "camera", "aparat",
    )

    private val SOCIAL_PREFIXES = listOf(
        "com.zhiliaoapp.musically", // TikTok
        "com.ss.android.ugc.trill", // TikTok Asia
        "com.ss.android.ugc.aweme",
        "com.instagram.android",
        "com.instagram.barcelona", // Threads
        "com.facebook.katana",
        "com.facebook.lite",
        "com.twitter.android",
        "com.reddit.frontpage",
        "com.snapchat.android",
        "com.linkedin.android",
        "com.pinterest",
        "pl.wykop",
        "com.tumblr",
        "xyz.blueskyweb.app",
        "org.joinmastodon.android",
        "com.bereal.ft",
        "com.tinder",
        "com.badoo.mobile",
        "com.bumble.app",
        "com.vkontakte.android",
        "com.quora.android",
        "com.jb.gosms",
    )

    private val MEDIA_PREFIXES = listOf(
        "com.google.android.youtube",
        "com.google.android.apps.youtube.music",
        "com.netflix.mediaclient",
        "com.spotify.music",
        "com.aspiro.tidal",
        "com.apple.android.music",
        "com.soundcloud.android",
        "tv.twitch.android.app",
        "com.kick.mobile",
        "com.disney.disneyplus",
        "com.wbd.stream", // Max
        "com.hbo.hbonow",
        "com.amazon.avod.thirdpartyclient", // Prime Video
        "pl.canalplus",
        "pl.cyfrowypolsat.cpgo",
        "pl.tvn.player",
        "pl.tvp.tvp_vod",
        "com.skyshowtime",
        "com.audible.application",
        "pl.legimi",
        "pl.empik.empikgo",
        "grit.storytel.app",
        "com.deezer.android.app",
        "org.videolan.vlc",
        "com.mxtech.videoplayer",
        "com.plexapp.android",
        "org.xbmc.kodi",
        "com.google.android.apps.podcasts",
        "au.com.shiftyjelly.pocketcasts",
        "de.danoeh.antennapod",
        "com.tunein.player",
        "pl.open.fm",
        "pl.rmfon",
    )

    private val NEWS_PREFIXES = listOf(
        "pl.onet",
        "pl.wp.",
        "pl.interia",
        "pl.tvn24",
        "pl.polsatnews",
        "pl.agora.wyborcza",
        "pl.gazeta.",
        "pl.rp.",
        "pl.fakt",
        "pl.rmf24",
        "pl.radiozet",
        "pl.bankier",
        "pl.money",
        "pl.spidersweb",
        "com.google.android.apps.magazines",
        "flipboard.app",
        "bbc.mobile.news",
        "com.thomsonreuters.reuters",
        "com.nytimes.android",
        "com.guardian",
        "com.devhd.feedly",
    )

    private val GAME_PREFIXES = listOf(
        "com.supercell.",
        "com.king.",
        "com.rovio.",
        "com.mojang.",
        "com.roblox.",
        "com.ea.",
        "com.gameloft.",
        "com.activision.",
        "com.tencent.ig",
        "com.pubg.",
        "com.epicgames.",
        "com.nianticlabs.",
        "com.mihoyo.",
        "com.hoyoverse.",
        "com.zynga.",
        "com.playrix.",
        "com.miniclip.",
        "com.outfit7.",
        "com.kiloo.",
        "com.sybogames.",
        "com.innersloth.",
        "com.bandainamco.",
        "com.square_enix.",
        "com.riotgames.",
        "com.blizzard.",
        "com.chess",
        "com.voodoo.",
        "com.habby.",
        "com.plarium.",
        "com.moonactive.",
        "com.dreamgames.",
        "com.scopely.",
        "com.valvesoftware.android.steam",
        "com.microsoft.xboxone.smartglass",
        "com.scee.psxandroid",
    )

    private val GAME_TOKENS = listOf(
        "game", "games", "puzzle", "solitaire", "sudoku", "chess", "casino", "slots",
        "poker", "mahjong", "minecraft", "roblox", "brawl", "clash", "candycrush",
    )

    /**
     * Klasyfikuje aplikację do jednej z 16 grup tematycznych (100% offline).
     * Kolejność ma znaczenie: Banki i Komunikatory mają pierwszeństwo, a potem precyzyjne prefiksy przed tokenami i kategorią Androida.
     */
    fun classify(
        packageName: String,
        label: String = "",
        androidCategory: Int = ANDROID_CATEGORY_UNDEFINED,
    ): AppGroup {
        val pkg = packageName.trim().lowercase()
        val lbl = label.trim().lowercase()
        if (pkg.isEmpty() || pkg == "?" || pkg.startsWith("uid:")) return AppGroup.OTHER

        // 1. Precyzyjne dopasowanie po znanych prefiksach pakietu (ma zawsze pierwszeństwo przed heurystyką słów)
        if (BankingApps.isBankingOrEid(pkg)) return AppGroup.BANKING
        if (matchesPrefix(pkg, MESSAGING_PREFIXES)) return AppGroup.MESSAGING
        if (matchesPrefix(pkg, BROWSERS_EMAIL_PREFIXES)) return AppGroup.BROWSERS_EMAIL
        if (matchesPrefix(pkg, DELIVERY_FOOD_PREFIXES)) return AppGroup.DELIVERY_FOOD
        if (matchesPrefix(pkg, SHOPPING_PREFIXES)) return AppGroup.SHOPPING
        if (matchesPrefix(pkg, SOCIAL_PREFIXES)) return AppGroup.SOCIAL
        if (matchesPrefix(pkg, MEDIA_PREFIXES)) return AppGroup.MEDIA
        if (matchesPrefix(pkg, NEWS_PREFIXES)) return AppGroup.NEWS
        if (matchesPrefix(pkg, FINANCE_CRYPTO_PREFIXES)) return AppGroup.FINANCE_CRYPTO
        if (matchesPrefix(pkg, TRAVEL_MAPS_PREFIXES)) return AppGroup.TRAVEL_MAPS
        if (matchesPrefix(pkg, SMART_HOME_PREFIXES)) return AppGroup.SMART_HOME
        if (matchesPrefix(pkg, HEALTH_SPORT_PREFIXES)) return AppGroup.HEALTH_SPORT
        if (matchesPrefix(pkg, WORK_CLOUD_PREFIXES)) return AppGroup.WORK_CLOUD
        if (matchesPrefix(pkg, PHOTO_TOOLS_PREFIXES)) return AppGroup.PHOTO_TOOLS
        if (GAME_PREFIXES.any { pkg.startsWith(it) }) return AppGroup.GAMES

        // 2. Heurystyka po słowach kluczowych w pakiecie i nazwie aplikacji
        if (matchesAnyToken(pkg, lbl, DELIVERY_FOOD_TOKENS)) return AppGroup.DELIVERY_FOOD
        if (matchesAnyToken(pkg, lbl, SHOPPING_TOKENS)) return AppGroup.SHOPPING
        if (matchesAnyToken(pkg, lbl, FINANCE_CRYPTO_TOKENS)) return AppGroup.FINANCE_CRYPTO
        if (matchesAnyToken(pkg, lbl, TRAVEL_MAPS_TOKENS)) return AppGroup.TRAVEL_MAPS
        if (matchesAnyToken(pkg, lbl, SMART_HOME_TOKENS)) return AppGroup.SMART_HOME
        if (matchesAnyToken(pkg, lbl, HEALTH_SPORT_TOKENS)) return AppGroup.HEALTH_SPORT
        if (matchesAnyToken(pkg, lbl, WORK_CLOUD_TOKENS)) return AppGroup.WORK_CLOUD
        if (matchesAnyToken(pkg, lbl, PHOTO_TOOLS_TOKENS)) return AppGroup.PHOTO_TOOLS
        if (androidCategory == ANDROID_CATEGORY_GAME || GAME_TOKENS.any { matchesToken(pkg, it) }) return AppGroup.GAMES
        if (matchesAnyToken(pkg, lbl, BROWSERS_EMAIL_TOKENS)) return AppGroup.BROWSERS_EMAIL

        return when (androidCategory) {
            ANDROID_CATEGORY_SOCIAL -> AppGroup.SOCIAL
            ANDROID_CATEGORY_AUDIO, ANDROID_CATEGORY_VIDEO -> AppGroup.MEDIA
            ANDROID_CATEGORY_IMAGE -> AppGroup.PHOTO_TOOLS
            ANDROID_CATEGORY_NEWS -> AppGroup.NEWS
            ANDROID_CATEGORY_MAPS -> AppGroup.TRAVEL_MAPS
            ANDROID_CATEGORY_PRODUCTIVITY -> AppGroup.WORK_CLOUD
            else -> AppGroup.OTHER
        }
    }

    private fun matchesPrefix(pkg: String, prefixes: List<String>): Boolean =
        prefixes.any { pkg == it || pkg.startsWith("$it.") || (it.endsWith(".") && pkg.startsWith(it)) }

    private fun matchesAnyToken(pkg: String, lbl: String, tokens: List<String>): Boolean =
        tokens.any { matchesToken(pkg, it) || matchesToken(lbl, it) }

    private fun matchesToken(text: String, token: String): Boolean {
        if (text.isEmpty()) return false
        return text.split('.', '_', '-', ' ').any { it == token || (token.length >= 6 && it.contains(token)) }
    }
}
