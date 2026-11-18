package com.northstream.tv.data.model

import androidx.annotation.StringRes
import com.northstream.tv.R

/**
 * How a catalog is ordered in its list.
 *
 * [DEFAULT] keeps the provider's own order, which is what the app has always shown. The other
 * orders are chosen by the viewer and remembered per section.
 */
enum class ContentSort(@StringRes val labelRes: Int, @StringRes val shortLabelRes: Int) {
    DEFAULT(R.string.sort_standard, R.string.sort_standard_short),
    NEWEST(R.string.sort_newest, R.string.sort_newest_short),
    TITLE_ASC(R.string.sort_title_asc, R.string.sort_title_asc_short),
    TITLE_DESC(R.string.sort_title_desc, R.string.sort_title_desc_short),
    RATING(R.string.sort_rating, R.string.sort_rating_short),
    YEAR(R.string.sort_year, R.string.sort_year_short),
    ;

    companion object {
        /** Every order that needs only a title, which is all a live channel has. */
        val channelOptions: List<ContentSort> = listOf(DEFAULT, TITLE_ASC, TITLE_DESC)

        /** Filmer and serier also carry an added date, a rating and a release year. */
        val contentOptions: List<ContentSort> =
            listOf(DEFAULT, NEWEST, TITLE_ASC, TITLE_DESC, RATING, YEAR)

        fun fromName(name: String?): ContentSort =
            values().firstOrNull { it.name == name } ?: DEFAULT
    }
}
