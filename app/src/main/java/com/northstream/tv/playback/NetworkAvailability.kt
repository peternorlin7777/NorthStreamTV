package com.northstream.tv.playback

import kotlinx.coroutines.flow.StateFlow

/**
 * Whether the device can reach the internet right now, as far as Android can tell.
 *
 * The three values are deliberately separate: a Wi-Fi network that has just come up but has not
 * passed Android's validation check usually cannot play a stream yet, and telling the viewer
 * "no connection" for those few seconds would be just as wrong as trying to reconnect.
 */
enum class NetworkAvailability {
    /** No default network at all: Wi-Fi is off, the cable is out, mobile data is disabled. */
    OFFLINE,

    /**
     * A default network exists and claims `NET_CAPABILITY_INTERNET`, but Android has not validated
     * it (yet). A captive portal or a Wi-Fi network without upstream connectivity looks like this.
     */
    UNVALIDATED,

    /** A validated default network: Android has confirmed that the internet actually works. */
    ONLINE,
}

/**
 * The app's view of [NetworkAvailability], as an observable current value.
 *
 * The engine and the UI never touch `ConnectivityManager` themselves: production hands in
 * [com.northstream.tv.playback.internal.AndroidNetworkMonitor], tests hand in a fake backed by a
 * `MutableStateFlow` and drive the transitions deterministically.
 */
interface NetworkStatus {
    /** The current availability; always carries a value, never waits for a callback to start. */
    val availability: StateFlow<NetworkAvailability>
}
