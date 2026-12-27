package io.github.jack4b.shield.feature.setup

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.shizuku.SelfSetting
import io.github.jack4b.shield.data.shizuku.ShizukuStatus
import io.github.jack4b.shield.feature.links.UrlOpener
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.theme.Spacing

data class ShizukuCardActions(
    val onOpenShizuku: () -> Unit = {},
    val onAllow: () -> Unit = {},
    val onGuide: () -> Unit = {},
    val onApply: (List<SelfSetting>) -> Unit = {},
)

const val SHIZUKU_GUIDE = "https://shizuku.rikka.app/guide/setup/"

/** Wspólne dla ekranów z [ShizukuCard]: otwarcie Shizuku, zgoda i instrukcja; samo ustawianie robi ekran. */
fun shizukuActions(context: Context, onApply: (List<SelfSetting>) -> Unit): ShizukuCardActions {
    val shizuku = context.appContainer.shizukuManager
    return ShizukuCardActions(
        onOpenShizuku = { shizuku.openShizukuApp() },
        onAllow = { shizuku.requestPermission() },
        onGuide = { UrlOpener.open(context, SHIZUKU_GUIDE) },
        onApply = onApply,
    )
}

/**
 * „Ustaw za mnie”: Shizuku robi jednym dotknięciem to, co inaczej trzeba klikać po ustawieniach. Przed wykonaniem okno
 * pokazuje dokładną listę zmian. Bez Shizuku karta mówi, co to jest i że nie jest potrzebne do ochrony.
 */
@Composable
fun ShizukuCard(status: ShizukuStatus, todo: List<SelfSetting>, maker: PhoneMaker, busy: Boolean, actions: ShizukuCardActions, showGuide: Boolean = false) {
    var confirm by remember { mutableStateOf(false) }
    var guide by remember { mutableStateOf(showGuide) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val button = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            Text(stringResource(R.string.ka_shz_title), style = MaterialTheme.typography.titleMedium)
            when {
                busy -> {
                    Text(stringResource(R.string.ka_shz_busy), style = MaterialTheme.typography.bodyMedium, color = muted)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                status is ShizukuStatus.Ready && todo.isEmpty() ->
                    Text(stringResource(R.string.ka_shz_nothing), style = MaterialTheme.typography.bodyMedium, color = muted)
                status is ShizukuStatus.Ready -> {
                    Text(stringResource(R.string.ka_shz_ready), style = MaterialTheme.typography.bodyMedium, color = muted)
                    FilledTonalButton(onClick = { confirm = true }, modifier = button) { Text(stringResource(R.string.ka_shz_do)) }
                }
                status == ShizukuStatus.NeedsPermission -> {
                    Text(stringResource(R.string.ka_shz_perm), style = MaterialTheme.typography.bodyMedium, color = muted)
                    FilledTonalButton(onClick = actions.onAllow, modifier = button) { Text(stringResource(R.string.ka_shz_allow)) }
                }
                else -> {
                    Text(stringResource(R.string.ka_shz_what), style = MaterialTheme.typography.bodyMedium, color = muted)
                    if (guide) ShizukuSteps(maker)
                    if (status == ShizukuStatus.NotRunning) {
                        FilledTonalButton(onClick = actions.onOpenShizuku, modifier = button) { Text(stringResource(R.string.ka_shz_open)) }
                    }
                    if (guide) TextButton(onClick = actions.onGuide, modifier = button) { Text(stringResource(R.string.ka_shz_web)) }
                    else TextButton(onClick = { guide = true }, modifier = button) { Text(stringResource(R.string.ka_shz_how)) }
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.ka_shz_confirm)) },
            text = { ShizukuPlan(todo) },
            confirmButton = { TextButton(onClick = { confirm = false; actions.onApply(todo) }) { Text(stringResource(R.string.ka_shz_yes)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
internal fun ShizukuPlan(todo: List<SelfSetting>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        todo.forEach { Text("• " + stringResource(it.label), style = MaterialTheme.typography.bodyMedium) }
        Text(stringResource(R.string.ka_shz_repeat), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = Spacing.s))
    }
}

@Composable
private fun ShizukuSteps(maker: PhoneMaker) {
    val steps = buildList {
        add(R.string.ka_s1)
        add(R.string.ka_s2)
        if (maker == PhoneMaker.XIAOMI) add(R.string.ka_s_xiaomi)
        add(R.string.ka_s3)
        add(R.string.ka_s4)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEachIndexed { i, s -> Text("${i + 1}. " + stringResource(s), style = MaterialTheme.typography.bodyMedium) }
    }
}
