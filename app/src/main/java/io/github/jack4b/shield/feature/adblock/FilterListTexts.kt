package io.github.jack4b.shield.feature.adblock

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.adblock.FilterList

/** Przetłumaczone nazwy i opisy wbudowanych list (własne listy mają tekst użytkownika). */
object FilterListTexts {
    private fun nameRes(id: String): Int? = when (id) {
        "majkiit_ads" -> R.string.fl_majkiit_ads
        "majkiit_scam" -> R.string.fl_majkiit_scam
        "majkiit_abp" -> R.string.fl_majkiit_abp
        "pl_cookies" -> R.string.fl_pl_cookies
        "majkiit_ublock" -> R.string.fl_majkiit_ublock
        "pl_anti_adblock" -> R.string.fl_pl_anti_adblock
        "pl_annoy" -> R.string.fl_pl_annoy
        "ublock_quick_fixes" -> R.string.fl_ublock_quick_fixes
        "ublock_filters" -> R.string.fl_ublock_filters
        "kad_przekrety" -> R.string.fl_kad_przekrety
        "hagezi_gambling" -> R.string.fl_hagezi_gambling
        "hagezi_nsfw" -> R.string.fl_hagezi_nsfw
        "hagezi_social" -> R.string.fl_hagezi_social
        "hagezi_native_oppo" -> R.string.fl_hagezi_native_oppo
        "hagezi_native_xiaomi" -> R.string.fl_hagezi_native_xiaomi
        "hagezi_native_samsung" -> R.string.fl_hagezi_native_samsung
        "hagezi_nrd" -> R.string.fl_hagezi_nrd
        else -> null
    }

    private fun descriptionRes(id: String): Int? = when (id) {
        "majkiit_ads" -> R.string.fl_majkiit_ads_text
        "majkiit_scam" -> R.string.fl_majkiit_scam_text
        "majkiit_abp" -> R.string.fl_majkiit_abp_text
        "pl_cookies" -> R.string.fl_pl_cookies_text
        "majkiit_ublock" -> R.string.fl_majkiit_ublock_text
        "pl_anti_adblock" -> R.string.fl_pl_anti_adblock_text
        "pl_annoy" -> R.string.fl_pl_annoy_text
        "ublock_quick_fixes" -> R.string.fl_ublock_quick_fixes_text
        "ublock_filters" -> R.string.fl_ublock_filters_text
        "kad_przekrety" -> R.string.fl_kad_przekrety_text
        "kadhosts" -> R.string.fl_kadhosts_text
        "hagezi_light" -> R.string.fl_hagezi_light_text
        "hagezi_multi" -> R.string.fl_hagezi_multi_text
        "hagezi_pro" -> R.string.fl_hagezi_pro_text
        "adguard_dns" -> R.string.fl_adguard_dns_text
        "adguard_mobile" -> R.string.fl_adguard_mobile_text
        "stevenblack" -> R.string.fl_stevenblack_text
        "onehosts_lite" -> R.string.fl_onehosts_lite_text
        "oisd_small" -> R.string.fl_oisd_small_text
        "oisd_big" -> R.string.fl_oisd_big_text
        "peter_lowe" -> R.string.fl_peter_lowe_text
        "easyprivacy" -> R.string.fl_easyprivacy_text
        "hagezi_native_oppo" -> R.string.fl_hagezi_native_oppo_text
        "hagezi_native_xiaomi" -> R.string.fl_hagezi_native_xiaomi_text
        "hagezi_native_samsung" -> R.string.fl_hagezi_native_samsung_text
        "hagezi_fake" -> R.string.fl_hagezi_fake_text
        "hagezi_nrd" -> R.string.fl_hagezi_nrd_text
        "hagezi_gambling" -> R.string.fl_hagezi_gambling_text
        "hagezi_nsfw" -> R.string.fl_hagezi_nsfw_text
        "hagezi_social" -> R.string.fl_hagezi_social_text
        "easylist" -> R.string.fl_easylist_text
        else -> null
    }

    @Composable
    fun name(list: FilterList): String = nameRes(list.id)?.let { stringResource(it) } ?: list.displayName

    @Composable
    fun description(list: FilterList): String = descriptionRes(list.id)?.let { stringResource(it) } ?: list.description
}
