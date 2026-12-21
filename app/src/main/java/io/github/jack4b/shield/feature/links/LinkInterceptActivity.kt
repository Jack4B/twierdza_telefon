package io.github.jack4b.shield.feature.links

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.links.LinkOrigin
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.ui.components.EmptyState
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

/**
 * Link Shield poza aplikacją. Uruchamiany przez:
 * - "Otwórz za pomocą" (ACTION_VIEW http/https),
 * - "Udostępnij" (ACTION_SEND text/plain),
 * - menu zaznaczenia tekstu (ACTION_PROCESS_TEXT).
 * Pokazuje werdykt w arkuszu nad bieżącą aplikacją — offline, natychmiast.
 */
class LinkInterceptActivity : ComponentActivity() {

    private val viewModel: LinkCheckViewModel by viewModels { LinkCheckViewModel.factory(extractText(intent), LinkOrigin.SHARE) }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val settingsFlow = appContainer.settingsRepository.settings

        setContent {
            val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

            // Tryb "jak URLCheck": kliknięty link oceniony offline jako bezpieczny otwiera się od razu.
            val fromClick = intent?.action == Intent.ACTION_VIEW
            val (opener, openerDialog) = rememberUrlOpener(onOpened = { finish() })
            LaunchedEffect(state.reports, settings.autoOpenSafeLinks) {
                val only = state.reports?.singleOrNull() ?: return@LaunchedEffect
                if (fromClick && settings.autoOpenSafeLinks && only.verdict == Verdict.SAFE) {
                    opener.open(only.cleanedUrl)
                }
            }

            var reportUrl by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
            val actions = LinkActions(
                onOpen = { url -> opener.open(url) },
                onOpenClean = { url ->
                    val suspicious = state.reports.orEmpty().any { it.cleanedUrl == url && it.verdict != Verdict.SAFE }
                    startActivity(CleanWebActivity.intent(this, url, noJs = suspicious))
                    finish()
                },
                onOpenWith = { url -> opener.openWith(url) },
                onShare = { UrlOpener.share(this, it) },
                onCopy = { UrlOpener.copy(this, it) },
                onCheckOnline = viewModel::checkOnline,
                onUnshorten = viewModel::unshorten,
                onDomainRule = viewModel::setDomainRule,
                onClose = { finish() },
                onReport = { reportUrl = it },
                onConfigureServices = {
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .putExtra(MainActivity.EXTRA_OPEN_SERVICES, true)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                    finish()
                },
            )

            ShieldTheme(
                themeMode = settings.themeMode,
                palette = settings.themePalette,
                dynamicColor = settings.dynamicColor,
                customAccentColor = settings.customAccentColor,
                amoledBlack = settings.amoledBlack,
            ) {
                openerDialog()
                reportUrl?.let { url ->
                    io.github.jack4b.shield.feature.security.ReportScamDialog(io.github.jack4b.shield.feature.security.ScamReport(text = null, url = url, sms = false), onDismiss = { reportUrl = null })
                }
                ModalBottomSheet(
                    onDismissRequest = { finish() },
                    sheetState = sheetState,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(Spacing.cardGap),
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = Spacing.screen)
                            .padding(bottom = Spacing.xxl),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Shield, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.li_sheet_title),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { finish() }) {
                                Icon(Icons.Rounded.Close, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_close))
                            }
                        }
                        val reports = state.reports.orEmpty()
                        if (state.reports == null) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        } else if (reports.isEmpty()) {
                            EmptyState(
                                icon = Icons.Rounded.LinkOff,
                                title = androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.li_no_link_title),
                                message = androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.li_no_link),
                            )
                        }
                        reports.forEach { report ->
                            LinkReportCard(report, state.onlineFor(report), state.unshortenFor(report), state.servicesFor(report), actions, easyMode = settings.isEasy)
                        }
                    }
                }
            }
        }
    }

    private fun extractText(intent: Intent?): String? = when (intent?.action) {
        Intent.ACTION_VIEW -> intent.dataString
        Intent.ACTION_SEND -> listOfNotNull(
            intent.getStringExtra(Intent.EXTRA_SUBJECT),
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
        ).joinToString("\n").ifBlank { null }
        Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
        else -> null
    }
}
