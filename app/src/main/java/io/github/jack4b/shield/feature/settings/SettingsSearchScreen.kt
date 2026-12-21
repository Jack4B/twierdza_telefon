package io.github.jack4b.shield.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import io.github.jack4b.shield.R
import io.github.jack4b.shield.feature.adblock.AdblockSubpage
import io.github.jack4b.shield.feature.network.Hint
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader

data class SearchActions(
    val onQuery: (String) -> Unit = {},
    val onOpen: (Any) -> Unit = {},
    val onToggle: (SettingToggle, Boolean) -> Unit = { _, _ -> },
)

@Composable
fun SettingsSearchScreen(onBack: () -> Unit, onOpen: (Any) -> Unit) {
    val toggles = rememberToggles()
    var query by rememberSaveable { mutableStateOf("") }
    SettingsSearchContent(
        query = query,
        easy = toggles.app.isEasy,
        values = toggles.values,
        actions = SearchActions(onQuery = { query = it }, onOpen = onOpen, onToggle = toggles.onToggle),
        onBack = onBack,
        autoFocus = true,
    )
}

/** Pozycje z tekstami w języku interfejsu; w trybie Łatwym bez ustawień, których ekranów tam nie ma. */
@Composable
private fun rememberEntries(easy: Boolean): List<ResolvedEntry> {
    val res = LocalResources.current
    val config = LocalConfiguration.current
    return remember(easy, config) {
        SettingsSearch.entries.filter { !easy || !it.expert }.map { e ->
            ResolvedEntry(e, res.getString(e.title), e.path.joinToString(" › ") { res.getString(it) }, res.getString(e.keywords))
        }
    }
}

/** Podpowiedzi przy pustym polu — rzeczy, których ludzie szukają, a nie wiedzą, jak się nazywają. */
private val POPULAR = listOf(
    R.string.srch_t_bank_problem, R.string.srch_t_no_net, R.string.blk_domains, R.string.srch_t_block_number,
    R.string.net_b_family, R.string.set_app_lock, R.string.set_backup,
)

@Composable
fun SettingsSearchContent(
    query: String,
    easy: Boolean,
    values: Map<SettingToggle, Boolean>,
    actions: SearchActions,
    onBack: () -> Unit,
    autoFocus: Boolean = false,
) {
    val entries = rememberEntries(easy)
    val found = remember(query, entries) { SettingsSearch.search(query, entries) }
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    // Klawiatura tylko przy wejściu; po powrocie z ustawienia zostają wyniki, bez zasłaniania ich klawiaturą.
    if (autoFocus) LaunchedEffect(Unit) { if (query.isEmpty()) runCatching { requester.requestFocus() } }

    AdblockSubpage(stringResource(R.string.srch_title), onBack) {
        item(key = "field") {
            OutlinedTextField(
                value = query,
                onValueChange = actions.onQuery,
                placeholder = { Text(stringResource(R.string.och_search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = if (query.isEmpty()) null else {
                    { IconButton(onClick = { actions.onQuery("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.srch_clear)) } }
                },
                singleLine = query.isNotEmpty(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().focusRequester(requester),
            )
        }
        if (query.isBlank()) {
            val popular = POPULAR.mapNotNull { t -> entries.firstOrNull { it.entry.title == t } }
            item(key = "popular_h") { SectionHeader(stringResource(R.string.srch_popular)) }
            item(key = "popular") { Results(popular, "", values, actions) }
            item(key = "hint") { Hint(stringResource(R.string.srch_hint)) }
            return@AdblockSubpage
        }
        if (found.isEmpty()) {
            item(key = "none") { Hint(stringResource(R.string.srch_none, query.trim())) }
            return@AdblockSubpage
        }
        val (checks, settings) = found.partition { it.entry.check }
        // Najpierw ta grupa, w której jest najlepsze trafienie: „bank nie działa” ma zacząć od naprawy, „dns” od ustawień.
        val groups = listOf(R.string.srch_settings to settings, R.string.srch_check to checks).filter { it.second.isNotEmpty() }
            .sortedBy { (_, list) -> found.indexOf(list.first()) }
        groups.forEach { (title, list) ->
            item(key = "h_$title") { SectionHeader(stringResource(title)) }
            item(key = "g_$title") { Results(list, query, values, actions) }
        }
    }
}

@Composable
private fun Results(list: List<ResolvedEntry>, query: String, values: Map<SettingToggle, Boolean>, actions: SearchActions) {
    val mark = SpanStyle(background = MaterialTheme.colorScheme.primaryContainer, color = MaterialTheme.colorScheme.onPrimaryContainer)
    GroupCard {
        list.forEach { r ->
            val toggle = r.entry.toggle
            val on = toggle?.let { values[it] }
            val label = stringResource(R.string.och_toggle_cd, r.title)
            ListRow(
                title = buildAnnotatedString {
                    append(r.title)
                    SettingsSearch.highlights(r.title, query).forEach { addStyle(mark, it.first, it.last + 1) }
                },
                subtitle = r.path,
                trailing = {
                    if (toggle != null && on != null) {
                        Switch(on, { actions.onToggle(toggle, it) }, modifier = Modifier.semantics { contentDescription = label })
                    } else {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                    }
                },
                modifier = Modifier.clickable { actions.onOpen(r.entry.route) },
            )
        }
    }
}
