package com.northstream.tv.data.model

import java.security.MessageDigest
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
    /**
     * Live output formats reported by the provider (`allowed_output_formats`), e.g.
     * `["m3u8", "ts"]`. Empty means "not known", which falls back to m3u8 + ts.
     */
    val outputFormats: List<String> = emptyList(),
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
    /** Provider-side stream id (Xtream), needed for EPG lookups. Null for M3U channels. */
    val providerId: String? = null,
    /**
     * Channel number the provider sent (`num` on Xtream, `tvg-chno` on M3U). Null when the
     * panel does not publish one; the UI then falls back to the position in the provider's list.
     */
    val number: Int? = null,
)

data class Playlist(
    val sourceId: String,
    val categories: List<Category>,
    val channels: List<Channel>,
    /**
     * True when a failed or empty answer left the stored catalogue on screen; it is not the
     * result of a fresh download. Live-TV carries it so the library can tell the viewer that the
     * list is the saved copy.
     */
    val servedFromCache: Boolean = false,
)

object PlaylistDefaults {
    /** Language-neutral label for provider items without a category; the UI shows it as-is. */
    const val UNCATEGORIZED_GROUP = "—"
    const val ASSET_SCHEME = "asset://"
}

/**
 * A digest of the connection a profile was opened with: server address, username and password.
 *
 * Two profiles with the same id are the same profile to the viewer (favourites and watch history
 * stay with it), but they are **not** the same connection after an edit of the address or the
 * login details. Everything that keeps something fetched from a provider — the workspace's
 * ViewModels since phase 10.1 and the TV guide cache since phase 10.11 — keys it by this digest, so
 * an edited profile can never be served data that came from the old server.
 *
 * The profile's name is deliberately not part of it: renaming a profile does not change which
 * server it talks to. The password never appears in the digest, only its SHA-256, so the value is
 * safe to use as a key.
 */
fun PlaylistSource.connectionFingerprint(): String {
    val connection = "${url.trim()}|${username.orEmpty().trim()}|${password.orEmpty()}"
    return MessageDigest.getInstance("SHA-256")
        .digest(connection.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }
}
