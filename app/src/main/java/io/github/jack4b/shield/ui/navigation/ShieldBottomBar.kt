package io.github.jack4b.shield.ui.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.ui.theme.ShieldTheme

/** Dolny pasek (wygląd techniczny 0.32): kolor tła z linią u góry, wybrany cel w kolorze akcentu. */
@Composable
fun ShieldBottomBar(isSelected: (TopLevelDestination) -> Boolean, onSelect: (TopLevelDestination) -> Unit) {
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
            val scheme = MaterialTheme.colorScheme
            val colors = NavigationBarItemDefaults.colors(
                selectedIconColor = scheme.primary,
                selectedTextColor = scheme.primary,
                indicatorColor = scheme.primaryContainer,
                unselectedIconColor = ShieldTheme.muted,
                unselectedTextColor = ShieldTheme.muted,
            )
            TopLevelDestination.entries.forEach { top ->
                val selected = isSelected(top)
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelect(top) },
                    icon = { Icon(if (selected) top.selectedIcon else top.icon, contentDescription = null) },
                    label = { NavLabel(stringResource(top.label)) },
                    colors = colors,
                )
            }
        }
    }
}
