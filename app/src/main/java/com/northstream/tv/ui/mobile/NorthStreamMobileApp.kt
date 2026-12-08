package com.northstream.tv.ui.mobile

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
import com.northstream.tv.ui.PlaybackSession
import com.northstream.tv.ui.browse.BrowseScreen
import com.northstream.tv.ui.library.ProfileViewModelHost
import com.northstream.tv.ui.library.workspaceKey
import com.northstream.tv.ui.library.ReleaseProfileViewModelStore
import com.northstream.tv.ui.player.Media3PlayerScreen
import com.northstream.tv.ui.savePlaybackProgress
import com.northstream.tv.ui.sources.SourcesScreen
import kotlinx.coroutines.launch

private sealed interface MobileScreen {
    data object Sources : MobileScreen
    data class Browse(val source: PlaylistSource) : MobileScreen
    data class Library(val source: PlaylistSource) : MobileScreen
}

/**
 * Phone shell: the same state-based navigation and single-player overlay as the TV app, with the
 * touch workspace in [MobileLibraryScreen]. Sources and the M3U/demo browser are shared, so a
 * profile added on the phone is the same stored profile the TV app opens.
 */
@Composable
fun NorthStreamMobileApp(
    container: AppContainer,
    /**
     * Open the only saved profile straight away. `true` only on a cold start (the activity was
     * created without saved state): a recreation, a return from the profile list or a profile that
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
            MobileScreen.Sources -> {
                // Same as the TV shell: the list means no profile is open.
                ReleaseProfileViewModelStore()
                SourcesScreen(
                    sources = sources,
                    connectionTester = connectionTester,
                    onOpenSource = { source -> screen = screenFor(source) },
                    onOpenDemo = { screen = MobileScreen.Browse(DemoPlaylist.source) },
                    onSaveSource = { source -> sources = container.sourceStore.save(source) },
                    onDeleteSource = { source ->
                        container.favoritesStore.clear(source.id)
                        continueWatchingStore.clear(source.id)
                        scope.launch { container.catalogCache.clear(source) }
                        sources = container.sourceStore.delete(source.id)
                    },
                )
            }

            is MobileScreen.Browse -> BrowseScreen(
                source = current.source,
                repository = playlistRepository,
                favoritesStore = container.favoritesStore,
                onBack = { screen = MobileScreen.Sources },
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

            // The same per-profile lifetime as the TV shell: a phone pays for the retained
            // catalogues just as much, and the stored copy makes the next visit local again.
            // Same as the TV shell: the workspace belongs to the profile and its connection.
            is MobileScreen.Library -> ProfileViewModelHost(current.source.workspaceKey()) {
                MobileLibraryScreen(
                    source = current.source,
                    repository = contentRepository,
                    favoritesStore = container.favoritesStore,
                    continueWatchingStore = continueWatchingStore,
                    connectionTester = connectionTester,
                    onBack = { screen = MobileScreen.Sources },
                    onPlay = { session -> playback = session },
                    onOpenDemo = { screen = MobileScreen.Browse(DemoPlaylist.source) },
                    onProfileSaved = { stored ->
                        sources = container.sourceStore.save(stored)
                        // An edit keeps the profile's id and reopens the workspace on the new
                        // connection. A profile added in settings is new, so it is only stored:
                        // the viewer stays where they are and finds the card in the list.
                        if (stored.id == current.source.id) screen = MobileScreen.Library(stored)
                    },
                    onProfileDeleted = {
                        // Same as the TV shell: the deleted profile must leave the rendered list too.
                        sources = container.sourceStore.delete(current.source.id)
                        scope.launch { container.catalogCache.clear(current.source) }
                        screen = MobileScreen.Sources
                    },
                    playbackClosedToken = playbackClosedToken,
                    catalogSettings = container.catalogSettings,
                )
            }
        }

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
                touchFirst = true,
            )
        }
    }
}

/** The one routing rule: who opens the library and who opens the browser. */
private fun screenFor(source: PlaylistSource): MobileScreen =
    if (
        source.type == SourceType.XTREAM &&
        !source.url.startsWith(PlaylistDefaults.ASSET_SCHEME)
    ) {
        MobileScreen.Library(source)
    } else {
        MobileScreen.Browse(source)
    }

/**
 * Where the app starts: the only saved profile opens on a cold start, everything else starts on the
 * profile list. Decided once, when the shell is composed - never as a reaction to the number of
 * profiles - so that going back to the list can never be undone by the list itself.
 */
private fun initialScreen(sources: List<PlaylistSource>, autoOpenSingleProfile: Boolean): MobileScreen {
    val only = sources.singleOrNull() ?: return MobileScreen.Sources
    return if (autoOpenSingleProfile) screenFor(only) else MobileScreen.Sources
}
