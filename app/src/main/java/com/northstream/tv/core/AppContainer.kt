package com.northstream.tv.core

import android.content.Context
import com.northstream.tv.data.CachedContentRepository
import com.northstream.tv.data.ContentRepository
import com.northstream.tv.data.PlaylistRepository
import com.northstream.tv.data.RemotePlaylistRepository
import com.northstream.tv.data.XtreamConnectionTester
import com.northstream.tv.data.http.HttpFetcher
import com.northstream.tv.data.local.CatalogCache
import com.northstream.tv.data.local.CatalogSettings
import com.northstream.tv.data.local.ContinueWatchingStore
import com.northstream.tv.data.local.CredentialCipher
import com.northstream.tv.data.local.FavoritesStore
import com.northstream.tv.data.local.KeystoreCredentialCipher
import com.northstream.tv.data.local.SourceStore
import com.northstream.tv.data.m3u.AssetReader
import com.northstream.tv.data.m3u.M3uPlaylistRepository
import com.northstream.tv.data.xtream.XtreamApi
import com.northstream.tv.data.xtream.XtreamRepository
import java.io.File

/**
 * Small manual DI container. Swapping it for Hilt later only touches this file and
 * the call sites that ask it for a repository.
 */
class AppContainer(
    context: Context,
    credentialCipher: CredentialCipher = KeystoreCredentialCipher(),
) {

    private val appContext = context.applicationContext

    init {
        AppText.init(appContext)
    }

    private val http = HttpFetcher()
    private val xtreamApi = XtreamApi(http)

    val sourceStore: SourceStore = SourceStore(appContext, credentialCipher)
    val favoritesStore: FavoritesStore = FavoritesStore(appContext)
    val continueWatchingStore: ContinueWatchingStore = ContinueWatchingStore(appContext)

    private val xtreamRepository = XtreamRepository(xtreamApi)

    /**
     * The provider catalogs as stored lines. They are downloaded again only when they are older
     * than 72 hours or the viewer presses "Hämta nu", so a start costs one local read instead of
     * three provider requests.
     */
    val catalogCache = CatalogCache(File(appContext.filesDir, "catalogs"))

    /** How long a stored catalog may be used, chosen in Inställningar (24 h, 72 h or a week). */
    val catalogSettings = CatalogSettings(appContext)

    private val cachedContentRepository = CachedContentRepository(
        delegate = xtreamRepository,
        cache = catalogCache,
        maxAgeMillis = { catalogSettings.refreshIntervalMillis },
    )

    private val playlistRepository: PlaylistRepository = RemotePlaylistRepository(
        m3uRepository = M3uPlaylistRepository(
            http = http,
            assetReader = AssetReader { name ->
                appContext.assets.open(name).bufferedReader().use { it.readText() }
            },
        ),
        xtreamRepository = xtreamRepository,
    )

    fun playlistRepository(): PlaylistRepository = playlistRepository

    fun contentRepository(): ContentRepository = cachedContentRepository

    fun connectionTester(): XtreamConnectionTester =
        XtreamConnectionTester { source -> xtreamApi.accountInfo(source) }
}
