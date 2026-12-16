package com.parcstream.tv.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.parcstream.tv.BuildConfig
import com.parcstream.tv.data.Http
import com.parcstream.tv.data.Http.await
import com.parcstream.tv.data.Prefs
import com.parcstream.tv.data.StremioJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data object UpToDate : UpdateState()
    data class Available(val version: String, val apkUrl: String) : UpdateState()
    data class Downloading(val progress: Float) : UpdateState()
    data object Installing : UpdateState()
    data class Failed(val message: String) : UpdateState()
}

/**
 * Looks for a newer release on GitHub, downloads its APK and opens Android's
 * installer. It only installs over this app when both were signed with the same key.
 */
class Updater(private val context: Context, private val prefs: Prefs) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Version names such as "0.10.2" or "v0.2.0-beta": compare the numeric parts. */
    /** Set once per new version, right after start-up finds it; null once answered. */
    private val _prompt = MutableStateFlow<UpdateState.Available?>(null)
    val prompt: StateFlow<UpdateState.Available?> = _prompt.asStateFlow()

    fun dismissPrompt() { _prompt.value = null }

    fun installFromPrompt() { _prompt.value = null; install() }

    fun isNewer(latest: String, current: String): Boolean {
        fun parts(v: String) = v.removePrefix("v").removePrefix("V").split('.', '-').map { it.toIntOrNull() ?: 0 }
        val a = parts(latest)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val diff = (a.getOrElse(i) { 0 }) - (b.getOrElse(i) { 0 })
            if (diff != 0) return diff > 0
        }
        return false
    }

    fun checkOnStartup() {
        val settings = prefs.settings.value
        if (!settings.checkUpdates) return
        // Every start: a skipped update has to keep showing its dot, and one release lookup is cheap.
        scope.launch { check(force = false, prompt = true) }
    }

    suspend fun check(force: Boolean, prompt: Boolean = false) {
        if (_state.value is UpdateState.Checking || _state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Checking
        _state.value = try {
            withContext(Dispatchers.IO) {
                val url = "https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest"
                val text = Http.getText(url)
                prefs.lastUpdateCheck = System.currentTimeMillis()
                val json = StremioJson.parseToJsonElement(text).jsonObject
                val tag = json["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val apk = (json["assets"] as? JsonArray ?: JsonArray(emptyList())).firstNotNullOfOrNull { asset ->
                    val name = asset.jsonObject["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (name.endsWith(".apk", true)) asset.jsonObject["browser_download_url"]?.jsonPrimitive?.contentOrNull else null
                }
                if (tag.isNotEmpty() && apk != null && isNewer(tag, BuildConfig.VERSION_NAME)) UpdateState.Available(tag.removePrefix("v"), apk)
                else UpdateState.UpToDate
            }.also { result ->
                // Ask once per version: remember it so a skipped update never pops up again.
                if (prompt && result is UpdateState.Available && prefs.promptedUpdate != result.version) {
                    prefs.promptedUpdate = result.version
                    _prompt.value = result
                }
            }
        } catch (error: Exception) {
            if (!force) UpdateState.Idle
            else if (error is com.parcstream.tv.data.HttpException && error.code == 404)
                UpdateState.Failed("No update found. GitHub shows nothing here: either no release is published yet, or the repository is private.")
            else UpdateState.Failed("Couldn't reach GitHub (${error.javaClass.simpleName}). Try again in a moment.")
        }
    }

    fun install() {
        val available = _state.value as? UpdateState.Available ?: return
        _state.value = UpdateState.Downloading(0f)
        scope.launch {
            val file = withContext(Dispatchers.IO) { runCatching { download(available.apkUrl) }.getOrNull() }
            if (file == null) {
                _state.value = UpdateState.Failed("The download failed. Try again.")
                return@launch
            }
            open(file)
        }
    }

    private suspend fun download(url: String): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "parc-stream.apk")
        Http.client.newCall(Request.Builder().url(url).build()).await().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            val body = response.body ?: error("empty")
            val total = body.contentLength()
            var done = 0L
            var lastReport = 0L
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        val now = System.currentTimeMillis()
                        if (total > 0 && now - lastReport > 400) {
                            lastReport = now
                            _state.value = UpdateState.Downloading(done.toFloat() / total)
                        }
                    }
                }
            }
        }
        return target
    }

    private fun open(file: File) {
        // Android 8+ asks once to allow installs from this app.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            _state.value = UpdateState.Installing
        } catch (error: Exception) {
            _state.value = UpdateState.Failed("Couldn't open the installer.")
        }
    }
}
