package com.northstream.tv.data.m3u

import com.northstream.tv.R
import com.northstream.tv.core.UserFacingError
import com.northstream.tv.core.UserMessage
import com.northstream.tv.data.PlaylistRepository
import com.northstream.tv.data.http.HttpFetcher
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import java.io.IOException

/** Supplies text for `asset://` URLs so bundled demo content works without the network. */
fun interface AssetReader {
    fun read(name: String): String
}

class M3uPlaylistRepository(
    private val http: HttpFetcher,
    private val assetReader: AssetReader,
) : PlaylistRepository {

    override suspend fun loadPlaylist(source: PlaylistSource): Playlist {
        val content = if (source.url.startsWith(PlaylistDefaults.ASSET_SCHEME)) {
            val assetName = source.url.removePrefix(PlaylistDefaults.ASSET_SCHEME)
            try {
                assetReader.read(assetName)
            } catch (error: Exception) {
                throw PlaylistReadException(
                    UserMessage(R.string.error_demo_playlist_unreadable, listOf(assetName)),
                    error,
                )
            }
        } else {
            // The form refuses a bad address when it is typed; a profile can also arrive from an
            // older version or a hand-edited store, so the boundary that actually fetches it
            // applies the same rule instead of handing OkHttp something it can only crash on.
            if (!M3uUrl.isValid(source.url)) {
                throw PlaylistReadException(UserMessage(R.string.error_url_invalid))
            }
            http.get(M3uUrl.normalize(source.url))
        }
        val playlist = M3uParser.parse(content, source.id)
        if (playlist.channels.isEmpty()) throw EmptyPlaylistException()
        return playlist
    }
}

/** A playlist could not be read; [userMessage] is localised where it is shown. */
class PlaylistReadException(
    override val userMessage: UserMessage,
    cause: Throwable? = null,
) : IOException("Playlist could not be read", cause), UserFacingError

/** A parsed playlist contained no channels. */
class EmptyPlaylistException : IllegalStateException("Empty playlist"), UserFacingError {
    override val userMessage = UserMessage(R.string.error_playlist_empty)
}
