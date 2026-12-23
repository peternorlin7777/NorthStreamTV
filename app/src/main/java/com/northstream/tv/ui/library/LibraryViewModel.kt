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
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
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
 * and the provider's bulk XMLTV answer. A loaded guide is reused while it is still useful and
 * fetched again once its window has run out or it has been on screen for too long, so a television
 * that stays on keeps showing the right programmes.
 */
class LibraryViewModel(
    private val source: PlaylistSource,
    private val repository: ContentRepository,
    /** Wall clock, injectable so guide refresh rules can be tested without waiting. */
    private val clock: () -> Long = System::currentTimeMillis,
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

    /** The window the shown guide covers, and when it was fetched; both from the last good answer. */
    private var guideWindow: GuideWindow? = null
    private var guideLoadedAtMillis = 0L

    /** One bulk guide request at a time, however many callers ask for it. */
    private var guideLoading = false

    private val _guideChannel = MutableStateFlow<Channel?>(null)
    val guideChannel: StateFlow<Channel?> = _guideChannel.asStateFlow()

    private val _epg = MutableStateFlow<Loadable<EpgData>?>(null)
    val epg: StateFlow<Loadable<EpgData>?> = _epg.asStateFlow()

    private val _moviePlot = MutableStateFlow<Loadable<String?>?>(null)

    /** The plot of the film whose information view is open; null until a film is opened. */
    val moviePlot: StateFlow<Loadable<String?>?> = _moviePlot.asStateFlow()
    private var plotMovieId: String? = null

    /** The one request that may still be running; a new film cancels the previous one. */
    private var plotJob: Job? = null

    /** The last fetched description, kept as one string for the catalog hero. */
    private var lastPlotMovieId: String? = null
    private var lastPlot: String? = null

    /** How many catalogs are being read or downloaded right now. */
    private val activeCatalogLoads = MutableStateFlow(0)

    /** True while one refresh of all three catalogs is running. */
    private val refreshRunning = MutableStateFlow(false)

    /** One load per section, shared by startup, retries, manual refresh and interval changes. */
    private val loadingSections = ConcurrentHashMap.newKeySet<CatalogLoad>()

    /** True while any catalog is loading or a full refresh is running. */
    val catalogsLoading: StateFlow<Boolean> = combine(activeCatalogLoads, refreshRunning) { loads, refreshing ->
        loads > 0 || refreshing
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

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
        // One refresh at a time. The claim is synchronous, so a double press in the same frame
        // cannot start two downloads, and an interval change cannot start a second one.
        if (refreshRunning.value || activeCatalogLoads.value > 0) return
        if (!refreshRunning.compareAndSet(false, true)) return
        val job = viewModelScope.launch {
            maintenance?.expire(source)
            _catalogFetchedAt.value = maintenance?.lastFetchedAt(source)
            liveStarted = true
            moviesStarted = true
            seriesStarted = true
            // Wait for all three so the lock covers the whole refresh, not only its start.
            listOfNotNull(loadLive(), loadMovies(), loadSeries()).joinAll()
        }
        // Runs also when a profile switch cancels the scope before the block starts, so the
        // lock is never left behind.
        job.invokeOnCompletion { refreshRunning.value = false }
    }

    /**
     * Reloads the catalogs only when the stored copy no longer matches the chosen interval, which
     * is what happens when the viewer shortens it in Inställningar.
     */
    fun refreshCatalogsIfStale() {
        viewModelScope.launch {
            // A refresh that is already running wins; this caller must not start a second one.
            if (refreshRunning.value || activeCatalogLoads.value > 0) return@launch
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
     * Loads the bulk guide. Safe to call whenever a guide section becomes visible.
     *
     * A loaded guide is kept while it is still useful — its window still covers "now" (less than
     * [GUIDE_REFRESH_MARGIN_MS] of it left) and it is younger than [GUIDE_MAX_AGE_MS] — and fetched
     * again when it is not. The current rows stay on screen while the new answer is on its way, so
     * a refresh never blanks the grid. [force] is the viewer's own "Uppdatera".
     */
    fun loadGuide(force: Boolean = false) {
        val channels = (_live.value as? Loadable.Ready)?.value?.items.orEmpty()
        if (channels.isEmpty()) return
        // One request at a time: a second caller joins the load that is already running instead of
        // starting another, which is also what a double press on "Uppdatera" would do.
        if (guideLoading) return

        val current = _guide.value
        if (!force && current is Loadable.Loading) return
        val now = clock()
        val window = guideWindow
        val windowExpired = window == null || now >= window.endMillis - GUIDE_REFRESH_MARGIN_MS
        if (!force && current is Loadable.Ready && !guideNeedsRefresh(window, guideLoadedAtMillis, now)) {
            return
        }

        // An expired guide is asked for with force: the provider's answer is cached per profile for
        // ten minutes whatever window was asked for, so without it the old window could come back.
        // A first load has nothing cached and is asked for normally.
        val askedWithForce = force || (windowExpired && window != null)
        val fetchWindow = GuideWindow.around(now)
        guideLoading = true
        // A usable guide stays visible while the new one is downloaded.
        if (current !is Loadable.Ready) _guide.value = Loadable.Loading
        viewModelScope.launch {
            try {
                _guide.value = try {
                    Loadable.Ready(
                        repository.guide(
                            source = source,
                            channels = channels,
                            windowStartMillis = fetchWindow.startMillis,
                            windowEndMillis = fetchWindow.endMillis,
                            force = askedWithForce,
                        ),
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (outOfMemory: OutOfMemoryError) {
                    Loadable.Failed(UserMessage(R.string.error_out_of_memory))
                } catch (error: Exception) {
                    Loadable.Failed(userMessage(error))
                }
                // Only a real answer is remembered as fresh: a failed load must be tried again the
                // next time the viewer opens a guide section.
                val shown = _guide.value
                if (shown is Loadable.Ready && shown.value !is GuideResult.Failed) {
                    guideWindow = fetchWindow
                    guideLoadedAtMillis = now
                }
            } finally {
                guideLoading = false
            }
        }
    }

    fun refreshGuide() = loadGuide(force = true)

    /**
     * Forgets the loaded guide, so the next guide view asks the provider again ("Rensa EPG" in the
     * sources menu). The catalog and EPG caches on disk are not touched.
     */
    fun clearGuide() {
        guideWindow = null
        guideLoadedAtMillis = 0L
        _guide.value = null
    }

    fun selectGuideChannel(channel: Channel) {
        _guideChannel.value = channel
        loadEpg(channel)
    }

    fun retryEpg() {
        _guideChannel.value?.let { loadEpg(it) }
    }

    private fun loadLive() = launchCatalog(CatalogLoad.LIVE, _live) {
        val playlist = repository.live(source)
        CatalogData(
            categories = playlist.categories,
            items = playlist.channels,
            servedFromCache = playlist.servedFromCache,
        )
    }

    private fun loadMovies() = launchCatalog(CatalogLoad.MOVIES, _movies) {
        val catalog = repository.movies(source)
        CatalogData(
            categories = catalog.categories,
            items = catalog.items,
            truncated = catalog.truncated,
            outOfMemory = catalog.outOfMemory,
            servedFromCache = catalog.servedFromCache,
        )
    }

    /**
     * The plot of one film, fetched from `get_vod_info` when the viewer opens it.
     *
     * Nothing is read before this point: the catalog row carries no description. A panel without
     * the endpoint, or an answer without a plot, resolves to `Ready(null)` - the pane then shows
     * the metadata it already has and leaves the description out, with no empty box and no error.
     * The answer is kept only while that film is the open one, so a slow reply for a film the
     * viewer has left cannot fill the next pane.
     */
    fun loadMoviePlot(movie: Movie) {
        val shown = _moviePlot.value
        if (plotMovieId == movie.id && shown is Loadable.Ready) return
        if (plotMovieId == movie.id && shown is Loadable.Loading && plotJob?.isActive == true) return
        // A reply for the film the viewer already left is never useful; stop it instead of
        // letting it run and throw its answer away.
        plotJob?.cancel()
        plotMovieId = movie.id
        _moviePlot.value = Loadable.Loading
        plotJob = viewModelScope.launch {
            val loaded = try {
                Loadable.Ready(repository.moviePlot(source, movie))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Loadable.Ready(null)
            }
            if (plotMovieId != movie.id) return@launch
            _moviePlot.value = loaded
            lastPlotMovieId = movie.id
            lastPlot = loaded.value
        }
    }

    /**
     * The description already fetched for the film the catalog hero is showing.
     *
     * Null for every other film: this is one string from the last opened film, not a plot on the
     * catalog rows. The hero can show a description the viewer has already read without another
     * request and without the memory cost the catalog row used to carry.
     */
    fun plotFor(movie: Movie): String? = if (movie.id == lastPlotMovieId) lastPlot else null

    /**
     * Drops the open film's description and cancels a request that is still running.
     *
     * The last fetched description is kept: it is a single string, and it is what lets the
     * catalog hero show the text the viewer just read.
     */
    fun closeMoviePlot() {
        plotJob?.cancel()
        plotJob = null
        plotMovieId = null
        _moviePlot.value = null
    }

    private fun loadSeries() = launchCatalog(CatalogLoad.SERIES, _series) {
        val catalog = repository.series(source)
        CatalogData(categories = catalog.categories, items = catalog.items)
    }

    private fun loadAccount() = launchLoad(_account) { repository.account(source) }

    private fun loadEpg(channel: Channel) {
        _epg.value = Loadable.Loading
        viewModelScope.launch {
            val loaded = try {
                Loadable.Ready(EpgData(channel, repository.epg(source, channel)))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (outOfMemory: OutOfMemoryError) {
                Loadable.Failed(UserMessage(R.string.error_out_of_memory))
            } catch (error: Exception) {
                Loadable.Failed(userMessage(error))
            }
            // A slow answer for a channel the viewer has already left must not replace the one
            // they moved to; only the channel that is still selected may update the list.
            if (_guideChannel.value?.id == channel.id) _epg.value = loaded
        }
    }

    /**
     * A catalog load, counted so the refresh button shows *Hämtar…* only while something really
     * runs — a catalog that has not been asked for is not a catalog that is loading.
     */
    private fun <T> launchCatalog(
        section: CatalogLoad,
        target: MutableStateFlow<Loadable<T>>,
        block: suspend () -> T,
    ): Job? {
        // A second caller for the same section is a no-op, so two writers can never share the
        // same cache files and one section can never be loaded twice at once.
        if (!loadingSections.add(section)) return null
        target.value = Loadable.Loading
        activeCatalogLoads.update { it + 1 }
        val job = viewModelScope.launch {
            target.value = load(block)
        }
        // A cancelled scope never starts the block; the completion handler still runs and
        // releases the section.
        job.invokeOnCompletion {
            activeCatalogLoads.update { it - 1 }
            loadingSections.remove(section)
        }
        return job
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

/** Reload before the last half hour of the loaded window runs out. */
internal const val GUIDE_REFRESH_MARGIN_MS = 30L * 60L * 1000L

/** A long session refreshes its guide even while the loaded window still covers "now". */
internal const val GUIDE_MAX_AGE_MS = 6L * 60L * 60L * 1000L

/**
 * Whether the shown guide is too old to keep.
 *
 * It is kept while its window still covers "now" with more than [GUIDE_REFRESH_MARGIN_MS] to spare,
 * and while it was fetched less than [GUIDE_MAX_AGE_MS] ago. A guide that was never loaded (or
 * whose window is unknown because the last answer failed) is always refreshed. A clock that jumps
 * backwards can only make the guide look younger, never trigger a fetch loop.
 */
internal fun guideNeedsRefresh(
    window: GuideWindow?,
    loadedAtMillis: Long,
    nowMillis: Long,
): Boolean {
    if (window == null) return true
    if (nowMillis >= window.endMillis - GUIDE_REFRESH_MARGIN_MS) return true
    return nowMillis - loadedAtMillis >= GUIDE_MAX_AGE_MS
}

/** One catalog section; the single-flight key for its load. */
private enum class CatalogLoad { LIVE, MOVIES, SERIES }

class LibraryViewModelFactory(
    private val source: PlaylistSource,
    private val repository: ContentRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        LibraryViewModel(source, repository) as T
}
