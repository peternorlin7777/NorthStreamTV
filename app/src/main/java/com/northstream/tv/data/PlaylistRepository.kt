package com.northstream.tv.data

import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.m3u.M3uPlaylistRepository
import com.northstream.tv.data.xtream.XtreamRepository

/**
 * Single entry point for loading a playlist. Adding VOD, series or EPG later means adding
 * methods (or another repository) here rather than changing the UI.
 */
interface PlaylistRepository {
    suspend fun loadPlaylist(source: PlaylistSource): Playlist
}

/** Routes each saved source to the repository that understands its protocol. */
class RemotePlaylistRepository(
    private val m3uRepository: M3uPlaylistRepository,
    private val xtreamRepository: XtreamRepository,
) : PlaylistRepository {

    override suspend fun loadPlaylist(source: PlaylistSource): Playlist = when (source.type) {
        SourceType.M3U -> m3uRepository.loadPlaylist(source)
        SourceType.XTREAM -> xtreamRepository.loadPlaylist(source)
    }
}
