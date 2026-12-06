package com.northstream.tv.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.playback.internal.AndroidNetworkMonitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

/**
 * The Android side of the network monitor (fas 8.3): the three states, a handover, and the
 * unregistration the app depends on to not leak a callback per visit to the player.
 *
 * Robolectric's `ConnectivityManager` lets the test deliver exactly the callbacks Android would, so
 * the machine's own connectivity is irrelevant.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AndroidNetworkMonitorTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val connectivity: ConnectivityManager =
        context.getSystemService(ConnectivityManager::class.java)
    private val shadow = shadowOf(connectivity)

    private fun registeredCallback(): ConnectivityManager.NetworkCallback =
        shadow.networkCallbacks.single()

    private val activeNetwork: Network get() = requireNotNull(connectivity.activeNetwork)

    private fun capabilities(validated: Boolean): NetworkCapabilities {
        val capabilities = ShadowNetworkCapabilities.newInstance()
        val shadowCapabilities = shadowOf(capabilities)
        shadowCapabilities.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (validated) {
            shadowCapabilities.addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
        return capabilities
    }

    @Test
    fun `losing the default network reports offline`() {
        val monitor = AndroidNetworkMonitor(context)

        registeredCallback().onLost(activeNetwork)

        assertEquals(NetworkAvailability.OFFLINE, monitor.availability.value)
        monitor.close()
    }

    @Test
    fun `a lost network is recognised even when Android passes another instance`() {
        val monitor = AndroidNetworkMonitor(context)
        registeredCallback().onCapabilitiesChanged(activeNetwork, capabilities(validated = true))
        // Android may deliver onLost for the same network id as a different object; identity is
        // not something the monitor may rely on, or a real loss would never be reported.
        val sameNetwork = ShadowNetwork.newInstance(shadowOf(activeNetwork).netId)
        assertNotSame(activeNetwork, sameNetwork)

        registeredCallback().onLost(sameNetwork)

        assertEquals(NetworkAvailability.OFFLINE, monitor.availability.value)
        monitor.close()
    }

    @Test
    fun `a network without validation is reported as unvalidated`() {
        val monitor = AndroidNetworkMonitor(context)

        registeredCallback().onCapabilitiesChanged(
            activeNetwork,
            capabilities(validated = false),
        )

        assertEquals(NetworkAvailability.UNVALIDATED, monitor.availability.value)
        monitor.close()
    }

    @Test
    fun `a validated network is reported as online`() {
        val monitor = AndroidNetworkMonitor(context)
        val network = activeNetwork

        registeredCallback().onCapabilitiesChanged(network, capabilities(validated = false))
        registeredCallback().onCapabilitiesChanged(network, capabilities(validated = true))

        assertEquals(NetworkAvailability.ONLINE, monitor.availability.value)
        monitor.close()
    }

    @Test
    fun `a handover does not report offline for the old network`() {
        val monitor = AndroidNetworkMonitor(context)
        val old = activeNetwork
        val replacement = ShadowNetwork.newInstance(99)
        registeredCallback().onCapabilitiesChanged(old, capabilities(validated = true))

        registeredCallback().onAvailable(replacement)
        registeredCallback().onCapabilitiesChanged(replacement, capabilities(validated = true))
        registeredCallback().onLost(old)

        assertEquals(
            "the late loss of the old network must not look like a disconnection",
            NetworkAvailability.ONLINE,
            monitor.availability.value,
        )
        monitor.close()
    }

    @Test
    fun `callbacks that arrive after close are ignored`() {
        val monitor = AndroidNetworkMonitor(context)
        val callback = registeredCallback()
        val before = monitor.availability.value

        monitor.close()
        callback.onLost(activeNetwork)

        assertEquals("a closed monitor must never update its status", before, monitor.availability.value)
    }

    @Test
    fun `opening and closing repeatedly leaves no callback registered`() {
        repeat(3) {
            val monitor = AndroidNetworkMonitor(context)
            assertTrue("each visit registers a callback", shadow.networkCallbacks.isNotEmpty())
            monitor.close()
            assertTrue(
                "leaving the player must leave nothing behind",
                shadow.networkCallbacks.isEmpty(),
            )
        }
    }

    @Test
    fun `the callback is unregistered and closing twice is harmless`() {
        val monitor = AndroidNetworkMonitor(context)
        assertTrue("the monitor must register a callback", shadow.networkCallbacks.isNotEmpty())

        monitor.close()
        assertTrue("closing must unregister the callback", shadow.networkCallbacks.isEmpty())

        monitor.close()
        assertTrue(shadow.networkCallbacks.isEmpty())
    }
}
