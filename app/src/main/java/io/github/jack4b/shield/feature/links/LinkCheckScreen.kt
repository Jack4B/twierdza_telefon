package io.github.jack4b.shield.feature.links

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.ui.components.TechLabel
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.data.links.LinkOrigin
import io.github.jack4b.shield.ui.components.EmptyState
import io.github.jack4b.shield.ui.components.rememberClipboard
import io.github.jack4b.shield.ui.theme.MonoStyle
import io.github.jack4b.shield.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkCheckScreen(
    initialUrl: String?,
    onBack: () -> Unit,
    onConfigureServices: () -> Unit,
    onOpenScamGuide: () -> Unit = {},
) {
    val viewModel: LinkCheckViewModel = viewModel(factory = LinkCheckViewModel.factory(initialUrl, LinkOrigin.APP))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val appSettings by context.appContainer.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = io.github.jack4b.shield.data.settings.AppSettings())
    val easyMode = appSettings.isEasy
    val keyboard = LocalSoftwareKeyboardController.current
    val clipboard = rememberClipboard()

    val (opener, openerDialog) = rememberUrlOpener()
    openerDialog()
    var reportUrl by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
    reportUrl?.let { url ->
        io.github.jack4b.shield.feature.security.ReportScamDialog(io.github.jack4b.shield.feature.security.ScamReport(text = null, url = url, sms = false), onDismiss = { reportUrl = null }, onOpenGuide = onOpenScamGuide)
    }
    val actions = LinkActions(
        onOpen = { opener.open(it) },
        onOpenClean = { url ->
            val suspicious = state.reports.orEmpty().any { it.cleanedUrl == url && it.verdict != io.github.jack4b.shield.engine.link.Verdict.SAFE }
            context.startActivity(CleanWebActivity.intent(context, url, noJs = suspicious))
        },
        onOpenWith = { opener.openWith(it) },
        onShare = { UrlOpener.share(context, it) },
        onCopy = { UrlOpener.copy(context, it) },
        onCheckOnline = viewModel::checkOnline,
        onUnshorten = viewModel::unshorten,
        onDomainRule = viewModel::setDomainRule,
        onConfigureServices = onConfigureServices,
        onClose = onBack,
        onReport = { reportUrl = it },
    )
    val submit = {
        keyboard?.hide()
        viewModel.analyze()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.hist_15), style = MaterialTheme.typography.titleLarge) },
                actions = {
                    state.reports?.takeIf { it.isNotEmpty() }?.let { reports ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = Color.Transparent,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.padding(end = Spacing.m),
                        ) {
                            TechLabel(
                                if (reports.size == 1) stringResource(R.string.lr_detected_link) else stringResource(R.string.lr_detected_n, reports.size),
                                Modifier.padding(horizontal = Spacing.s, vertical = 5.dp),
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(Spacing.screen),
            verticalArrangement = Arrangement.spacedBy(Spacing.tileGap),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                OutlinedTextField(
                    value = state.input,
                    onValueChange = viewModel::onInputChange,
                    placeholder = { Text(stringResource(R.string.lc_1)) },
                    textStyle = MonoStyle,
                    minLines = 1,
                    maxLines = 4,
                    shape = MaterialTheme.shapes.medium,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        Row {
                            if (state.input.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onInputChange("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.hist_8)) }
                                IconButton(onClick = submit) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.action_check), tint = MaterialTheme.colorScheme.primary)
                                }
                            } else if (clipboard.hasText) {
                                IconButton(onClick = {
                                    clipboard.read()?.let {
                                        viewModel.onInputChange(it)
                                        submit()
                                    }
                                }) { Icon(Icons.Rounded.ContentPaste, stringResource(R.string.lc_2), tint = MaterialTheme.colorScheme.primary) }
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val reports = state.reports
            if (reports != null && reports.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Rounded.LinkOff,
                        title = stringResource(R.string.lc_4),
                        message = stringResource(R.string.lc_5),
                    )
                }
            }
            if (reports != null && reports.size > 1) {
                item {
                    TechLabel(pluralStringResource(R.plurals.lc_found_n, reports.size, reports.size), Modifier.padding(start = Spacing.xs))
                }
            }
            items(reports.orEmpty(), key = { it.cleanedUrl }) { report ->
                LinkReportCard(
                    report,
                    state.onlineFor(report),
                    state.unshortenFor(report),
                    state.servicesFor(report),
                    actions,
                    Modifier.padding(bottom = Spacing.l),
                    easyMode = easyMode,
                )
            }
        }
    }
}
