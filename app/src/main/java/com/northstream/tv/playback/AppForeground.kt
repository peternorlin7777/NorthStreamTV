package com.northstream.tv.playback

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Whether NorthStream TV is actually on screen, taken from the app's own process lifecycle.
 *
 * The media session has to answer one question before it runs a system command: is the viewer in
 * the app right now? A cached value captured when the session was built cannot answer that, and a
 * value the player screen sets for itself would be a guess about one screen rather than a fact about
 * the app. So the answer comes from the platform: [Application.ActivityLifecycleCallbacks] report
 * every activity of the process, and [isForeground] is true exactly while one of them is **resumed**.
 *
 * Resumed - not started - is deliberate. `onPause` arrives as soon as another app, the lock screen
 * or a system dialog takes the screen, whereas `onStop` can lag behind it; between those two events
 * the app is already in the background and must already refuse to start playback. Erring towards
 * "background" costs nothing, because pausing is always allowed.
 *
 * The tracker holds no suspension point and no coroutine: it is read synchronously from the session
 * callback, which runs on the application's main thread.
 */
class AppForegroundTracker : Application.ActivityLifecycleCallbacks {

    private val resumedActivities = mutableSetOf<Activity>()

    /** True while at least one activity of this process is resumed. */
    @Volatile
    var isForeground: Boolean = false
        private set

    /** Starts following [application]'s activities. Called once, from the application's `onCreate`. */
    fun attach(application: Application) {
        application.registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityResumed(activity: Activity) {
        resumedActivities += activity
        isForeground = true
    }

    override fun onActivityPaused(activity: Activity) {
        resumedActivities -= activity
        isForeground = resumedActivities.isNotEmpty()
    }

    override fun onActivityDestroyed(activity: Activity) {
        // An activity that goes away without a pause (a finished task, a crash-cleanup path) must
        // not leave the app "in the foreground" forever: the guard would then let a system play
        // start audio that nothing on screen can stop.
        resumedActivities -= activity
        isForeground = resumedActivities.isNotEmpty()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
}

/**
 * The process-wide answer to "is the app in the foreground?".
 *
 * There is exactly one process and therefore exactly one foreground state, so this is a singleton
 * on purpose rather than a value threaded through the player: the session, the engine and the UI
 * would otherwise all have to agree on a copy. It is attached by
 * [com.northstream.tv.NorthStreamApplication] and read by the session's background guard; nothing
 * else may write it.
 *
 * Tests never read it: they hand the guard their own answer, so no test depends on activity
 * lifecycle bookkeeping.
 */
object AppForeground {

    private val tracker = AppForegroundTracker()

    /** True while at least one activity of the app is resumed. */
    val isForeground: Boolean get() = tracker.isForeground

    /** Starts following [application]'s activities. */
    fun attach(application: Application) = tracker.attach(application)
}
