package io.github.jack4b.shield.engine.apps

/**
 * Kategorie tematyczne aplikacji do szybkiego filtrowania i hurtowego blokowania
 * (np. „Blokuj wszystkie aplikacje zakupowe przy zgaszonym ekranie”).
 * 100% offline — na podstawie nazwy pakietu, wyświetlanej nazwy i kategorii Androida (`ApplicationInfo.category`).
 */
enum class AppGroup {
    SHOPPING,
    SOCIAL,
    GAMES,
    MEDIA,
    NEWS,
    MESSAGING,
    BANKING,
    OTHER,
}

object AppCategoryClassifier {

    // Android ApplicationInfo.CATEGORY_* stałe (unikamy zależności od Android SDK w :core:engine).
    const val ANDROID_CATEGORY_UNDEFINED = -1
    const val ANDROID_CATEGORY_GAME = 0
    const val ANDROID_CATEGORY_AUDIO = 1
    const val ANDROID_CATEGORY_VIDEO = 2
    const val ANDROID_CATEGORY_SOCIAL = 4
    const val ANDROID_CATEGORY_NEWS = 5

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
        "com.decathlon",
        "com.ingka.ikea",
        "pl.castorama",
        "pl.leroymerlin",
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
        "pl.inpost",
        "pl.orlen.paczka",
        "com.dpd.",
        "com.dhl.",
        "pl.pyszne",
        "com.takeaway",
        "com.glovo",
        "com.wolt",
        "com.ubercab.eats",
        "ee.mtakso.client",
        "com.bolt.deliveryclient",
        "pl.carrefour",
        "pl.auchan",
        "pl.netto",
        "pl.stokrotka",
        "pl.hebe",
        "com.sephora",
        "com.notino",
        "com.booking",
        "com.airbnb",
        "com.aliexpress",
        "com.taobao",
        "com.jd.global",
        "com.mercadolibre",
        "com.tesco",
        "com.sainsburys",
        "com.asda",
        "com.argos",
        "com.asos",
        "uk.co.boots",
    )

    private val SHOPPING_TOKENS = listOf(
        "aliexpress", "allegro", "temu", "shein", "vinted", "olx", "zalando",
        "biedronka", "zabka", "żabka", "lidl", "rossmann", "empik", "ceneo",
        "eobuwie", "modivo", "mediaexpert", "decathlon", "castorama", "leroymerlin",
        "kaufland", "pepco", "carrefour", "auchan", "hebe", "notino", "sephora",
        "sinsay", "reserved", "amazon", "ebay", "shopee", "shopping", "shop",
        "pyszne", "glovo", "wolt", "ubereats",
    )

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
        "com.disney.disneyplus",
        "com.wbd.stream", // Max
        "com.hbo.hbonow",
        "com.amazon.avod.thirdpartyclient", // Prime Video
        "pl.canalplus",
        "pl.cyfrowypolsat.cpgo",
        "pl.tvn.player",
        "pl.tvp.tvp_vod",
        "com.skyshowtime",
        "com.shazam.android",
        "com.audible.application",
        "pl.legimi",
        "pl.empik.empikgo",
        "grit.storytel.app",
        "com.deezer.android.app",
        "org.videolan.vlc",
        "com.mxtech.videoplayer",
        "com.plexapp.android",
    )

    private val NEWS_PREFIXES = listOf(
        "pl.onet",
        "pl.wp.",
        "pl.interia",
        "pl.tvn24",
        "pl.polsatnews",
        "pl.agora.wyborcza",
        "pl.rp.",
        "pl.fakt",
        "pl.rmf24",
        "pl.radiozet",
        "com.google.android.apps.magazines",
        "flipboard.app",
        "bbc.mobile.news",
        "com.thomsonreuters.reuters",
        "com.nytimes.android",
        "com.guardian",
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
    )

    private val GAME_TOKENS = listOf(
        "game", "games", "puzzle", "solitaire", "sudoku", "chess", "casino", "slots",
        "poker", "mahjong", "minecraft", "roblox", "brawl", "clash", "candycrush",
    )

    /**
     * Klasyfikuje aplikację do jednej z grup tematycznych (100% offline).
     * Kolejność ma znaczenie: Banki i Komunikatory mają pierwszeństwo, żeby nie pomylić ich np. ze sklepem lub social.
     */
    fun classify(
        packageName: String,
        label: String = "",
        androidCategory: Int = ANDROID_CATEGORY_UNDEFINED,
    ): AppGroup {
        val pkg = packageName.trim().lowercase()
        val lbl = label.trim().lowercase()
        if (pkg.isEmpty() || pkg == "?" || pkg.startsWith("uid:")) return AppGroup.OTHER

        if (BankingApps.isBankingOrEid(pkg)) return AppGroup.BANKING
        if (MESSAGING_PREFIXES.any { pkg == it || pkg.startsWith("$it.") || pkg.startsWith(it) && it.endsWith(".") }) {
            return AppGroup.MESSAGING
        }
        if (SHOPPING_PREFIXES.any { pkg == it || pkg.startsWith("$it.") || pkg.startsWith(it) && it.endsWith(".") } ||
            SHOPPING_TOKENS.any { matchesToken(pkg, it) || matchesToken(lbl, it) }
        ) {
            return AppGroup.SHOPPING
        }
        if (SOCIAL_PREFIXES.any { pkg == it || pkg.startsWith("$it.") || pkg.startsWith(it) && it.endsWith(".") }) {
            return AppGroup.SOCIAL
        }
        if (MEDIA_PREFIXES.any { pkg == it || pkg.startsWith("$it.") || pkg.startsWith(it) && it.endsWith(".") }) {
            return AppGroup.MEDIA
        }
        if (NEWS_PREFIXES.any { pkg == it || pkg.startsWith("$it.") || pkg.startsWith(it) && it.endsWith(".") }) {
            return AppGroup.NEWS
        }
        if (androidCategory == ANDROID_CATEGORY_GAME ||
            GAME_PREFIXES.any { pkg.startsWith(it) } ||
            GAME_TOKENS.any { matchesToken(pkg, it) }
        ) {
            return AppGroup.GAMES
        }
        return when (androidCategory) {
            ANDROID_CATEGORY_SOCIAL -> AppGroup.SOCIAL
            ANDROID_CATEGORY_AUDIO, ANDROID_CATEGORY_VIDEO -> AppGroup.MEDIA
            ANDROID_CATEGORY_NEWS -> AppGroup.NEWS
            else -> AppGroup.OTHER
        }
    }

    private fun matchesToken(text: String, token: String): Boolean {
        if (text.isEmpty()) return false
        return text.split('.', '_', '-', ' ').any { it == token || (token.length >= 6 && it.contains(token)) }
    }
}
