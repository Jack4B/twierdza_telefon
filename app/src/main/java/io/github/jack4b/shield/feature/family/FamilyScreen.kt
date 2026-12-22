package io.github.jack4b.shield.feature.family

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.family.Family
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.feature.adblock.AdblockSubpage
import io.github.jack4b.shield.feature.network.Hint
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.ShieldAlertDialog
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

/** Dzwoni do bliskiej osoby: od razu, gdy użytkownik na to pozwolił, inaczej otwiera Telefon z wpisanym numerem. */
fun callFamily(context: Context, family: Family) {
    if (!family.hasPerson) return
    val direct = family.directCall && ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
    val uri = Uri.fromParts("tel", family.number, null)
    fun start(action: String) = runCatching { context.startActivity(Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    if (!direct || !start(Intent.ACTION_CALL)) start(Intent.ACTION_DIAL)
}

data class FamilyActions(
    val onBack: () -> Unit = {},
    val onPick: () -> Unit = {},
    val onType: () -> Unit = {},
    val onCall: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onDirect: (Boolean) -> Unit = {},
    val onSavePassword: (String) -> Unit = {},
    val onReveal: () -> Unit = {},
    val onRemovePassword: () -> Unit = {},
)

@Composable
fun FamilyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = context.appContainer.familyStore
    val scope = rememberCoroutineScope()
    val family by store.family.collectAsStateWithLifecycle(initialValue = Family())
    var revealed by remember { mutableStateOf<String?>(null) }
    var typing by remember { mutableStateOf(false) }
    // Systemowy wybór kontaktu daje dostęp do tego jednego numeru, bez uprawnienia do całej książki.
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        if (r.resultCode == Activity.RESULT_OK && uri != null) {
            readContact(context, uri)?.let { (name, number) -> scope.launch { store.setPerson(name, number) } }
        }
    }
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> scope.launch { store.setDirectCall(ok) } }
    if (typing) {
        PersonDialog(family, onDismiss = { typing = false }) { name, number ->
            typing = false
            scope.launch { store.setPerson(name, number) }
        }
    }
    FamilyContent(
        family = family,
        revealed = revealed,
        actions = FamilyActions(
            onBack = onBack,
            onPick = {
                runCatching { pick.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }.onFailure { typing = true }
            },
            onType = { typing = true },
            onCall = { callFamily(context, family) },
            onRemove = { scope.launch { store.removePerson() } },
            onDirect = { on -> if (on) callPermission.launch(Manifest.permission.CALL_PHONE) else scope.launch { store.setDirectCall(false) } },
            onSavePassword = { value -> scope.launch { store.setPassword(value) }; revealed = null },
            onReveal = { if (revealed != null) revealed = null else scope.launch { revealed = store.password() } },
            onRemovePassword = { scope.launch { store.removePassword() }; revealed = null },
        ),
    )
}

private fun readContact(context: Context, uri: Uri): Pair<String, String>? = runCatching {
    val columns = arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER)
    context.contentResolver.query(uri, columns, null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0).orEmpty() to c.getString(1).orEmpty() else null
    }
}.getOrNull()?.takeIf { it.second.isNotBlank() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FamilyContent(family: Family, revealed: String?, actions: FamilyActions) {
    val scheme = MaterialTheme.colorScheme
    AdblockSubpage(stringResource(R.string.fam_title), actions.onBack) {
        item { Text(stringResource(R.string.fam_intro), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp)) }
        item { SectionHeader(stringResource(R.string.fam_person)) }
        item {
            GroupCard {
                if (!family.hasPerson) {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(stringResource(R.string.fam_person_text), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                        Button(onClick = actions.onPick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.fam_pick)) }
                        OutlinedButton(onClick = actions.onType, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.fam_type)) }
                    }
                } else {
                    ListRow(
                        title = stringResource(R.string.fam_call, family.label),
                        subtitle = PhoneNumbers.format(family.number),
                        leading = { IconBubble(Icons.Rounded.Call, container = scheme.primaryContainer, content = scheme.primary, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onCall),
                    )
                    SwitchRow(
                        title = stringResource(R.string.fam_direct),
                        subtitle = stringResource(if (family.directCall) R.string.fam_direct_on else R.string.fam_direct_off),
                        checked = family.directCall,
                        onCheckedChange = actions.onDirect,
                        icon = Icons.Rounded.TouchApp,
                    )
                    GroupItem(Modifier.padding(horizontal = Spacing.m, vertical = Spacing.xs)) {
                        FlowRow {
                            TextButton(onClick = actions.onPick) { Text(stringResource(R.string.fam_change)) }
                            TextButton(onClick = actions.onRemove) { Text(stringResource(R.string.action_delete)) }
                        }
                    }
                }
            }
        }
        item { SectionHeader(stringResource(R.string.fam_password)) }
        item { PasswordCard(family.hasPassword, revealed, actions) }
        item { Hint(stringResource(R.string.fam_privacy)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PasswordCard(saved: Boolean, revealed: String?, actions: FamilyActions) {
    var editing by remember(saved) { mutableStateOf(!saved) }
    var draft by remember(saved) { mutableStateOf("") }
    val adjectives = stringArrayResource(R.array.fam_adjectives)
    val nouns = stringArrayResource(R.array.fam_nouns)
    val scheme = MaterialTheme.colorScheme
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            Text(stringResource(R.string.fam_password_text), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            if (editing) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(60) },
                    placeholder = { Text(stringResource(R.string.fam_password_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { actions.onSavePassword(draft); editing = false },
                    enabled = draft.trim().length >= MIN_PASSWORD,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.action_save)) }
                FlowRow {
                    TextButton(onClick = { draft = adjectives.random() + " " + nouns.random() }) { Text(stringResource(R.string.fam_draw)) }
                    if (saved) TextButton(onClick = { editing = false }) { Text(stringResource(R.string.action_cancel)) }
                }
            } else {
                Text(revealed ?: "••••••••", style = MaterialTheme.typography.headlineSmall)
                FlowRow {
                    TextButton(onClick = actions.onReveal) { Text(stringResource(if (revealed == null) R.string.fam_show else R.string.fam_hide)) }
                    TextButton(onClick = { draft = ""; editing = true }) { Text(stringResource(R.string.fam_change)) }
                    TextButton(onClick = actions.onRemovePassword) { Text(stringResource(R.string.action_delete)) }
                }
            }
        }
        listOf(R.string.fam_rule_1, R.string.fam_rule_2, R.string.fam_rule_3).forEach { id ->
            GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)) { Text(stringResource(id), style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

private const val MIN_PASSWORD = 4

@Composable
private fun PersonDialog(family: Family, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf(family.name) }
    var number by remember { mutableStateOf(family.number) }
    ShieldAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fam_person)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text(stringResource(R.string.fam_name)) }, singleLine = true)
                OutlinedTextField(
                    number, { number = it.take(20) },
                    label = { Text(stringResource(R.string.fam_number)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, number) }, enabled = number.count(Char::isDigit) >= 3) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Wiersz „Zadzwoń: Mama” albo zaproszenie do ustawienia bliskiej osoby. Używany w SOS i przewodniku. */
@Composable
fun FamilyRow(family: Family, onCall: () -> Unit, onSetup: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    ListRow(
        title = if (family.hasPerson) stringResource(R.string.fam_call, family.label) else stringResource(R.string.fam_setup),
        subtitle = stringResource(if (family.hasPerson) R.string.fam_call_sub else R.string.fam_setup_sub),
        leading = {
            IconBubble(if (family.hasPerson) Icons.Rounded.Call else Icons.Rounded.PersonAdd, container = scheme.primaryContainer, content = scheme.primary, size = 40)
        },
        modifier = Modifier.clickable(onClick = if (family.hasPerson) onCall else onSetup),
    )
}

/** Przypomnienie o haśle, gdy wiadomość wygląda na „mamo, to mój nowy numer”. */
@Composable
fun FamilyPasswordHint(hasPassword: Boolean, onSetup: (() -> Unit)?) {
    val scheme = MaterialTheme.colorScheme
    GroupCard {
        ListRow(
            title = stringResource(if (hasPassword) R.string.fam_ask else R.string.fam_ask_none),
            subtitle = stringResource(if (hasPassword) R.string.fam_ask_sub else R.string.fam_ask_none_sub),
            leading = { IconBubble(Icons.Rounded.Key, container = scheme.primaryContainer, content = scheme.primary, size = 40) },
            modifier = if (onSetup != null) Modifier.clickable(onClick = onSetup) else Modifier,
        )
    }
}
