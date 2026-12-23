package com.northstream.tv.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.R
import com.northstream.tv.core.UserMessage
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.CatalogRefresh
import com.northstream.tv.ui.library.CatalogSort
import com.northstream.tv.ui.library.CatalogUiState
import com.northstream.tv.ui.library.FavoriteKeys
import com.northstream.tv.ui.library.LivePane
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Fas 12.9.3C (V3): the focus on "Update now" while a catalogue download runs.
 *
 * Two things used to take the focus away. The button was disabled while the download ran, and a
 * disabled `clickable` is not a focus target. And the download replaces the whole column with the
 * loading pane, so the button left the tree. Either way Compose picked the nearest node, which is
 * Home in the rail, and the focus never came back.
 *
 * The pane is rendered in the geometry of a 1920x1080 television at density 320 (960x540 dp).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w960dp-h540dp")
class LiveRefreshFocusTest {

    @get:Rule
    val compose = createComposeRule()

    private val groups = (1..4).map { "Grupp %02d".format(it) }

    private val channels = listOf(
        channel("xt_1", "Svensk TV 1", 1),
        channel("xt_2", "Svensk TV 2", 2),
    )

    private fun channel(id: String, name: String, number: Int) = Channel(
        id = id,
        name = name,
        streamUrl = "http://panel.example:8080/live/testuser/synthetic-pass/$number.m3u8",
        groupTitle = groups.first(),
        sourceId = "xt",
        providerId = number.toString(),
        epgChannelId = "$id.se",
        number = number,
    )

    private val ready = Loadable.Ready(
        CatalogData(
            categories = groups.map { Category(it, it) },
            items = channels,
        ),
    )

    /** The download state the test drives, so "busy" can start and stop like the real one. */
    private val busy = mutableStateOf(false)
    private val state = mutableStateOf<Loadable<CatalogData<Channel>>>(ready)
    private var starts = 0

    /** True when the refresh should also blank the column, the way the real load does. */
    private var blankOnRefresh = true

    private val button = "live_refresh_catalog"
    private val loading = "live_loading"
    private val retry = "btn_retry"

    /** Where the viewer can put the focus instead of the loading status. */
    private enum class Rail { None, Left, Above }

    private fun label(res: Int): String =
        ApplicationProvider.getApplicationContext<Context>().getString(res)

    private fun setLive(rail: Rail = Rail.None) {
        compose.setContent {
            NorthStreamTheme {
                Box(
                    modifier = Modifier
                        .size(width = 960.dp, height = 540.dp)
                        .testTag("pane"),
                ) {
                    // The rail of the real screen, or its top bar: the place the viewer can send
                    // the focus to while a download runs.
                    if (rail != Rail.None) {
                        Box(
                            modifier = Modifier
                                .align(
                                    if (rail == Rail.Left) Alignment.CenterStart else Alignment.TopCenter,
                                )
                                .size(width = 120.dp, height = 60.dp)
                                .testTag("nav_target")
                                .clickable { },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = if (rail == Rail.Left) 140.dp else 0.dp,
                                top = if (rail == Rail.Above) 70.dp else 0.dp,
                            ),
                    ) {
                    LivePane(
                        state = state.value,
                        guide = null,
                        favorites = FavoriteKeys.Empty,
                        uiState = CatalogUiState(),
                        onUiStateChange = {},
                        onToggleFavorite = {},
                        onPlay = { _, _ -> },
                        onRetry = {
                            starts++
                            busy.value = true
                            if (blankOnRefresh) state.value = Loadable.Loading
                        },
                        onOpenGuide = {},
                        refresh = CatalogRefresh(
                            available = true,
                            busy = busy.value,
                            onRefresh = {
                                starts++
                                busy.value = true
                                if (blankOnRefresh) state.value = Loadable.Loading
                            },
                        ),
                        sort = CatalogSort<Channel>(title = { it.name }),
                    )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** A real D-pad press on the node that has the focus. */
    private fun pressOn(tag: String, key: Key) {
        compose.onNodeWithTag(tag).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun assertNotFocused(tag: String, why: String) {
        assertTrue(
            why,
            runCatching { compose.onNodeWithTag(tag).assertIsFocused() }.isFailure,
        )
    }

    private fun focusUpdate() {
        compose.onNodeWithTag(button).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag(button).assertIsFocused()
    }

    private fun finishRefresh() {
        state.value = ready
        busy.value = false
        compose.waitForIdle()
    }

    private fun failRefresh() {
        state.value = Loadable.Failed(UserMessage(R.string.live_error))
        busy.value = false
        compose.waitForIdle()
    }

    /** 1. The button holds the focus before anything happens. */
    @Test
    fun updateNowHasTheFocusBeforeThePress() {
        setLive()
        focusUpdate()

        compose.onNodeWithTag(button).assertIsFocused()
        compose.onNodeWithTag(button).assertTextContains(label(R.string.update_now))
    }

    /** 2. A download that keeps the rows on screen leaves the focus on the button. */
    @Test
    fun theFocusStaysOnTheButtonWhileTheRowsStay() {
        blankOnRefresh = false
        setLive()
        focusUpdate()

        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()

        assertEquals("uppdateringen ska ha startat en gång", 1, starts)
        compose.onNodeWithTag(button).assertIsFocused()
        compose.onNodeWithTag(button).assertTextContains(label(R.string.updating))
    }

    /** 3. When the column is replaced by the loading pane, the status holds the focus. */
    @Test
    fun theLoadingStatusHoldsTheFocusWhileTheColumnIsGone() {
        setLive()
        focusUpdate()

        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()

        compose.onNodeWithTag(loading).assertIsFocused()
    }

    /** 4. When the answer arrives the focus is back on Update now. */
    @Test
    fun theFocusReturnsToTheButtonWhenTheDownloadEnds() {
        setLive()
        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()

        finishRefresh()

        compose.onNodeWithTag(button).assertIsFocused()
        compose.onNodeWithTag(button).assertTextContains(label(R.string.update_now))
    }

    /** 5. A failed download puts the focus on Try again, and that retry works. */
    @Test
    fun aFailedDownloadFocusesTryAgainAndAllowsAnotherTry() {
        setLive()
        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()

        failRefresh()

        compose.onNodeWithTag(retry).assertIsFocused()
        compose.onNodeWithTag(retry).performClick()
        compose.waitForIdle()

        assertEquals("försök igen ska starta en ny uppdatering", 2, starts)
        compose.onNodeWithTag(loading).assertIsFocused()

        finishRefresh()
        compose.onNodeWithTag(button).assertIsFocused()
    }

    /** 6. Repeated downloads keep the same focus owner every time. */
    @Test
    fun repeatedDownloadsKeepTheFocus() {
        setLive()
        focusUpdate()

        repeat(3) { round ->
            compose.onNodeWithTag(button).performClick()
            compose.waitForIdle()
            compose.onNodeWithTag(loading).assertIsFocused()
            finishRefresh()
            compose.onNodeWithTag(button).assertIsFocused()
            assertEquals("runda ${round + 1}", round + 1, starts)
        }
    }

    /**
     * The viewer sends the focus to the rail with LEFT while the download runs. The answer must not
     * pull it back: the focus stays on the control the viewer chose.
     */
    @Test
    fun theFocusStaysOnTheRailWhenTheViewerMovesLeftDuringTheLoad() {
        setLive(Rail.Left)
        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(loading).assertIsFocused()

        pressOn(loading, Key.DirectionLeft)
        compose.onNodeWithTag("nav_target").assertIsFocused()

        finishRefresh()

        compose.onNodeWithTag("nav_target").assertIsFocused()
        assertNotFocused(button, "Update now får inte ta tillbaka fokus efter LEFT")
    }

    /** The same with UP to the bar above: the viewer's own choice wins. */
    @Test
    fun theFocusStaysAboveWhenTheViewerMovesUpDuringTheLoad() {
        setLive(Rail.Above)
        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(loading).assertIsFocused()

        pressOn(loading, Key.DirectionUp)
        compose.onNodeWithTag("nav_target").assertIsFocused()

        finishRefresh()

        compose.onNodeWithTag("nav_target").assertIsFocused()
        assertNotFocused(button, "Update now får inte ta tillbaka fokus efter UP")
    }

    /** A failed download follows the same rule: no pull back after the viewer moved. */
    @Test
    fun aFailedDownloadDoesNotTakeTheFocusBack() {
        setLive(Rail.Left)
        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()
        pressOn(loading, Key.DirectionLeft)
        compose.onNodeWithTag("nav_target").assertIsFocused()

        failRefresh()

        compose.onNodeWithTag("nav_target").assertIsFocused()
        assertNotFocused(retry, "Try again får inte ta fokus när användaren har flyttat")
    }

    /** Repeated downloads: a move is respected every time, and a viewer who stays still still gets
     * the button back. */
    @Test
    fun repeatedDownloadsRespectAMoveAndStillRestoreWhenTheViewerStays() {
        setLive(Rail.Left)

        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()
        pressOn(loading, Key.DirectionLeft)
        finishRefresh()
        compose.onNodeWithTag("nav_target").assertIsFocused()

        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()
        pressOn(loading, Key.DirectionLeft)
        finishRefresh()
        compose.onNodeWithTag("nav_target").assertIsFocused()

        // Third round without a move: the hand-over is still on.
        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()
        finishRefresh()
        compose.onNodeWithTag(button).assertIsFocused()
    }

    /**
     * The press and the download state arrive in different frames: the column is blanked a few
     * frames after the click. The hand-over must still happen, otherwise the focus falls to Home.
     */
    @Test
    fun theHandOverSurvivesADownloadThatStartsAFrameLate() {
        blankOnRefresh = false
        setLive()
        focusUpdate()

        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()

        state.value = Loadable.Loading
        compose.waitForIdle()

        compose.onNodeWithTag(loading).assertIsFocused()

        finishRefresh()
        compose.onNodeWithTag(button).assertIsFocused()
    }

    /** A press while the download runs must not start a second one. */
    @Test
    fun aPressWhileBusyDoesNotStartASecondDownload() {
        blankOnRefresh = false
        setLive()
        focusUpdate()

        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()

        assertEquals("bara en uppdatering", 1, starts)
    }

    /**
     * Del E: RIGHT has no target next to the status, so the focus stays where it is. A press that
     * moves nothing is not a choice: the hand-over must stay on and the button must get the focus
     * back when the answer arrives.
     */
    @Test
    fun aRightPressThatMovesNothingStillReturnsTheFocusToTheButton() {
        setLive()
        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(loading).assertIsFocused()

        pressOn(loading, Key.DirectionRight)
        compose.onNodeWithTag(loading).assertIsFocused()

        finishRefresh()

        compose.onNodeWithTag(button).assertIsFocused()
    }

    /** The same with DOWN: no target below the status, so the press moves nothing. */
    @Test
    fun aDownPressThatMovesNothingStillReturnsTheFocusToTheButton() {
        setLive()
        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(loading).assertIsFocused()

        pressOn(loading, Key.DirectionDown)
        compose.onNodeWithTag(loading).assertIsFocused()

        finishRefresh()

        compose.onNodeWithTag(button).assertIsFocused()
    }

    /**
     * Several presses in a row: the ones that move nothing must not hide the one that does. The
     * check left over from an earlier press must not clear the flag of a later move.
     */
    @Test
    fun pressesThatMoveNothingDoNotHideALaterMove() {
        setLive(Rail.Left)
        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()

        pressOn(loading, Key.DirectionRight)
        pressOn(loading, Key.DirectionDown)
        pressOn(loading, Key.DirectionRight)
        compose.onNodeWithTag(loading).assertIsFocused()

        pressOn(loading, Key.DirectionLeft)
        compose.onNodeWithTag("nav_target").assertIsFocused()

        finishRefresh()

        compose.onNodeWithTag("nav_target").assertIsFocused()
        assertNotFocused(button, "en senare flytt ska respekteras även efter tryck utan förflyttning")
    }

    /**
     * Two presses inside the same frame: RIGHT moves nothing and LEFT moves to the rail. The
     * frame check belongs to the last press, so the real move wins.
     */
    @Test
    fun twoPressesInTheSameFrameKeepTheRealMove() {
        setLive(Rail.Left)
        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(loading).assertIsFocused()

        compose.onNodeWithTag(loading).performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionLeft)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("nav_target").assertIsFocused()

        finishRefresh()

        compose.onNodeWithTag("nav_target").assertIsFocused()
        assertNotFocused(button, "den verkliga flytten ska vinna över trycket utan förflyttning")
    }

    /**
     * A new download starts clean: the flag from the download before it must not block the
     * hand-over, and its own press without a move must not block it either.
     */
    @Test
    fun aNewDownloadDoesNotInheritTheMoveFlag() {
        setLive(Rail.Left)
        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()

        pressOn(loading, Key.DirectionRight)
        finishRefresh()
        compose.onNodeWithTag(button).assertIsFocused()

        focusUpdate()
        compose.onNodeWithTag(button).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(loading).assertIsFocused()

        finishRefresh()

        compose.onNodeWithTag(button).assertIsFocused()
        compose.onNodeWithTag(button).assertTextContains(label(R.string.update_now))
    }
}
