package io.github.jack4b.shield.feature.adblock

import io.github.jack4b.shield.R
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppEntry(
    val packageName: String,
    val label: String,
    val system: Boolean,
    val icon: ImageBitmap?,
    val androidCategory: Int = ApplicationInfo.CATEGORY_UNDEFINED,
)

enum class AppMode(@androidx.annotation.StringRes val label: Int) {
    FILTERED(R.string.mode_filtered),
    WIFI_ONLY(R.string.mode_wifi_only),
    BYPASS(R.string.mode_bypass),
    BLOCKED(R.string.mode_blocked),
}


data class AppsActions(
    val onMode: (String, AppMode) -> Unit = { _, _ -> },
    val onUnblockFor: (String, Int) -> Unit = { _, _ -> },
    /** Szybkie przełączenie zapory przy zgaszonym ekranie dla pojedynczej aplikacji. */
    val onScreenOff: (String, Boolean) -> Unit = { _, _ -> },
    /** Hurtowe przełączenie zapory przy zgaszonym ekranie (np. cała kategoria Zakupy). */
    val onBulkScreenOff: (Collection<String>, Boolean) -> Unit = { _, _ -> },
    /** Hurtowe włączenie/wyłączenie trybu „Tylko Wi-Fi” dla kategorii aplikacji. */
    val onBulkWifiOnly: (Collection<String>, Boolean) -> Unit = { _, _ -> },
    /** Hurtowe włączenie/wyłączenie pomijania filtra („Omiń filtr”) dla kategorii aplikacji. */
    val onBulkBypass: (Collection<String>, Boolean) -> Unit = { _, _ -> },
    /** Szczegóły aplikacji (sekcja Sieć); null = wiersz nie jest klikalny. */
    val onOpenApp: ((String) -> Unit)? = null,
)

/** Lista aplikacji z katalogu (zapisanego na dysku, odświeżanego w tle) — bez ikon, te ładuje [io.github.jack4b.shield.data.apps.AppIcon]. */
internal fun io.github.jack4b.shield.data.apps.AppCatalog.App.toEntry() = AppEntry(packageName, label, system, null, androidCategory)

