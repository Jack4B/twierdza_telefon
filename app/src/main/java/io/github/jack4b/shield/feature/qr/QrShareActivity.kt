package io.github.jack4b.shield.feature.qr

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import io.github.jack4b.shield.feature.links.LinkInterceptActivity
import kotlinx.coroutines.launch

/** „Udostępnij zdjęcie/zrzut ekranu → Sprawdź kod QR”: odczyt offline i arkusz sprawdzenia linku. */
class QrShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        if (uri == null) { finish(); return }
        lifecycleScope.launch {
            val text = QrDecoder.decode(this@QrShareActivity, uri)
            if (text == null) {
                Toast.makeText(this@QrShareActivity, getString(io.github.jack4b.shield.R.string.qr_5), Toast.LENGTH_LONG).show()
            } else {
                startActivity(
                    Intent(this@QrShareActivity, LinkInterceptActivity::class.java)
                        .setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                )
            }
            finish()
        }
    }
}
