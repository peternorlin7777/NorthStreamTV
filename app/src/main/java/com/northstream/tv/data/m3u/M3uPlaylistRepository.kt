package com.northstream.tv.data.m3u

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
                throw IOException(
                    "Den medföljande demolistan ”$assetName” kunde inte läsas. " +
                        "Installera om appen eller öppna en egen M3U-spellista.",
                    error,
                )
            }
        } else {
            http.get(source.url)
        }
        val playlist = M3uParser.parse(content, source.id)
        check(playlist.channels.isNotEmpty()) {
            "Spellistan innehöll inga kanaler. Kontrollera URL:en."
        }
        return playlist
    }
}
