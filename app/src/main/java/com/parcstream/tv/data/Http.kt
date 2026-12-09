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
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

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
