package com.northstream.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.northstream.tv.core.AppContainer

class NorthStreamApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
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
