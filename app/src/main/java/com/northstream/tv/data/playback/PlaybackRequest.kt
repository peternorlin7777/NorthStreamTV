package com.northstream.tv.data.playback

import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Episode
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.xtream.XtreamUrls
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesDetail

/** One URL ExoPlayer can try, with an explicit MIME type when the container is known. */
data class PlaybackSource(
    val url: String,
    val mimeType: String? = null,
)

/**
 * A subtitle file that is played *next to* the stream instead of being embedded in it.
 *
 * Media3 side-loads these through `MediaItem.SubtitleConfiguration`, so they appear as ordinary text
 * tracks and can be chosen and switched off exactly like embedded subtitles. No catalog source
 * supplies them today (the Xtream API and M3U have no standard field for it), so this is empty for
 * every request the app currently builds; it exists so a provider that does have external files can
 * use them without touching the player.
 */
data class SubtitleSource(
    val url: String,
    /** ISO language code; the player shows the resolved language name when present. */
    val language: String? = null,
    /** Shown instead of the language when the provider names the track. */
    val label: String? = null,
    /** Container MIME type; inferred from the file extension when the provider does not say. */
    val mimeType: String? = null,
    /** Selected by Media3 on load, used for a provider's "default" subtitle. */
    val isDefault: Boolean = false,
)

/** Everything the player needs: labels for the overlay plus ordered playback candidates. */
data class PlaybackRequest(
    val title: String,
    val subtitle: String,
    val sources: List<PlaybackSource>,
    /** Side-loaded subtitle files, in provider order. Empty for embedded-only streams. */
    val externalSubtitles: List<SubtitleSource> = emptyList(),
    /**
     * Stable content key (`live:<id>`, `vod:<id>`, `series_ep:<id>`) used for per-item progress.
     * It is deliberately not a URL: progress is stored without any credentials in it.
     */
    val contentKey: String? = null,
    /** Poster/logo URL shown in "Fortsätt titta". */
    val posterUrl: String? = null,
    /** Live streams have no meaningful resume position. */
    val isLive: Boolean = false,
    /**
     * Episode ownership for series playback. Only ids and labels are carried (never a URL), so
     * progress can be saved and "Fortsätt titta" can reopen the right episode later.
     */
    val seriesProviderId: String? = null,
    val seriesName: String? = null,    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String? = null,
)



/**
 * Builds playback URLs the way Xtream panels document them.
 *
 * Live streams are served as `…/live/{user}/{pass}/{stream_id}.{ext}` where the extension comes
 * from the account's `allowed_output_formats` (m3u8 / ts). VOD and episodes use the
 * `container_extension` returned by the API. Because providers differ, each request carries
 * ordered fallbacks; the player tries the next candidate when one format fails.
 */
object PlaybackRequests {

    private val LIVE_EXTENSIONS = listOf("m3u8", "ts")
    private val MOVIE_EXTENSIONS = listOf("mp4", "mkv", "avi")
    private val MIME_TYPES = mapOf(
        "m3u8" to "application/x-mpegURL",
        "mpd" to "application/dash+xml",
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
    )

    fun live(source: PlaylistSource, channel: Channel): PlaybackRequest {
        val isBundled = source.url.startsWith(PlaylistDefaults.ASSET_SCHEME)
        val extensions = if (source.type == com.northstream.tv.data.model.SourceType.XTREAM && !isBundled) {
            val declared = source.outputFormats.filter { it in LIVE_EXTENSIONS }
            (declared + LIVE_EXTENSIONS).distinct()
        } else {
            emptyList()
        }

        return PlaybackRequest(
            title = channel.name,
            subtitle = channel.groupTitle,
            sources = candidatesFrom(channel.streamUrl, extensions),
            contentKey = "live:${channel.id}",
            posterUrl = channel.logoUrl,
            isLive = true,
        )
    }

    fun movie(movie: Movie): PlaybackRequest = PlaybackRequest(
        title = movie.name,
        subtitle = movie.groupTitle,
        sources = candidatesFrom(movie.streamUrl, fallbacks(movie.containerExtension, MOVIE_EXTENSIONS)),
        contentKey = "vod:${movie.id}",
        posterUrl = movie.logoUrl,
    )

    /**
     * A film for playback, with the stream URL built now rather than stored with the catalog.
     *
     * A catalog row carries only the provider's `stream_id`, so the authenticated URL is composed
     * from the saved profile at the moment the viewer presses play. A source that is not Xtream
     * (or a row that already carries a URL) is used as it is.
     */
    fun movie(source: PlaylistSource, movie: Movie): PlaybackRequest {
        val url = movie.streamUrl.takeIf { it.isNotBlank() }
            ?: XtreamUrls.movieStreamUrl(
                host = source.url,
                username = source.username.orEmpty(),
                password = source.password.orEmpty(),
                streamId = movie.providerId,
                extension = movie.containerExtension,
            )
        return PlaybackRequest(
            title = movie.name,
            subtitle = movie.groupTitle,
            sources = candidatesFrom(url, fallbacks(movie.containerExtension, MOVIE_EXTENSIONS)),
            contentKey = "vod:${movie.id}",
            posterUrl = movie.logoUrl,
        )
    }

    fun episode(series: SeriesDetail, episode: Episode): PlaybackRequest = PlaybackRequest(
        title = series.name,
        // The player composes the localised "S1 · E2" prefix from seasonNumber/episodeNumber.
        subtitle = episode.title,
        sources = candidatesFrom(episode.streamUrl, fallbacks(episode.containerExtension, MOVIE_EXTENSIONS)),
        contentKey = "series_ep:${episode.id}",
        posterUrl = series.coverUrl,
        // Only the provider's own series id is stored, never the stream URL.
        seriesProviderId = series.providerId.takeIf { it.isNotBlank() },
        seriesName = series.name,
        seasonNumber = episode.season,
        episodeNumber = episode.number,
        episodeTitle = episode.title,
    )

    /** Ordered, de-duplicated candidates derived from a single stream URL. */
    fun candidatesFrom(url: String, extensions: List<String>): List<PlaybackSource> {
        if (url.isBlank()) return emptyList()
        val trimmed = url.trim()

        // A URL with a query string is tried verbatim: rewriting the path would break tokens.
        if ('?' in trimmed) {
            val extension = trimmed.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "")
            return listOf(PlaybackSource(trimmed, mimeTypeFor(extension)))
        }

        val path = trimmed.substringAfterLast('/')
        val dotIndex = path.lastIndexOf('.')
        val rawExtension = if (dotIndex > 0) path.substring(dotIndex + 1) else ""
        val hasExtension = rawExtension.length in 1..5 && rawExtension.all { it.isLetterOrDigit() }
        val base = if (hasExtension) trimmed.substring(0, trimmed.length - rawExtension.length - 1) else trimmed

        if (extensions.isEmpty()) {
            return listOf(PlaybackSource(trimmed, mimeTypeFor(rawExtension)))
        }

        val ordered = extensions
            .map { it.trim().trimStart('.').lowercase() }
            .filter { it.isEmpty() || it.all { char -> char.isLetterOrDigit() } }
            .distinct()
            .map { extension ->
                if (extension.isEmpty()) {
                    PlaybackSource(base, null)
                } else {
                    PlaybackSource("$base.$extension", mimeTypeFor(extension))
                }
            }

        val original = PlaybackSource(trimmed, mimeTypeFor(rawExtension))
        if (!hasExtension) return ordered.distinctBy { it.url }

        // Keep the provider's declared format order; only prepend the original URL when the
        // declared list does not already contain that exact format.
        val withOriginal = if (ordered.any { it.url == trimmed }) ordered else listOf(original) + ordered
        return withOriginal.distinctBy { it.url }
    }

    fun mimeTypeFor(extension: String): String? = MIME_TYPES[extension.lowercase()]

    private fun fallbacks(containerExtension: String, defaults: List<String>): List<String> =
        (listOf(containerExtension) + defaults).map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
}
