package io.github.jack4b.shield.feature.onboarding

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.data.feeds.FeedUpdateResult
import io.github.jack4b.shield.feature.adblock.ShieldVpnService
import io.github.jack4b.shield.feature.calls.rememberCallShieldAccess
import io.github.jack4b.shield.feature.messages.rememberMessageAccess
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

/** Stan kroków kreatora (dla zrzutów i testów — bez systemu). */
data class OnboardingState(
    val step: Int = 0,
    val downloading: Boolean = false,
    val downloaded: Int = 0,
    val downloadError: String? = null,
    val callRole: Boolean = false,
    val callRoleAvailable: Boolean = true,
    val messageAccess: Boolean = false,
    val notifications: Boolean = false,
    val adblock: Boolean = false,
)

data class OnboardingActions(
    val onNext: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onSkip: () -> Unit = {},
    val onRestore: () -> Unit = {},
    val onDownload: () -> Unit = {},
    val onCallRole: () -> Unit = {},
    val onMessageAccess: () -> Unit = {},
    val onNotifications: () -> Unit = {},
    val onAdblock: () -> Unit = {},
    val onFinish: (openTest: Boolean) -> Unit = {},
)

/** Kreator pierwszego uruchomienia: 4 kroki, każdy do pominięcia. */
@Composable
fun OnboardingScreen(onDone: (openTest: Boolean) -> Unit, onRestore: () -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(0) }
    var downloading by remember { mutableStateOf(false) }
    var downloaded by rememberSaveable { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val callAccess = rememberCallShieldAccess(onRoleGranted = { scope.launch { c.settingsRepository.updateCallPolicy { it.copy(enabled = true) } } })
    val messageAccess = rememberMessageAccess()
    var notifications by remember { mutableStateOf(notificationsGranted(context)) }
    var adblockOn by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        notifications = notificationsGranted(context)
        onPauseOrDispose {}
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifications = it }
    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) startAdblock(context) { adblockOn = true }
    }

    OnboardingContent(
        state = OnboardingState(step, downloading, downloaded, error, callAccess.roleHeld, callAccess.roleAvailable, messageAccess.granted, notifications, adblockOn),
        actions = OnboardingActions(
            onNext = { step = (step + 1).coerceAtMost(3) },
            onBack = { step = (step - 1).coerceAtLeast(0) },
            onSkip = { onDone(false) },
            onRestore = onRestore,
            onDownload = {
                downloading = true; error = null
                scope.launch {
                    // Bazy bez klucza — najważniejsze dla Polski. Zgoda = „używaj tej bazy”.
                    var ok = 0
                    for (src in listOf(FeedSource.CERT_POLSKA, FeedSource.KADHOSTS, FeedSource.HAGEZI)) {
                        when (val r = c.feedRepository.update(src, null)) {
                            is FeedUpdateResult.Success -> { ok++; c.settingsRepository.setServiceConsent(src.service, true) }
                            else -> error = "Nie udało się pobrać: ${src.service.displayName}" + ((r as? FeedUpdateResult.Failure)?.message?.let { " ($it)" } ?: "")
                        }
                    }
                    downloaded = ok
                    downloading = false
                }
            },
            onCallRole = callAccess.requestRole,
            onMessageAccess = messageAccess.openSettings,
            onNotifications = {
                if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else notifications = true
            },
            onAdblock = {
                val intent = VpnService.prepare(context)
                if (intent != null) vpnLauncher.launch(intent) else startAdblock(context) { adblockOn = true }
            },
            onFinish = { openTest -> onDone(openTest) },
        ),
    )
}

private fun startAdblock(context: android.content.Context, done: () -> Unit) {
    val c = context.appContainer
    c.applicationScope.launch {
        val repo = c.adblockRepository
        val s = repo.current()
        s.allLists.filter { it.id in s.lists && it.id !in repo.listStatus.value }.forEach { repo.download(it) }
        repo.setEnabled(true)
        ShieldVpnService.start(context.applicationContext)
    }
    done()
}

private fun notificationsGranted(context: android.content.Context) =
    Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

@Composable
fun OnboardingContent(state: OnboardingState, actions: OnboardingActions) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // Postęp: 4 kropki + „Pomiń”.
            Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                    repeat(4) { i ->
                        Surface(
                            shape = CircleShape,
                            color = if (i <= state.step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.size(if (i == state.step) 24.dp else 8.dp, 8.dp),
                        ) {}
                    }
                }
                if (state.step < 3) TextButton(onClick = actions.onSkip) { Text("Pomiń") }
            }
            AnimatedContent(state.step, label = "step", modifier = Modifier.weight(1f)) { step ->
                Column(
                    verticalArrangement = Arrangement.spacedBy(Spacing.l),
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen, vertical = Spacing.l),
                ) {
                    when (step) {
                        0 -> Welcome(actions)
                        1 -> Databases(state, actions)
                        2 -> Protection(state, actions)
                        else -> Ready(state, actions)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(Spacing.screen), horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                if (state.step > 0) TextButton(onClick = actions.onBack) { Text("Wstecz") }
                Box(Modifier.weight(1f))
                if (state.step < 3) {
                    Button(onClick = actions.onNext, modifier = Modifier.heightIn(min = 48.dp)) { Text("Dalej") }
                } else {
                    Button(onClick = { actions.onFinish(false) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Gotowe") }
                }
            }
        }
    }
}

@Composable
private fun Hero(icon: ImageVector, title: String, text: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.m), modifier = Modifier.fillMaxWidth()) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(88.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(46.dp)) }
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Welcome(actions: OnboardingActions) {
    Hero(Icons.Rounded.Shield, "Witaj w Tarczy", "Ochrona przed oszustwami, spamem i reklamami. Wszystko działa na Twoim telefonie — bez konta i bez wysyłania danych.")
    GroupCard {
        Feature(Icons.Rounded.Link, "Linki", "Sprawdza linki z SMS-ów, poczty i komunikatorów, zanim je otworzysz")
        Feature(Icons.Rounded.Call, "Połączenia", "Zatrzymuje spam i oszustów telefonicznych")
        Feature(Icons.Rounded.Sms, "Wiadomości", "Ostrzega przed „dopłatą do paczki”, BLIK-iem i fałszywym bankiem")
        Feature(Icons.Rounded.Block, "Reklamy", "Blokuje reklamy i trackery w aplikacjach (opcjonalnie)")
        Feature(Icons.Rounded.BugReport, "Skaner", "Wykrywa znane złośliwe aplikacje")
    }
    TextButton(onClick = actions.onRestore, modifier = Modifier.fillMaxWidth()) { Text("Masz kopię z poprzedniego telefonu? Przywróć") }
}

@Composable
private fun Feature(icon: ImageVector, title: String, text: String) {
    GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
            IconBubble(icon, size = 40)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Databases(state: OnboardingState, actions: OnboardingActions) {
    Hero(Icons.Rounded.CloudDownload, "Bazy oszustw", "CERT Polska, KAD i HaGeZi — ponad 300 tys. stron oszustów. Pobierane raz, potem odświeżane same przez Wi-Fi. Nic o Tobie nie jest wysyłane.")
    when {
        state.downloading -> {
            Text("Pobieram… (kilka sekund)", style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        state.downloaded > 0 -> Done("Pobrano ${state.downloaded} z 3 baz")
        else -> Button(onClick = actions.onDownload, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Pobierz bazy (ok. 7 MB)") }
    }
    state.downloadError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun Done(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Icon(Icons.Rounded.CheckCircle, null, tint = ShieldTheme.status.safe.content)
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Protection(state: OnboardingState, actions: OnboardingActions) {
    Hero(Icons.Rounded.Shield, "Włącz ochronę", "Każdy moduł prosi o jedną zgodę Androida. Możesz włączyć je teraz albo później na Pulpicie.")
    GroupCard {
        if (state.callRoleAvailable) PermissionRow(Icons.Rounded.Call, "Połączenia", "Rola „Identyfikacja rozmówcy i spam”", state.callRole, actions.onCallRole)
        PermissionRow(Icons.Rounded.Notifications, "Powiadomienia", "Ostrzeżenia i przycisk „Odblokuj”", state.notifications, actions.onNotifications)
        PermissionRow(Icons.Rounded.Sms, "Wiadomości", "Dostęp do powiadomień — tylko do sprawdzenia SMS-ów na telefonie", state.messageAccess, actions.onMessageAccess)
        PermissionRow(Icons.Rounded.Block, "Bloker reklam", "Lokalny VPN tylko dla DNS (opcjonalnie)", state.adblock, actions.onAdblock)
    }
    Text(
        "Wiadomości: jeśli przełącznik jest wyszarzony, otwórz Informacje o aplikacji → ⋮ → „Zezwól na ustawienia z ograniczeniami”.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun PermissionRow(icon: ImageVector, title: String, text: String, granted: Boolean, onClick: () -> Unit) {
    GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
            IconBubble(icon, size = 40)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (granted) Done("Włączone") else FilledTonalButton(onClick = onClick) { Text("Włącz") }
    }
}

@Composable
private fun Ready(state: OnboardingState, actions: OnboardingActions) {
    val count = listOf(true, state.callRole, state.messageAccess, state.adblock).count { it }
    Hero(Icons.Rounded.CheckCircle, "Gotowe!", "Aktywnych modułów: $count. Tarcza działa w tle — nie musisz jej otwierać. „Test działania” sprawdzi, czy wszystko działa na tym telefonie.")
    GroupCard {
        Feature(Icons.Rounded.Link, "Najszybciej", "Przytrzymaj link w SMS-ie → Udostępnij → Tarcza")
        Feature(Icons.Rounded.Shield, "Pulpit", "Stan ochrony, statystyki i szybkie sprawdzanie linków")
    }
    androidx.compose.material3.OutlinedButton(onClick = { actions.onFinish(true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text("Uruchom Test działania")
    }
}
