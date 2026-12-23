package com.northstream.tv.ui.mytv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.northstream.tv.R
import com.northstream.tv.data.local.GroupScope
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.SeriesSummary
import com.northstream.tv.ui.library.CatalogData
import com.northstream.tv.ui.library.Loadable
import com.northstream.tv.ui.library.formatRating
import com.northstream.tv.ui.library.groupFavoriteKey
import com.northstream.tv.ui.library.orderGroups
import com.northstream.tv.ui.library.ratingValue
import com.northstream.tv.ui.library.valueOrNull
import java.util.PriorityQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A continue-watching entry already resolved against the loaded catalogs. */
data class MytvResume(
    val key: String,
    val title: String,
    val subtitle: String,
    val imageUrl: String?,
    val progress: Float,
    val channel: Channel? = null,
    val movie: Movie? = null,
    val series: SeriesSummary? = null,
    val episodeId: String? = null,
)

private data class HomeItem(
    val key: String,
    val title: String,
    val subtitle: String?,
    val imageUrl: String?,
    val onClick: () -> Unit,
)

private data class HomeCategory(
    val key: String,
    val name: String,
    val isSeries: Boolean,
    val favorite: Boolean,
)

/**
 * Home screen in the MYTVOnline+ layout: own NorthStream logo top left, search and gear top right,
 * ranked horizontal rails for popular movies and series (with the TMDB toggle), then continue
 * watching, the newest titles and the categories.
 *
 * No ad banners exist anywhere in this app. Ranks are computed off the main thread with a bounded
 * heap, so a 250 000-title movie catalog costs twelve slots of memory instead of a second copy.
 */
@Composable
fun MytvHomeScreen(
    sourceName: String,
    live: Loadable<CatalogData<Channel>>,
    movies: Loadable<CatalogData<Movie>>,
    series: Loadable<CatalogData<SeriesSummary>>,
    favorites: Set<String>,
    resumes: List<MytvResume>,
    showContinueWatching: Boolean,
    tmdbMovies: Boolean,
    tmdbSeries: Boolean,
    onTmdbMoviesChange: (Boolean) -> Unit,
    onTmdbSeriesChange: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onPlayMovie: (Movie) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onOpenMovie: (Movie) -> Unit,
    onOpenSeries: (SeriesSummary) -> Unit,
    onResumeSeries: (SeriesSummary, String?) -> Unit,
    onOpenLibrary: (isSeries: Boolean, group: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val movieItems = movies.valueOrNull()?.items.orEmpty()
    val seriesItems = series.valueOrNull()?.items.orEmpty()

    val popularMovies by produceState(emptyList<Movie>(), movieItems, tmdbMovies) {
        value = withContext(Dispatchers.Default) {
            if (tmdbMovies) {
                mytvTopBounded(movieItems, 12) { ratingValue(it.rating) }
            } else {
                movieItems.take(12)
            }
        }
    }
    val popularSeries by produceState(emptyList<SeriesSummary>(), seriesItems, tmdbSeries) {
        value = withContext(Dispatchers.Default) {
            if (tmdbSeries) {
                mytvTopBounded(seriesItems, 12) { ratingValue(it.rating) }
            } else {
                seriesItems.take(12)
            }
        }
    }
    val newest by produceState(emptyList<HomeItem>(), movieItems, seriesItems) {
        value = withContext(Dispatchers.Default) {
            val newestMovies = mytvTopBounded(movieItems, 10) {
                it.addedAtSeconds?.takeIf { seconds -> seconds > 0L }?.toDouble()
            }.map { movie ->
                HomeItem(
                    key = "vod:${movie.id}",
                    title = movie.name,
                    subtitle = movie.year ?: movie.groupTitle.takeIf { it.isNotBlank() && it != "—" },
                    imageUrl = movie.logoUrl,
                    onClick = { onOpenMovie(movie) },
                )
            }
            val newestSeries = mytvTopBounded(seriesItems, 10) {
                it.addedAtSeconds?.takeIf { seconds -> seconds > 0L }?.toDouble()
            }.map { item ->
                HomeItem(
                    key = "series:${item.id}",
                    title = item.name,
                    subtitle = item.year ?: item.groupTitle.takeIf { it.isNotBlank() && it != "—" },
                    imageUrl = item.coverUrl,
                    onClick = { onOpenSeries(item) },
                )
            }
            (newestMovies + newestSeries).take(16)
        }
    }
    val categories = remember(
        movies,
        series,
        favorites,
    ) {
        val movieGroups = movies.valueOrNull()?.categories.orEmpty()
            .map { it.name }
            .filter { it.isNotBlank() }
            .distinct()
        val seriesGroups = series.valueOrNull()?.categories.orEmpty()
            .map { it.name }
            .filter { it.isNotBlank() }
            .distinct()
        val orderedMovies = orderGroups(movieGroups, GroupScope.MOVIES, favorites)
        val orderedSeries = orderGroups(seriesGroups, GroupScope.SERIES, favorites)
        orderedMovies.take(8).map { name ->
            HomeCategory(
                key = "vod|$name",
                name = name,
                isSeries = false,
                favorite = groupFavoriteKey(GroupScope.MOVIES, name) in favorites,
            )
        } + orderedSeries.take(8).map { name ->
            HomeCategory(
                key = "series|$name",
                name = name,
                isSeries = true,
                favorite = groupFavoriteKey(GroupScope.SERIES, name) in favorites,
            )
        }
    }

    val loading = live is Loadable.Loading || movies is Loadable.Loading || series is Loadable.Loading
    val ready = live is Loadable.Ready || movies is Loadable.Ready || series is Loadable.Ready
    val hasAnything = movieItems.isNotEmpty() || seriesItems.isNotEmpty() ||
        live.valueOrNull()?.items?.isNotEmpty() == true ||
        (showContinueWatching && resumes.isNotEmpty())

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MytvColors.Black)
            .testTag("mytv_home"),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item(key = "top") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Own logo: a cyan tile with the NorthStream N and the name - never the MYTV mark.
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MytvColors.Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "N",
                        style = MytvType.pageTitle.copy(
                            color = MytvColors.Black,
                            fontWeight = FontWeight.Black,
                            fontSize = 20.sp,
                        ),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "NorthStream",
                    style = MytvType.pageTitle.copy(fontWeight = FontWeight.Bold, fontSize = 21.sp),
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MytvColors.Accent)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "TV",
                        style = MytvType.caption.copy(
                            color = MytvColors.Black,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                        ),
                    )
                }
                if (sourceName.isNotBlank()) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = sourceName,
                        style = MytvType.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                MytvIconButton(
                    icon = MytvIcons.Search,
                    description = stringResource(R.string.search),
                    onClick = onOpenSearch,
                    modifier = Modifier.testTag("mytv_open_search"),
                )
                MytvIconButton(
                    icon = MytvIcons.Settings,
                    description = stringResource(R.string.nav_settings),
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("mobile_open_settings"),
                )
            }
        }

        if (!hasAnything && loading) {
            item(key = "loading") {
                Box(modifier = Modifier.fillMaxWidth().height(360.dp)) {
                    MytvLoading(message = stringResource(R.string.mytv_home_loading))
                }
            }
        } else if (!hasAnything && ready) {
            item(key = "empty") {
                Box(modifier = Modifier.fillMaxWidth().height(360.dp)) {
                    MytvEmpty(
                        message = stringResource(R.string.mytv_home_empty),
                        hint = stringResource(R.string.mytv_home_empty_hint),
                    )
                }
            }
        }

        if (popularMovies.isNotEmpty()) {
            item(key = "popular_movies") {
                HomeRailHeader(
                    title = stringResource(R.string.mytv_popular_movies),
                    tmdbChecked = tmdbMovies,
                    onTmdbChange = onTmdbMoviesChange,
                    switchTag = "mytv_tmdb_movies",
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(popularMovies, key = { _, movie -> movie.id }) { index, movie ->
                        MytvPosterCard(
                            title = movie.name,
                            subtitle = movie.genre?.takeIf { it.isNotBlank() }
                                ?: movie.groupTitle.takeIf { it.isNotBlank() },
                            imageUrl = movie.logoUrl,
                            rank = index + 1,
                            onClick = { onOpenMovie(movie) },
                            modifier = Modifier.width(126.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }

        if (popularSeries.isNotEmpty()) {
            item(key = "popular_series") {
                HomeRailHeader(
                    title = stringResource(R.string.mytv_popular_series),
                    tmdbChecked = tmdbSeries,
                    onTmdbChange = onTmdbSeriesChange,
                    switchTag = "mytv_tmdb_series",
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(popularSeries, key = { _, item -> item.id }) { index, item ->
                        MytvLandscapeCard(
                            title = item.name,
                            subtitle = item.year ?: item.groupTitle.takeIf { it.isNotBlank() },
                            imageUrl = item.coverUrl,
                            rank = index + 1,
                            onClick = { onOpenSeries(item) },
                            modifier = Modifier.width(230.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }

        if (showContinueWatching && resumes.isNotEmpty()) {
            item(key = "continue") {
                HomeRailHeader(title = stringResource(R.string.home_row_continue))
                // Fresh state when the newest entry changes: the rail must start at its first
                // card, also when the catalog resolves the entries one by one while loading.
                val railState = remember(resumes.first().key) { LazyListState() }
                LazyRow(
                    state = railState,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(resumes, key = { it.key }) { resume ->
                        MytvLandscapeCard(
                            title = resume.title,
                            subtitle = resume.subtitle.takeIf { it.isNotBlank() },
                            imageUrl = resume.imageUrl,
                            progress = resume.progress,
                            onClick = {
                                when {
                                    resume.channel != null -> onPlayChannel(resume.channel)
                                    resume.movie != null -> onPlayMovie(resume.movie)
                                    resume.series != null ->
                                        onResumeSeries(resume.series, resume.episodeId)
                                }
                            },
                            modifier = Modifier.width(240.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }

        if (newest.isNotEmpty()) {
            item(key = "newest") {
                HomeRailHeader(title = stringResource(R.string.mytv_newest))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(newest, key = { it.key }) { item ->
                        MytvPosterCard(
                            title = item.title,
                            subtitle = item.subtitle,
                            imageUrl = item.imageUrl,
                            onClick = item.onClick,
                            modifier = Modifier.width(126.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }

        if (categories.isNotEmpty()) {
            item(key = "categories_header") {
                HomeRailHeader(title = stringResource(R.string.mytv_categories))
            }
            items(categories, key = { "cat_${it.key}" }) { category ->
                MytvCategoryRow(
                    title = category.name,
                    favorite = category.favorite,
                    leadingIcon = if (category.favorite) null else MytvIcons.Folder,
                    onClick = { onOpenLibrary(category.isSeries, category.name) },
                    modifier = Modifier.testTag("mytv_home_category_${category.key}"),
                )
            }
        }
    }
}

@Composable
private fun HomeRailHeader(
    title: String,
    tmdbChecked: Boolean? = null,
    onTmdbChange: ((Boolean) -> Unit)? = null,
    switchTag: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MytvType.sectionTitle,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (tmdbChecked != null && onTmdbChange != null) {
            Text(
                text = "TMDB",
                style = MytvType.caption.copy(
                    color = MytvColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    letterSpacing = 0.8.sp,
                ),
            )
            Spacer(modifier = Modifier.width(8.dp))
            MytvMiniSwitch(
                checked = tmdbChecked,
                onCheckedChange = onTmdbChange,
                modifier = if (switchTag != null) Modifier.testTag(switchTag) else Modifier,
                description = "TMDB",
            )
        }
    }
}

/**
 * Highest rank first, missing or non-positive ranks ignored, original order kept for ties.
 * A bounded heap keeps memory at [limit] entries even for a 250 000-title catalog. Ratings and
 * timestamps share this one function (timestamps are epoch seconds, exact in a Double).
 */
internal fun <T> mytvTopBounded(items: List<T>, limit: Int, rank: (T) -> Double?): List<T> {
    if (items.isEmpty() || limit <= 0) return emptyList()
    val heap = PriorityQueue<Pair<Double, Int>>(limit + 1, compareBy { it.first })
    val picked = HashMap<Int, T>()
    items.forEachIndexed { index, item ->
        val value = rank(item) ?: return@forEachIndexed
        if (value <= 0.0) return@forEachIndexed
        if (picked.size < limit) {
            heap.add(value to index)
            picked[index] = item
        } else {
            val smallest = heap.peek() ?: return@forEachIndexed
            if (smallest.first < value) {
                val removed = heap.poll() ?: return@forEachIndexed
                picked.remove(removed.second)
                heap.add(value to index)
                picked[index] = item
            }
        }
    }
    return heap.toList()
        .sortedWith(compareByDescending<Pair<Double, Int>> { it.first }.thenBy { it.second })
        .mapNotNull { picked[it.second] }
}
