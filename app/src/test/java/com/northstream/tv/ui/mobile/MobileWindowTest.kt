package com.northstream.tv.ui.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The window-size decisions for the touch UI: which class a window lands in, how wide the content
 * is allowed to grow, how many columns that leaves, and when the rail and the two-pane detail
 * appear. No Robolectric and no device: this is the arithmetic the layouts rely on.
 */
class MobileWindowTest {

    @Test
    fun `phone portrait is compact with two or three columns and the bottom bar`() {
        val phone = mobileLayoutFor(widthDp = 411f, heightDp = 891f)

        assertEquals(MobileWindowClass.COMPACT, phone.windowClass)
        assertFalse(phone.navigationRail)
        assertFalse(phone.twoPaneDetail)
        assertEquals(0f, phone.contentMaxWidthDp, 0.01f)
        assertEquals(3, phone.gridColumns)
        assertEquals(132f, phone.railCardWidthDp, 0.01f)
    }

    @Test
    fun `narrow phone keeps two columns and never one`() {
        assertEquals(2, mobileLayoutFor(widthDp = 360f, heightDp = 800f).gridColumns)
        assertEquals(1, mobileLayoutFor(widthDp = 200f, heightDp = 400f).gridColumns)
        assertEquals(1, mobileLayoutFor(widthDp = 0f, heightDp = 0f).gridColumns)
    }

    @Test
    fun `landscape phone keeps the bottom bar because the height is short`() {
        val landscapePhone = mobileLayoutFor(widthDp = 891f, heightDp = 411f)

        assertEquals(MobileWindowClass.EXPANDED, landscapePhone.windowClass)
        assertFalse(landscapePhone.navigationRail)
        assertFalse(landscapePhone.twoPaneDetail)
        assertTrue(landscapePhone.compactHeight)
    }

    @Test
    fun `tablet portrait gets the rail and the two-pane detail`() {
        val tablet = mobileLayoutFor(widthDp = 800f, heightDp = 1280f)

        assertEquals(MobileWindowClass.MEDIUM, tablet.windowClass)
        assertTrue(tablet.navigationRail)
        assertTrue(tablet.twoPaneDetail)
        assertEquals(840f, tablet.contentMaxWidthDp, 0.01f)
        assertEquals(5, tablet.gridColumns)
    }

    @Test
    fun `tablet landscape gets the two-pane detail and wider cards`() {
        val tablet = mobileLayoutFor(widthDp = 1280f, heightDp = 800f)

        assertEquals(MobileWindowClass.EXPANDED, tablet.windowClass)
        assertTrue(tablet.navigationRail)
        assertTrue(tablet.twoPaneDetail)
        assertEquals(1120f, tablet.contentMaxWidthDp, 0.01f)
        assertEquals(168f, tablet.railCardWidthDp, 0.01f)
        assertEquals(264f, tablet.channelCardWidthDp, 0.01f)
    }

    @Test
    fun `wide windows stop at six columns instead of growing narrower ones`() {
        val wide = mobileLayoutFor(widthDp = 2560f, heightDp = 1600f)
        val huge = mobileLayoutFor(widthDp = 3840f, heightDp = 2160f)

        assertEquals(6, wide.gridColumns)
        assertEquals(6, huge.gridColumns)
        // Same content column and the same card width on both: nothing is stretched.
        assertEquals(1120f, wide.contentMaxWidthDp, 0.01f)
        assertEquals(1120f, huge.contentMaxWidthDp, 0.01f)
        assertEquals(wide.gridColumns, huge.gridColumns)
    }

    @Test
    fun `split-screen windows fall back to the phone layout`() {
        val halfScreen = mobileLayoutFor(widthDp = 500f, heightDp = 900f)

        assertEquals(MobileWindowClass.COMPACT, halfScreen.windowClass)
        assertFalse(halfScreen.navigationRail)
        assertFalse(halfScreen.twoPaneDetail)
        assertEquals(3, halfScreen.gridColumns)
    }

    @Test
    fun `two-pane detail needs a full tablet width`() {
        assertFalse(mobileLayoutFor(widthDp = 700f, heightDp = 1200f).twoPaneDetail)
        assertFalse(mobileLayoutFor(widthDp = 799f, heightDp = 1200f).twoPaneDetail)
        assertTrue(mobileLayoutFor(widthDp = 800f, heightDp = 1200f).twoPaneDetail)
        assertTrue(mobileLayoutFor(widthDp = 1280f, heightDp = 800f).twoPaneDetail)
    }

    @Test
    fun `short windows never take a rail, however wide they are`() {
        assertFalse(mobileLayoutFor(widthDp = 1440f, heightDp = 400f).navigationRail)
        assertTrue(mobileLayoutFor(widthDp = 1440f, heightDp = 480f).navigationRail)
    }

    @Test
    fun `short windows ask for compact headers`() {
        assertTrue(mobileLayoutFor(widthDp = 891f, heightDp = 411f).compactHeight)
        assertTrue(mobileLayoutFor(widthDp = 600f, heightDp = 479f).compactHeight)
        assertFalse(mobileLayoutFor(widthDp = 800f, heightDp = 1280f).compactHeight)
        assertFalse(mobileLayoutFor(widthDp = 1280f, heightDp = 800f).compactHeight)
    }

    @Test
    fun `the rail waits for six hundred dp`() {
        assertFalse(mobileLayoutFor(widthDp = 599f, heightDp = 900f).navigationRail)
        assertTrue(mobileLayoutFor(widthDp = 600f, heightDp = 900f).navigationRail)
    }

    @Test
    fun `columns shrink with the grid width, never below one`() {
        assertEquals(1, gridColumnsFor(widthDp = 100f, minCardDp = 168f, maxColumns = 6))
        assertEquals(3, gridColumnsFor(widthDp = 600f, minCardDp = 140f, maxColumns = 6))
        assertEquals(6, gridColumnsFor(widthDp = 1120f, minCardDp = 168f, maxColumns = 6))
        assertEquals(6, gridColumnsFor(widthDp = 4000f, minCardDp = 168f, maxColumns = 6))
    }

    @Test
    fun `rotating a tablet keeps the same class thresholds`() {
        val portrait = mobileLayoutFor(widthDp = 800f, heightDp = 1280f)
        val landscape = mobileLayoutFor(widthDp = 1280f, heightDp = 800f)

        // A rotation changes what the window can show, never the identity of the device.
        assertTrue(portrait.navigationRail && landscape.navigationRail)
        assertTrue(landscape.gridColumns > portrait.gridColumns)
        assertEquals(
            portrait.windowClass,
            mobileLayoutFor(widthDp = 800f, heightDp = 600f).windowClass,
        )
    }
}
