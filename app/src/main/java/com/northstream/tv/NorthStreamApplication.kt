package com.northstream.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.northstream.tv.core.AppContainer
import com.northstream.tv.playback.AppForeground
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NorthStreamApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    /** Keeps the start-up work off the main thread; it finishes within milliseconds. */
    private val startupScope = CoroutineScope(Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // The media session refuses a play request while the app is in the background, and the
        // answer to "is the viewer in the app?" comes from the real activity lifecycle - not from
        // a flag some screen sets for itself.
        AppForeground.attach(this)
        container = AppContainer(this)

        // Catalogs stored before 8.1 carried the authenticated stream URLs in clear text. The
        // sweep runs for every profile at start-up, not just the one the viewer happens to open,
        // so an unused profile cannot keep those lines on the device after an upgrade. It only
        // touches the catalog cache directory.
        startupScope.launch { container.catalogCache.purgeLegacyFiles() }
    }

    /**
     * Coil's default memory cache takes up to 25 % of the app heap. Poster and logo URLs are
     * plentiful on cheap TV boxes, so the cache gets a smaller, explicit budget that leaves room
     * for the catalog itself.
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizeBytes(imageCacheBytes())
                .build()
        }
        .build()

    private fun imageCacheBytes(): Int {
        val heap = Runtime.getRuntime().maxMemory()
        return minOf(heap / 8, MAX_IMAGE_CACHE_BYTES.toLong()).toInt()
    }

    private companion object {
        const val MAX_IMAGE_CACHE_BYTES = 24L * 1024 * 1024
    }
}
