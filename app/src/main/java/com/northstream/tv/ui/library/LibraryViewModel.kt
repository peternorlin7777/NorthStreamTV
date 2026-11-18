package com.northstream.tv.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.northstream.tv.R
import com.northstream.tv.core.UserMessage
import com.northstream.tv.core.userMessageOrNull
import com.northstream.tv.data.CatalogMaintenance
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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Loads every Xtream section for one profile once, and keeps each section's own
 * loading/error state so one failing endpoint never hides the others.
 *
 * The catalogs come from the repository, which keeps them on disk and only downloads a section
 * when its stored copy is older than 72 hours; [refreshCatalogs] is the manual way to force a
 * download of all three at once.
 *
 * The TV guide is loaded lazily (only when the guide is opened) because it needs the channel list
 * and the provider's bulk XMLTV answer; the repository caches it for ten minutes.
 */
class LibraryViewModel(
    private val source: PlaylistSource,
    private val repository: ContentRepository,
) : ViewModel() {

    /** Null for repositories that do not store their catalogs (tests, demo content). */
    private val maintenance = repository as? CatalogMaintenance

    /** When the stored catalogs were downloaded, shown next to the "Hämta nu" button. */
    private val _catalogFetchedAt = MutableStateFlow<Long?>(null)
    val catalogFetchedAt: StateFlow<Long?> = _catalogFetchedAt.asStateFlow()

    /** Whether this profile can download its catalogs again on demand. */
    val canRefreshCatalogs: Boolean get() = maintenance != null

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

    /** How many catalogs are being read or downloaded right now. */
    private val activeCatalogLoads = MutableStateFlow(0)

    /** True while a catalog the viewer asked for is being loaded. */
    val catalogsLoading: StateFlow<Boolean> = activeCatalogLoads
        .map { it > 0 }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private var liveStarted = false
    private var moviesStarted = false
    private var seriesStarted = false

    // Live-TV is what the workspace shows first and what every profile has, so only its catalog
    // (and the cheap account call) is read at startup. Filmer and Serier are read when the viewer
    // opens them, which keeps a two hundred thousand title catalog out of the start-up path.
    init {
        viewModelScope.launch { _catalogFetchedAt.value = maintenance?.lastFetchedAt(source) }
        ensureLive()
        loadAccount()
    }

    /** Reads the live catalog the first time it is needed; later calls do nothing. */
    fun ensureLive() {
        if (liveStarted) return
        liveStarted = true
        loadLive()
    }

    fun ensureMovies() {
        if (moviesStarted) return
        moviesStarted = true
        loadMovies()
    }

    fun ensureSeries() {
        if (seriesStarted) return
        seriesStarted = true
        loadSeries()
    }

    /**
     * Downloads Live-TV, Filmer and Serier again, whatever the stored copies say. The stored
     * lines stay until the new answer replaces them, so a failed download keeps the old content.
     */
    fun refreshCatalogs() {
        viewModelScope.launch {
            maintenance?.expire(source)
            _catalogFetchedAt.value = maintenance?.lastFetchedAt(source)
            liveStarted = true
            moviesStarted = true
            seriesStarted = true
            loadLive()
            loadMovies()
            loadSeries()
        }
    }

    /**
     * Reloads the catalogs only when the stored copy no longer matches the chosen interval, which
     * is what happens when the viewer shortens it in Inställningar.
     */
    fun refreshCatalogsIfStale() {
        viewModelScope.launch {
            _catalogFetchedAt.value = maintenance?.lastFetchedAt(source)
            if (maintenance?.isStale(source) == true) refreshCatalogs()
        }
    }

    fun retryLive() {
        liveStarted = true
        loadLive()
    }

    fun retryMovies() {
        moviesStarted = true
        loadMovies()
    }

    fun retrySeries() {
        seriesStarted = true
        loadSeries()
    }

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
                Loadable.Failed(UserMessage(R.string.error_out_of_memory))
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

    private fun loadLive() = launchCatalog(_live) {
        val playlist = repository.live(source)
        CatalogData(categories = playlist.categories, items = playlist.channels)
    }

    private fun loadMovies() = launchCatalog(_movies) {
        val catalog = repository.movies(source)
        CatalogData(categories = catalog.categories, items = catalog.items)
    }

    private fun loadSeries() = launchCatalog(_series) {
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
                Loadable.Failed(UserMessage(R.string.error_out_of_memory))
            } catch (error: Exception) {
                Loadable.Failed(userMessage(error))
            }
        }
    }

    /**
     * A catalog load, counted so the refresh button shows *Hämtar…* only while something really
     * runs — a catalog that has not been asked for is not a catalog that is loading.
     */
    private fun <T> launchCatalog(target: MutableStateFlow<Loadable<T>>, block: suspend () -> T) {
        target.value = Loadable.Loading
        activeCatalogLoads.update { it + 1 }
        viewModelScope.launch {
            try {
                target.value = load(block)
            } finally {
                activeCatalogLoads.update { it - 1 }
            }
        }
    }

    private suspend fun <T> load(block: suspend () -> T): Loadable<T> = try {
        val value = block()
        _catalogFetchedAt.value = maintenance?.lastFetchedAt(source)
        Loadable.Ready(value)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (outOfMemory: OutOfMemoryError) {
        // The catalog was too large for this device. Report it as a memory problem, not as a
        // broken Xtream answer, and leave the other sections usable.
        Loadable.Failed(UserMessage(R.string.error_out_of_memory))
    } catch (error: Exception) {
        Loadable.Failed(userMessage(error))
    }

    private fun <T> launchLoad(target: MutableStateFlow<Loadable<T>>, block: suspend () -> T) {
        target.value = Loadable.Loading
        viewModelScope.launch {
            target.value = try {
                val value = block()
                _catalogFetchedAt.value = maintenance?.lastFetchedAt(source)
                Loadable.Ready(value)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (outOfMemory: OutOfMemoryError) {
                // The catalog was too large for this device. Report it as a memory problem, not
                // as a broken Xtream answer, and leave the other sections usable.
                Loadable.Failed(UserMessage(R.string.error_out_of_memory))
            } catch (error: Exception) {
                Loadable.Failed(userMessage(error))
            }
        }
    }

    private fun userMessage(error: Exception): UserMessage =
        error.userMessageOrNull() ?: UserMessage(R.string.error_unexpected)
}

class LibraryViewModelFactory(
    private val source: PlaylistSource,
    private val repository: ContentRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        LibraryViewModel(source, repository) as T
}
