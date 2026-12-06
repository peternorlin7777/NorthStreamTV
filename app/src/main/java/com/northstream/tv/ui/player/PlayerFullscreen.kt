package com.northstream.tv.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Real fullscreen for touch devices: hides the status and navigation bars, draws edge to edge,
 * and locks playback to landscape so the picture uses the whole panel.
 *
 * Everything is undone in `onDispose`, which is what keeps the rest of the app (catalogue, guide,
 * settings) untouched once playback ends: orientation goes back to whatever the activity had and
 * the system bars come back.
 *
 * [enabled] is false on a television. A TV is already immersive and landscape-locked by
 * `MainActivity`; running this there would show the bars again when playback closes and would
 * fight the activity's own `requestedOrientation`.
 *
 * Setting `requestedOrientation` does **not** recreate the activity, because the manifest already
 * declares `orientation|screenSize|screenLayout|smallestScreenSize|uiMode` in `configChanges`.
 * That is what keeps the same player instance — and therefore the position — across rotation.
 */
@Composable
fun PlayerFullscreen(enabled: Boolean) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    DisposableEffect(activity, enabled) {
        if (!enabled || activity == null) return@DisposableEffect onDispose {}

        val window = activity.window
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        val previousOrientation = activity.requestedOrientation

        WindowCompat.setDecorFitsSystemWindows(window, false)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        onDispose {
            activity.requestedOrientation = previousOrientation
            // An activity that is already gone - the player was open when the window was torn down -
            // has no insets controller left to restore, and talking to it can only crash.
            if (!activity.isDestroyed) {
                WindowCompat.setDecorFitsSystemWindows(window, true)
                controller.show(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            }
        }
    }
}

/** Finds the hosting activity from a (possibly wrapped) context. */
internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
