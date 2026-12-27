package io.github.jack4b.shield.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.navigation.DiagnosticsRoute
import io.github.jack4b.shield.ui.navigation.HardeningRoute
import io.github.jack4b.shield.ui.navigation.KeepAliveRoute
import io.github.jack4b.shield.ui.navigation.PanicRoute
import io.github.jack4b.shield.ui.navigation.RulesRoute
import io.github.jack4b.shield.ui.navigation.SettingsSectionRoute
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

/** Ochrona → Zaawansowane: rzeczy, bez których Tarcza działa, zebrane z dala od codziennych ustawień. */
@Composable
fun AdvancedScreen(onBack: () -> Unit, onOpen: (Any) -> Unit) {
    val keys by LocalContext.current.appContainer.apiKeyStore.savedKeys.collectAsStateWithLifecycle()
    AdvancedContent(keys.size, onBack, onOpen)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedContent(keys: Int, onBack: () -> Unit, onOpen: (Any) -> Unit) {
    val danger = ShieldTheme.status.danger
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.adv_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.s, bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item { SectionHeader(stringResource(R.string.och_phone)) }
            item {
                GroupCard {
                    NavRow(Icons.Rounded.MonitorHeart, R.string.home_selftest, stringResource(R.string.och_test_ok)) { onOpen(DiagnosticsRoute) }
                    NavRow(Icons.Rounded.BatteryChargingFull, R.string.ka_title, stringResource(R.string.ka_row_sub)) { onOpen(KeepAliveRoute) }
                    NavRow(Icons.Rounded.VerifiedUser, R.string.och_system, stringResource(R.string.och_system_sub)) { onOpen(HardeningRoute) }
                }
            }
            item { SectionHeader(stringResource(R.string.adv_rules)) }
            item {
                GroupCard {
                    NavRow(Icons.AutoMirrored.Rounded.Rule, R.string.och_rules, stringResource(R.string.och_rules_sub)) { onOpen(RulesRoute) }
                    NavRow(Icons.Rounded.Key, R.string.set_services, pluralStringResource(R.plurals.prot_keys, keys, keys)) { onOpen(SettingsSectionRoute(SettingsSection.SERVICES.name)) }
                }
            }
            item { SectionHeader(stringResource(R.string.och_emergency)) }
            item {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.panic_title),
                        subtitle = stringResource(R.string.sg_panic_sub),
                        leading = { IconBubble(Icons.Rounded.GppBad, container = danger.container, content = danger.content, size = 40) },
                        modifier = Modifier.clickable { onOpen(PanicRoute) },
                    )
                }
            }
        }
    }
}
