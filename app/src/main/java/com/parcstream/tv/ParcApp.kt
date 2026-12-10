package com.parcstream.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.parcstream.tv.data.Http
import com.parcstream.tv.data.Prefs
import com.parcstream.tv.data.Repository

class ParcApp : Application(), ImageLoaderFactory {
    lateinit var repository: Repository
        private set
    lateinit var updater: com.parcstream.tv.update.Updater
        private set

    override fun onCreate() {
        super.onCreate()
        Http.cacheDir = cacheDir
        val prefs = Prefs(this)
        repository = Repository(this, prefs)
        updater = com.parcstream.tv.update.Updater(this, prefs)
    }

    /**
     * Posters and backdrops: a modest memory cache (a Fire TV Stick has little RAM),
     * a large disk cache so rows draw instantly on the next launch, and RGB_565
     * bitmaps, which use half the memory and look the same on a TV.
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(Http.client)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.2).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(250L * 1024 * 1024).build() }
        .bitmapConfig(android.graphics.Bitmap.Config.RGB_565)
        .allowRgb565(true)
        .crossfade(false)
        .respectCacheHeaders(false)
        .build()
}
