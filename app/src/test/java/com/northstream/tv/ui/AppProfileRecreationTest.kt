package com.northstream.tv.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.local.CatalogSection
import com.northstream.tv.data.local.CredentialCipher
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.model.StreamKind
import com.northstream.tv.ui.library.LibraryViewModel
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.ProfileViewModelStoreOwner
import com.northstream.tv.ui.library.ProfileViewModelStores
import com.northstream.tv.ui.library.workspaceKey
import com.northstream.tv.ui.theme.NorthStreamTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 8.5.2 E: the real app flow across an activity recreation.
 *
 * This drives the production shell (`NorthStreamApp` with a real `AppContainer` and real
 * navigation: profile list → library) through injected input, then destroys and recreates the
 * activity like the system does, and looks at what the app actually shows and which ViewModels
 * are still alive.
 *
 * The shells keep their navigation in `remember`, and remember does not survive an activity
 * recreation. So the recreated app composes the profile list; the list releases the retained
 * profile store, and the profile has to be opened again. That is exactly what the test documents:
 * the holder survives the recreation, the profile screen and its ViewModel do not.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class AppProfileRecreationTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** The app's own cipher never encrypts anything useful in a test, and no keystore is needed. */
    private val cipher = object : CredentialCipher {
        override fun encrypt(plain: String): String = plain

        override fun decrypt(stored: String): String = stored
    }

    private val profile = PlaylistSource(
        id = "profile_e",
        name = "Profil ETT",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val channel = Channel(
        id = "live_501",
        name = "Kanal ETT",
        streamUrl = "",
        groupTitle = "Live",
        sourceId = profile.id,
        providerId = "501",
    )

    private lateinit var container: AppContainer
    private lateinit var scenario: ActivityScenario<ComponentActivity>

    @Test
    fun `a recreated activity returns to the profile list and releases the retained profile`() {
        // 1–3: the app is started, the profile is opened and the library loads its live catalog
        // from the stored copy (no network: the channel can only come from the cache).
        compose.onNodeWithTag("source_${profile.id}").performTouchInput { click() }
        pump { holder().libraryViewModel() != null }

        val holderBefore = holder()
        val profileStoreBefore = checkNotNull(holderBefore.openStore())
        val viewModelBefore = checkNotNull(holderBefore.libraryViewModel())
        // Since phase 10.1 the host holds the workspace of a profile *and* its connection.
        assertEquals("the opened profile is active", profile.workspaceKey(), holderBefore.openId())
        waitFor("live ready") { viewModelBefore.live.value is Loadable.Ready }
        assertEquals(
            "the library really holds the catalog data",
            "Kanal ETT",
            (viewModelBefore.live.value as? Loadable.Ready)?.value?.items?.single()?.name,
        )
        // The channel really reaches the screen, not just the ViewModel state.
        compose.onNodeWithTag("rail_live").performTouchInput { click() }
        waitFor("channel on screen") {
            compose.onAllNodesWithText("Kanal ETT", substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        // 4–5: the activity is destroyed and created again, like a configuration change the
        // activity does not handle itself (density, font scale, locale, system recreation).
        scenario.recreate()

        // The holder lives in the activity's ViewModelStore, so it survives the destruction and so
        // does the open profile's store — the recreation itself is not treated as leaving.
        val holderAfterDestroy = holder()
        assertSame("the holder is retained", holderBefore, holderAfterDestroy)
        assertEquals("the profile's store is kept through the destroy", profile.workspaceKey(), holderAfterDestroy.openId())
        assertSame("and it is the same store", profileStoreBefore, holderAfterDestroy.openStore())

        // 6: the recreated activity composes the shell from scratch, exactly like MainActivity.
        showApp()
        compose.waitForIdle()

        // The shell's navigation is not restored: the viewer is back on the profile list.
        compose.onNodeWithTag("btn_add_xtream").assertExists()
        compose.onNodeWithTag("btn_demo").assertExists()

        // 7–10: the list branch calls ReleaseProfileViewModelStore(), so no profile is active, the
        // ViewModel and its catalogues are gone, and the store was freed after the destroy (the
        // assertions above prove it was still there before the new composition).
        assertNull("the profile list releases the retained profile", holderAfterDestroy.openId())
        assertTrue("the ViewModel and its catalogues are released", viewModels(profileStoreBefore).isEmpty())
        assertNull(holderAfterDestroy.libraryViewModel())

        // Opening the profile again builds a new ViewModel and reads the stored copy again.
        compose.onNodeWithTag("source_${profile.id}").performTouchInput { click() }
        pump { holder().libraryViewModel() != null }
        val viewModelAfter = checkNotNull(holder().libraryViewModel())
        assertEquals(profile.workspaceKey(), holder().openId())
        assertNotSame("a reopened profile does not reuse the released ViewModel", viewModelBefore, viewModelAfter)
        waitFor("live ready after reopening") { viewModelAfter.live.value is Loadable.Ready }
        assertEquals(
            "the stored copy is read again",
            "Kanal ETT",
            (viewModelAfter.live.value as? Loadable.Ready)?.value?.items?.single()?.name,
        )
    }

    @After
    fun tearDown() {
        scenario.close()
    }

    private fun showApp() {
        scenario.onActivity { activity ->
            activity.setContent {
                NorthStreamTheme { NorthStreamApp(container) }
            }
        }
    }

    private fun pump(timeoutMillis: Long = 10_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError("the condition was not met within ${timeoutMillis}ms")
            }
            compose.waitForIdle()
            Thread.sleep(10)
        }
    }

    /** [pump], but a timeout reports the library state and the composed tree. */
    private fun waitFor(what: String, timeoutMillis: Long = 10_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            if (System.currentTimeMillis() >= deadline) {
                val live = runCatching { holder().libraryViewModel()?.live?.value }.getOrNull()
                val tree = runCatching { compose.onRoot().printToString(maxDepth = 8) }.getOrNull()
                throw AssertionError("$what did not happen within ${timeoutMillis}ms (live=$live)\n$tree")
            }
            compose.waitForIdle()
            Thread.sleep(10)
        }
    }

    /** The open screen is state inside the shell, so the ViewModel holder is the observable part. */
    private fun holder(): ProfileViewModelStores {
        var store: ViewModelStore? = null
        scenario.onActivity { activity -> store = activity.viewModelStore }
        return viewModels(checkNotNull(store)).values
            .filterIsInstance<ProfileViewModelStores>()
            .single()
    }

    /** ViewModelStore exposes no iteration; the map it holds is the store's content. */
    private fun viewModels(store: ViewModelStore): Map<String, ViewModel> {
        val mapField = ViewModelStore::class.java.declaredFields
            .firstOrNull { Map::class.java.isAssignableFrom(it.type) }
            ?: error("ViewModelStore has no map field on this lifecycle version")
        mapField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        return mapField.get(store) as Map<String, ViewModel>
    }

    private fun openField(): java.lang.reflect.Field =
        ProfileViewModelStores::class.java.getDeclaredField("owner").apply { isAccessible = true }

    private fun idField(): java.lang.reflect.Field =
        ProfileViewModelStores::class.java.getDeclaredField("profileId").apply { isAccessible = true }

    private fun ProfileViewModelStores.openId(): String? = idField().get(this) as String?

    private fun ProfileViewModelStores.openStore(): ViewModelStore? =
        (openField().get(this) as ProfileViewModelStoreOwner?)?.viewModelStore

    private fun ProfileViewModelStores.libraryViewModel(): LibraryViewModel? =
        openStore()?.let { store ->
            viewModels(store).values.filterIsInstance<LibraryViewModel>().singleOrNull()
        }

    @Before
    fun setUp() {
        container = AppContainer(context, cipher)
        container.sourceStore.save(profile)
        // One stored live catalog so the library has real data without any network.
        runBlocking {
            container.catalogCache.write(
                source = profile,
                section = CatalogSection.LIVE,
                catalog = Catalog(
                    categories = listOf(Category(id = "live", name = "Live", kind = StreamKind.LIVE)),
                    items = listOf(channel),
                ),
                fetchedAtMillis = System.currentTimeMillis(),
                encode = { row -> encodeLive(row) },
            )
        }
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        showApp()
        compose.waitForIdle()
    }

    /**
     * The stored live row, in the columns `CatalogCache` reads back: id, name, provider reference,
     * group, logo, EPG id, provider id, channel number, kind and profile id.
     */
    private fun encodeLive(row: Channel): List<String?> = listOf(
        row.id,
        row.name,
        row.providerId,
        row.groupTitle,
        row.logoUrl,
        row.epgChannelId,
        row.providerId,
        row.number?.toString(),
        row.kind.name,
        row.sourceId,
    )
}
