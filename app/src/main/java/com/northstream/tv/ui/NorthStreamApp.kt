package com.northstream.tv.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.DemoPlaylist
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.browse.BrowseScreen
import com.northstream.tv.ui.library.LibraryScreen
import com.northstream.tv.ui.player.PlayerScreen
import com.northstream.tv.ui.sources.SourcesScreen
import kotlinx.coroutines.launch

private sealed interface Screen {
    data object Sources : Screen
    data class Browse(val source: PlaylistSource) : Screen
    data class Library(val source: PlaylistSource) : Screen
}

/**
 * App shell.
 *
 * Navigation is state based: sources → library (Xtream) or browse (M3U/demo), with the player as
 * an overlay on top of whichever screen started it. Keeping the underlying screen composed is
 * what preserves catalog scroll, filters and focus, so closing the player lands exactly where the
 * viewer left off. Playback progress is stored centrally here (key + position only, never URLs).
 */
@Composable
fun NorthStreamApp(container: AppContainer) {
    var sources by remember { mutableStateOf(container.sourceStore.load()) }
    var screen by remember { mutableStateOf<Screen>(Screen.Sources) }
    var playback by remember { mutableStateOf<PlaybackSession?>(null) }
    var playbackClosedToken by remember { mutableIntStateOf(0) }

    val playlistRepository = remember(container) { container.playlistRepository() }
    val contentRepository = remember(container) { container.contentRepository() }
    val connectionTester = remember(container) { container.connectionTester() }
    val continueWatchingStore = container.continueWatchingStore
    val scope = rememberCoroutineScope()

    fun closePlayback() {
        playback = null
        playbackClosedToken++
    }

    Box(modifier = Modifier.fillMaxSize()) {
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
                    // The stored catalogs of a deleted profile are dead weight on a TV box.
                    scope.launch { container.catalogCache.clear(source) }
                    sources = container.sourceStore.delete(source.id)
                },
            )

            is Screen.Browse -> BrowseScreen(
                source = current.source,
                repository = playlistRepository,
                favoritesStore = container.favoritesStore,
                onBack = { screen = Screen.Sources },
                onChannelClick = { channel ->
                    playback = PlaybackSession(
                        request = PlaybackRequests.live(current.source, channel),
                        sourceId = current.source.id,
                    )
                },
                onChannelPlay = { channel, channels ->
                    playback = PlaybackSession(
                        request = PlaybackRequests.live(current.source, channel),
                        sourceId = current.source.id,
                        liveSource = current.source,
                        liveChannels = channels,
                        liveIndex = channels.indexOfFirst { it.id == channel.id },
                    )
                },
            )

            is Screen.Library -> LibraryScreen(
                source = current.source,
                repository = contentRepository,
                favoritesStore = container.favoritesStore,
                continueWatchingStore = continueWatchingStore,
                connectionTester = connectionTester,
                onBack = { screen = Screen.Sources },
                onPlay = { session -> playback = session },
                playbackClosedToken = playbackClosedToken,
                onOpenDemo = { screen = Screen.Browse(DemoPlaylist.source) },
                catalogSettings = container.catalogSettings,
                onProfileSaved = { updated ->
                    sources = container.sourceStore.save(updated)
                    screen = Screen.Library(updated)
                },
                onProfileDeleted = {
                    container.sourceStore.delete(current.source.id)
                    scope.launch { container.catalogCache.clear(current.source) }
                    screen = Screen.Sources
                },
            )
        }

        // The player sits above the current screen and owns the single ExoPlayer instance.
        playback?.let { session ->
            PlayerScreen(
                request = session.request,
                resumePositionMs = continueWatchingStore.positionFor(
                    session.sourceId,
                    session.request.contentKey,
                ),
                onProgress = { positionMs, durationMs ->
                    saveProgress(
                        store = continueWatchingStore,
                        session = session,
                        positionMs = positionMs,
                        durationMs = durationMs,
                    )
                },
                onZap = if (session.canZap) {
                    { direction ->
                        val nextChannel = session.channelAfter(direction)
                        val source = session.liveSource
                        if (nextChannel != null && source != null) {
                            playback = session.copy(
                                request = PlaybackRequests.live(source, nextChannel),
                                liveIndex = session.liveChannels.indexOfFirst {
                                    it.id == nextChannel.id
                                },
                            )
                        }
                    }
                } else {
                    null
                },
                onBack = { closePlayback() },
            )
        }
    }
}

/**
 * Persists position + metadata for a film, episode or last-watched channel. URLs are never
 * stored: the entry only carries the content key and labels, and playback is rebuilt from the
 * catalog.
 */
private fun saveProgress(
    store: com.northstream.tv.data.local.ContinueWatchingStore,
    session: PlaybackSession,
    positionMs: Long,
    durationMs: Long,
) {
    val request: PlaybackRequest = session.request
    val key = request.contentKey ?: return
    store.record(
        session.sourceId,
        ContinueWatchingEntry(
            key = key,
            title = request.title,
            subtitle = request.subtitle,
            imageUrl = request.posterUrl,
            positionMs = positionMs,
            durationMs = durationMs,
            seriesProviderId = request.seriesProviderId,
            seriesName = request.seriesName,
            seasonNumber = request.seasonNumber,
            episodeNumber = request.episodeNumber,
            episodeTitle = request.episodeTitle,
        ),
    )
}
