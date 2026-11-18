package com.northstream.tv.data.model

/**
 * How a catalog is ordered in its list.
 *
 * [DEFAULT] keeps the provider's own order, which is what the app has always shown. The other
 * orders are chosen by the viewer and remembered per section.
 */
enum class ContentSort(val label: String, val shortLabel: String) {
    DEFAULT("Standard (leverantörens ordning)", "Standard"),
    NEWEST("Senast inlagda först", "Senast inlagda"),
    TITLE_ASC("Bokstavsordning A–Ö", "A–Ö"),
    TITLE_DESC("Bokstavsordning Ö–A", "Ö–A"),
    RATING("Högst betyg först", "Betyg"),
    YEAR("Nyast först (år)", "Nyast"),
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
