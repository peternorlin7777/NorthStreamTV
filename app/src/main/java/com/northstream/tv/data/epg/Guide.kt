package com.northstream.tv.data.epg

import com.northstream.tv.data.model.Channel

/**
 * One programme in the TV guide.
 *
 * Times are absolute (epoch millis) with the offset from the provider's XMLTV timestamps already
 * applied, so the UI can format them in the device's local time zone without guessing.
 */
data class GuideProgramme(
    val id: String,
    val channelId: String,
    val title: String,
    val description: String,
    val startMillis: Long,
    val endMillis: Long,
) {
    fun isLiveAt(nowMillis: Long): Boolean = nowMillis >= startMillis && nowMillis < endMillis

    fun overlaps(windowStartMillis: Long, windowEndMillis: Long): Boolean =
        endMillis > windowStartMillis && startMillis < windowEndMillis
}

/** Horizontal window the guide renders: a little history plus the next hours. */
data class GuideWindow(val startMillis: Long, val endMillis: Long) {
    val durationMillis: Long get() = endMillis - startMillis

    companion object {
        const val PAST_MILLIS = 60L * 60L * 1000L
        const val FUTURE_MILLIS = 11L * 60L * 60L * 1000L
        private const val GRID_MILLIS = 30L * 60L * 1000L

        /** Rounded down to a half hour so the time header starts on a clean boundary. */
        fun around(nowMillis: Long): GuideWindow {
            val start = ((nowMillis - PAST_MILLIS) / GRID_MILLIS) * GRID_MILLIS
            return GuideWindow(startMillis = start, endMillis = start + PAST_MILLIS + FUTURE_MILLIS)
        }
    }
}

/** One guide row: the channel plus its programmes inside the requested window. */
data class GuideChannel(
    val channel: Channel,
    val programmes: List<GuideProgramme>,
) {
    fun liveProgramme(nowMillis: Long): GuideProgramme? =
        programmes.firstOrNull { it.isLiveAt(nowMillis) }
}

/** Everything the guide needs to render one screen. */
sealed interface GuideResult {
    /**
     * @param truncated true when the provider sent more programmes than the parser keeps.
     * @param channelsWithoutEpg channels the provider has no programme data for.
     */
    data class Ready(
        val channels: List<GuideChannel>,
        val windowStartMillis: Long,
        val windowEndMillis: Long,
        val truncated: Boolean = false,
        val channelsWithoutEpg: Int = 0,
    ) : GuideResult

    /** The provider answered but has no usable programme data. Never filled with made-up rows. */
    data class Empty(val message: String) : GuideResult

    data class Failed(val message: String) : GuideResult
}

/**
 * Bulk programme guide. Implemented by the Xtream repository (XMLTV); a repository that cannot
 * provide a guide returns [GuideResult.Empty] and the UI falls back to per-channel listings.
 */
interface GuideRepository {
    suspend fun guide(
        source: com.northstream.tv.data.model.PlaylistSource,
        channels: List<Channel>,
        windowStartMillis: Long,
        windowEndMillis: Long,
        force: Boolean = false,
    ): GuideResult
}
