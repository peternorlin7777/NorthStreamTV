package com.northstream.tv.ui.mytv

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.R
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The MYTV phone Home screen with the "Fortsätt titta" rail switched on and off.
 *
 * With the rail switched off the resolved entries must not be drawn and must not count as Home
 * content: with nothing else in the profile the empty state is shown instead. With the rail on,
 * the saved film is back in the rail with the position it was saved at, and tapping it plays it.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w411dp-h891dp")
class MytvContinueWatchingTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val movie = Movie(id = "vod_501", name = "Testfilm", groupTitle = "Action")

    private val entry = ContinueWatchingEntry(
        key = "vod:vod_501",
        title = "Testfilm",
        positionMs = 600_000,
        durationMs = 3_600_000,
    )

    private val resume = MytvResume(
        key = entry.key,
        title = entry.title,
        subtitle = "",
        imageUrl = null,
        progress = entry.progress,
        movie = movie,
    )

    private fun setHome(
        show: Boolean,
        resumes: List<MytvResume>,
        onPlayMovie: (Movie) -> Unit = {},
    ) {
        compose.setContent {
            NorthStreamMobileTheme {
                MytvHomeScreen(
                    sourceName = "Testpanel",
                    live = Loadable.Ready(CatalogData(emptyList(), emptyList<Channel>())),
                    movies = Loadable.Ready(CatalogData(emptyList(), emptyList<Movie>())),
                    series = Loadable.Ready(CatalogData(emptyList(), emptyList<SeriesSummary>())),
                    favorites = emptySet(),
                    resumes = resumes,
                    showContinueWatching = show,
                    tmdbMovies = true,
                    tmdbSeries = true,
                    onTmdbMoviesChange = {},
                    onTmdbSeriesChange = {},
                    onOpenSettings = {},
                    onOpenSearch = {},
                    onPlayMovie = onPlayMovie,
                    onPlayChannel = {},
                    onOpenMovie = {},
                    onOpenSeries = {},
                    onResumeSeries = { _, _ -> },
                    onOpenLibrary = { _, _ -> },
                )
            }
        }
    }

    @Test
    fun `a hidden rail is not home content on a phone`() {
        setHome(show = false, resumes = listOf(resume))

        val emptyMessage = context.getString(R.string.mytv_home_empty)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(emptyMessage).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "the hidden rail must not be drawn",
            compose.onAllNodesWithText(context.getString(R.string.home_row_continue))
                .fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "a hidden entry must not be shown",
            compose.onAllNodesWithText("Testfilm").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun `the rail comes back with the saved position`() {
        val resolved = resolveMytvResumes(
            entries = listOf(entry),
            channels = emptyList(),
            movies = listOf(movie),
            series = emptyList(),
        )
        assertEquals("the saved film resolves against the catalog", 1, resolved.size)
        assertEquals(entry.progress, resolved.single().progress, 0.0001f)

        var played: Movie? = null
        setHome(show = true, resumes = resolved, onPlayMovie = { played = it })

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(context.getString(R.string.home_row_continue))
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("mytv_home").assertExists()
        assertTrue(
            "the saved film is shown again",
            compose.onAllNodesWithText("Testfilm").fetchSemanticsNodes().isNotEmpty(),
        )
        compose.onAllNodes(hasClickAction() and hasText("Testfilm", substring = true))[0]
            .performClick()
        compose.waitForIdle()
        assertEquals("tapping the rail card plays the saved film", movie, played)
    }
}
