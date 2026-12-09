package com.parcstream.tv.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** Everything the user can change in Settings. Stored on this TV. */
@Serializable
data class Settings(
    val maxQuality: Int = 1080,
    val sourceOrder: List<String> = listOf("comet", "torrentio"),
    val cachedOnly: Boolean = true,
    val autoStart: Boolean = true,
    val countdownSeconds: Int = 5,
    /** Set by hand in Mbps; null = use the measured speed. */
    val connectionMbps: Double? = null,
    val bingeWatching: Boolean = true,
    val matchFrameRate: Boolean = true,
    val audioPassthrough: Boolean = true,
    val rememberTracks: Boolean = true,
    val stillWatching: Boolean = true,
    val checkUpdates: Boolean = true,
    /** ISO 639-2 code such as "eng"; null = subtitles off unless the show remembers one. */
    val subtitleLanguage: String? = null,
)

/** The audio and subtitle languages picked for a show, so the next episode starts the same way. */
@Serializable
data class ShowTracks(val audio: String? = null, val subtitles: String? = null, val subtitlesOff: Boolean = false)

class Prefs(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("parc", Context.MODE_PRIVATE)

    private fun <T> read(key: String, decode: (String) -> T, fallback: T): T =
        prefs.getString(key, null)?.let { runCatching { decode(it) }.getOrNull() } ?: fallback

    private val _settings = MutableStateFlow(read("settings", { StremioJson.decodeFromString(Settings.serializer(), it) }, Settings()))
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    fun update(change: (Settings) -> Settings) {
        val next = change(_settings.value)
        _settings.value = next
        prefs.edit().putString("settings", StremioJson.encodeToString(Settings.serializer(), next)).apply()
    }

    var session: Session?
        get() = read("session", { StremioJson.decodeFromString(Session.serializer(), it) }, null)
        set(value) {
            prefs.edit().apply {
                if (value == null) remove("session") else putString("session", StremioJson.encodeToString(Session.serializer(), value))
            }.apply()
        }

    /** Add-on links added on this TV when not signed in. */
    var guestAddonUrls: List<String>
        get() = prefs.getStringSet("guestAddons", emptySet())!!.toList()
        set(value) = prefs.edit().putStringSet("guestAddons", value.toSet()).apply()

    /** Measured connection speed in Mbps, learned while playing. */
    var measuredMbps: Double?
        get() = prefs.getFloat("measuredMbps", -1f).takeIf { it > 0 }?.toDouble()
        set(value) = prefs.edit().putFloat("measuredMbps", value?.toFloat() ?: -1f).apply()

    private val trackSerializer = MapSerializer(String.serializer(), ShowTracks.serializer())
    private var tracksCache: MutableMap<String, ShowTracks>? = null

    private fun tracks(): MutableMap<String, ShowTracks> =
        tracksCache ?: read("showTracks", { StremioJson.decodeFromString(trackSerializer, it).toMutableMap() }, mutableMapOf<String, ShowTracks>())
            .also { tracksCache = it }

    fun showTracks(showId: String): ShowTracks? = tracks()[showId]

    fun rememberShowTracks(showId: String, change: (ShowTracks) -> ShowTracks) {
        val all = tracks()
        all[showId] = change(all[showId] ?: ShowTracks())
        // Keep the most recent 200 shows.
        while (all.size > 200) all.remove(all.keys.first())
        prefs.edit().putString("showTracks", StremioJson.encodeToString(trackSerializer, all)).apply()
    }

    /** The bingeGroup (same release and source) last played for a show, preferred for its next episode. */
    fun lastStreamKey(showId: String): String? = prefs.getString("lastStream:$showId", null)

    fun setLastStreamKey(showId: String, key: String?) {
        prefs.edit().apply { if (key == null) remove("lastStream:$showId") else putString("lastStream:$showId", key) }.apply()
    }

    var lastUpdateCheck: Long
        get() = prefs.getLong("lastUpdateCheck", 0)
        set(value) = prefs.edit().putLong("lastUpdateCheck", value).apply()
}
