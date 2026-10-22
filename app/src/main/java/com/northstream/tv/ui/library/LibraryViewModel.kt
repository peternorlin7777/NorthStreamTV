package com.northstream.tv.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.epg.GuideWindow
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.data.model.XtreamAccount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Loads every Xtream section for one profile once, and keeps each section's own
 * loading/error state so one failing endpoint never hides the others.
 *
 * The TV guide is loaded lazily (only when the guide is opened) because it needs the channel list
 * and the provider's bulk XMLTV answer; the repository caches it for ten minutes.
 */
class LibraryViewModel(
    private val source: PlaylistSource,
    private val repository: ContentRepository,
) : ViewModel() {

    private val _live = MutableStateFlow<Loadable<CatalogData<Channel>>>(Loadable.Loading)
    val live: StateFlow<Loadable<CatalogData<Channel>>> = _live.asStateFlow()

    private val _movies = MutableStateFlow<Loadable<CatalogData<Movie>>>(Loadable.Loading)
    val movies: StateFlow<Loadable<CatalogData<Movie>>> = _movies.asStateFlow()

    private val _series = MutableStateFlow<Loadable<CatalogData<SeriesSummary>>>(Loadable.Loading)
    val series: StateFlow<Loadable<CatalogData<SeriesSummary>>> = _series.asStateFlow()

    private val _account = MutableStateFlow<Loadable<XtreamAccount>>(Loadable.Loading)
    val account: StateFlow<Loadable<XtreamAccount>> = _account.asStateFlow()

    private val _guide = MutableStateFlow<Loadable<GuideResult>?>(null)
    val guide: StateFlow<Loadable<GuideResult>?> = _guide.asStateFlow()

    private val _guideChannel = MutableStateFlow<Channel?>(null)
    val guideChannel: StateFlow<Channel?> = _guideChannel.asStateFlow()

    private val _epg = MutableStateFlow<Loadable<EpgData>?>(null)
    val epg: StateFlow<Loadable<EpgData>?> = _epg.asStateFlow()

    init {
        loadLive()
        loadMovies()
        loadSeries()
        loadAccount()
    }

    fun retryLive() = loadLive()

    fun retryMovies() = loadMovies()

    fun retrySeries() = loadSeries()

    fun retryAccount() = loadAccount()

    /**
     * Loads the bulk guide. Safe to call whenever the guide becomes visible: an already loaded
     * result is kept unless [force] is set (the "Uppdatera" button).
     */
    fun loadGuide(force: Boolean = false) {
        val channels = (_live.value as? Loadable.Ready)?.value?.items.orEmpty()
        if (channels.isEmpty()) return
        val current = _guide.value
        if (!force && (current is Loadable.Loading || current is Loadable.Ready)) return

        _guide.value = Loadable.Loading
        viewModelScope.launch {
            _guide.value = try {
                val window = GuideWindow.around(System.currentTimeMillis())
                Loadable.Ready(
                    repository.guide(
                        source = source,
                        channels = channels,
                        windowStartMillis = window.startMillis,
                        windowEndMillis = window.endMillis,
                        force = force,
                    ),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (outOfMemory: OutOfMemoryError) {
                Loadable.Failed(OUT_OF_MEMORY_MESSAGE)
            } catch (error: Exception) {
                Loadable.Failed(userMessage(error))
            }
        }
    }

    fun refreshGuide() = loadGuide(force = true)

    fun selectGuideChannel(channel: Channel) {
        _guideChannel.value = channel
        loadEpg(channel)
    }

    fun retryEpg() {
        _guideChannel.value?.let { loadEpg(it) }
    }

    private fun loadLive() = launchLoad(_live) {
        val playlist = repository.live(source)
        CatalogData(categories = playlist.categories, items = playlist.channels)
    }

    private fun loadMovies() = launchLoad(_movies) {
        val catalog = repository.movies(source)
        CatalogData(categories = catalog.categories, items = catalog.items)
    }

    private fun loadSeries() = launchLoad(_series) {
        val catalog = repository.series(source)
        CatalogData(categories = catalog.categories, items = catalog.items)
    }

    private fun loadAccount() = launchLoad(_account) { repository.account(source) }

    private fun loadEpg(channel: Channel) {
        _epg.value = Loadable.Loading
        viewModelScope.launch {
            _epg.value = try {
                Loadable.Ready(EpgData(channel, repository.epg(source, channel)))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (outOfMemory: OutOfMemoryError) {
                Loadable.Failed(OUT_OF_MEMORY_MESSAGE)
            } catch (error: Exception) {
                Loadable.Failed(userMessage(error))
            }
        }
    }

    private fun <T> launchLoad(target: MutableStateFlow<Loadable<T>>, block: suspend () -> T) {
        target.value = Loadable.Loading
        viewModelScope.launch {
            target.value = try {
                Loadable.Ready(block())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (outOfMemory: OutOfMemoryError) {
                // The catalog was too large for this device. Report it as a memory problem, not
                // as a broken Xtream answer, and leave the other sections usable.
                Loadable.Failed(OUT_OF_MEMORY_MESSAGE)
            } catch (error: Exception) {
                Loadable.Failed(userMessage(error))
            }
        }
    }

    private fun userMessage(error: Exception): String =
        error.message?.takeIf { it.isNotBlank() }
            ?: "Ett oväntat fel inträffade. Försök igen."

    private companion object {
        const val OUT_OF_MEMORY_MESSAGE =
            "Katalogen är för stor för enhetens minne. Stäng andra appar och försök igen."
    }
}

class LibraryViewModelFactory(
    private val source: PlaylistSource,
    private val repository: ContentRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        LibraryViewModel(source, repository) as T
}
