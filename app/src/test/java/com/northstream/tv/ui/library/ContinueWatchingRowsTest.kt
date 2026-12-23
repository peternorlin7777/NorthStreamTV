package com.northstream.tv.ui.library

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Android TV home rows with the "Fortsätt titta" row switched off.
 *
 * A hidden row is not built at all: it is not home content, and the same saved position must come
 * back unchanged when the row is switched on again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class ContinueWatchingRowsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val movie = Movie(id = "vod_501", name = "Testfilm", groupTitle = "Action")

    private val resume = ContinueWatchingEntry(
        key = "vod:vod_501",
        title = "Testfilm",
        positionMs = 600_000,
        durationMs = 3_600_000,
    )

    private fun rows(show: Boolean) = buildHomeRows(
        context = context,
        source = source,
        channels = emptyList(),
        movies = listOf(movie),
        series = emptyList(),
        favorites = emptySet(),
        continueWatching = listOf(resume),
        showContinueWatching = show,
    )

    @Test
    fun `turning the row off hides it from the home rows`() {
        assertTrue(
            "a hidden row must not count as home content",
            rows(show = false).isEmpty(),
        )
    }

    @Test
    fun `turning the row on shows the same position again`() {
        val continueRow = rows(show = true).single { it.id == "continue" }

        assertEquals(listOf("vod:vod_501"), continueRow.cards.map { it.key })
        assertEquals("Testfilm", continueRow.cards.single().title)
        val progress = continueRow.cards.single().progress
        assertNotNull("a resumable card shows its progress", progress)
        assertEquals(1f / 6f, progress!!, 0.001f)
    }

    @Test
    fun `the home snapshot carries the row flag`() {
        val input = HomeRowsInput(
            source = source,
            channels = emptyList(),
            movies = listOf(movie),
            series = emptyList(),
            favorites = FavoriteKeys.Empty,
            continueWatching = listOf(resume),
            showContinueWatching = false,
        )

        assertTrue(buildHomeRowsFor(context, input).isEmpty())
    }
}
