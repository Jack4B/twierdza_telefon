package io.github.jack4b.shield.feature.adblock

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import io.github.jack4b.shield.appContainer
import kotlinx.coroutines.launch

/**
 * Przezroczysta aktywność 1-tap do szybkiego wznowienia blokera VPN (np. z powiadomienia
 * „Inny VPN rozłączony — dotknij, aby wznowić” lub kafelka na Starcie/Sieci).
 * Jeśli system nie wymaga ponownej zgody, uruchamia bloker natychmiast bez okna; jeśli wymaga —
 * pokazuje systemowe „OK” i od razu się zamyka.
 */
class VpnResumeActivity : ComponentActivity() {

    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startBlocker()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NotificationManagerCompat.from(this).cancel(ShieldVpnService.RESUME_NOTIFICATION_ID)
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent == null) {
            startBlocker()
            finish()
        } else {
            consent.launch(prepareIntent)
        }
    }

    private fun startBlocker() {
        val c = applicationContext.appContainer
        c.applicationScope.launch {
            c.adblockRepository.setEnabled(true)
            ShieldVpnService.start(applicationContext)
        }
    }

    companion object {
        fun intent(context: Context): Intent = Intent(context, VpnResumeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
