package io.github.jack4b.shield.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import io.github.jack4b.shield.ui.theme.Spacing

/*
 * Polskie słowa są długie, a telefony mają powiększony rozmiar wyświetlania i czcionki.
 * Zasada: zamiast łamać słowo albo ucinać etykietę, element przechodzi do następnej linii.
 * Pilnuje tego test `TextAudit` (zrzuty w 411 dp, 360 dp i 360 dp + czcionka 130%).
 */

/** Czy w [available] mieści się układ, który przy czcionce 100% potrzebuje [needed] (skaluje się z czcionką). */
@Composable
fun fits(available: Dp, needed: Dp): Boolean = available >= needed * LocalDensity.current.fontScale

/** Linia „opis · czas” + akcja; gdy obu nie da się zmieścić, akcja przechodzi pod spód (bez łamania słów). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MetaRow(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    FlowRow(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = Spacing.s),
        )
        trailing?.invoke()
    }
}

/** Domena do wyświetlenia: jeśli się nie mieści, łamie się tylko po „.” lub „-” (niewidoczne miejsca podziału). */
fun breakableHost(host: String): String = host.replace(".", ".​").replace("-", "-​")

/** Krótka nazwa dnia tygodnia w języku telefonu („pon.”/„Mon”), bez kropki na końcu. */
fun dayShort(day: java.time.DayOfWeek, locale: java.util.Locale = java.util.Locale.getDefault()): String =
    day.getDisplayName(java.time.format.TextStyle.SHORT, locale).trimEnd('.')

/** Zasoby bieżącego kontekstu — dla funkcji tekstowych wspólnych z powiadomieniami (CallTexts, MessageTexts). */
@androidx.compose.runtime.Composable
@androidx.compose.runtime.ReadOnlyComposable
fun res(): android.content.res.Resources = androidx.compose.ui.platform.LocalContext.current.resources
