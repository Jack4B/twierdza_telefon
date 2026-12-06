package io.github.jack4b.shield.engine.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class AppCategoryClassifierTest {

    @Test
    fun `klasyfikuje popularne aplikacje zakupowe PL i swiatowe`() {
        assertEquals(AppGroup.SHOPPING, AppCategoryClassifier.classify("pl.allegro", "Allegro"))
        assertEquals(AppGroup.SHOPPING, AppCategoryClassifier.classify("com.alibaba.aliexpresshd", "AliExpress"))
        assertEquals(AppGroup.SHOPPING, AppCategoryClassifier.classify("com.einnovation.temu", "Temu"))
        assertEquals(AppGroup.SHOPPING, AppCategoryClassifier.classify("fr.vinted", "Vinted"))
        assertEquals(AppGroup.SHOPPING, AppCategoryClassifier.classify("pl.tablica", "OLX"))
        assertEquals(AppGroup.SHOPPING, AppCategoryClassifier.classify("pl.zabka.appclient", "Żappka"))
        assertEquals(AppGroup.SHOPPING, AppCategoryClassifier.classify("com.zzkko", "SHEIN"))
    }

    @Test
    fun `oddziela komunikatory od spolecznosciowych oraz banki od zakupow`() {
        assertEquals(AppGroup.MESSAGING, AppCategoryClassifier.classify("com.whatsapp", "WhatsApp"))
        assertEquals(AppGroup.MESSAGING, AppCategoryClassifier.classify("org.thoughtcrime.securesms", "Signal"))
        assertEquals(AppGroup.MESSAGING, AppCategoryClassifier.classify("com.facebook.orca", "Messenger"))
        assertEquals(AppGroup.SOCIAL, AppCategoryClassifier.classify("com.zhiliaoapp.musically", "TikTok"))
        assertEquals(AppGroup.SOCIAL, AppCategoryClassifier.classify("com.instagram.android", "Instagram"))
        assertEquals(AppGroup.BANKING, AppCategoryClassifier.classify("uk.co.tsb.newmobilebank", "TSB"))
        assertEquals(AppGroup.BANKING, AppCategoryClassifier.classify("pl.pkobp.iko", "IKO"))
    }

    @Test
    fun `rozpoznaje gry, media i wiadomosci po pakiecie i kategorii Androida`() {
        assertEquals(AppGroup.GAMES, AppCategoryClassifier.classify("com.supercell.brawlstars", "Brawl Stars"))
        assertEquals(AppGroup.GAMES, AppCategoryClassifier.classify("com.unknown.indie", "Indie", AppCategoryClassifier.ANDROID_CATEGORY_GAME))
        assertEquals(AppGroup.MEDIA, AppCategoryClassifier.classify("com.spotify.music", "Spotify"))
        assertEquals(AppGroup.MEDIA, AppCategoryClassifier.classify("com.custom.player", "Player", AppCategoryClassifier.ANDROID_CATEGORY_VIDEO))
        assertEquals(AppGroup.NEWS, AppCategoryClassifier.classify("pl.onet.m", "Onet"))
        assertEquals(AppGroup.OTHER, AppCategoryClassifier.classify("com.example.calculator", "Calculator"))
    }
}
