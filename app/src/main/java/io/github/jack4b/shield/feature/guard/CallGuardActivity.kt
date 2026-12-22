package io.github.jack4b.shield.feature.guard

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.family.Family
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.engine.call.GuardTarget
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.feature.calls.CallActionReceiver
import io.github.jack4b.shield.feature.family.callFamily
import io.github.jack4b.shield.feature.home.LiveAurora
import io.github.jack4b.shield.feature.home.LiveShield
import io.github.jack4b.shield.feature.home.ShieldMark
import io.github.jack4b.shield.feature.home.rememberLiveClock
import io.github.jack4b.shield.feature.home.rememberMotionAllowed
import io.github.jack4b.shield.ui.components.GlassCard
import io.github.jack4b.shield.ui.components.glass
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

/** Pełnoekranowe ostrzeżenie strażnika rozmowy; po rozłączeniu pokazuje, co zrobić dalej. */
class CallGuardActivity : ComponentActivity() {

    private var ended by mutableStateOf(false)
    private var demo = false

    private val askHangUp = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) hangUp() else explainHangUp()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        demo = intent.getBooleanExtra(EXTRA_DEMO, false)
        ended = savedInstanceState?.getBoolean(STATE_ENDED) == true
        NotificationManagerCompat.from(this).cancel(CallGuard.NOTIFICATION_ID)
        val number = intent.getStringExtra(EXTRA_NUMBER)
        val app = intent.getStringExtra(EXTRA_APP).orEmpty()
        val target = GuardTarget.entries.getOrElse(intent.getIntExtra(EXTRA_TARGET, 0)) { GuardTarget.BANK }
        val flow = appContainer.settingsRepository.settings
        setContent {
            val s by flow.collectAsStateWithLifecycle(initialValue = AppSettings())
            val family by appContainer.familyStore.family.collectAsStateWithLifecycle(initialValue = Family())
            ShieldTheme(s.themeMode, s.themePalette, s.dynamicColor, s.customAccentColor, s.amoledBlack) {
                CallGuardContent(
                    number = number,
                    app = app,
                    target = target,
                    ended = ended,
                    demo = demo,
                    onHangUp = {
                        when {
                            demo -> ended = true
                            GuardAccess.hangUp(this) -> hangUp()
                            else -> askHangUp.launch(Manifest.permission.ANSWER_PHONE_CALLS)
                        }
                    },
                    family = family,
                    onCallFamily = {
                        callFamily(this, family)
                        finish()
                    },
                    onContinue = ::finish,
                    onHelplines = { openMain(MainActivity.EXTRA_OPEN_PANIC) },
                    onGuide = { openMain(MainActivity.EXTRA_OPEN_GUIDE) },
                    onBlock = {
                        if (number != null && !demo) {
                            sendBroadcast(
                                Intent(this, CallActionReceiver::class.java)
                                    .setAction(CallActionReceiver.ACTION_BLOCK)
                                    .putExtra(CallActionReceiver.EXTRA_NUMBER, number),
                            )
                        }
                        finish()
                    },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_ENDED, ended)
    }

    private fun hangUp() {
        if (GuardAccess.endCall(this)) ended = true else explainHangUp()
    }

    private fun explainHangUp() = Toast.makeText(this, getString(R.string.cg_hang_manual), Toast.LENGTH_LONG).show()

    private fun openMain(extra: String) {
        startActivity(Intent(this, MainActivity::class.java).putExtra(extra, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    companion object {
        private const val EXTRA_NUMBER = "number"
        private const val EXTRA_APP = "app"
        private const val EXTRA_TARGET = "target"
        private const val EXTRA_DEMO = "demo"
        private const val STATE_ENDED = "ended"

        fun intent(context: Context, number: String?, app: String, target: GuardTarget, demo: Boolean = false): Intent =
            Intent(context, CallGuardActivity::class.java)
                .putExtra(EXTRA_NUMBER, number)
                .putExtra(EXTRA_APP, app)
                .putExtra(EXTRA_TARGET, target.ordinal)
                .putExtra(EXTRA_DEMO, demo)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}

@Composable
internal fun CallGuardContent(
    number: String?,
    app: String,
    target: GuardTarget,
    ended: Boolean,
    demo: Boolean,
    onHangUp: () -> Unit,
    onContinue: () -> Unit,
    onHelplines: () -> Unit,
    onGuide: () -> Unit,
    onBlock: () -> Unit,
    animate: Boolean = true,
    family: Family = Family(),
    onCallFamily: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val s = ShieldTheme.status
    val clock = rememberLiveClock(rememberMotionAllowed(animate))
    val a = if (ended) s.safe.content else s.danger.content
    val b = if (ended) scheme.primary else s.suspicious.content
    Surface(color = scheme.surface, contentColor = scheme.onSurface, modifier = Modifier.fillMaxSize()) {
        Box {
            LiveAurora(a, b, clock, scroll = { 0f })
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = Spacing.screen, vertical = Spacing.l),
            ) {
                if (demo) {
                    Text(
                        stringResource(R.string.cg_demo_badge),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.glass(RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
                LiveShield(
                    mark = if (ended) ShieldMark.CHECK else ShieldMark.ALERT,
                    coverage = 1f, start = a, end = b, hit = s.danger.content, clock = clock, moving = false, live = { emptyList() },
                    actionLabel = null, onClick = {}, height = 216.dp,
                )
                Text(
                    stringResource(
                        when {
                            ended -> R.string.cg_done_title
                            target == GuardTarget.REMOTE -> R.string.cg_remote_title
                            else -> R.string.cg_bank_title
                        },
                    ),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                val who = number?.let { PhoneNumbers.format(it) } ?: stringResource(R.string.cg_hidden)
                Text(
                    when {
                        ended -> stringResource(R.string.cg_done_text)
                        target == GuardTarget.REMOTE -> stringResource(R.string.cg_remote_text, who, app)
                        else -> stringResource(R.string.cg_bank_text, who, app)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (!ended) {
                    GlassCard(RoundedCornerShape(24.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.cg_never), style = MaterialTheme.typography.titleSmall)
                            listOf(R.string.cg_never_1, R.string.cg_never_2, R.string.cg_never_3).forEach { id ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Rounded.Close, null, tint = s.danger.content, modifier = Modifier.size(20.dp))
                                    Text(stringResource(id), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                    BigButton(stringResource(R.string.cg_hang), Icons.Rounded.CallEnd, danger = true, onHangUp)
                    TextButton(onClick = onContinue, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.cg_continue), color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                } else {
                    BigButton(stringResource(R.string.sg_a_helplines), Icons.Rounded.Call, danger = false, onHelplines)
                    if (family.hasPerson) GlassButton(stringResource(R.string.fam_call, family.label), onCallFamily)
                    if (number != null) GlassButton(stringResource(R.string.cg_block), onBlock)
                    GlassButton(stringResource(R.string.cg_guide), onGuide)
                    TextButton(onClick = onContinue, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.action_close)) }
                }
            }
        }
    }
}

@Composable
private fun BigButton(text: String, icon: ImageVector, danger: Boolean, onClick: () -> Unit) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (danger) s.danger.content else scheme.primary,
            contentColor = if (danger) scheme.surface else scheme.onPrimary,
        ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
    ) {
        Icon(icon, null, Modifier.size(24.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun GlassButton(text: String, onClick: () -> Unit) {
    GlassCard(RoundedCornerShape(26.dp), onClick = onClick) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
        )
    }
}
