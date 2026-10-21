package com.northstream.tv.core

import android.content.Context
import com.northstream.tv.data.PlaylistRepository
import com.northstream.tv.data.RemotePlaylistRepository
import com.northstream.tv.data.http.HttpFetcher
import com.northstream.tv.data.local.SourceStore
import com.northstream.tv.data.m3u.AssetReader
import com.northstream.tv.data.m3u.M3uPlaylistRepository
import com.northstream.tv.data.xtream.XtreamRepository

/**
 * Small manual DI container. Swapping it for Hilt later only touches this file and
 * the call sites that ask it for a repository.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext
    private val http = HttpFetcher()

    val sourceStore: SourceStore = SourceStore(appContext)

    private val playlistRepository: PlaylistRepository = RemotePlaylistRepository(
        m3uRepository = M3uPlaylistRepository(
            http = http,
            assetReader = AssetReader { name ->
                appContext.assets.open(name).bufferedReader().use { it.readText() }
            },
        ),
        xtreamRepository = XtreamRepository(http),
    )

    fun playlistRepository(): PlaylistRepository = playlistRepository
}
