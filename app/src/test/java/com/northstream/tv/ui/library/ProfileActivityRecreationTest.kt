package com.northstream.tv.ui.library

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ActivityScenario
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Phase 8.5.2 E: a recreated activity is not the viewer leaving the profile.
 *
 * This is the host-level mechanism: [ProfileViewModelHost] keeps the profile's ViewModel in a
 * holder inside the activity's ViewModelStore, so disposing the composition for the recreation does
 * not clear it, and composing the same profile again gets the same instance back.
 *
 * The real app flow after a recreation is different: the shells keep their navigation in
 * `remember`, so a recreated activity composes the profile list and releases the retained store
 * (see `AppProfileRecreationTest`). This test therefore does not claim that the profile screen
 * survives a recreation, only that the host does not treat one as leaving.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class ProfileActivityRecreationTest {

    private class ProbeViewModel : ViewModel() {
        var cleared = false

        override fun onCleared() {
            cleared = true
        }
    }

    private class ProbeFactory(
        private val created: MutableList<ProbeViewModel>,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ProbeViewModel().also { created += it } as T
    }

    private fun pump(timeoutMillis: Long = 10_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError("the condition was not met within ${timeoutMillis}ms")
            }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    @Test
    fun `the host keeps the profile's view model when the same profile is composed again`() {
        val created = mutableListOf<ProbeViewModel>()
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)

        fun show() {
            scenario.onActivity { activity ->
                activity.setContent {
                    NorthStreamTheme {
                        ProfileViewModelHost("a") {
                            val factory = remember { ProbeFactory(created) }
                            viewModel<ProbeViewModel>(key = "probe", factory = factory)
                        }
                    }
                }
            }
            pump { created.isNotEmpty() }
        }

        try {
            show()
            val profileViewModel = created.single()

            // The activity is destroyed and created again, like a rotation.
            scenario.recreate()
            show()

            assertEquals("the profile must not build a second view model", 1, created.size)
            assertSame(profileViewModel, created.single())
            assertFalse("a configuration change must not clear the profile", profileViewModel.cleared)
        } finally {
            scenario.close()
        }
    }
}
