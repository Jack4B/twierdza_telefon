package io.github.jack4b.shield.feature.qr

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.feature.links.LinkInterceptActivity
import io.github.jack4b.shield.ui.theme.ShieldTheme

/** „Udostępnij zdjęcie lub zrzut ekranu → Sprawdź w Tarczy”: kod QR albo tekst wiadomości, odczyt na telefonie. */
class QrShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        if (uri == null) {
            finish()
            return
        }
        val flow = appContainer.settingsRepository.settings
        setContent {
            val s by flow.collectAsStateWithLifecycle(initialValue = AppSettings())
            ShieldTheme(s.themeMode, s.themePalette, s.dynamicColor, s.customAccentColor, s.amoledBlack) {
                QrScanScreen(
                    onBack = ::finish,
                    onCheckLink = { link ->
                        startActivity(
                            Intent(this, LinkInterceptActivity::class.java)
                                .setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link),
                        )
                        finish()
                    },
                    initial = uri,
                    onOpenScamGuide = {
                        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_GUIDE, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                        finish()
                    },
                )
            }
        }
    }
}
