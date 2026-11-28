package io.github.jack4b.shield

import android.app.Application
import android.content.Context
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.secrets.EncryptedApiKeyStore
import io.github.jack4b.shield.data.services.VirusTotalClient
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.call.CallScreeningEngine
import io.github.jack4b.shield.engine.link.DomainReputation
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import io.github.jack4b.shield.feature.calls.CallNotifier
import io.github.jack4b.shield.feature.calls.CountryCodeProvider
import io.github.jack4b.shield.feature.links.LinkShieldToggle
import io.github.jack4b.shield.feature.messages.MessageNotifier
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

    // Call Shield
    val database: ShieldDatabase by lazy { ShieldDatabase.create(context) }
    val callShieldRepository: CallShieldRepository by lazy {
        CallShieldRepository(database.callRules(), database.screenedCalls())
    }

    // Etap PhoneBlock: NumberReputation z lokalnej kopii bazy.
    val callScreeningEngine = CallScreeningEngine()
    val countryCodeProvider = CountryCodeProvider(context.applicationContext)
    val callNotifier = CallNotifier(context.applicationContext)

    // Message Shield
    val messageShieldRepository: MessageShieldRepository by lazy {
        MessageShieldRepository(database.screenedMessages(), database.messageRules())
    }
    val messageAnalyzer = MessageAnalyzer(linkAnalyzer)
    val messageNotifier = MessageNotifier(context.applicationContext)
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
