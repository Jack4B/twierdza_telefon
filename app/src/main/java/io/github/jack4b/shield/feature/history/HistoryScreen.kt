package io.github.jack4b.shield.feature.history

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.jack4b.shield.ui.components.EmptyState
import io.github.jack4b.shield.ui.components.TopLevelScaffold

/** Etap 5: lista z Room — zablokowane połączenia, SMS-y i linki, swipe = odblokuj / zgłoś. */
@Composable
fun HistoryScreen() {
    TopLevelScaffold(title = "Historia") { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            EmptyState(
                icon = Icons.Rounded.History,
                title = "Na razie pusto",
                message = "Tu pojawią się zablokowane połączenia, podejrzane SMS-y i sprawdzone linki. " +
                    "Każdy wpis odblokujesz lub zgłosisz jednym gestem. Historia nigdy nie opuszcza telefonu.",
            )
        }
    }
}
