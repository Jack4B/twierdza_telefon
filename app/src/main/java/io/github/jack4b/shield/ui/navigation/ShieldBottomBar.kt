package io.github.jack4b.shield.ui.navigation

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jack4b.shield.ui.components.Backdrop
import io.github.jack4b.shield.ui.components.BackdropGlass

private val BarHeight = 66.dp
private val BarMargin = 12.dp

/** Miejsce, które listy zakładek zostawiają na dole, żeby ostatni kafelek nie chował się pod paskiem. */
@Composable
fun floatingBarSpace(): Dp = BarHeight + BarMargin * 2 + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/** Dolny pasek (5.0): pływająca tafla szkła, pod którą przesuwa się treść; wybrana zakładka to przesuwana pigułka. */
@Composable
fun ShieldBottomBar(
    isSelected: (TopLevelDestination) -> Boolean,
    onSelect: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    val items = TopLevelDestination.entries
    val selectedIndex = items.indexOfFirst(isSelected)
    BackdropGlass(
        backdrop = backdrop,
        shape = shape,
        modifier = modifier.navigationBarsPadding().padding(BarMargin).fillMaxWidth().height(BarHeight),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(5.dp)) {
            val cell = maxWidth / items.size
            if (selectedIndex >= 0) {
                val x by animateDpAsState(cell * selectedIndex, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow), label = "zakładka")
                Box(
                    Modifier.offset { androidx.compose.ui.unit.IntOffset(x.roundToPx(), 0) }.width(cell).height(maxHeight)
                        .background(scheme.primary.copy(alpha = 0.20f), RoundedCornerShape(23.dp)),
                )
            }
            Row(Modifier.fillMaxSize().selectableGroup()) {
                items.forEachIndexed { i, top ->
                    val selected = i == selectedIndex
                    CompositionLocalProvider(LocalContentColor provides if (selected) scheme.onSurface else scheme.onSurfaceVariant) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                            modifier = Modifier
                                .weight(1f)
                                .height(this@BoxWithConstraints.maxHeight)
                                .clip(RoundedCornerShape(23.dp))
                                .selectable(
                                    selected = selected,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(),
                                    role = Role.Tab,
                                    onClick = { onSelect(top) },
                                )
                                .padding(horizontal = 2.dp),
                        ) {
                            Icon(if (selected) top.selectedIcon else top.icon, contentDescription = null, modifier = Modifier.size(22.dp))
                            ProvideTextStyle(
                                MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 11.5.sp, lineHeight = 14.sp, letterSpacing = 0.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                            ) { NavLabel(stringResource(top.label)) }
                        }
                    }
                }
            }
        }
    }
}
