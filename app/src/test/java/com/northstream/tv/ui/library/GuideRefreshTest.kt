package com.northstream.tv.ui.library

import android.os.Looper
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.epg.GuideChannel
import com.northstream.tv.data.epg.GuideProgramme
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.epg.GuideWindow
import com.northstream.tv.data.model.Catalog
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.EpgEntry
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.model.XtreamAccount
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * When the workspace keeps its guide and when it fetches a new one (phase 10.5).
 *
 * A television that stays on used to keep the guide loaded when the profile was opened, so after a
 * day every programme had run out and nothing ever fetched new ones. These tests drive the real
 * ViewModel with an injectable clock and a repository that records every request.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GuideRefreshTest {

    private var now = 1_800_000_000_000L
    private val repository = RecordingGuideRepository()

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val channel = Channel(
        id = "xt_g1",
        name = "Guidekanal 1",
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/201.m3u8",
        groupTitle = "Grupp",
        sourceId = "xt",
        providerId = "201",
        epgChannelId = "kanal1.se",
    )

    private val secondChannel = channel.copy(
        id = "xt_g2",
        name = "Guidekanal 2",
        providerId = "202",
        epgChannelId = "kanal2.se",
    )

    init {
        repository.channels = listOf(channel, secondChannel)
    }

    private fun viewModel() = LibraryViewModel(source, repository) { now }

    /** Runs the ViewModel's coroutines: they resume on the main looper the platform provides. */
    private fun pumpUntil(message: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { message }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** A workspace whose live catalogue (and therefore the guide) is ready. */
    private fun readyViewModel(): LibraryViewModel {
        val viewModel = viewModel()
        pumpUntil("the live catalogue never arrived") { viewModel.live.value is Loadable.Ready }
        return viewModel
    }

    private fun loadedGuide(): LibraryViewModel {
        val viewModel = readyViewModel()
        viewModel.loadGuide()
        pumpUntil("the guide never arrived") { viewModel.guide.value is Loadable.Ready }
        return viewModel
    }

    private fun GuideResult.shownWindow(): GuideWindow =
        (this as GuideResult.Ready).let { GuideWindow(it.windowStartMillis, it.windowEndMillis) }

    // ------------------------------------------------------------------ freshness

    @Test
    fun `a fresh guide is not fetched again`() {
        val viewModel = loadedGuide()
        assertEquals(1, repository.guideCalls.size)

        viewModel.loadGuide()
        viewModel.loadGuide()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("a usable guide must not cost another request", 1, repository.guideCalls.size)
    }

    @Test
    fun `an expired window is fetched again, with force`() {
        val viewModel = loadedGuide()
        val first = (viewModel.guide.value as Loadable.Ready).value.shownWindow()

        // Nineteen hours later the loaded window is in the past.
        now += 19L * 60L * 60L * 1000L
        viewModel.loadGuide()
        pumpUntil("the expired guide was not fetched again") { repository.guideCalls.size == 2 }

        assertEquals("the provider cache must not answer with the old window", true, repository.guideCalls[1].force)
        assertEquals(GuideWindow.around(now).startMillis, repository.guideCalls[1].windowStartMillis)
        assertTrue(
            "the new window must start after the old one",
            repository.guideCalls[1].windowStartMillis > first.startMillis,
        )
    }

    @Test
    fun `a guide older than six hours is fetched again`() {
        val viewModel = loadedGuide()

        now += 7L * 60L * 60L * 1000L
        viewModel.loadGuide()
        pumpUntil("an old guide was not fetched again") { repository.guideCalls.size == 2 }

        assertEquals(
            "seven hours is far beyond the provider's ten minute cache, so no force is needed",
            false,
            repository.guideCalls[1].force,
        )
    }

    @Test
    fun `a missing guide is loaded on the first visit`() {
        val viewModel = readyViewModel()
        assertEquals(null, viewModel.guide.value)

        viewModel.loadGuide()
        pumpUntil("the first guide was not loaded") { viewModel.guide.value is Loadable.Ready }

        assertEquals(1, repository.guideCalls.size)
        assertEquals("nothing is cached on a first load", false, repository.guideCalls[0].force)
    }

    @Test
    fun `returning to the guide after a long time refreshes it`() {
        val viewModel = loadedGuide()

        // The section effect calls loadGuide() whenever the guide is opened again.
        now += 20L * 60L * 60L * 1000L
        viewModel.loadGuide()
        pumpUntil("re-entering the guide did not refresh it") { repository.guideCalls.size == 2 }

        assertTrue(repository.guideCalls[1].force)
    }

    // ------------------------------------------------------------------ boundaries of the rule

    @Test
    fun `the refresh boundary is thirty minutes before the window ends`() {
        val window = GuideWindow(startMillis = now, endMillis = now + 40L * 60L * 1000L)
        val boundary = window.endMillis - GUIDE_REFRESH_MARGIN_MS

        assertFalse(
            "one millisecond before the boundary the guide is still usable",
            guideNeedsRefresh(window, loadedAtMillis = now, nowMillis = boundary - 1),
        )
        assertTrue(
            "at the boundary the guide is refreshed",
            guideNeedsRefresh(window, loadedAtMillis = now, nowMillis = boundary),
        )
    }

    @Test
    fun `the six hour boundary is exact`() {
        val window = GuideWindow(startMillis = now, endMillis = now + 24L * 60L * 60L * 1000L)

        assertFalse(
            "just under six hours is still fresh",
            guideNeedsRefresh(window, loadedAtMillis = now, nowMillis = now + GUIDE_MAX_AGE_MS - 1),
        )
        assertTrue(
            "six hours is old enough",
            guideNeedsRefresh(window, loadedAtMillis = now, nowMillis = now + GUIDE_MAX_AGE_MS),
        )
    }

    @Test
    fun `a guide without a known window is always refreshed`() {
        assertTrue(guideNeedsRefresh(window = null, loadedAtMillis = now, nowMillis = now))
    }

    @Test
    fun `a clock that moves backwards does not refetch`() {
        val viewModel = loadedGuide()

        now -= 60L * 60L * 1000L
        viewModel.loadGuide()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("a backwards clock must not start a fetch loop", 1, repository.guideCalls.size)
        assertFalse(
            "a backwards clock only makes the guide look younger",
            guideNeedsRefresh(
                GuideWindow(now, now + 24L * 60L * 60L * 1000L),
                loadedAtMillis = now + 60L * 60L * 1000L,
                nowMillis = now,
            ),
        )
    }

    // ------------------------------------------------------------------ while it loads

    @Test
    fun `an expired guide stays on screen while it is fetched again`() {
        val viewModel = loadedGuide()
        val shown = viewModel.guide.value

        now += 19L * 60L * 60L * 1000L
        val gate = CompletableDeferred<Unit>()
        repository.gate = gate
        viewModel.loadGuide()
        shadowOf(Looper.getMainLooper()).idle()

        assertSame("the old rows must stay visible while the new ones load", shown, viewModel.guide.value)

        repository.gate = null
        gate.complete(Unit)
        pumpUntil("the new guide never arrived") { repository.guideCalls.size == 2 }
        pumpUntil("the new guide was not shown") {
            (viewModel.guide.value as? Loadable.Ready)?.value?.shownWindow()?.startMillis ==
                GuideWindow.around(now).startMillis
        }
        assertTrue("the refreshed guide replaces the old one", viewModel.guide.value !== shown)
    }

    @Test
    fun `two callers make one request`() {
        val viewModel = readyViewModel()
        val gate = CompletableDeferred<Unit>()
        repository.gate = gate

        viewModel.loadGuide()
        viewModel.loadGuide()
        viewModel.refreshGuide()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("one guide request at a time", 1, repository.guideCalls.size)

        repository.gate = null
        gate.complete(Unit)
        pumpUntil("the guide never arrived") { viewModel.guide.value is Loadable.Ready }
        assertEquals(1, repository.guideCalls.size)
    }

    @Test
    fun `a partial guide keeps the channels that have data`() {
        repository.channelsWithData = 1
        val viewModel = readyViewModel()

        viewModel.loadGuide()
        pumpUntil("the guide never arrived") { viewModel.guide.value is Loadable.Ready }

        val result = (viewModel.guide.value as Loadable.Ready).value as GuideResult.Ready
        assertEquals(1, result.channels.size)
        assertEquals(1, result.channelsWithoutEpg)
    }

    @Test
    fun `a failed load is not remembered as fresh`() {
        val viewModel = readyViewModel()
        repository.failNext = true
        viewModel.loadGuide()
        pumpUntil("the failure never arrived") {
            (viewModel.guide.value as? Loadable.Ready)?.value is GuideResult.Failed
        }

        viewModel.loadGuide()
        pumpUntil("a failed guide must be tried again") { repository.guideCalls.size == 2 }
    }

    // ------------------------------------------------------------------ channel epg race

    @Test
    fun `a stale channel epg cannot replace the newer selection`() {
        val viewModel = readyViewModel()
        val gate = CompletableDeferred<Unit>()
        repository.epgGates[channel.id] = gate

        viewModel.selectGuideChannel(channel)
        viewModel.selectGuideChannel(secondChannel)
        pumpUntil("the second channel's epg never arrived") { viewModel.epg.value is Loadable.Ready }
        assertEquals(
            "the newer selection is shown",
            secondChannel.id,
            (viewModel.epg.value as Loadable.Ready).value.channel.id,
        )

        repository.epgGates.clear()
        gate.complete(Unit)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(
            "a slow answer for the channel the viewer left must be ignored",
            secondChannel.id,
            (viewModel.epg.value as Loadable.Ready).value.channel.id,
        )
    }

    // ------------------------------------------------------------------ isolation

    @Test
    fun `every workspace keeps its own guide freshness`() {
        val first = loadedGuide()

        // A second profile is opened: its own window and its own loaded time.
        now += 19L * 60L * 60L * 1000L
        val second = readyViewModel()
        second.loadGuide()
        pumpUntil("the second workspace never loaded its guide") { repository.guideCalls.size == 2 }

        val secondGuide = second.guide.value
        assertTrue(secondGuide is Loadable.Ready)

        // The first workspace refreshes; the second one is untouched by it.
        first.loadGuide()
        pumpUntil("the first workspace did not refresh") { repository.guideCalls.size == 3 }

        assertSame("the other workspace keeps its own guide", secondGuide, second.guide.value)
    }

    /** Records every guide request and can hold one open, fail it, or answer partially. */
    private class RecordingGuideRepository : ContentRepository {
        class GuideCall(
            val windowStartMillis: Long,
            val windowEndMillis: Long,
            val force: Boolean,
        )

        val guideCalls = mutableListOf<GuideCall>()
        val epgCalls = mutableListOf<String>()
        val epgGates = mutableMapOf<String, CompletableDeferred<Unit>>()

        var channels: List<Channel> = emptyList()
        var channelsWithData = Int.MAX_VALUE
        var gate: CompletableDeferred<Unit>? = null
        var failNext = false

        override suspend fun live(source: PlaylistSource) = Playlist(
            sourceId = source.id,
            categories = listOf(Category("group", "Grupp")),
            channels = channels,
        )

        override suspend fun movies(source: PlaylistSource) = Catalog(emptyList(), emptyList<Movie>())

        override suspend fun series(source: PlaylistSource) =
            Catalog(emptyList(), emptyList<SeriesSummary>())

        override suspend fun seriesDetail(
            source: PlaylistSource,
            seriesId: String,
            fallbackName: String,
        ): SeriesDetail = SeriesDetail(id = seriesId, name = fallbackName)

        override suspend fun epg(source: PlaylistSource, channel: Channel, limit: Int): List<EpgEntry> {
            epgCalls += channel.id
            epgGates[channel.id]?.await()
            return emptyList()
        }

        override suspend fun account(source: PlaylistSource) =
            XtreamAccount(username = "testuser", status = "Active", isActive = true)

        override suspend fun guide(
            source: PlaylistSource,
            channels: List<Channel>,
            windowStartMillis: Long,
            windowEndMillis: Long,
            force: Boolean,
        ): GuideResult {
            guideCalls += GuideCall(windowStartMillis, windowEndMillis, force)
            gate?.await()
            if (failNext) {
                failNext = false
                return GuideResult.Failed(
                    com.northstream.tv.core.UserMessage(com.northstream.tv.R.string.guide_error_network),
                )
            }
            val withData = channels.take(channelsWithData).map { channel ->
                GuideChannel(
                    channel = channel,
                    programmes = listOf(
                        GuideProgramme(
                            id = "p_${channel.id}",
                            channelId = channel.epgChannelId.orEmpty(),
                            title = "Program ${channel.name}",
                            description = "",
                            startMillis = windowStartMillis + 60L * 60L * 1000L,
                            endMillis = windowStartMillis + 120L * 60L * 1000L,
                        ),
                    ),
                )
            }
            return GuideResult.Ready(
                channels = withData,
                windowStartMillis = windowStartMillis,
                windowEndMillis = windowEndMillis,
                channelsWithoutEpg = (channels.size - withData.size).coerceAtLeast(0),
            )
        }
    }
}
