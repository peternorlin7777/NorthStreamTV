package com.northstream.tv.ui.components

import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.delay

/**
 * Requests focus once the target node is attached and laid out.
 *
 * `FocusRequester.requestFocus()` throws before the node is placed. The old startup code called
 * it from `LaunchedEffect(Unit)` and swallowed the exception with `runCatching`, so on Android TV
 * nothing was focused and the first D-pad press did nothing at all. Retrying across a few frames
 * makes the initial focus deterministic.
 */
suspend fun FocusRequester.requestFocusWhenReady(attempts: Int = 15): Boolean {
    repeat(attempts) {
        withFrameNanos { }
        val granted = runCatching { requestFocus() }.isSuccess
        if (granted) return true
        delay(16)
    }
    return false
}
