package com.northstream.tv.playback.internal

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.northstream.tv.playback.NetworkAvailability
import com.northstream.tv.playback.NetworkStatus
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Watches the device's **default** network through [ConnectivityManager.NetworkCallback].
 *
 * Three details make this behave on a real TV box:
 *
 * - Only the default network is tracked. A Wi-Fi to mobile handover reports the new network as
 *   available and the old one as lost in either order; comparing against the tracked network means
 *   the late `onLost` of the old network cannot report "offline" while the new one works, and a
 *   duplicate `onAvailable` cannot produce a second event.
 * - `NET_CAPABILITY_INTERNET` alone is not enough: without `NET_CAPABILITY_VALIDATED` the network
 *   is reported as [NetworkAvailability.UNVALIDATED], so playback waits instead of reconnecting
 *   into a captive portal.
 * - The flow only changes when the value changes, so repeated capability callbacks do not wake the
 *   player up with the same state again and again.
 *
 * [close] unregisters the callback exactly once; it is safe to call more than once.
 */
class AndroidNetworkMonitor(
    context: Context,
    private val connectivity: ConnectivityManager = context.getSystemService(
        ConnectivityManager::class.java,
    ),
) : NetworkStatus, AutoCloseable {

    private val tracked = AtomicReference(connectivity.activeNetwork)
    private val closed = AtomicBoolean(false)

    /** Set by the first callback, so the initial read can never overwrite a newer state. */
    private val callbackDelivered = AtomicBoolean(false)
    private val mutableAvailability = MutableStateFlow(NetworkAvailability.OFFLINE)

    override val availability: StateFlow<NetworkAvailability> = mutableAvailability.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {

        override fun onAvailable(network: Network) {
            callbackDelivered.set(true)
            tracked.set(network)
            // Capabilities arrive in their own callback right after this one. Reporting "offline"
            // in between would make every handover look like a network loss for a moment.
            val capabilities = connectivity.getNetworkCapabilities(network) ?: return
            publish(capabilities.toAvailability())
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            callbackDelivered.set(true)
            // Capabilities for a network that is no longer the default say nothing about the
            // connection the app is about to use.
            if (tracked.get() != network) return
            publish(networkCapabilities.toAvailability())
        }

        override fun onLost(network: Network) {
            callbackDelivered.set(true)
            // The old network of a handover is lost after its replacement arrived: only the
            // tracked one may report the device as offline. The comparison is by value, because
            // Android may hand the same network to onLost as a different object; the swap itself
            // is then done on the current instance, so a concurrent handover still wins.
            val current = tracked.get() ?: return
            if (current != network) return
            if (tracked.compareAndSet(current, null)) publish(NetworkAvailability.OFFLINE)
        }

        override fun onUnavailable() {
            callbackDelivered.set(true)
            tracked.set(null)
            publish(NetworkAvailability.OFFLINE)
        }
    }

    init {
        // Register before reading: a network change between the read and the registration would
        // otherwise be missed, leaving the app on a status that is already wrong.
        connectivity.registerDefaultNetworkCallback(callback)
        // The current state is read afterwards, and only if no callback has already delivered a
        // newer one - a callback that overtook the read must never be overwritten by it.
        if (callbackDelivered.compareAndSet(false, true)) {
            tracked.set(connectivity.activeNetwork)
            mutableAvailability.value = availabilityOf(tracked.get())
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        connectivity.unregisterNetworkCallback(callback)
    }

    private fun publish(next: NetworkAvailability) {
        if (closed.get()) return
        if (mutableAvailability.value != next) mutableAvailability.value = next
    }

    private fun availabilityOf(network: Network?): NetworkAvailability {
        val capabilities = network?.let(connectivity::getNetworkCapabilities)
            ?: return NetworkAvailability.OFFLINE
        return capabilities.toAvailability()
    }
}

/** A network only counts as online when Android itself has validated it. */
private fun NetworkCapabilities.toAvailability(): NetworkAvailability = when {
    !hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> NetworkAvailability.OFFLINE
    hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> NetworkAvailability.ONLINE
    else -> NetworkAvailability.UNVALIDATED
}
