package com.northstream.tv.playback.internal

import android.os.Handler
import android.os.Looper
import kotlin.random.Random

/**
 * Schedules one delayed action at a time, and can take it back.
 *
 * It exists so the engine's reconnect timer is testable without a real clock: production posts to
 * the main looper, tests hand in a recorder and fire the task themselves.
 */
interface ReconnectScheduler {
    fun postDelayed(delayMs: Long, block: () -> Unit)

    /** Cancels the scheduled action, if any. */
    fun cancelPending()
}

/** Main-thread implementation: at most one pending reconnect at a time. */
class HandlerReconnectScheduler(
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : ReconnectScheduler {

    private var pending: Runnable? = null

    override fun postDelayed(delayMs: Long, block: () -> Unit) {
        cancelPending()
        val runnable = Runnable {
            pending = null
            block()
        }
        pending = runnable
        handler.postDelayed(runnable, delayMs)
    }

    override fun cancelPending() {
        pending?.let(handler::removeCallbacks)
        pending = null
    }
}

/**
 * How many times a failed stream may be retried before the viewer is told, and how long to wait.
 *
 * Media3 has already retried the failed *load* several times on its own before a `PlaybackException`
 * reaches the engine: `DefaultLoadErrorHandlingPolicy` allows 3 attempts for on-demand and 6 for
 * progressive live, with its own backoff capped at 5 s. A reconnect here is therefore the last step,
 * not the first, and the numbers stay deliberately small so a broken channel cannot hammer the
 * provider.
 *
 * - Live: **2** reconnects, because a live hiccup is usually transient and a viewer expects the
 *   picture back without touching anything.
 * - On demand: **1** reconnect. A film that died at the same position twice is more likely gone than
 *   flaky, and the viewer can retry deliberately with the button.
 * - Delay: 1 s doubling per attempt, with ±20 % jitter so a provider restarting does not meet every
 *   box reconnecting in the same instant.
 */
class ReconnectPolicy(
    private val liveAttempts: Int = 2,
    private val onDemandAttempts: Int = 1,
    private val baseDelayMs: Long = 1_000L,
    private val jitterFraction: Double = 0.2,
) {

    fun maxAttempts(isLive: Boolean): Int = if (isLive) liveAttempts else onDemandAttempts

    /** Backoff for a 1-based [attempt]: 1 s, 2 s, 4 s… with jitter applied. */
    fun delayFor(attempt: Int): Long {
        val base = baseDelayMs shl (attempt - 1).coerceIn(0, 5)
        val jitter = (base * jitterFraction).toLong()
        return if (jitter <= 0L) base else base - jitter + Random.nextLong(2 * jitter + 1)
    }
}
