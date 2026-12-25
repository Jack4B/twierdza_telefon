package io.github.jack4b.shield.feature.adblock

import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.adblock.VpnStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowVpnService

/** Usługa blokera, gdy połączenie ma inny VPN: ma czekać, a nie kończyć pracę. */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [VpnStandbyTest.RefusingBuilder::class])
class VpnStandbyTest {
    /** System odmawia tunelu (`establish()` = null), tak jak wtedy, gdy połączenie należy do innej aplikacji. */
    @Implements(VpnService.Builder::class)
    class RefusingBuilder {
        @RealObject lateinit var real: VpnService.Builder

        @Implementation fun addDnsServer(address: String): VpnService.Builder = real
        @Implementation fun addAddress(address: String, prefix: Int): VpnService.Builder = real
        @Implementation fun addRoute(address: String, prefix: Int): VpnService.Builder = real
        @Implementation fun establish(): ParcelFileDescriptor? = null
    }

    private val app: ShieldApp = ApplicationProvider.getApplicationContext()
    private val c get() = app.container
    private val status get() = c.adblockRuntime.state.value.status
    private val other: Network = ShadowNetwork.newInstance(77)
    private lateinit var service: ServiceController<ShieldVpnService>

    @Before
    fun setUp() {
        ShadowVpnService.setPrepareResult(null)
        runBlocking { c.adblockRepository.setEnabled(true) }
        service = Robolectric.buildService(ShieldVpnService::class.java).create()
    }

    @After
    fun tearDown() {
        service.destroy()
        otherVpn(false)
        runBlocking { c.adblockRepository.setEnabled(false) }
    }

    private fun otherVpn(on: Boolean) {
        val cm = shadowOf(app.getSystemService(ConnectivityManager::class.java))
        if (on) {
            val caps = ShadowNetworkCapabilities.newInstance()
            shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            cm.addNetwork(other, null)
            cm.setNetworkCapabilities(other, caps)
        } else {
            cm.removeNetwork(other)
        }
    }

    private fun waitFor(what: String, ms: Long = 15_000, check: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!check()) {
            if (System.currentTimeMillis() > end) throw AssertionError("$what; stan: ${c.adblockRuntime.state.value.status}")
            Thread.sleep(20)
        }
    }

    private val stopped get() = shadowOf(service.get()).isStoppedBySelf

    @Test
    fun `przywrocona przez system podczas innego VPN czeka zamiast zglaszac blad`() {
        otherVpn(true)
        // Bez intencji: tak system uruchamia usługę po zamknięciu procesu (START_STICKY).
        service.get().onStartCommand(null, 0, 1)
        waitFor("gotowość") { status == VpnStatus.STANDBY }
        Thread.sleep(300)
        assertEquals(VpnStatus.STANDBY, status)
        assertFalse(stopped)
    }

    @Test
    fun `odmowa tunelu nie konczy uslugi`() {
        service.get().onStartCommand(Intent(), 0, 1)
        waitFor("gotowość") { status == VpnStatus.STANDBY }
        assertFalse(stopped)
        assertTrue(runBlocking { c.adblockRepository.current().enabled })
    }

    @Test
    fun `przejecie przez wolno laczacy sie VPN nie wylacza blokera`() {
        // Zgoda przepadła, a tunel tamtego VPN-u jeszcze nie powstał: do 6.1.0 po 2,5 s bloker wyłączał się na stałe.
        ShadowVpnService.setPrepareResult(Intent("zgoda"))
        service.get().onRevoke()
        Thread.sleep(3_500)
        assertEquals(VpnStatus.STANDBY, status)
        assertFalse(stopped)
        assertTrue(runBlocking { c.adblockRepository.current().enabled })
    }

    @Test
    fun `wylacznik dziala takze w gotowosci`() {
        otherVpn(true)
        service.get().onRevoke()
        waitFor("gotowość") { status == VpnStatus.STANDBY }
        c.adblockRuntime.requestStop()
        waitFor("wyłączenie") { status == VpnStatus.OFF && stopped }
    }

    @Test
    fun `straznik uruchamia wylacznie bloker ktory mial dzialac`() {
        service.destroy()
        do { val old = shadowOf(app).nextStartedService } while (old != null)
        runBlocking { VpnKeeper.restoreIfStopped(app) }
        assertEquals(ShieldVpnService.ACTION_RESUME, shadowOf(app).nextStartedService?.action)

        runBlocking { c.adblockRepository.setEnabled(false); VpnKeeper.restoreIfStopped(app) }
        assertNull(shadowOf(app).nextStartedService)

        // Bez zgody na VPN nic nie zrobi sam: czeka powiadomienie, a nie pętla prób.
        ShadowVpnService.setPrepareResult(Intent("zgoda"))
        runBlocking { c.adblockRepository.setEnabled(true); VpnKeeper.restoreIfStopped(app) }
        assertNull(shadowOf(app).nextStartedService)
        service = Robolectric.buildService(ShieldVpnService::class.java).create()
    }
}
