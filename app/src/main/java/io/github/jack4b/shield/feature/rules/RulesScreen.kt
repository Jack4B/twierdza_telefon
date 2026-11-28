package io.github.jack4b.shield.feature.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.jack4b.shield.ui.components.EmptyState
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.TopLevelScaffold
import io.github.jack4b.shield.ui.theme.Spacing

/** Etap 2 (numery, prefiksy) i 5 (domeny, słowa) — na razie zapowiedź typów reguł. */
@Composable
fun RulesScreen() {
    TopLevelScaffold(title = "Reguły") { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen),
        ) {
            EmptyState(
                icon = Icons.Rounded.FilterAlt,
                title = "Brak własnych reguł",
                message = "Reguły dodasz też prosto z Historii — przytrzymaj wpis i wybierz „Blokuj” lub „Ufaj”.",
            )
            SectionHeader("Typy reguł (wkrótce)")
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                listOf(
                    Triple(Icons.Rounded.Block, "Zablokowane numery", "Konkretne numery spamerów"),
                    Triple(Icons.Rounded.Dialpad, "Prefiksy", "Np. +44 70…, 0 800… — całe zakresy"),
                    Triple(Icons.Rounded.VerifiedUser, "Zaufane", "Numery i domeny, których nigdy nie blokujemy"),
                    Triple(Icons.Rounded.TextFields, "Słowa kluczowe", "Np. „dopłata”, „paczka wstrzymana”"),
                    Triple(Icons.Rounded.Language, "Domeny", "Własna lista blokowanych stron"),
                ).forEach { (icon, title, subtitle) ->
                    ListRow(title = title, subtitle = subtitle, leading = { IconBubble(icon, size = 40) }, trailing = null)
                }
            }
        }
    }
}
