package com.northstream.tv.playback

import java.util.concurrent.atomic.AtomicInteger

/**
 * Pauses the viewer made **outside** the app: on a lock screen, on the media notification, from a
 * Bluetooth remote or a headset button.
 *
 * The overlay's own pause has a home already - `PlaybackController.togglePlay()` - but a pause from
 * Android's media system is applied to the player directly, by Media3, so the controller would never
 * learn about it. Without that, the controller's "the system paused this, so returning may resume it"
 * bookkeeping would treat the viewer's own pause as its own and start the stream again the moment the
 * app came back. This is the one fact that has to cross that gap, so it gets a tiny object both
 * sides share instead of a new coupling between the session and the UI.
 *
 * A counter rather than a flag: the controller compares the value it saw when it paused, so a pause
 * that arrived before the app stopped (and a repeated press on the same button) are both harmless.
 * It is written from the app's main thread and read from the same thread; the atomic is there so the
 * class cannot be wrong if that ever changes.
 */
class ViewerPauseRequests {

    private val requests = AtomicInteger()

    /** How many pauses the viewer has asked for outside the app. */
    val count: Int get() = requests.get()

    /** Records one viewer pause. Called by the media session's background guard. */
    fun record() {
        requests.incrementAndGet()
    }
}
