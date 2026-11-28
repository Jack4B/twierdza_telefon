package io.github.jack4b.shield.feature.calls

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneMissed
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.PhoneCallback
import androidx.compose.material.icons.rounded.PhoneLocked
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.engine.call.BlockAction
import io.github.jack4b.shield.engine.call.PrefixPack
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupDivider
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

/** Zgody systemowe (rola, kontakty, powiadomienia) — przekazywane z zewnątrz, by treść była bezstanowa. */
data class CallAccessState(
    val roleAvailable: Boolean = true,
    val roleHeld: Boolean = false,
    val contactsGranted: Boolean = false,
    val notificationsGranted: Boolean = false,
)

data class CallShieldActions(
    val onRequestRole: () -> Unit = {},
    val onRequestContacts: () -> Unit = {},
    val onRequestNotifications: () -> Unit = {},
    val onEnabled: (Boolean) -> Unit = {},
    val onBlockAction: (BlockAction) -> Unit = {},
    val onAllowContacts: (Boolean) -> Unit = {},
    val onAllowRepeated: (Boolean) -> Unit = {},
    val onBlockHidden: (Boolean) -> Unit = {},
    val onSilenceUnverified: (Boolean) -> Unit = {},
    val onPack: (PrefixPack, Boolean) -> Unit = { _, _ -> },
    val onPackAction: (BlockAction) -> Unit = {},
    val onSilenceForeign: (Boolean) -> Unit = {},
    val onContactsOnly: (Boolean) -> Unit = {},
    val onNotifications: (Boolean) -> Unit = {},
    val onOpenRules: () -> Unit = {},
    val onOpenHistory: () -> Unit = {},
)

@Composable
fun CallShieldScreen(onBack: () -> Unit, onOpenRules: () -> Unit, onOpenHistory: () -> Unit) {
    val viewModel: CallShieldViewModel = viewModel(factory = CallShieldViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val access = rememberCallShieldAccess(
        onRoleGranted = { viewModel.setEnabled(true) },
        onContactsResult = { granted -> if (granted) viewModel.setAllowContacts(true) },
    )
    CallShieldContent(
        state = state,
        access = CallAccessState(access.roleAvailable, access.roleHeld, access.contactsGranted, access.notificationsGranted),
        onBack = onBack,
        actions = CallShieldActions(
            onRequestRole = access.requestRole,
            onRequestContacts = access.requestContacts,
            onRequestNotifications = access.requestNotifications,
            onEnabled = viewModel::setEnabled,
            onBlockAction = viewModel::setBlockAction,
            onAllowContacts = { enabled ->
                // Uprawnienie proszone dopiero teraz — w momencie, gdy jest potrzebne.
                if (enabled && !access.contactsGranted) access.requestContacts() else viewModel.setAllowContacts(enabled)
            },
            onAllowRepeated = viewModel::setAllowRepeated,
            onBlockHidden = viewModel::setBlockHidden,
            onSilenceUnverified = viewModel::setSilenceUnverified,
            onPack = viewModel::setPack,
            onPackAction = viewModel::setPackAction,
            onSilenceForeign = viewModel::setSilenceForeign,
            onContactsOnly = { enabled ->
                // Bez dostępu do kontaktów tryb odciąłby wszystkich — najpierw zgoda.
                viewModel.setContactsOnly(enabled)
                if (enabled && !access.contactsGranted) access.requestContacts()
            },
            onNotifications = { enabled ->
                viewModel.setNotifications(enabled)
                if (enabled && !access.notificationsGranted) access.requestNotifications()
            },
            onOpenRules = onOpenRules,
            onOpenHistory = onOpenHistory,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallShieldContent(
    state: CallShieldUiState,
    access: CallAccessState,
    actions: CallShieldActions,
    onBack: () -> Unit,
) {
    val policy = state.policy
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Połączenia") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Wstecz") } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(Spacing.screen),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item { StatusCard(state, access, actions) }

            if (access.roleHeld) {
                item { SectionHeader("Niechciane połączenia") }
                item {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            val options = listOf(BlockAction.REJECT to "Odrzuć", BlockAction.SILENCE to "Wycisz")
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                options.forEachIndexed { i, (action, label) ->
                                    SegmentedButton(
                                        selected = policy.blockAction == action,
                                        onClick = { actions.onBlockAction(action) },
                                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                                    ) { Text(label) }
                                }
                            }
                            Text(
                                when (policy.blockAction) {
                                    BlockAction.REJECT -> "Telefon nie zadzwoni, a połączenie zostanie rozłączone. Zostaje wpis w rejestrze połączeń."
                                    BlockAction.SILENCE -> "Telefon nie zadzwoni, ale połączenie możesz odebrać z ekranu. Bezpieczniej na początek."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item { SectionHeader("Zawsze przepuszczaj") }
                item {
                    GroupCard {
                        SwitchRow(
                            title = "Kontakty",
                            subtitle = if (policy.allowContacts && !access.contactsGranted) {
                                "Wymaga dostępu do kontaktów — sprawdzane tylko lokalnie"
                            } else {
                                "Osoby z Twojej książki adresowej nigdy nie są blokowane"
                            },
                            checked = policy.allowContacts && access.contactsGranted,
                            onCheckedChange = actions.onAllowContacts,
                            icon = Icons.Rounded.Contacts,
                        )
                        GroupDivider()
                        SwitchRow(
                            title = "Powtórne połączenie",
                            subtitle = "Drugi telefon z tego samego numeru w ciągu ${policy.repeatedWindowMinutes} min przechodzi — ktoś naprawdę próbuje się dodzwonić",
                            checked = policy.allowRepeated,
                            onCheckedChange = actions.onAllowRepeated,
                            icon = Icons.Rounded.PhoneCallback,
                        )
                    }
                }

                item {
                    GroupCard {
                        SwitchRow(
                            title = "Tylko kontakty",
                            subtitle = if (policy.contactsOnly && !access.contactsGranted) {
                                "Wymaga dostępu do kontaktów — bez niego zatrzymane byłyby wszystkie połączenia"
                            } else {
                                "Przechodzą wyłącznie kontakty i zaufane numery. Ktoś, kto zadzwoni drugi raz w ${policy.repeatedWindowMinutes} min, też przejdzie. Dobre dla starszej osoby."
                            },
                            checked = policy.contactsOnly,
                            onCheckedChange = actions.onContactsOnly,
                            icon = Icons.Rounded.Contacts,
                        )
                    }
                }

                item { SectionHeader("Dodatkowo zatrzymuj") }
                item {
                    GroupCard {
                        SwitchRow(
                            title = "Numery ukryte",
                            subtitle = "Połączenia bez numeru dzwoniącego",
                            checked = policy.blockHidden,
                            onCheckedChange = actions.onBlockHidden,
                            icon = Icons.Rounded.VisibilityOff,
                        )
                        GroupDivider()
                        SwitchRow(
                            title = "Podszywanie się pod numer",
                            subtitle = "Wyciszaj, gdy sieć zgłosi nieudaną weryfikację numeru (STIR/\u2060SHAKEN, Android\u00A011+, zależy od operatora)",
                            checked = policy.silenceFailedVerification,
                            onCheckedChange = actions.onSilenceUnverified,
                            icon = Icons.Rounded.GppMaybe,
                        )
                    }
                }

                item { SectionHeader("Kierunki i prefiksy") }
                item {
                    GroupCard {
                        SwitchRow(
                            title = "Kierunki wangiri",
                            subtitle = "Jeden sygnał i rozłączenie, żebyś oddzwonił na drogi numer: sieci satelitarne (+881, +882…) " +
                                "i kraje znane z takich kampanii (+222, +225, +243…)",
                            checked = PrefixPack.WANGIRI in policy.prefixPacks,
                            onCheckedChange = { actions.onPack(PrefixPack.WANGIRI, it) },
                            icon = Icons.Rounded.PhoneMissed,
                        )
                        SwitchRow(
                            title = "Polskie numery VoIP (+48\u00A039…)",
                            subtitle = "Zakres używany głównie przez call center i telemarketing",
                            checked = PrefixPack.PL_VOIP in policy.prefixPacks,
                            onCheckedChange = { actions.onPack(PrefixPack.PL_VOIP, it) },
                            icon = Icons.Rounded.SupportAgent,
                        )
                        SwitchRow(
                            title = "Wyciszaj numery zagraniczne",
                            subtitle = "Spoza kontaktów i zaufanych. Polskie numery dzwonią normalnie",
                            checked = policy.silenceForeign,
                            onCheckedChange = actions.onSilenceForeign,
                            icon = Icons.Rounded.Public,
                        )
                        GroupItem(Modifier.padding(Spacing.l)) {
                            Text("Co robić z kierunkami", style = MaterialTheme.typography.titleMedium)
                            val options = listOf(BlockAction.SILENCE to "Wycisz", BlockAction.REJECT to "Odrzuć")
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                options.forEachIndexed { i, (action, label) ->
                                    SegmentedButton(
                                        selected = policy.packAction == action,
                                        onClick = { actions.onPackAction(action) },
                                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                                    ) { Text(label) }
                                }
                            }
                            Text(
                                "Kontakty, zaufane numery i powtórne połączenie w ciągu ${policy.repeatedWindowMinutes} min zawsze przechodzą.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item { SectionHeader("Powiadomienia") }
                item {
                    GroupCard {
                        SwitchRow(
                            title = "Informuj o zatrzymanym połączeniu",
                            subtitle = if (state.notifications && !access.notificationsGranted) {
                                "Brak zgody na powiadomienia — dotknij, by zezwolić"
                            } else {
                                "Ciche powiadomienie z przyciskiem „Odblokuj”"
                            },
                            checked = state.notifications && access.notificationsGranted,
                            onCheckedChange = actions.onNotifications,
                            icon = Icons.Rounded.Notifications,
                        )
                    }
                }
            }

            item { SectionHeader("Na skróty") }
            item {
                GroupCard {
                    ListRow(
                        title = "Reguły",
                        subtitle = if (state.ruleCount == 0) "Dodaj numery i prefiksy do blokowania" else "Reguł: ${state.ruleCount}",
                        leading = { IconBubble(Icons.Rounded.FilterAlt, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenRules),
                    )
                    GroupDivider()
                    ListRow(
                        title = "Historia",
                        subtitle = "Zatrzymane połączenia — odblokuj jednym dotknięciem",
                        leading = { IconBubble(Icons.Rounded.History, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenHistory),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusCard(state: CallShieldUiState, access: CallAccessState, actions: CallShieldActions) {
    val s = ShieldTheme.status
    val active = access.roleHeld && state.policy.enabled
    io.github.jack4b.shield.ui.components.StatusCard(
        icon = if (active) Icons.Rounded.Shield else Icons.Rounded.PhoneLocked,
        color = if (active) s.safe else s.suspicious,
        title = when {
            !access.roleHeld -> "Filtrowanie nieaktywne"
            active -> "Filtrowanie aktywne"
            else -> "Filtrowanie wstrzymane"
        },
        subtitle = when {
            !access.roleAvailable -> "Ten telefon nie obsługuje filtrowania połączeń przez aplikacje."
            !access.roleHeld -> "Ustaw Tarczę jako aplikację do filtrowania połączeń. Twoja aplikacja Telefon zostaje bez zmian."
            else -> "Dziś zatrzymano: ${state.blockedToday} · reguł: ${state.ruleCount} · decyzje na telefonie"
        },
    ) {
        when {
            !access.roleHeld && access.roleAvailable -> Button(
                onClick = actions.onRequestRole,
                modifier = Modifier.fillMaxWidth().height(Spacing.primaryButtonHeight),
            ) { Text("Włącz filtrowanie połączeń") }
            access.roleHeld && state.policy.enabled -> OutlinedButton(onClick = { actions.onEnabled(false) }, modifier = Modifier.fillMaxWidth()) {
                Text("Wstrzymaj filtrowanie")
            }
            access.roleHeld -> Button(onClick = { actions.onEnabled(true) }, modifier = Modifier.fillMaxWidth()) {
                Text("Wznów filtrowanie")
            }
        }
    }
}
