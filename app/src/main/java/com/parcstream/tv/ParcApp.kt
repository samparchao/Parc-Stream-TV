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

    lateinit var profiles: com.parcstream.tv.data.Profiles
        private set

    /** True once "Who's watching?" has been answered in this run of the app. */
    var profileChosen = false

    override fun onCreate() {
        super.onCreate()
        Http.cacheDir = cacheDir
        profiles = com.parcstream.tv.data.Profiles(this)
        open(profiles.activeId)
    }

    private fun open(id: String) {
        val prefs = Prefs(this, profiles.storeName(id))
        repository = Repository(this, prefs, profiles.filePrefix(id))
        updater = com.parcstream.tv.update.Updater(this, prefs)
    }

    /** Removes a profile and what it stored on this TV. */
    fun deleteProfile(id: String) {
        val prefix = profiles.filePrefix(id)
        val store = profiles.storeName(id)
        profiles.remove(id)
        if (profiles.activeId != id) open(profiles.activeId)
        deleteSharedPreferences(store)
        listOf("addons.json", "library.json").forEach { java.io.File(filesDir, prefix + it).delete() }
    }

    /** Opens another profile. The caller restarts the screen so it reads the new one. */
    fun switchProfile(id: String) {
        profiles.activate(id)
        open(id)
        profileChosen = true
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
