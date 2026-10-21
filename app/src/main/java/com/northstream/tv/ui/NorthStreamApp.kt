package com.northstream.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.northstream.tv.core.AppContainer
import com.northstream.tv.data.DemoPlaylist
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.ui.browse.BrowseScreen
import com.northstream.tv.ui.player.PlayerScreen
import com.northstream.tv.ui.sources.SourcesScreen

private sealed interface Screen {
    data object Sources : Screen
    data class Browse(val source: PlaylistSource) : Screen
    data class Player(val channel: Channel, val source: PlaylistSource) : Screen
}

/**
 * Tiny state-based navigation. Only three screens exist today; when movies, series,
 * EPG and favourites are added this becomes a NavHost without touching the data layer.
 */
@Composable
fun NorthStreamApp(container: AppContainer) {
    var sources by remember { mutableStateOf(container.sourceStore.load()) }
    var screen by remember { mutableStateOf<Screen>(Screen.Sources) }
    val repository = remember(container) { container.playlistRepository() }

    when (val current = screen) {
        Screen.Sources -> SourcesScreen(
            sources = sources,
            onOpenSource = { screen = Screen.Browse(it) },
            onOpenDemo = { screen = Screen.Browse(DemoPlaylist.source) },
            onSaveSource = { source -> sources = container.sourceStore.save(source) },
            onDeleteSource = { source -> sources = container.sourceStore.delete(source.id) },
        )

        is Screen.Browse -> BrowseScreen(
            source = current.source,
            repository = repository,
            onBack = { screen = Screen.Sources },
            onChannelClick = { channel -> screen = Screen.Player(channel, current.source) },
        )

        is Screen.Player -> PlayerScreen(
            channel = current.channel,
            onBack = { screen = Screen.Browse(current.source) },
        )
    }
}
