package com.parcstream.tv.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Networking helpers for the native player: a shared disk cache (so the next
 * episode can be fetched ahead of time), a throughput meter (so stream picking
 * knows how fast this connection really is), a speed test and the
 * OpenSubtitles file hash (so subtitles that match this exact file are found).
 */
@OptIn(UnstableApi::class)
object StreamTools {

    /** How much of the next episode to fetch ahead: enough for the first minute or two at 1080p. */
    const val PRELOAD_BYTES = 48L * 1024 * 1024
    private const val CACHE_BYTES = 400L * 1024 * 1024
    private const val HASH_CHUNK = 65536

    @Volatile private var cache: SimpleCache? = null

    fun cache(context: Context): SimpleCache = cache ?: synchronized(this) {
        cache ?: SimpleCache(
            File(context.cacheDir, "media"),
            LeastRecentlyUsedCacheEvictor(CACHE_BYTES),
            StandaloneDatabaseProvider(context),
        ).also { cache = it }
    }

    fun httpFactory(headers: Map<String, String>, listener: TransferListener?): DefaultHttpDataSource.Factory =
        DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(20_000)
            .setUserAgent("ParcStream")
            .setDefaultRequestProperties(headers)
            .setTransferListener(listener)

    /** Reads from the disk cache first, then the network; whatever is read gets cached (unless [writable] is off). */
    fun cachedFactory(context: Context, headers: Map<String, String>, listener: TransferListener?, writable: Boolean = true): CacheDataSource.Factory =
        CacheDataSource.Factory()
            .setCache(cache(context))
            // While watching, only read what the preload already saved: writing every byte to a
            // Fire TV's slow storage competes with the decoder. Preloading itself still writes.
            .apply { if (!writable) setCacheWriteDataSinkFactory(null) }
            .setUpstreamDataSourceFactory(DefaultDataSource.Factory(context, httpFactory(headers, listener)))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    // --- Throughput ------------------------------------------------------------

    /** Measures real download speed while video data is actually flowing. */
    class ThroughputMeter : TransferListener {
        @Volatile var mbps: Double? = null
            private set
        private var started = 0L
        private var bytes = 0L

        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}

        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            if (!isNetwork) return
            synchronized(this) {
                started = System.nanoTime()
                bytes = 0
            }
        }

        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            if (!isNetwork) return
            synchronized(this) {
                bytes += bytesTransferred
                val seconds = (System.nanoTime() - started) / 1e9
                // Only trust samples of a few MB over at least two seconds.
                if (bytes >= 4L * 1024 * 1024 && seconds >= 2.0) {
                    record(bytes * 8 / seconds / 1e6)
                    started = System.nanoTime()
                    bytes = 0
                }
            }
        }

        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}

        private fun record(sample: Double) {
            val previous = mbps
            mbps = if (previous == null) sample else previous * 0.7 + sample * 0.3
        }
    }

    // --- Speed test ----------------------------------------------------------------

    /** Downloads for up to [seconds] and returns megabits per second, or null if it failed. */
    fun speedTest(seconds: Double = 8.0): Double? {
        val connection = (URL("https://speed.cloudflare.com/__down?bytes=100000000").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "ParcStream")
        }
        return try {
            connection.inputStream.use { input ->
                val buffer = ByteArray(64 * 1024)
                // Skip the first moments, while the connection ramps up.
                val warmup = System.nanoTime() + 1_000_000_000L
                var start = 0L
                var bytes = 0L
                val deadline = System.nanoTime() + (seconds * 1e9).toLong()
                while (System.nanoTime() < deadline) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    val now = System.nanoTime()
                    if (now >= warmup) {
                        if (start == 0L) start = now
                        bytes += read
                    }
                }
                val elapsed = (System.nanoTime() - start) / 1e9
                if (start == 0L || elapsed <= 0.5) null else bytes * 8 / elapsed / 1e6
            }
        } catch (error: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    // --- OpenSubtitles hash -------------------------------------------------------------

    data class FileInfo(val hash: String, val size: Long, val filename: String?)

    /**
     * The OpenSubtitles hash: file size plus the sum of the first and last 64 KB,
     * read as little-endian 64-bit words. Subtitle add-ons use it to return the
     * subtitles timed for this exact release.
     */
    fun fileInfo(url: String, headers: Map<String, String>): FileInfo? {
        val factory = httpFactory(headers, null)
        val head = factory.createDataSource()
        val first = ByteArray(HASH_CHUNK)
        val size: Long
        val finalUri: Uri?
        try {
            head.open(DataSpec.Builder().setUri(url).setPosition(0).setLength(HASH_CHUNK.toLong()).build())
            readFully(head, first)
            finalUri = head.uri
            size = head.responseHeaders.entries
                .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value?.firstOrNull()
                ?.substringAfter('/')?.trim()?.toLongOrNull()
                ?: return null
        } catch (error: Exception) {
            return null
        } finally {
            runCatching { head.close() }
        }
        if (size < HASH_CHUNK * 2L) return null

        val last = ByteArray(HASH_CHUNK)
        val tail = factory.createDataSource()
        try {
            tail.open(DataSpec.Builder().setUri(finalUri ?: Uri.parse(url)).setPosition(size - HASH_CHUNK).setLength(HASH_CHUNK.toLong()).build())
            readFully(tail, last)
        } catch (error: Exception) {
            return null
        } finally {
            runCatching { tail.close() }
        }

        var hash = size
        for (chunk in listOf(first, last)) {
            val buffer = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN)
            while (buffer.remaining() >= 8) hash += buffer.long
        }
        val filename = finalUri?.lastPathSegment?.takeIf { it.contains('.') }
        return FileInfo(String.format("%016x", hash), size, filename)
    }

    private fun readFully(source: DataSource, target: ByteArray) {
        var offset = 0
        while (offset < target.size) {
            val read = source.read(target, offset, target.size - offset)
            if (read == C.RESULT_END_OF_INPUT) throw IllegalStateException("short read")
            offset += read
        }
    }
}
