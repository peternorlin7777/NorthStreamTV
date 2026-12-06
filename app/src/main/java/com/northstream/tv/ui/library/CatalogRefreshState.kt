package com.northstream.tv.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * The shared "when were the catalogs downloaded" state, read where the button is shown.
 *
 * Live-TV, Filmer and Serier use the same stored copy and the same deadline, so they share one
 * [CatalogRefresh]. It is collected inside the section that renders the button instead of in the
 * workspace, so a download timestamp changing only recomposes the catalog the viewer is looking at
 * (no section is composed at a time, so there is still only one subscription).
 */
@Composable
internal fun rememberCatalogRefresh(viewModel: LibraryViewModel): CatalogRefresh {
    val catalogFetchedAt by viewModel.catalogFetchedAt.collectAsStateWithLifecycle()
    val catalogsLoading by viewModel.catalogsLoading.collectAsStateWithLifecycle()
    return remember(catalogFetchedAt, catalogsLoading, viewModel) {
        CatalogRefresh(
            lastFetchedAtMillis = catalogFetchedAt,
            busy = catalogsLoading,
            available = viewModel.canRefreshCatalogs,
            onRefresh = viewModel::refreshCatalogs,
        )
    }
}
