package com.northstream.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.DemoPlaylist
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.browse.BrowseScreen
import com.northstream.tv.ui.library.LibraryScreen
import com.northstream.tv.ui.library.SeriesDetailScreen
import com.northstream.tv.ui.player.PlayerScreen
import com.northstream.tv.ui.sources.SourcesScreen

private sealed interface Screen {
    data object Sources : Screen
    data class Browse(val source: PlaylistSource) : Screen
    data class Library(val source: PlaylistSource) : Screen
    data class Series(val source: PlaylistSource, val summary: SeriesSummary) : Screen
    data class Player(
        val request: PlaybackRequest,
        val returnTo: Screen,
        val sourceId: String,
    ) : Screen
}

/**
 * State-based navigation: sources → library (Xtream) or browse (M3U/demo) → player.
 * A [Screen.Player] remembers where it came from, so Back always lands on the right screen.
 *
 * Playback progress is stored centrally here (key + position only, never URLs), which keeps the
 * player itself free of storage concerns and means closing the player cannot lose favourites or
 * saved settings.
 */
@Composable
fun NorthStreamApp(container: AppContainer) {
    var sources by remember { mutableStateOf(container.sourceStore.load()) }
    var screen by remember { mutableStateOf<Screen>(Screen.Sources) }
    val playlistRepository = remember(container) { container.playlistRepository() }
    val contentRepository = remember(container) { container.contentRepository() }
    val connectionTester = remember(container) { container.connectionTester() }
    val continueWatchingStore = container.continueWatchingStore

    fun play(source: PlaylistSource, channel: Channel, returnTo: Screen) {
        screen = Screen.Player(
            request = PlaybackRequests.live(source, channel),
            returnTo = returnTo,
            sourceId = source.id,
        )
    }

    when (val current = screen) {
        Screen.Sources -> SourcesScreen(
            sources = sources,
            connectionTester = connectionTester,
            onOpenSource = { source ->
                screen = if (
                    source.type == SourceType.XTREAM &&
                    !source.url.startsWith(PlaylistDefaults.ASSET_SCHEME)
                ) {
                    Screen.Library(source)
                } else {
                    Screen.Browse(source)
                }
            },
            onOpenDemo = { screen = Screen.Browse(DemoPlaylist.source) },
            onSaveSource = { source -> sources = container.sourceStore.save(source) },
            onDeleteSource = { source ->
                container.favoritesStore.clear(source.id)
                continueWatchingStore.clear(source.id)
                sources = container.sourceStore.delete(source.id)
            },
        )

        is Screen.Browse -> BrowseScreen(
            source = current.source,
            repository = playlistRepository,
            favoritesStore = container.favoritesStore,
            onBack = { screen = Screen.Sources },
            onChannelClick = { channel -> play(current.source, channel, Screen.Browse(current.source)) },
        )

        is Screen.Library -> LibraryScreen(
            source = current.source,
            repository = contentRepository,
            favoritesStore = container.favoritesStore,
            continueWatchingStore = continueWatchingStore,
            connectionTester = connectionTester,
            onBack = { screen = Screen.Sources },
            onPlay = { request ->
                screen = Screen.Player(request, Screen.Library(current.source), current.source.id)
            },
            onOpenSeries = { summary -> screen = Screen.Series(current.source, summary) },
            onOpenDemo = { screen = Screen.Browse(DemoPlaylist.source) },
            onProfileSaved = { updated ->
                sources = container.sourceStore.save(updated)
                screen = Screen.Library(updated)
            },
            onProfileDeleted = {
                sources = container.sourceStore.delete(current.source.id)
                screen = Screen.Sources
            },
        )

        is Screen.Series -> SeriesDetailScreen(
            source = current.source,
            series = current.summary,
            repository = contentRepository,
            onBack = { screen = Screen.Library(current.source) },
            onPlay = { request ->
                screen = Screen.Player(
                    request = request,
                    returnTo = Screen.Series(current.source, current.summary),
                    sourceId = current.source.id,
                )
            },
        )

        is Screen.Player -> PlayerScreen(
            request = current.request,
            resumePositionMs = continueWatchingStore.positionFor(
                current.sourceId,
                current.request.contentKey,
            ),
            onProgress = { positionMs, durationMs ->
                val key = current.request.contentKey
                if (key != null) {
                    continueWatchingStore.record(
                        current.sourceId,
                        ContinueWatchingEntry(
                            key = key,
                            title = current.request.title,
                            subtitle = current.request.subtitle,
                            imageUrl = current.request.posterUrl,
                            positionMs = positionMs,
                            durationMs = durationMs,
                        ),
                    )
                }
            },
            onBack = { screen = current.returnTo },
        )
    }
}
