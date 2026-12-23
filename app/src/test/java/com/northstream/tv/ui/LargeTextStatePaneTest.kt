package com.northstream.tv.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.northstream.tv.ui.components.EmptyPane
import com.northstream.tv.ui.components.ErrorPane
import com.northstream.tv.ui.components.StateCardBodyTestTag
import com.northstream.tv.ui.components.StateCardFooterTestTag
import com.northstream.tv.ui.components.StateCardTestTag
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Fas 12.9.1 (P2/P6): a state pane is the only way out of a failed guide load, so its retry action
 * must survive the text scales the inventory photographed, and the explanation must stay reachable.
 *
 * The pane is rendered in a 640x360 dp window, which is smaller than a 960x540 dp TV pane once the
 * guide's header, filter row and group column have taken their share. The tests assert four
 * different things, because they failed in different ways before: the action is visible, it is
 * inside the *card* (not merely the pane), the scrolling viewport stops above the action row, and
 * the end of a long message can actually be scrolled into view.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w960dp-h540dp")
class LargeTextStatePaneTest {

    @get:Rule
    val compose = createComposeRule()

    private val longMessage =
        "Kunde inte hämta TV-guiden från leverantören (HTTP 500). Kontrollera nätverket och " +
            "försök igen. "

    private val tailHint = "Slutmarkering: guiden kan fortfarande läsas per kanal."

    /**
     * Robolectric's legacy text layout does not break a paragraph into lines, so a long message would
     * measure as one line and no scroll range would exist. Explicit line breaks give the same
     * layout shape as a wrapped provider message and do measure as many lines.
     */
    private fun wrappedMessage(lines: Int) = List(lines) { longMessage.trim() }.joinToString("\n")

    private fun setPane(
        fontScale: Float,
        width: Dp = 640.dp,
        height: Dp = 360.dp,
        content: @Composable () -> Unit,
    ) {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                NorthStreamTheme {
                    Box(modifier = Modifier.size(width = width, height = height).testTag("pane")) {
                        content()
                    }
                }
            }
        }
    }

    /** Renders the pane as a `LazyColumn` item, which gives it no height bound at all. */
    private fun setPaneInUnboundedList(fontScale: Float, content: @Composable () -> Unit) {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                NorthStreamTheme {
                    Box(modifier = Modifier.size(width = 640.dp, height = 400.dp).testTag("pane")) {
                        LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            item { content() }
                        }
                    }
                }
            }
        }
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun assertWithin(innerTag: String, outerTag: String) {
        val inner = bounds(innerTag)
        val outer = bounds(outerTag)
        assertTrue("$innerTag ligger ovanför $outerTag", inner.top >= outer.top - 0.5f)
        assertTrue("$innerTag ligger under $outerTag", inner.bottom <= outer.bottom + 0.5f)
        assertTrue("$innerTag ligger till vänster om $outerTag", inner.left >= outer.left - 0.5f)
        assertTrue("$innerTag ligger till höger om $outerTag", inner.right <= outer.right + 0.5f)
    }

    private fun assertInsidePane(tag: String) = assertWithin(tag, "pane")

    private fun assertInsideCard(tag: String) = assertWithin(tag, StateCardTestTag)

    private fun verticalScroll() =
        compose.onNodeWithTag(StateCardBodyTestTag)
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]

    private fun scrollBodyToEnd() {
        compose.onNodeWithTag(StateCardBodyTestTag).performSemanticsAction(SemanticsActions.ScrollBy) {
            it(0f, 100_000f)
        }
        compose.waitForIdle()
    }

    @Test
    fun retryStaysVisibleAtNormalText() {
        var retries = 0
        setPane(fontScale = 1f) {
            ErrorPane(
                title = "Kunde inte hämta TV-guiden",
                message = longMessage.repeat(3),
                onRetry = { retries++ },
                testTag = "btn_guide_retry",
            )
        }
        compose.onNodeWithTag("btn_guide_retry").assertIsDisplayed().performClick()
        assertEquals(1, retries)
        assertInsidePane("btn_guide_retry")
        assertInsideCard("btn_guide_retry")
    }

    @Test
    fun retryStaysVisibleAtOneAndAHalfText() {
        setPane(fontScale = 1.5f) {
            ErrorPane(
                title = "Kunde inte hämta TV-guiden",
                message = wrappedMessage(24),
                onRetry = {},
                testTag = "btn_guide_retry",
            )
        }
        compose.onNodeWithTag("btn_guide_retry").assertIsDisplayed()
        assertInsidePane("btn_guide_retry")
        assertInsideCard("btn_guide_retry")
    }

    @Test
    fun retryStaysVisibleAtDoubleTextWithAVeryLongMessage() {
        var retries = 0
        setPane(fontScale = 2f) {
            ErrorPane(
                title = "Kunde inte hämta TV-guiden",
                message = wrappedMessage(40),
                hint = "Guiden hämtas från leverantörens XMLTV-tjänst. Du kan fortfarande välja " +
                    "en kanal och läsa dess program.",
                onRetry = { retries++ },
                testTag = "btn_guide_retry",
            )
        }
        compose.onNodeWithTag("btn_guide_retry").assertIsDisplayed().performClick()
        assertEquals(1, retries)
        assertInsidePane("btn_guide_retry")
        assertInsideCard("btn_guide_retry")
    }

    /**
     * The point of the cap: at 2x a 4 kB provider message is taller than the card, so the end of it
     * has to be reachable by scrolling and the last element before the actions must become visible.
     */
    @Test
    fun endOfTheMessageCanBeScrolledIntoViewAtDoubleText() {
        setPane(fontScale = 2f) {
            ErrorPane(
                title = "Kunde inte hämta TV-guiden",
                message = wrappedMessage(40),
                hint = tailHint,
                onRetry = {},
                testTag = "btn_guide_retry",
            )
        }

        val range = verticalScroll()
        assertTrue("texten måste vara längre än vyn, annars testar testet inget", range.maxValue() > 0f)
        compose.onNodeWithText(tailHint).assertIsNotDisplayed()

        scrollBodyToEnd()

        val scrollState = verticalScroll()
        assertEquals(
            "scrollningen ska nå änden av texten",
            scrollState.maxValue(),
            scrollState.value(),
            0.5f,
        )
        compose.onNodeWithText(tailHint).assertIsDisplayed()
        assertInsideCard(StateCardBodyTestTag)
        compose.onNodeWithTag("btn_guide_retry").assertIsDisplayed().performClick()
    }

    /** The scrolling viewport must stop above the action row, never paint under or over it. */
    private fun assertActionRowSitsBelowTheViewport(scale: Float) {
        setPane(fontScale = scale) {
            ErrorPane(
                title = "Kunde inte hämta TV-guiden",
                message = wrappedMessage(40),
                onRetry = {},
                testTag = "btn_guide_retry",
            )
        }
        val body = bounds(StateCardBodyTestTag)
        val footer = bounds(StateCardFooterTestTag)
        assertTrue(
            "vid $scale x överlappar textvyn åtgärdsraden (body ${body.bottom} / footer ${footer.top})",
            body.bottom <= footer.top + 0.5f,
        )
        assertInsideCard(StateCardFooterTestTag)
        compose.onNodeWithTag("btn_guide_retry").assertIsDisplayed()
    }

    @Test
    fun actionRowSitsBelowTheViewportAtNormalText() = assertActionRowSitsBelowTheViewport(1f)

    @Test
    fun actionRowSitsBelowTheViewportAtOneAndAHalfText() = assertActionRowSitsBelowTheViewport(1.5f)

    @Test
    fun actionRowSitsBelowTheViewportAtDoubleText() = assertActionRowSitsBelowTheViewport(2f)

    /**
     * Two actions at 2x do not fit next to each other in a narrow card. The footer has to wrap into
     * rows and still stay inside the card's height cap.
     */
    @Test
    fun wrappedActionRowStaysInsideTheCardAtDoubleText() {
        // 180 dp is narrower than the two actions together, which forces the footer to wrap.
        setPane(fontScale = 2f, width = 180.dp, height = 360.dp) {
            ErrorPane(
                title = "Kunde inte hämta TV-guiden",
                message = wrappedMessage(6),
                retryLabel = "Try again",
                onRetry = {},
                secondaryLabel = "Avbryt och stäng fönstret",
                onSecondary = {},
                testTag = "btn_guide_retry",
            )
        }

        val retry = bounds("btn_guide_retry")
        val cancel =
            compose.onNodeWithText("Avbryt och stäng fönstret").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "knapparna ska radbrytas, inte klämmas ihop på en rad",
            cancel.top >= retry.bottom - 0.5f,
        )
        assertInsideCard("btn_guide_retry")
        assertWithin(StateCardFooterTestTag, StateCardTestTag)
        assertInsideCard(StateCardFooterTestTag)
        compose.onNodeWithTag("btn_guide_retry").assertIsDisplayed()
        compose.onNodeWithText("Avbryt och stäng fönstret").assertIsDisplayed()
    }

    @Test
    fun emptyPaneKeepsItsMessageAndHintAtDoubleText() {
        setPane(fontScale = 2f) {
            EmptyPane(
                message = "Inga favoriter ännu",
                hint = "Markera en kanal, film eller serie med stjärnan så samlas den här.",
            )
        }
        assertInsidePane(StateCardTestTag)
        compose.onNodeWithText("Inga favoriter ännu").assertIsDisplayed()
        compose.onNodeWithText(
            "Markera en kanal, film eller serie med stjärnan så samlas den här.",
        ).assertIsDisplayed()
    }

    /**
     * A `LazyColumn` item gives no height bound. The card used to fill that constraint and measure
     * itself as 0 dp, so the pane disappeared; it must wrap its content instead.
     */
    @Test
    fun paneInsideAnUnboundedListDoesNotCollapse() {
        setPaneInUnboundedList(fontScale = 2f) {
            EmptyPane(
                message = "Inga favoriter ännu",
                hint = "Markera en kanal, film eller serie med stjärnan så samlas den här.",
            )
        }
        val card = bounds(StateCardTestTag)
        assertTrue("kortet kollapsade till ${card.height} px", card.height > 0f)
        assertInsidePane(StateCardTestTag)
        compose.onNodeWithText("Inga favoriter ännu").assertIsDisplayed()
    }
}
