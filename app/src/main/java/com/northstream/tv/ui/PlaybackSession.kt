package com.northstream.tv.ui

import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.playback.PlaybackRequest

/**
 * What the player overlay is currently playing.
 *
 * For live playback the session also carries the provider's channel order, so the remote's
 * channel keys can switch streams on the same player instance without going back to Live-TV.
 * Only ids and labels live here — never a URL list or credentials beyond the profile needed to
 * rebuild the next channel's request.
 */
data class PlaybackSession(
    val request: PlaybackRequest,
    val sourceId: String,
    val liveSource: PlaylistSource? = null,
    val liveChannels: List<Channel> = emptyList(),
    val liveIndex: Int = -1,
) {
    val canZap: Boolean
        get() = liveSource != null && liveChannels.size > 1 && liveIndex >= 0

    /** The channel that becomes current when the user presses channel up/down. */
    fun channelAfter(direction: Int): Channel? {
        if (!canZap) return null
        val size = liveChannels.size
        val nextIndex = ((liveIndex + direction) % size + size) % size
        return liveChannels[nextIndex]
    }
}
