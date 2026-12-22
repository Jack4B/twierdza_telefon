package io.github.jack4b.shield.feature.calls

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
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
import androidx.compose.material.icons.rounded.PhoneInTalk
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
    val onNeighborPools: (Boolean) -> Unit = {},
    val onLiveLookup: (Boolean) -> Unit = {},
    val onLiveLookupBlock: (Boolean) -> Unit = {},
    val onAutoReportSpam: (Boolean) -> Unit = {},
    val onCallSource: (io.github.jack4b.shield.data.services.ExternalService, Boolean) -> Unit = { _, _ -> },
    val onNotifications: (Boolean) -> Unit = {},
    val onCallerId: (Boolean) -> Unit = {},
    val onAntiVishing: (Boolean) -> Unit = {},
    val onOpenRules: () -> Unit = {},
    val onOpenHistory: () -> Unit = {},
    val onOpenManager: () -> Unit = {},
    val onOpenGuard: () -> Unit = {},
)

@Composable
fun CallShieldScreen(onBack: () -> Unit, onOpenRules: () -> Unit, onOpenHistory: () -> Unit, onOpenManager: () -> Unit = {}, onOpenGuard: () -> Unit = {}) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val appSettings by context.appContainer.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = io.github.jack4b.shield.data.settings.AppSettings())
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
        easyMode = appSettings.isEasy,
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
            onNeighborPools = viewModel::setNeighborPools,
            onLiveLookup = viewModel::setLiveLookup,
            onLiveLookupBlock = viewModel::setLiveLookupBlock,
            onAutoReportSpam = viewModel::setAutoReportSpam,
            onCallSource = viewModel::setCallSource,
            onNotifications = { enabled ->
                viewModel.setNotifications(enabled)
                if (enabled && !access.notificationsGranted) access.requestNotifications()
            },
            onCallerId = { enabled ->
                viewModel.setCallerId(enabled)
                if (enabled && !access.notificationsGranted) access.requestNotifications()
            },
            onAntiVishing = { enabled ->
                viewModel.setAntiVishingAlert(enabled)
                if (enabled && !access.notificationsGranted) access.requestNotifications()
            },
            onOpenRules = onOpenRules,
            onOpenHistory = onOpenHistory,
            onOpenManager = onOpenManager,
            onOpenGuard = onOpenGuard,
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
    easyMode: Boolean = false,
) {
    val policy = state.policy
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.onb_feat_calls)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(Spacing.screen),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item { StatusCard(state, access, actions) }
            item {
                GroupCard {
                    io.github.jack4b.shield.ui.components.ListRow(
                        title = stringResource(R.string.cs_manager),
                        subtitle = stringResource(R.string.cs_manager_text),
                        leading = { io.github.jack4b.shield.ui.components.IconBubble(Icons.Rounded.History, size = 44) },
                        modifier = Modifier.clickable(onClick = actions.onOpenManager),
                    )
                    io.github.jack4b.shield.ui.components.ListRow(
                        title = stringResource(R.string.cg_title),
                        subtitle = stringResource(if (state.callGuard) R.string.cg_row_on else R.string.cg_row_off),
                        leading = { io.github.jack4b.shield.ui.components.IconBubble(Icons.Rounded.PhoneInTalk, size = 44) },
                        modifier = Modifier.clickable(onClick = actions.onOpenGuard),
                    )
                }
            }

            if (access.roleHeld) {
                item { SectionHeader(stringResource(R.string.calls_1)) }
                item {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            val options = listOf(BlockAction.REJECT to stringResource(R.string.calls_2), BlockAction.SILENCE to stringResource(R.string.calls_3))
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
                                    BlockAction.REJECT -> stringResource(R.string.calls_4)
                                    BlockAction.SILENCE -> stringResource(R.string.calls_5)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item { SectionHeader(stringResource(R.string.calls_6)) }
                item {
                    GroupCard {
                        SwitchRow(
                            title = stringResource(R.string.calls_7),
                            subtitle = if (policy.allowContacts && !access.contactsGranted) {
                                stringResource(R.string.calls_8)
                            } else {
                                stringResource(R.string.calls_9)
                            },
                            checked = policy.allowContacts && access.contactsGranted,
                            onCheckedChange = actions.onAllowContacts,
                            icon = Icons.Rounded.Contacts,
                        )
                        GroupDivider()
                        SwitchRow(
                            title = stringResource(R.string.calls_10),
                            subtitle = stringResource(R.string.calls_repeat_text, policy.repeatedWindowMinutes),
                            checked = policy.allowRepeated,
                            onCheckedChange = actions.onAllowRepeated,
                            icon = Icons.Rounded.PhoneCallback,
                        )
                    }
                }

                item {
                    GroupCard {
                        SwitchRow(
                            title = stringResource(R.string.calls_11),
                            subtitle = if (policy.contactsOnly && !access.contactsGranted) {
                                stringResource(R.string.calls_12)
                            } else {
                                stringResource(R.string.calls_contacts_only_text, policy.repeatedWindowMinutes)
                            },
                            checked = policy.contactsOnly,
                            onCheckedChange = actions.onContactsOnly,
                            icon = Icons.Rounded.Contacts,
                        )
                    }
                }

                item { SectionHeader(stringResource(R.string.calls_13)) }
                item {
                    GroupCard {
                        SwitchRow(
                            title = stringResource(R.string.calls_14),
                            subtitle = stringResource(R.string.calls_15),
                            checked = policy.blockHidden,
                            onCheckedChange = actions.onBlockHidden,
                            icon = Icons.Rounded.VisibilityOff,
                        )
                        if (easyMode) {
                            GroupDivider()
                            SwitchRow(
                                title = stringResource(R.string.calls_24),
                                subtitle = stringResource(R.string.calls_25),
                                checked = policy.silenceForeign,
                                onCheckedChange = actions.onSilenceForeign,
                                icon = Icons.Rounded.Public,
                            )
                        } else {
                            GroupDivider()
                            SwitchRow(
                                title = stringResource(R.string.calls_16),
                                subtitle = stringResource(R.string.calls_17),
                                checked = policy.silenceFailedVerification,
                                onCheckedChange = actions.onSilenceUnverified,
                                icon = Icons.Rounded.GppMaybe,
                            )
                        }
                    }
                }

                if (!easyMode) {
                    item { SectionHeader(stringResource(R.string.calls_18)) }
                    item {
                        GroupCard {
                            SwitchRow(
                                title = stringResource(R.string.calls_19),
                                subtitle = stringResource(R.string.calls_20) +
                                    stringResource(R.string.calls_21),
                                checked = PrefixPack.WANGIRI in policy.prefixPacks,
                                onCheckedChange = { actions.onPack(PrefixPack.WANGIRI, it) },
                                icon = Icons.Rounded.PhoneMissed,
                            )
                            SwitchRow(
                                title = stringResource(R.string.calls_22),
                                subtitle = stringResource(R.string.calls_23),
                                checked = PrefixPack.PL_VOIP in policy.prefixPacks,
                                onCheckedChange = { actions.onPack(PrefixPack.PL_VOIP, it) },
                                icon = Icons.Rounded.SupportAgent,
                            )
                            SwitchRow(
                                title = stringResource(R.string.calls_premium_title),
                                subtitle = stringResource(R.string.calls_premium_desc),
                                checked = PrefixPack.PL_PREMIUM in policy.prefixPacks,
                                onCheckedChange = { actions.onPack(PrefixPack.PL_PREMIUM, it) },
                                icon = Icons.Rounded.PhoneMissed,
                            )
                            SwitchRow(
                                title = stringResource(R.string.calls_24),
                                subtitle = stringResource(R.string.calls_25),
                                checked = policy.silenceForeign,
                                onCheckedChange = actions.onSilenceForeign,
                                icon = Icons.Rounded.Public,
                            )
                            SwitchRow(
                                title = stringResource(R.string.calls_pool_title),
                                subtitle = stringResource(R.string.calls_pool_desc),
                                checked = policy.blockNeighborPools,
                                onCheckedChange = actions.onNeighborPools,
                                icon = Icons.Rounded.SupportAgent,
                            )
                            GroupItem(Modifier.padding(Spacing.l)) {
                                Text(stringResource(R.string.calls_26), style = MaterialTheme.typography.titleMedium)
                                val options = listOf(BlockAction.SILENCE to stringResource(R.string.calls_3), BlockAction.REJECT to stringResource(R.string.calls_2))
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
                                    stringResource(R.string.calls_always_pass, policy.repeatedWindowMinutes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    item { SectionHeader(stringResource(R.string.calls_pl_section)) }
                    item {
                        val callSources = listOf(
                            io.github.jack4b.shield.data.services.ExternalService.ODEBRAC_TELEFON,
                            io.github.jack4b.shield.data.services.ExternalService.NIEZNANY_NUMER,
                            io.github.jack4b.shield.data.services.ExternalService.TELLOWS,
                            io.github.jack4b.shield.data.services.ExternalService.PHONEBLOCK,
                        )
                        GroupCard {
                            SwitchRow(
                                title = stringResource(R.string.calls_live_title),
                                subtitle = stringResource(R.string.calls_live_desc),
                                checked = policy.liveLookup,
                                onCheckedChange = actions.onLiveLookup,
                                icon = Icons.Rounded.Shield,
                            )
                            if (policy.liveLookup) {
                                GroupDivider()
                                SwitchRow(
                                    title = stringResource(R.string.calls_live_block_title),
                                    subtitle = stringResource(R.string.calls_live_block_desc),
                                    checked = policy.liveLookupBlock,
                                    onCheckedChange = actions.onLiveLookupBlock,
                                    icon = Icons.Rounded.PhoneLocked,
                                )
                                callSources.forEach { svc ->
                                    GroupDivider()
                                    SwitchRow(
                                        title = svc.displayName,
                                        subtitle = stringResource(svc.description),
                                        checked = svc in state.serviceConsent,
                                        onCheckedChange = { actions.onCallSource(svc, it) },
                                        icon = Icons.Rounded.Public,
                                    )
                                }
                            }
                            GroupDivider()
                            SwitchRow(
                                title = stringResource(R.string.calls_autoreport_title),
                                subtitle = stringResource(
                                    if (state.hasPhoneBlockKey) R.string.calls_autoreport_desc else R.string.calls_autoreport_nokey,
                                ),
                                checked = policy.autoReportSpam,
                                onCheckedChange = actions.onAutoReportSpam,
                                icon = Icons.Rounded.GppMaybe,
                            )
                        }
                    }
                }

                item { SectionHeader(stringResource(R.string.onb_perm_notifications)) }
                item {
                    GroupCard {
                        SwitchRow(
                            title = stringResource(R.string.calls_27),
                            subtitle = if (state.notifications && !access.notificationsGranted) {
                                stringResource(R.string.calls_28)
                            } else {
                                stringResource(R.string.calls_29)
                            },
                            checked = state.notifications && access.notificationsGranted,
                            onCheckedChange = actions.onNotifications,
                            icon = Icons.Rounded.Notifications,
                        )
                        GroupDivider()
                        SwitchRow(
                            title = stringResource(R.string.cid_setting),
                            subtitle = stringResource(R.string.cid_setting_text),
                            checked = state.callerId && access.notificationsGranted,
                            onCheckedChange = actions.onCallerId,
                            icon = Icons.Rounded.PhoneInTalk,
                        )
                        if (!easyMode) {
                            GroupDivider()
                            SwitchRow(
                                title = stringResource(R.string.vishing_setting_title),
                                subtitle = stringResource(R.string.vishing_setting_text),
                                checked = state.antiVishingAlert && access.notificationsGranted,
                                onCheckedChange = actions.onAntiVishing,
                                icon = Icons.Rounded.Notifications,
                            )
                        }
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.calls_30)) }
            item {
                GroupCard {
                    if (!easyMode) {
                        ListRow(
                            title = stringResource(R.string.nav_rules),
                            subtitle = if (state.ruleCount == 0) stringResource(R.string.calls_31) else stringResource(R.string.rules_count, state.ruleCount),
                            leading = { IconBubble(Icons.Rounded.FilterAlt, size = 40) },
                            modifier = Modifier.clickable(onClick = actions.onOpenRules),
                        )
                        GroupDivider()
                    }
                    ListRow(
                        title = stringResource(R.string.nav_history),
                        subtitle = stringResource(R.string.calls_32),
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
    io.github.jack4b.shield.ui.components.ModuleHero(
        stateLabel = stringResource(
            when {
                !access.roleHeld -> R.string.mh_calls_role
                active -> R.string.mh_calls_on
                else -> R.string.mh_off
            },
        ),
        color = when {
            active -> s.safe
            !access.roleHeld -> s.suspicious
            else -> s.unknown
        },
        title = when {
            !access.roleHeld -> stringResource(R.string.calls_33)
            active -> stringResource(R.string.calls_34)
            else -> stringResource(R.string.calls_35)
        },
        checked = if (access.roleHeld) state.policy.enabled else null,
        onCheckedChange = actions.onEnabled,
        switchLabel = stringResource(R.string.module_calls),
        stats = if (access.roleHeld) {
            listOf(stringResource(R.string.mh_today) to state.blockedToday.toString(), stringResource(R.string.mh_rules) to state.ruleCount.toString())
        } else {
            emptyList()
        },
    ) {
        if (!access.roleHeld) {
            Text(
                stringResource(if (access.roleAvailable) R.string.calls_37 else R.string.calls_36),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (access.roleAvailable) {
                Button(
                    onClick = actions.onRequestRole,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().height(Spacing.primaryButtonHeight),
                ) { Text(stringResource(R.string.calls_38)) }
            }
        }
    }
}
