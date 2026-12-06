package com.northstream.tv.playback

import android.app.Activity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The app's real process lifecycle, which the media session's background guard asks before it runs
 * a system command.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppForegroundTest {

    private val tracker = AppForegroundTracker()

    private fun activity(): Activity = Robolectric.buildActivity(Activity::class.java).get()

    @Test
    fun `the app is in the foreground only while an activity is resumed`() {
        val activity = activity()
        assertFalse("nothing is on screen before an activity resumes", tracker.isForeground)

        tracker.onActivityResumed(activity)
        assertTrue(tracker.isForeground)

        // A pause - not a stop - is what happens the instant another app or the lock screen takes
        // the screen, so it is the point where the guard must already refuse to start playback.
        tracker.onActivityPaused(activity)
        assertFalse(tracker.isForeground)
    }

    @Test
    fun `a second resumed activity keeps the app in the foreground`() {
        val first = activity()
        val second = activity()

        tracker.onActivityResumed(first)
        tracker.onActivityResumed(second)
        tracker.onActivityPaused(first)
        assertTrue("one resumed activity is enough", tracker.isForeground)

        tracker.onActivityPaused(second)
        assertFalse(tracker.isForeground)
    }

    @Test
    fun `an activity that goes away without a pause does not keep the app in the foreground`() {
        val activity = activity()
        tracker.onActivityResumed(activity)

        tracker.onActivityDestroyed(activity)

        assertFalse(tracker.isForeground)
    }

    @Test
    fun `the application follows its own activities`() {
        // The application registers the tracker in onCreate; this is the wiring the session reads.
        assertFalse(AppForeground.isForeground)
        val controller = Robolectric.buildActivity(Activity::class.java).setup()

        assertTrue(AppForeground.isForeground)

        controller.pause()
        assertFalse(AppForeground.isForeground)
    }
}
