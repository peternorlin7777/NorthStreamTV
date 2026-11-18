package com.northstream.tv.ui

import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.playback.PlaybackRequest

/**
 * Persists position + metadata for a film, episode or last-watched channel. URLs are never
 * stored: the entry only carries the content key and labels, and playback is rebuilt from the
 * catalog. Shared by the TV and phone shells so both resume the same way.
 */
internal fun savePlaybackProgress(
    store: ContinueWatchingStore,
    session: PlaybackSession,
    positionMs: Long,
    durationMs: Long,
) {
    val request: PlaybackRequest = session.request
    val key = request.contentKey ?: return
    store.record(
        session.sourceId,
        ContinueWatchingEntry(
            key = key,
            title = request.title,
            subtitle = request.subtitle,
            imageUrl = request.posterUrl,
            positionMs = positionMs,
            durationMs = durationMs,
            seriesProviderId = request.seriesProviderId,
            seriesName = request.seriesName,
            seasonNumber = request.seasonNumber,
            episodeNumber = request.episodeNumber,
            episodeTitle = request.episodeTitle,
        ),
    )
}
