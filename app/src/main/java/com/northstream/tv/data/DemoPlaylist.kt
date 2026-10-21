package com.northstream.tv.data

import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType

/** Bundled, fully public test streams used for demos and manual verification. */
object DemoPlaylist {
    const val ASSET_NAME = "demo_playlist.m3u"

    val source = PlaylistSource(
        id = "demo",
        name = "Demokanaler (öppna testströmmar)",
        type = SourceType.M3U,
        url = PlaylistDefaults.ASSET_SCHEME + ASSET_NAME,
    )
}
