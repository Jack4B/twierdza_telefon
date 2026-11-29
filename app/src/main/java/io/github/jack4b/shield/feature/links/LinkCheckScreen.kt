package io.github.jack4b.shield.feature.links

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import io.github.jack4b.shield.R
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
) {
    val viewModel: LinkCheckViewModel = viewModel(factory = LinkCheckViewModel.factory(initialUrl, LinkOrigin.APP))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val clipboard = rememberClipboard()

    val (opener, openerDialog) = rememberUrlOpener()
    openerDialog()
    val actions = LinkActions(
        onOpen = { opener.open(it) },
        onOpenWith = { opener.openWith(it) },
        onShare = { UrlOpener.share(context, it) },
        onCopy = { UrlOpener.copy(context, it) },
        onCheckOnline = viewModel::checkOnline,
        onUnshorten = viewModel::unshorten,
        onDomainRule = viewModel::setDomainRule,
        onConfigureServices = onConfigureServices,
    )
    val submit = {
        keyboard?.hide()
        viewModel.analyze()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.hist_15)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(Spacing.screen),
            verticalArrangement = Arrangement.spacedBy(Spacing.cardGap),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                OutlinedTextField(
                    value = state.input,
                    onValueChange = viewModel::onInputChange,
                    label = { Text(stringResource(R.string.lc_1)) },
                    textStyle = MonoStyle,
                    minLines = 1,
                    maxLines = 4,
                    trailingIcon = {
                        if (state.input.isNotEmpty()) {
                            IconButton(onClick = { viewModel.onInputChange("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.hist_8)) }
                        } else if (clipboard.hasText) {
                            IconButton(onClick = {
                                clipboard.read()?.let {
                                    viewModel.onInputChange(it)
                                    submit()
                                }
                            }) { Icon(Icons.Rounded.ContentPaste, stringResource(R.string.lc_2)) }
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Button(
                    onClick = submit,
                    enabled = state.input.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(Spacing.primaryButtonHeight),
                ) {
                    Icon(Icons.Rounded.Search, null)
                    Text(stringResource(R.string.lc_3), style = MaterialTheme.typography.labelLarge)
                }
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
                    Text(
                        pluralStringResource(R.plurals.lc_found_n, reports.size, reports.size),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(reports.orEmpty(), key = { it.cleanedUrl }) { report ->
                LinkReportCard(report, state.onlineFor(report), state.unshortenFor(report), state.servicesFor(report), actions)
            }
        }
    }
}
