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
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.ui.browse.BrowseScreen
import com.northstream.tv.ui.library.LibraryScreen
import com.northstream.tv.ui.library.ProfileViewModelHost
import com.northstream.tv.ui.library.workspaceKey
import com.northstream.tv.ui.library.ReleaseProfileViewModelStore
import com.northstream.tv.ui.player.Media3PlayerScreen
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
fun NorthStreamApp(
    container: AppContainer,
    /**
     * Open the only saved profile straight away. `true` only on a cold start (the activity was
     * created without saved state): a recreation, a return from "switch profile" or a profile that
     * was just deleted must still show the list.
     */
    autoOpenSingleProfile: Boolean = false,
) {
    var sources by remember { mutableStateOf(container.sourceStore.load()) }
    var screen by remember { mutableStateOf(initialScreen(sources, autoOpenSingleProfile)) }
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
            Screen.Sources -> {
                // No profile is open here: a store kept through an activity recreation must not
                // outlive the profile screen that showed it.
                ReleaseProfileViewModelStore()
                SourcesScreen(
                    sources = sources,
                    connectionTester = connectionTester,
                    onOpenSource = { source -> screen = screenFor(source) },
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
            }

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

            // One ViewModel store per open profile: leaving the profile clears its catalogues,
            // guide and EPG, and reopening it re-reads the stored copy from disk.
            // Keyed by the profile *and* its connection: saving an edit of the server or the
            // login details clears the old workspace and opens the new one (phase 10.1).
            is Screen.Library -> ProfileViewModelHost(current.source.workspaceKey()) {
                LibraryScreen(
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
                    onProfileSaved = { stored ->
                        sources = container.sourceStore.save(stored)
                        // An edit keeps the profile's id and reopens the workspace on the new
                        // connection. A profile added in settings is new, so it is only stored:
                        // the viewer stays where they are and finds the card in the list.
                        if (stored.id == current.source.id) screen = Screen.Library(stored)
                    },
                    onProfileDeleted = {
                        // The deleted profile has to leave the list the sources screen is rendered
                        // from, not just the store: without this the card stayed on screen until
                        // the app was restarted.
                        sources = container.sourceStore.delete(current.source.id)
                        scope.launch { container.catalogCache.clear(current.source) }
                        screen = Screen.Sources
                    },
                )
            }
        }

        // The player sits above the current screen and owns the single ExoPlayer instance.
        playback?.let { session ->
            Media3PlayerScreen(
                request = session.request,
                resumePositionMs = continueWatchingStore.positionFor(
                    session.sourceId,
                    session.request.contentKey,
                ),
                onProgress = { positionMs, durationMs ->
                    savePlaybackProgress(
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

/** The one routing rule: who opens the library and who opens the browser. */
private fun screenFor(source: PlaylistSource): Screen =
    if (
        source.type == SourceType.XTREAM &&
        !source.url.startsWith(PlaylistDefaults.ASSET_SCHEME)
    ) {
        Screen.Library(source)
    } else {
        Screen.Browse(source)
    }

/**
 * Where the app starts.
 *
 * Exactly one saved profile opens straight away on a cold start - to the same destination a click on
 * its card gives. Nothing else does: no profiles show the welcome screen, two or more show the list.
 * The decision is made here, once, when the shell is composed, which is what keeps the list reachable
 * afterwards (back, "switch profile", a profile that was just deleted all set the screen directly and
 * never bounce back into a profile).
 */
private fun initialScreen(sources: List<PlaylistSource>, autoOpenSingleProfile: Boolean): Screen {
    val only = sources.singleOrNull() ?: return Screen.Sources
    return if (autoOpenSingleProfile) screenFor(only) else Screen.Sources
}
