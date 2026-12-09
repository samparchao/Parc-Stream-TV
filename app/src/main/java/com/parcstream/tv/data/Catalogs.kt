package com.parcstream.tv.data

import android.util.LruCache
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Remembers catalog pages and details for a while, so going back to a screen
 * redraws instantly instead of asking every add-on again.
 */
class Catalogs(private val client: AddonClient) {
    private data class Timed<T>(val value: T, val at: Long)

    private val catalogCache = LruCache<String, Timed<List<MetaPreview>>>(120)
    private val metaCache = LruCache<String, Timed<Meta>>(60)
    private val locks = HashMap<String, Mutex>()
    private val ttlMs = 30 * 60 * 1000L

    private fun lock(key: String) = synchronized(locks) { locks.getOrPut(key) { Mutex() } }

    private fun <T> fresh(entry: Timed<T>?) = entry?.takeIf { System.currentTimeMillis() - it.at < ttlMs }?.value

    suspend fun catalog(addon: Addon, type: String, id: String, extra: Map<String, String> = emptyMap()): List<MetaPreview> {
        val key = "${addon.transportUrl}|$type|$id|$extra"
        fresh(catalogCache.get(key))?.let { return it }
        return lock(key).withLock {
            fresh(catalogCache.get(key)) ?: client.catalog(addon, type, id, extra).also {
                catalogCache.put(key, Timed(it, System.currentTimeMillis()))
            }
        }
    }

    fun cachedMeta(type: String, id: String): Meta? = fresh(metaCache.get("$type|$id"))

    suspend fun meta(addons: List<Addon>, type: String, id: String): Meta? {
        val key = "$type|$id"
        fresh(metaCache.get(key))?.let { return it }
        return lock(key).withLock {
            fresh(metaCache.get(key)) ?: client.firstMeta(addons, type, id)?.also {
                metaCache.put(key, Timed(it, System.currentTimeMillis()))
            }
        }
    }
}
