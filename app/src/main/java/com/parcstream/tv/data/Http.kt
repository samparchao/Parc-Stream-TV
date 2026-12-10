package com.parcstream.tv.data

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class HttpException(val code: Int, message: String) : IOException(message)

object Http {
    /** Where the response cache lives; set once at startup, before the first request. */
    @Volatile var cacheDir: java.io.File? = null

    private val isAddonData = Regex("/(catalog|meta)/")

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 48; maxRequestsPerHost = 12 })
            .apply { cacheDir?.let { cache(okhttp3.Cache(java.io.File(it, "http"), 30L * 1024 * 1024)) } }
            // Add-on catalogs and details barely change: serve repeats from disk for 10 minutes.
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                if (chain.request().method == "GET" && response.isSuccessful && isAddonData.containsMatchIn(chain.request().url.encodedPath)) {
                    response.newBuilder().removeHeader("Pragma").header("Cache-Control", "public, max-age=600").build()
                } else response
            }
            // With no connection, a week-old catalog beats an empty row.
            .addInterceptor { chain ->
                try {
                    chain.proceed(chain.request())
                } catch (e: IOException) {
                    val request = chain.request()
                    if (request.method != "GET" || !isAddonData.containsMatchIn(request.url.encodedPath)) throw e
                    chain.proceed(request.newBuilder().cacheControl(okhttp3.CacheControl.Builder().maxStale(7, TimeUnit.DAYS).onlyIfCached().build()).build())
                }
            }
            .build()
    }

    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

    suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
        enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) = continuation.resume(response)
            override fun onFailure(call: Call, e: IOException) {
                if (!continuation.isCancelled) continuation.resumeWithException(e)
            }
        })
        continuation.invokeOnCancellation { runCatching { cancel() } }
    }

    /** Reading the body blocks, so it must never happen on the main thread. */
    private suspend fun readBody(response: Response): String =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { response.body?.string() ?: "" }

    suspend fun getText(url: String, client: OkHttpClient = this.client): String {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        client.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw HttpException(response.code, "HTTP ${response.code} for $url")
            return readBody(response)
        }
    }

    suspend fun postJson(url: String, body: String, client: OkHttpClient = this.client): String {
        val request = Request.Builder().url(url).post(body.toRequestBody(JSON_TYPE)).build()
        client.newCall(request).await().use { response ->
            val text = readBody(response)
            if (!response.isSuccessful && text.isBlank()) throw HttpException(response.code, "HTTP ${response.code} for $url")
            return text
        }
    }
}
