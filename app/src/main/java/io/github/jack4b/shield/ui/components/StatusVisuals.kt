package io.github.jack4b.shield.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.StatusColor

/** Status = kolor + ikona + słowo (nigdy sam kolor). */
data class StatusVisual(val label: String, val icon: ImageVector, val color: StatusColor)

@Composable
fun Verdict.visual(): StatusVisual {
    val s = ShieldTheme.status
    return when (this) {
        Verdict.SAFE -> StatusVisual(androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.verdict_safe), Icons.Rounded.VerifiedUser, s.safe)
        Verdict.SUSPICIOUS -> StatusVisual(androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.verdict_suspicious), Icons.Rounded.GppMaybe, s.suspicious)
        Verdict.DANGEROUS -> StatusVisual(androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.verdict_dangerous), Icons.Rounded.GppBad, s.danger)
        Verdict.UNKNOWN -> StatusVisual(androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.verdict_unknown), Icons.AutoMirrored.Rounded.HelpOutline, s.unknown)
    }
}

@Composable
fun StatusBadge(visual: StatusVisual, modifier: Modifier = Modifier) {
    Surface(color = visual.color.container, contentColor = visual.color.content, shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp), modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Icon(visual.icon, contentDescription = null, modifier = Modifier.size(16.dp))
            // Nigdy nie łamiemy słowa statusu na litery (duża czcionka systemowa).
            Text(visual.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
        }
    }
}
