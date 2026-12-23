package com.northstream.tv.data.model

import com.northstream.tv.R
import com.northstream.tv.core.UserMessage

/**
 * A category list plus the items that belong to it. Used by every Xtream section.
 *
 * [truncated] is true when the provider sent more items than the app keeps (see
 * `XtreamParser.MAX_CATALOG_ITEMS`); the UI then shows one quiet line instead of pretending the
 * list is complete.
 */
data class Catalog<T>(
    val categories: List<Category>,
    val items: List<T>,
    val truncated: Boolean = false,
    /**
     * True when the list was cut short by a real `OutOfMemoryError` while it was read. The rows in
     * [items] are then usable but incomplete, so they must never replace a working stored catalog.
     */
    val outOfMemory: Boolean = false,
    /**
     * True when a download failed or was cut short and the stored copy answered instead. The UI
     * then says it shows a saved catalog, so an old list never looks like a fresh answer.
     */
    val servedFromCache: Boolean = false,
)

/**
 * A movie from `get_vod_streams`.
 *
 * The list is deliberately light: a provider can publish more than 200 000 titles, and every
 * field here is retained for every one of them. There is no plot here at all - it is fetched for
 * the one film the viewer opens - and [streamUrl] stays empty for catalog rows, because the
 * authenticated URL is built from the saved profile at playback time.
 */
data class Movie(
    val id: String,
    val name: String,
    /**
     * Only set by sources that are not Xtream (and by tests). A catalog row leaves it empty so
     * 200 000 rows never hold 200 000 authenticated URLs.
     */
    val streamUrl: String = "",
    val groupTitle: String = PlaylistDefaults.UNCATEGORIZED_GROUP,
    val logoUrl: String? = null,
    val containerExtension: String = "mp4",
    val rating: String? = null,
    val duration: String? = null,
    /** Release year, when the panel publishes one. Never guessed from the title. */
    val year: String? = null,
    val genre: String? = null,
    val sourceId: String = "",
    /** Provider's `added` timestamp in epoch seconds, when the panel sends one. */
    val addedAtSeconds: Long? = null,
    /**
     * The provider's own `stream_id`. Never shown; it exists so the stream URL can be built from
     * the saved profile instead of being written to the catalog cache.
     */
    val providerId: String = "",
)

/** A series as returned by `get_series` (episodes are loaded separately). */
data class SeriesSummary(
    val id: String,
    /** The provider's own `series_id`, needed for `get_series_info`. */
    val providerId: String,
    val name: String,
    val groupTitle: String = PlaylistDefaults.UNCATEGORIZED_GROUP,
    val coverUrl: String? = null,
    val plot: String? = null,
    val rating: String? = null,
    val year: String? = null,
    val sourceId: String = "",
    /** Provider's `last_modified` timestamp in epoch seconds, when the panel sends one. */
    val addedAtSeconds: Long? = null,
)

data class SeriesDetail(
    val id: String,
    /** The provider's own `series_id`; needed to reopen the series (resume, "Fortsätt titta"). */
    val providerId: String = "",
    val name: String,
    val coverUrl: String? = null,
    val plot: String? = null,
    val rating: String? = null,
    val year: String? = null,
    val genre: String? = null,
    val seasons: List<Season> = emptyList(),
) {
    val episodeCount: Int get() = seasons.sumOf { it.episodes.size }
}

data class Season(
    val number: Int,
    val name: String,
    val episodes: List<Episode> = emptyList(),
)

data class Episode(
    val id: String,
    val title: String,
    val season: Int,
    val number: Int,
    val streamUrl: String,
    val containerExtension: String = "mp4",
    val plot: String? = null,
    val duration: String? = null,
)

/** One programme listing from `get_short_epg` / `get_simple_data_table`. */
data class EpgEntry(
    val id: String,
    val channelId: String,
    val title: String,
    val description: String,
    val startMillis: Long,
    val endMillis: Long,
    val nowPlaying: Boolean = false,
    val hasArchive: Boolean = false,
)

/**
 * Verified account information from `player_api.php` (no `action`).
 *
 * The password is never part of this model: it is only used while building request URLs.
 */
data class XtreamAccount(
    val username: String,
    val status: String,
    val isActive: Boolean,
    val isTrial: Boolean = false,
    val expiresAtMillis: Long? = null,
    val maxConnections: Int? = null,
    val activeConnections: Int? = null,
    val allowedOutputFormats: List<String> = emptyList(),
    val serverUrl: String? = null,
    val serverProtocol: String? = null,
    val timezone: String? = null,
    val serverNowMillis: Long? = null,
) {
    /**
     * Short status line used in Settings and the login form, as localisable parts.
     *
     * The UI joins the parts with a separator, so an English device reads an English summary and
     * a Swedish device a Swedish one.
     */
    val summary: List<UserMessage>
        get() = buildList {
            add(
                when {
                    isActive -> UserMessage(R.string.account_active)
                    status.isBlank() -> UserMessage(R.string.account_inactive)
                    else -> UserMessage(R.string.account_inactive_status, listOf(status))
                },
            )
            if (isTrial) add(UserMessage(R.string.account_trial))
            maxConnections?.let { max ->
                add(UserMessage(R.string.account_connections, listOf(activeConnections ?: 0, max)))
            }
            add(
                expiresAtMillis?.let { UserMessage(R.string.account_valid_until, listOf(formatEpoch(it))) }
                    ?: UserMessage(R.string.account_no_expiry),
            )
        }
}

private fun formatEpoch(millis: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
        .format(java.util.Date(millis))
