package io.github.jack4b.shield.feature.links

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import io.github.jack4b.shield.engine.link.FindingCode
import io.github.jack4b.shield.engine.link.LinkFinding
import io.github.jack4b.shield.engine.link.LinkReport
import io.github.jack4b.shield.engine.link.Verdict

/** Ludzkie teksty dla znalezisk silnika (zasoby PL/EN). Krótko, konkretnie, bez żargonu. */
object LinkTexts {

    @Composable
    fun headline(verdict: Verdict): String = stringResource(
        when (verdict) {
            Verdict.SAFE -> R.string.lt_safe
            Verdict.SUSPICIOUS -> R.string.lt_suspicious
            Verdict.DANGEROUS -> R.string.lt_dangerous
            Verdict.UNKNOWN -> R.string.lt_unknown
        },
    )

    @Composable
    fun summary(report: LinkReport): String {
        val primary = report.primaryFinding
        return when {
            report.verdict == Verdict.SAFE && primary?.code == FindingCode.ALLOWLISTED -> stringResource(R.string.lt_sum_allowlisted)
            report.verdict == Verdict.SAFE -> stringResource(R.string.lt_sum_safe)
            primary != null -> title(primary)
            else -> stringResource(R.string.lt_sum_default)
        }
    }

    @Composable
    fun title(f: LinkFinding): String = stringResource(titleRes(f.code))

    @Composable
    fun description(f: LinkFinding): String = stringResource(descriptionRes(f.code), f.detail.orEmpty())

    @StringRes
    fun titleRes(code: FindingCode): Int = when (code) {
        FindingCode.BLOCKLISTED -> R.string.lf_blocklisted
        FindingCode.ALLOWLISTED -> R.string.lf_allowlisted
        FindingCode.DANGEROUS_SCHEME -> R.string.lf_dangerous_scheme
        FindingCode.MIXED_SCRIPT -> R.string.lf_mixed_script
        FindingCode.NON_LATIN_HOST -> R.string.lf_non_latin_host
        FindingCode.INTERNATIONAL_HOST -> R.string.lf_international_host
        FindingCode.IP_ADDRESS -> R.string.lf_ip_address
        FindingCode.USERINFO -> R.string.lf_userinfo
        FindingCode.BRAND_IMPERSONATION -> R.string.lf_brand_impersonation
        FindingCode.SUSPICIOUS_TLD -> R.string.lf_suspicious_tld
        FindingCode.URL_SHORTENER -> R.string.lf_url_shortener
        FindingCode.NOT_HTTPS -> R.string.lf_not_https
        FindingCode.NON_STANDARD_PORT -> R.string.lf_non_standard_port
        FindingCode.DEEP_SUBDOMAINS -> R.string.lf_deep_subdomains
        FindingCode.EXECUTABLE_DOWNLOAD -> R.string.lf_executable_download
        FindingCode.TRACKERS_REMOVED -> R.string.lf_trackers_removed
        FindingCode.REDIRECT_UNWRAPPED -> R.string.lf_redirect_unwrapped
    }

    @StringRes
    fun descriptionRes(code: FindingCode): Int = when (code) {
        FindingCode.BLOCKLISTED -> R.string.lf_blocklisted_text
        FindingCode.ALLOWLISTED -> R.string.lf_allowlisted_text
        FindingCode.DANGEROUS_SCHEME -> R.string.lf_dangerous_scheme_text
        FindingCode.MIXED_SCRIPT -> R.string.lf_mixed_script_text
        FindingCode.NON_LATIN_HOST -> R.string.lf_non_latin_host_text
        FindingCode.INTERNATIONAL_HOST -> R.string.lf_international_host_text
        FindingCode.IP_ADDRESS -> R.string.lf_ip_address_text
        FindingCode.USERINFO -> R.string.lf_userinfo_text
        FindingCode.BRAND_IMPERSONATION -> R.string.lf_brand_impersonation_text
        FindingCode.SUSPICIOUS_TLD -> R.string.lf_suspicious_tld_text
        FindingCode.URL_SHORTENER -> R.string.lf_url_shortener_text
        FindingCode.NOT_HTTPS -> R.string.lf_not_https_text
        FindingCode.NON_STANDARD_PORT -> R.string.lf_non_standard_port_text
        FindingCode.DEEP_SUBDOMAINS -> R.string.lf_deep_subdomains_text
        FindingCode.EXECUTABLE_DOWNLOAD -> R.string.lf_executable_download_text
        FindingCode.TRACKERS_REMOVED -> R.string.lf_trackers_removed_text
        FindingCode.REDIRECT_UNWRAPPED -> R.string.lf_redirect_unwrapped_text
    }
}
