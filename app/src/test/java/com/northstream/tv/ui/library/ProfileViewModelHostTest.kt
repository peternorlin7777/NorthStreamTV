package com.northstream.tv.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 8.5.2 E: the lifetime of a profile's [ViewModelStore].
 *
 * The store is what the library ViewModel lives in. These tests are the mechanism the rest of the
 * phase relies on: one store per open profile, cleared (and its coroutines cancelled) the moment
 * the profile is left, a fresh ViewModel on the next visit, and no clearing while the profile is
 * still in use.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class ProfileViewModelHostTest {

    @get:Rule
    val compose = createComposeRule()

    private class ProbeViewModel : ViewModel() {
        var cleared = false
        var jobCancelled = false

        init {
            viewModelScope.launch {
                try {
                    awaitCancellation()
                } finally {
                    jobCancelled = true
                }
            }
        }

        override fun onCleared() {
            cleared = true
        }
    }

    private class ProbeFactory(
        private val created: MutableList<ProbeViewModel>,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val viewModel = ProbeViewModel()
            created += viewModel
            return viewModel as T
        }
    }

    /**
     * Waits for a condition on the test thread, idling Compose between attempts. `waitUntil` only
     * sleeps, so an effect that runs during a frame would never be applied.
     */
    private fun waitFor(timeoutMillis: Long = 10_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError("the condition was not met within ${timeoutMillis}ms")
            }
            compose.waitForIdle()
            Thread.sleep(10)
        }
    }

    /** ViewModelStore exposes no size; the map it holds is the store's content. */
    private fun viewModelCount(store: ViewModelStore): Int {
        val mapField = ViewModelStore::class.java.declaredFields
            .firstOrNull { Map::class.java.isAssignableFrom(it.type) }
            ?: error("ViewModelStore has no map field on this lifecycle version")
        mapField.isAccessible = true
        return (mapField.get(store) as Map<*, *>).size
    }

    @Test
    fun `a profile owns one view model and it is cleared when the profile is left`() {
        val created = mutableListOf<ProbeViewModel>()
        var shown by mutableStateOf(true)
        var owner: ViewModelStoreOwner? = null

        compose.setContent {
            if (shown) {
                ProfileViewModelHost("a") {
                    owner = LocalViewModelStoreOwner.current
                    val factory = remember { ProbeFactory(created) }
                    viewModel<ProbeViewModel>(key = "probe", factory = factory)
                }
            }
        }

        compose.waitForIdle()
        assertEquals("one view model for the open profile", 1, created.size)
        assertEquals(1, viewModelCount(owner!!.viewModelStore))
        assertFalse(created.single().cleared)

        val firstOwner = owner!!
        compose.runOnIdle { shown = false }
        waitFor { created.single().cleared && created.single().jobCancelled }
        assertEquals("the left profile keeps no view model", 0, viewModelCount(firstOwner.viewModelStore))

        compose.runOnIdle { shown = true }
        waitFor { created.size == 2 }
        assertNotSame("reopening the profile starts a fresh view model", created[0], created[1])
        assertNotSame("and its own store", firstOwner, owner)
        assertEquals(1, viewModelCount(owner!!.viewModelStore))
    }

    @Test
    fun `switching profile clears the profile that was left`() {
        val created = mutableListOf<ProbeViewModel>()
        var profile by mutableStateOf("a")
        var owner: ViewModelStoreOwner? = null

        compose.setContent {
            ProfileViewModelHost(profile) {
                owner = LocalViewModelStoreOwner.current
                val factory = remember { ProbeFactory(created) }
                viewModel<ProbeViewModel>(key = "probe", factory = factory)
            }
        }

        compose.waitForIdle()
        val ownerA = owner!!
        assertEquals(1, created.size)

        compose.runOnIdle { profile = "b" }
        waitFor { created.size == 2 && created[0].cleared }

        assertEquals("profile a keeps nothing", 0, viewModelCount(ownerA.viewModelStore))
        assertNotSame("profile b has its own store", ownerA, owner)
        assertEquals(1, viewModelCount(owner!!.viewModelStore))
        assertFalse("the open profile is alive", created[1].cleared)
    }

    @Test
    fun `rapid profile switches leave only the open profile's view model`() {
        val created = mutableListOf<ProbeViewModel>()
        var profile by mutableStateOf("a")
        var owner: ViewModelStoreOwner? = null

        compose.setContent {
            ProfileViewModelHost(profile) {
                owner = LocalViewModelStoreOwner.current
                val factory = remember { ProbeFactory(created) }
                viewModel<ProbeViewModel>(key = "probe", factory = factory)
            }
        }

        compose.waitForIdle()
        compose.runOnIdle { profile = "b" }
        compose.runOnIdle { profile = "a" }
        compose.runOnIdle { profile = "c" }
        compose.waitForIdle()

        assertEquals("one view model per visited profile", 4, created.size)
        assertEquals(
            "only the open profile's view model is alive",
            1,
            created.count { !it.cleared },
        )
        assertEquals(1, viewModelCount(owner!!.viewModelStore))
    }

    @Test
    fun `a configuration change keeps the open profile's view model`() {
        val created = mutableListOf<ProbeViewModel>()
        var shown by mutableStateOf(true)
        var keepOnDispose by mutableStateOf(true)
        var owner: ViewModelStoreOwner? = null

        compose.setContent {
            if (shown) {
                ProfileViewModelHost(
                    sourceId = "a",
                    keepStoreOnDispose = { keepOnDispose },
                ) {
                    owner = LocalViewModelStoreOwner.current
                    val factory = remember { ProbeFactory(created) }
                    viewModel<ProbeViewModel>(key = "probe", factory = factory)
                }
            }
        }

        compose.waitForIdle()
        val viewModel = created.single()
        val firstOwner = owner!!

        // The activity is recreated: its composition is disposed, the profile was not left.
        compose.runOnIdle { shown = false }
        compose.waitForIdle()
        assertFalse("a configuration change must not clear the profile", viewModel.cleared)
        assertEquals(1, viewModelCount(firstOwner.viewModelStore))

        // The recreated activity composes the same profile again.
        compose.runOnIdle { shown = true }
        compose.waitForIdle()
        assertEquals("the profile must not build a second view model", 1, created.size)
        assertSame(viewModel, created.single())
        assertSame("and the store is the retained one", firstOwner, owner)

        // A real navigation away still clears it.
        compose.runOnIdle { keepOnDispose = false }
        compose.runOnIdle { shown = false }
        waitFor { viewModel.cleared && viewModel.jobCancelled }
        assertEquals(0, viewModelCount(firstOwner.viewModelStore))
    }

    @Test
    fun `a player above the profile does not clear the profile's view model`() {
        val created = mutableListOf<ProbeViewModel>()
        var playing by mutableStateOf(false)

        compose.setContent {
            Box {
                ProfileViewModelHost("a") {
                    val factory = remember { ProbeFactory(created) }
                    viewModel<ProbeViewModel>(key = "probe", factory = factory)
                }
                // The player is an overlay owned by the shell; the library stays underneath.
                if (playing) BasicText("player")
            }
        }

        compose.waitForIdle()
        assertEquals(1, created.size)

        compose.runOnIdle { playing = true }
        compose.waitForIdle()
        compose.runOnIdle { playing = false }
        compose.waitForIdle()

        assertFalse("playback must not destroy the profile's view model", created.single().cleared)
        assertTrue("and not cancel its work", !created.single().jobCancelled)
        assertEquals(1, created.size)
    }
}
