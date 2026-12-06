package com.northstream.tv.ui.sources

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The start screen's two decisions, without a composition: which arrangement a window gets and how
 * wide the profile column is inside the two-column one.
 *
 * The numbers here are the phase 9.6 measurements: at 720 dp the welcome column must keep 272 dp, at
 * 864 it gets 390, at 914 it gets 420 and at the 960 dp of a 1080p receiver it gets 448 — the width
 * its wordmark and two actions actually need.
 */
class SourcesLayoutTest {

    @Test
    fun `a television keeps two columns at every width`() {
        listOf(600f, 720f, 864f, 914f, 960f, 1920f).forEach { width ->
            assertEquals(
                "television at $width dp",
                SourcesLayout.TWO_COLUMN,
                sourcesLayoutFor(television = true, widthDp = width),
            )
        }
    }

    @Test
    fun `touch windows stack until the expanded class`() {
        listOf(274f, 320f, 411f, 599f, 600f, 720f, 839f).forEach { width ->
            assertEquals(
                "touch at $width dp",
                SourcesLayout.ONE_COLUMN,
                sourcesLayoutFor(television = false, widthDp = width),
            )
        }
        listOf(840f, 864f, 914f, 960f, 1280f).forEach { width ->
            assertEquals(
                "touch at $width dp",
                SourcesLayout.TWO_COLUMN,
                sourcesLayoutFor(television = false, widthDp = width),
            )
        }
    }

    @Test
    fun `the profile column is forty percent of the window within its bounds`() {
        assertEquals(320f, profileColumnWidthDp(720f), 0.01f)
        assertEquals(345.6f, profileColumnWidthDp(864f), 0.01f)
        assertEquals(365.6f, profileColumnWidthDp(914f), 0.01f)
        assertEquals(384f, profileColumnWidthDp(960f), 0.01f)
        assertEquals(480f, profileColumnWidthDp(1200f), 0.01f)
        // Never under the floor the cards need, never over the ceiling they were designed for.
        assertEquals(320f, profileColumnWidthDp(300f), 0.01f)
        assertEquals(560f, profileColumnWidthDp(1920f), 0.01f)
    }

    @Test
    fun `the welcome column stays readable at narrow two column widths`() {
        fun welcomeColumn(windowDp: Float) =
            windowDp - SOURCES_TWO_COLUMN_CHROME_DP - profileColumnWidthDp(windowDp)

        assertEquals(272f, welcomeColumn(720f), 0.01f)
        assertEquals(390.4f, welcomeColumn(864f), 0.01f)
        assertEquals(420.4f, welcomeColumn(914f), 0.01f)
        assertEquals(448f, welcomeColumn(960f), 0.01f)
    }
}
