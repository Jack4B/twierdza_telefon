package io.github.jack4b.shield.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R

/** 324 512 → „325 tys.”, 1 250 000 → „1,3 mln”. */
@Composable
internal fun compact(n: Int): String = when {
    n >= 1_000_000 -> stringResource(R.string.num_millions, "%.1f".format(n / 1_000_000.0))
    n >= 10_000 -> stringResource(R.string.num_thousands, (n + 500) / 1000)
    else -> "%,d".format(n).replace(',', ' ')
}
