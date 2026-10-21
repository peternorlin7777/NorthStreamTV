package com.northstream.tv.data.xtream

import com.northstream.tv.data.PlaylistRepository
import com.northstream.tv.data.http.HttpFetcher
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Loads live channels from an Xtream Codes compatible panel.
 *
 * The same endpoint already exposes `get_vod_streams` / `get_series`, so movies and
 * series can be added here later without touching the M3U path.
 */
class XtreamRepository(
    private val http: HttpFetcher,
) : PlaylistRepository {

    override suspend fun loadPlaylist(source: PlaylistSource): Playlist {
        val username = source.username?.trim().orEmpty()
        val password = source.password.orEmpty()
        require(username.isNotBlank()) { "Användarnamn saknas." }
        require(password.isNotBlank()) { "Lösenord saknas." }
        require(source.url.isNotBlank()) { "Serveradress saknas." }

        val (categoriesBody, streamsBody) = coroutineScope {
            val categoriesRequest = async {
                http.get(XtreamUrls.apiUrl(source.url, username, password, "get_live_categories"))
            }
            val streamsRequest = async {
                http.get(XtreamUrls.apiUrl(source.url, username, password, "get_live_streams"))
            }
            categoriesRequest.await() to streamsRequest.await()
        }

        val categories = XtreamParser.parseCategories(categoriesBody)
        val channels = XtreamParser.parseLiveStreams(streamsBody, source, categories)
        check(channels.isNotEmpty()) {
            "Xtream-kontot returnerade inga livekanaler."
        }

        return Playlist(
            sourceId = source.id,
            categories = categories,
            channels = channels,
        )
    }
}
