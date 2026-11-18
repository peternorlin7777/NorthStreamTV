package com.northstream.tv.data.epg

import com.northstream.tv.core.UserMessage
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

/**
 * Horizontal window the guide renders: a day of television around "now".
 *
 * Six hours of history covers catch-up browsing and eighteen hours ahead covers prime time, so
 * the whole visible day is fetched in the single XMLTV request and panning never needs another
 * network call.
 */
data class GuideWindow(val startMillis: Long, val endMillis: Long) {
    val durationMillis: Long get() = endMillis - startMillis

    /** A window shifted by [hours] while keeping the same length (used by panning). */
    fun shiftedByHours(hours: Int): GuideWindow {
        val delta = hours * 60L * 60L * 1000L
        return GuideWindow(startMillis + delta, endMillis + delta)
    }

    companion object {
        const val PAST_MILLIS = 6L * 60L * 60L * 1000L
        const val FUTURE_MILLIS = 18L * 60L * 60L * 1000L
        private const val GRID_MILLIS = 30L * 60L * 1000L

        /** Rounded down to a half hour so the time header starts on a clean boundary. */
        fun around(nowMillis: Long): GuideWindow {
            val start = ((nowMillis - PAST_MILLIS) / GRID_MILLIS) * GRID_MILLIS
            return GuideWindow(startMillis = start, endMillis = start + PAST_MILLIS + FUTURE_MILLIS)
        }
    }
}

/** What is on now and what is next on one channel (the Live-TV mini EPG). */
data class MiniEpg(
    val current: GuideProgramme? = null,
    val next: GuideProgramme? = null,
)

/** One guide row: the channel plus its programmes inside the requested window. */
data class GuideChannel(
    val channel: Channel,
    val programmes: List<GuideProgramme>,
) {
    fun liveProgramme(nowMillis: Long): GuideProgramme? =
        programmes.firstOrNull { it.isLiveAt(nowMillis) }

    /** Current programme plus the one that starts next. Only provider data, never invented. */
    fun miniEpg(nowMillis: Long): MiniEpg {
        val current = liveProgramme(nowMillis)
        val next = programmes
            .asSequence()
            .filter { it.startMillis >= (current?.endMillis ?: nowMillis) }
            .minByOrNull { it.startMillis }
        return MiniEpg(current = current, next = next)
    }
}

/** Mini EPG per channel id, for the Live-TV list. Channels without data simply have no entry. */
fun GuideResult.Ready.miniEpgByChannel(nowMillis: Long): Map<String, MiniEpg> =
    channels.associate { row -> row.channel.id to row.miniEpg(nowMillis) }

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
    data class Empty(val message: UserMessage) : GuideResult

    data class Failed(val message: UserMessage) : GuideResult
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
