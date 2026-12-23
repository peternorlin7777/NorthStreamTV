package com.northstream.tv.ui.library

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.northstream.tv.data.local.ContinueWatchingEntry
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SeriesSummary
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The complete set of data the home rows are built from: the profile, its three catalogues, the
 * favourite snapshot and the resume list. It is exactly what `buildHomeRows` reads and nothing
 * else, so a new instance means the rows must be rebuilt.
 *
 * The class deliberately keeps identity equality. [HomePane] creates one instance per change with
 * `remember(...)`, and comparing three catalogues element by element on every recomposition (a
 * D-pad move recomposes the pane) would cost more than the row build itself. Because the lists are
 * held by reference, no catalogue is copied into the snapshot.
 */
internal class HomeRowsInput(
    val source: PlaylistSource,
    val channels: List<Channel>,
    val movies: List<Movie>,
    val series: List<SeriesSummary>,
    val favorites: FavoriteKeys,
    val continueWatching: List<ContinueWatchingEntry>,
    /** False hides the "Fortsätt titta" row; the saved positions are not touched. */
    val showContinueWatching: Boolean = true,
)

/**
 * Builds the home rows away from the UI thread and publishes only the newest result.
 *
 * Compose composition used to run `buildHomeRows` inline through `remember(...)`, so every star or
 * catalogue refresh re-filtered and re-sorted the whole catalog on the frame thread. Here the
 * snapshot is handed to [computeDispatcher] and only the finished rows are written back:
 *
 *  - the same snapshot submitted twice is not rebuilt;
 *  - a newer snapshot cancels the running build, and the builder checks cancellation between its
 *    passes, so a superseded build stops instead of finishing the whole catalogue first;
 *  - a cancelled coroutine never returns from `withContext`, and the identity check against
 *    [requested] drops a result that was already on its way out, so an older build can never
 *    publish or overwrite a newer one.
 *
 * [rows] and [rowsInput] are Compose state: the pane recomposes when a result arrives, and
 * `rowsInput` tells it whether the rows on screen belong to the current snapshot yet.
 */
@Stable
internal class HomeRowsController(
    private val scope: CoroutineScope,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val build: (Context, HomeRowsInput, () -> Unit) -> List<HomeRow> = ::buildHomeRowsFor,
) {
    /** The rows of the last published snapshot; empty until the first one is ready. */
    var rows: List<HomeRow> by mutableStateOf(emptyList())
        private set

    /** The snapshot [rows] were built from, or null while nothing has been built yet. */
    var rowsInput: HomeRowsInput? by mutableStateOf(null)
        private set

    private var requested: HomeRowsInput? = null
    private var job: Job? = null

    fun submit(context: Context, input: HomeRowsInput) {
        // Same snapshot (a recomposition that did not touch the data): keep the published rows.
        if (input === requested) return
        requested = input
        job?.cancel()
        job = scope.launch {
            val computed = withContext(computeDispatcher) {
                // `ensureActive` refers to this build's job: cancelling it (a newer snapshot, a
                // profile switch, the pane leaving composition) throws at the next checkpoint.
                build(context, input) { ensureActive() }
            }
            ensureActive()
            // A cancelled build cannot get here, and a build that finished after a newer request
            // arrived is dropped here, so only the newest snapshot is ever published.
            if (requested !== input) return@launch
            // The rows are published first: a reader that already sees the snapshot named in
            // `rowsInput` must also see the rows that belong to it.
            rows = computed
            rowsInput = input
        }
    }

    /**
     * Stops the pending build and forgets the request, e.g. when the profile changed or the pane
     * left composition. The published rows stay untouched; the controller is not reused after it
     * was cancelled.
     */
    fun cancel() {
        job?.cancel()
        job = null
        requested = null
    }
}

/** Runs the pure row builder as-is; it only reads the snapshot and copies no catalog list. */
internal fun buildHomeRowsFor(
    context: Context,
    input: HomeRowsInput,
    checkCancelled: () -> Unit = {},
): List<HomeRow> = buildHomeRows(
    context = context,
    source = input.source,
    channels = input.channels,
    movies = input.movies,
    series = input.series,
    favorites = input.favorites.asSet(),
    continueWatching = input.continueWatching,
    showContinueWatching = input.showContinueWatching,
    checkCancelled = checkCancelled,
)
