package com.northstream.tv.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 8.5.2 E: the retained holder that gives the open profile its store.
 *
 * It is a ViewModel in the activity's store, which is what makes the open profile survive a
 * configuration change; these tests pin the rest of its contract — one profile at a time, cleared
 * on a real switch or when the profile is left, and cleared with the activity.
 */
class ProfileViewModelStoresTest {

    private class ProbeViewModel : ViewModel() {
        var cleared = false

        override fun onCleared() {
            cleared = true
        }
    }

    private fun put(owner: ProfileViewModelStoreOwner): ProbeViewModel =
        ProbeViewModel().also { owner.viewModelStore.put("probe", it) }

    private fun viewModelCount(store: ViewModelStore): Int {
        val mapField = ViewModelStore::class.java.declaredFields
            .firstOrNull { Map::class.java.isAssignableFrom(it.type) }
            ?: error("ViewModelStore has no map field on this lifecycle version")
        mapField.isAccessible = true
        return (mapField.get(store) as Map<*, *>).size
    }

    @Test
    fun `the same profile gets the same store again`() {
        val stores = ProfileViewModelStores()

        val first = stores.ownerFor("a")
        val second = stores.ownerFor("a")

        assertSame("the open profile must keep its store", first, second)
        assertSame(first.viewModelStore, second.viewModelStore)
    }

    @Test
    fun `a different profile clears the previous store`() {
        val stores = ProfileViewModelStores()
        val profileA = stores.ownerFor("a")
        val viewModel = put(profileA)

        val profileB = stores.ownerFor("b")

        assertNotSame(profileA, profileB)
        assertTrue("the left profile's view model is cleared", viewModel.cleared)
        assertEquals(0, viewModelCount(profileA.viewModelStore))
        assertEquals(0, viewModelCount(profileB.viewModelStore))
    }

    @Test
    fun `leaving the open profile clears its store`() {
        val stores = ProfileViewModelStores()
        val profileA = stores.ownerFor("a")
        val viewModel = put(profileA)

        stores.leave("a")

        assertTrue(viewModel.cleared)
        assertEquals(0, viewModelCount(profileA.viewModelStore))
        // Opening the profile again does not reuse the cleared store.
        assertNotSame(profileA, stores.ownerFor("a"))
    }

    @Test
    fun `leaving another profile does not touch the open one`() {
        val stores = ProfileViewModelStores()
        val profileA = stores.ownerFor("a")
        val viewModel = put(profileA)

        stores.leave("b")

        assertFalse("only the profile that is left is cleared", viewModel.cleared)
        assertSame(profileA, stores.ownerFor("a"))
        assertEquals(1, viewModelCount(profileA.viewModelStore))
    }

    @Test
    fun `showing the profile list frees whatever is still kept`() {
        val stores = ProfileViewModelStores()
        val profileA = stores.ownerFor("a")
        val viewModel = put(profileA)

        stores.leaveActive()

        assertTrue(viewModel.cleared)
        assertEquals(0, viewModelCount(profileA.viewModelStore))
        assertNotSame("the next visit starts from a new store", profileA, stores.ownerFor("a"))
    }

    @Test
    fun `the activity being finished clears the open profile`() {
        val activityStore = ViewModelStore()
        val stores = ProfileViewModelStores()
        activityStore.put("profile_view_model_stores", stores)
        val profileA = stores.ownerFor("a")
        val viewModel = put(profileA)

        // Finishing the activity clears its ViewModelStore, which clears the holder and the
        // profile store inside it.
        activityStore.clear()

        assertTrue(viewModel.cleared)
        assertEquals(0, viewModelCount(profileA.viewModelStore))
    }
}
