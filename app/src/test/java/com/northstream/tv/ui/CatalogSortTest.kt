package com.northstream.tv.ui

import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.ContentSort
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.ui.library.CatalogSort
import com.northstream.tv.ui.library.channelSort
import com.northstream.tv.ui.library.movieSort
import com.northstream.tv.ui.library.ratingValue
import com.northstream.tv.ui.library.seriesSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** The order a catalog is shown in: default, newest, title both ways, rating and year. */
class CatalogSortTest {

    private data class Item(
        val name: String,
        val added: Long? = null,
        val rating: String? = null,
        val year: String? = null,
    )

    private val items = listOf(
        Item("Zebra", added = 1_000, rating = "6.1", year = "2019"),
        Item("Ödla", added = 3_000, rating = "8.4", year = "2021"),
        Item("Ånglok", added = null, rating = null, year = null),
        Item("Äpple", added = 2_000, rating = "7,2", year = "2015"),
    )

    private fun sort(selected: ContentSort) = CatalogSort<Item>(
        selected = selected,
        title = { it.name },
        addedAt = { it.added },
        rating = { ratingValue(it.rating) },
        year = { it.year?.take(4)?.toIntOrNull() },
    )

    private fun names(selected: ContentSort) = sort(selected).apply(items).map { it.name }

    @Test
    fun `the default order is the provider's own list, untouched`() {
        assertSame(items, sort(ContentSort.DEFAULT).apply(items))
    }

    @Test
    fun `titles are sorted the Swedish way in both directions`() {
        // Å, Ä and Ö come after Z, not between A and B.
        assertEquals(
            listOf("Zebra", "Ånglok", "Äpple", "Ödla"),
            names(ContentSort.TITLE_ASC),
        )
        assertEquals(
            listOf("Ödla", "Äpple", "Ånglok", "Zebra"),
            names(ContentSort.TITLE_DESC),
        )
    }

    @Test
    fun `newest added first and titles without a date last`() {
        assertEquals(
            listOf("Ödla", "Äpple", "Zebra", "Ånglok"),
            names(ContentSort.NEWEST),
        )
    }

    @Test
    fun `highest rating first and unrated titles last`() {
        assertEquals(
            listOf("Ödla", "Äpple", "Zebra", "Ånglok"),
            names(ContentSort.RATING),
        )
    }

    @Test
    fun `newest release year first and titles without a year last`() {
        assertEquals(
            listOf("Ödla", "Zebra", "Äpple", "Ånglok"),
            names(ContentSort.YEAR),
        )
    }

    @Test
    fun `equal values keep the provider's order`() {
        val tied = listOf(
            Item("Första", rating = "8"),
            Item("Andra", rating = "8"),
            Item("Tredje", rating = "9"),
        )
        val sorted = CatalogSort<Item>(
            selected = ContentSort.RATING,
            title = { it.name },
            rating = { ratingValue(it.rating) },
        ).apply(tied)

        assertEquals(listOf("Tredje", "Första", "Andra"), sorted.map { it.name })
    }

    @Test
    fun `the catalog factories read the fields the models publish`() {
        val movies = listOf(
            Movie(
                id = "1",
                name = "Beta",
                streamUrl = "u1",
                rating = "6.0",
                year = "2019",
                addedAtSeconds = 200,
            ),
            Movie(
                id = "2",
                name = "Alfa",
                streamUrl = "u2",
                rating = "8.5",
                year = "2021",
                addedAtSeconds = 100,
            ),
        )
        assertEquals(listOf("Beta", "Alfa"), movieSort(ContentSort.DEFAULT).apply(movies).map { it.name })
        assertEquals(listOf("Alfa", "Beta"), movieSort(ContentSort.TITLE_ASC).apply(movies).map { it.name })
        assertEquals(listOf("Beta", "Alfa"), movieSort(ContentSort.NEWEST).apply(movies).map { it.name })
        assertEquals(listOf("Alfa", "Beta"), movieSort(ContentSort.RATING).apply(movies).map { it.name })
        assertEquals(listOf("Alfa", "Beta"), movieSort(ContentSort.YEAR).apply(movies).map { it.name })

        val series = listOf(
            SeriesSummary(id = "s1", providerId = "1", name = "Beta", rating = "9", year = "2018"),
            SeriesSummary(id = "s2", providerId = "2", name = "Alfa", rating = "5", year = "2024"),
        )
        assertEquals(listOf("Alfa", "Beta"), seriesSort(ContentSort.TITLE_ASC).apply(series).map { it.name })
        assertEquals(listOf("Beta", "Alfa"), seriesSort(ContentSort.RATING).apply(series).map { it.name })
        assertEquals(listOf("Alfa", "Beta"), seriesSort(ContentSort.YEAR).apply(series).map { it.name })

        val channels = listOf(
            Channel(id = "c1", name = "Öppna kanalen", streamUrl = "u3"),
            Channel(id = "c2", name = "Alfa", streamUrl = "u4"),
        )
        assertEquals(
            listOf("Alfa", "Öppna kanalen"),
            channelSort(ContentSort.TITLE_ASC).apply(channels).map { it.name },
        )
        assertEquals(
            listOf("Öppna kanalen", "Alfa"),
            channelSort(ContentSort.TITLE_DESC).apply(channels).map { it.name },
        )
    }

    @Test
    fun `channel orders only offer what a channel has`() {
        assertEquals(
            listOf(ContentSort.DEFAULT, ContentSort.TITLE_ASC, ContentSort.TITLE_DESC),
            ContentSort.channelOptions,
        )
        assertEquals(ContentSort.DEFAULT, ContentSort.fromName("nonsense"))
        assertEquals(ContentSort.RATING, ContentSort.fromName("RATING"))
    }

    @Test
    fun `ratings are read in the shapes panels publish`() {
        assertEquals(7.2, ratingValue("7,2")!!, 0.0001)
        assertEquals(7.5, ratingValue("7.5/10")!!, 0.0001)
        assertEquals(8.0, ratingValue(" 8 ")!!, 0.0001)
        assertNull(ratingValue("0"))
        assertNull(ratingValue(""))
        assertNull(ratingValue(null))
        assertNull(ratingValue("okänd"))
    }
}
