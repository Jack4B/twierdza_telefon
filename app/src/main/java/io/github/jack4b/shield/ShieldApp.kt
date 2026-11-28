package io.github.jack4b.shield

import android.app.Application
import android.content.Context
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.secrets.EncryptedApiKeyStore
import io.github.jack4b.shield.data.services.VirusTotalClient
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.link.DomainReputation
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.feature.links.LinkShieldToggle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Ręczne DI — wystarczające na tym etapie, bez dodatkowych bibliotek. */
class AppContainer(context: Context) {
    val applicationScope = CoroutineScope(SupervisorJob())
    val settingsRepository = SettingsRepository(context)
    val apiKeyStore: ApiKeyStore = EncryptedApiKeyStore(context)
    val virusTotalClient = VirusTotalClient()
    val linkShieldToggle = LinkShieldToggle(context, settingsRepository)

    // Etap 5: reputacja z Room (reguły użytkownika + feedy OpenPhish/URLhaus).
    val domainReputation: DomainReputation = DomainReputation.NONE
    val linkAnalyzer = LinkAnalyzer(domainReputation)
}

class ShieldApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.applicationScope.launch { container.apiKeyStore.load() }
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as ShieldApp).container
