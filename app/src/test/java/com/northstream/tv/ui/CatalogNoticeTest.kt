package com.northstream.tv.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.R
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.data.model.Movie
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.CatalogPane
import com.northstream.tv.ui.library.CatalogUiState
import com.northstream.tv.ui.library.FavoriteKeys
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.movieSort
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import com.northstream.tv.ui.mytv.MytvCatalogScreen
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the catalog says above an incomplete list.
 *
 * Three states have to stay apart: a provider that has no films, a list cut short by the memory,
 * and a stored copy that answered after a failed download. The television pane and the phone's
 * MYTV catalog are both covered.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class CatalogNoticeTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val movie = Movie(id = "vod_1", name = "Testfilm", groupTitle = "Action", providerId = "1")

    @Test
    fun `tv names the memory when no rows were built`() {
        showTv(Loadable.Ready(CatalogData(emptyList(), emptyList<Movie>(), outOfMemory = true)))

        compose.onNodeWithText(context.getString(R.string.catalog_out_of_memory)).assertExists()
        compose.onNodeWithText("Inga filmer").assertDoesNotExist()
    }

    @Test
    fun `tv keeps a normal empty result normal`() {
        showTv(Loadable.Ready(CatalogData(emptyList(), emptyList<Movie>())))

        compose.onNodeWithText("Inga filmer").assertExists()
        compose.onNodeWithText(context.getString(R.string.catalog_out_of_memory)).assertDoesNotExist()
    }

    @Test
    fun `tv keeps the memory note when a filter hides every row`() {
        showTv(
            Loadable.Ready(CatalogData(emptyList(), listOf(movie), outOfMemory = true)),
            uiState = CatalogUiState(query = "zzz"),
        )
        // The rail filters on a background thread after a short debounce; wait for that result.
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Inga träffar").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithText(context.getString(R.string.catalog_out_of_memory)).assertExists()
        compose.onNodeWithText("Inga träffar").assertExists()
    }

    @Test
    fun `tv says when the stored catalog answered`() {
        showTv(Loadable.Ready(CatalogData(emptyList(), listOf(movie), servedFromCache = true)))

        compose.onNodeWithText(context.getString(R.string.catalog_saved_copy)).assertExists()
        compose.onNodeWithText(context.getString(R.string.catalog_out_of_memory)).assertDoesNotExist()
    }

    // --- the phone's MYTV catalog ---------------------------------------------------------------

    @Test
    fun `mobile names the memory when no rows were built`() {
        showMobile(Loadable.Ready(CatalogData(emptyList(), emptyList<Movie>(), outOfMemory = true)))

        compose.onNodeWithText(context.getString(R.string.catalog_out_of_memory)).assertExists()
        compose.onNodeWithText("Inga filmer").assertDoesNotExist()
    }

    @Test
    fun `mobile keeps a normal empty result normal`() {
        showMobile(Loadable.Ready(CatalogData(emptyList(), emptyList<Movie>())))

        compose.onNodeWithText("Inga filmer").assertExists()
        compose.onNodeWithText(context.getString(R.string.catalog_out_of_memory)).assertDoesNotExist()
    }

    @Test
    fun `mobile shows the memory and saved copy notes together`() {
        showMobile(
            Loadable.Ready(
                CatalogData(emptyList(), listOf(movie), outOfMemory = true, servedFromCache = true),
            ),
        )

        compose.onNodeWithText(context.getString(R.string.catalog_out_of_memory)).assertExists()
        compose.onNodeWithText(context.getString(R.string.catalog_saved_copy)).assertExists()
    }

    private fun showTv(
        state: Loadable<CatalogData<Movie>>,
        uiState: CatalogUiState = CatalogUiState(),
    ) {
        compose.setContent {
            NorthStreamTheme {
                CatalogPane(
                    title = "Filmer",
                    state = state,
                    emptyMessage = "Inga filmer",
                    favoriteScope = "vod",
                    groupScope = GroupScope.MOVIES,
                    favorites = FavoriteKeys.Empty,
                    onToggleFavorite = {},
                    onRetry = {},
                    itemKey = { it.id },
                    itemTitle = { it.name },
                    itemSubtitle = { it.groupTitle },
                    itemImage = { null },
                    itemGroup = { it.groupTitle },
                    onItemClick = {},
                    uiState = uiState,
                    onUiStateChange = {},
                )
            }
        }
    }

    private fun showMobile(state: Loadable<CatalogData<Movie>>) {
        compose.setContent {
            NorthStreamMobileTheme {
                MytvCatalogScreen<Movie>(
                    kindTitle = "Filmer",
                    state = state,
                    favorites = emptySet(),
                    groupScope = GroupScope.MOVIES,
                    selectedGroup = null,
                    onSelectGroup = {},
                    onToggleFavorite = {},
                    onOpenSearch = {},
                    onRetry = {},
                    itemKey = { it.id },
                    itemTitle = { it.name },
                    itemImage = { null },
                    itemGroup = { it.groupTitle },
                    sort = movieSort(ContentSort.DEFAULT),
                    onSortChange = {},
                    onItemClick = {},
                    emptyMessage = "Inga filmer",
                )
            }
        }
    }
}
