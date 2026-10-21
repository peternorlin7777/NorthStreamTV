package com.northstream.tv.data.model

import kotlinx.serialization.Serializable

/** What kind of content a channel/stream represent. Only LIVE is used by the UI today. */
enum class StreamKind { LIVE, MOVIE, SERIES }

enum class SourceType { M3U, XTREAM }

/**
 * A playlist provider saved on the device.
 *
 * `@Serializable` so it can be persisted with kotlinx.serialization. Credentials never leave
 * the device and are never hardcoded in the repository.
 */
@Serializable
data class PlaylistSource(
    val id: String,
    val name: String,
    val type: SourceType,
    /** M3U/M3U8 URL, Xtream server base URL, or `asset://<file>` for bundled demo content. */
    val url: String,
    val username: String? = null,
    val password: String? = null,
)

data class Category(
    val id: String,
    val name: String,
    val kind: StreamKind = StreamKind.LIVE,
)

data class Channel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val groupTitle: String = PlaylistDefaults.UNCATEGORIZED_GROUP,
    val logoUrl: String? = null,
    /** `tvg-id` from M3U / `epg_channel_id` from Xtream. Groundwork for EPG support. */
    val epgChannelId: String? = null,
    val kind: StreamKind = StreamKind.LIVE,
    val sourceId: String = "",
)

data class Playlist(
    val sourceId: String,
    val categories: List<Category>,
    val channels: List<Channel>,
)

object PlaylistDefaults {
    const val UNCATEGORIZED_GROUP = "Okategoriserat"
    const val ASSET_SCHEME = "asset://"
}
