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
    /** 0 = no preference, 1 = prefer remuxes, 2 = avoid them. */
    val remux: Int = 0,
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
    /** Preferred language for streams, audio and subtitles (ISO 639-2). */
    val language: String = "eng",
    /** 0 = Auto (only when the sound isn't in your language), 1 = always on, 2 = off. */
    val subtitleMode: Int = 0,
    /** Unused; kept so saved settings still load. */
    val subtitleLanguage: String? = null,
    /** Subtitle text size in percent. */
    val subtitleSize: Int = 100,
    /** Index into the colours in SubtitleStyle (0 white, 1 yellow, 2 cyan). */
    val subtitleColor: Int = 0,
    /** 0 outline, 1 shadow, 2 dark box. */
    val subtitleLook: Int = 0,
    /** 0 low, 1 normal, 2 high. */
    val subtitlePosition: Int = 1,
    /** Free OMDb key; lets Rotten Tomatoes scores show. */
    val omdbKey: String = "",
    /** Free TMDB key; lets the New tab show what's in cinemas. */
    val tmdbKey: String = "",
    /** Free MDBList key; lets curated lists show as home rows and adds Letterboxd scores. */
    val mdblistKey: String = "",
    /** Netflix-style "Skip intro" and "Next episode" prompts. */
    val skipPrompts: Boolean = true,
    val autoSkipIntro: Boolean = false,
    /** Fetch the start of the next episode ahead of time. */
    val preloadNext: Boolean = true,
    /** Silent trailer behind the hero after a few seconds. */
    val trailerPreview: Boolean = true,
    /** 0 = fit (keeps the film's shape), 1 = zoom to fill the screen, 2 = stretch. */
    val pictureMode: Int = 0,
)

/** The audio and subtitle languages picked for a show, so the next episode starts the same way. */
@Serializable
data class ShowTracks(
    val audio: String? = null,
    val subtitles: String? = null,
    val subtitlesOff: Boolean = false,
    /** Positive = sound later. */
    val audioDelayMs: Int = 0,
    /** Positive = subtitles later. */
    val subtitleDelayMs: Int = 0,
)

/**
 * What this profile has set by hand, kept on this TV: watched marks the add-on library can't hold
 * (episodes, whole shows) and titles taken off Continue watching.
 */
/** Which home rows show, in what order, and any names the user gave them. Keys are HomeRow keys. */
@Serializable
data class HomeLayout(
    val order: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val names: Map<String, String> = emptyMap(),
)

@Serializable
data class Overrides(
    val watchedVideos: Set<String> = emptySet(),
    val unwatchedVideos: Set<String> = emptySet(),
    val watchedTitles: Set<String> = emptySet(),
    val unwatchedTitles: Set<String> = emptySet(),
    /** Title id to the "last watched" stamp when it was removed; it comes back once watched again. */
    val dismissed: Map<String, String> = emptyMap(),
)

/** [name] is the storage file; each profile has its own. */
class Prefs(context: Context, name: String = "parc") {
    private val prefs: SharedPreferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    private val _overrides = MutableStateFlow(read("overrides", { StremioJson.decodeFromString(Overrides.serializer(), it) }, Overrides()))
    val overrides: StateFlow<Overrides> = _overrides.asStateFlow()

    fun updateOverrides(change: (Overrides) -> Overrides) {
        val next = change(_overrides.value)
        _overrides.value = next
        prefs.edit().putString("overrides", StremioJson.encodeToString(Overrides.serializer(), next)).apply()
    }

    private val _homeLayout = MutableStateFlow(read("homeLayout", { StremioJson.decodeFromString(HomeLayout.serializer(), it) }, HomeLayout()))
    val homeLayout: StateFlow<HomeLayout> = _homeLayout.asStateFlow()

    fun updateHomeLayout(change: (HomeLayout) -> HomeLayout) {
        val next = change(_homeLayout.value)
        _homeLayout.value = next
        prefs.edit().putString("homeLayout", StremioJson.encodeToString(HomeLayout.serializer(), next)).apply()
    }

    var recentSearches: List<String>
        get() = read("recentSearches", { StremioJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(String.serializer()), it) }, emptyList())
        set(value) = prefs.edit().putString("recentSearches", StremioJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(String.serializer()), value)).apply()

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

    /** Intro and credits timings learned on this TV, per show. */
    private val learnedSerializer = MapSerializer(String.serializer(), com.parcstream.tv.domain.Learned.serializer())
    private var learnedCache: MutableMap<String, com.parcstream.tv.domain.Learned>? = null

    private fun learnedAll() = learnedCache ?: read("skipLearned", { StremioJson.decodeFromString(learnedSerializer, it).toMutableMap() }, mutableMapOf<String, com.parcstream.tv.domain.Learned>()).also { learnedCache = it }

    fun learned(showId: String): com.parcstream.tv.domain.Learned? = learnedAll()[showId]

    fun updateLearned(showId: String, change: (com.parcstream.tv.domain.Learned) -> com.parcstream.tv.domain.Learned) {
        val all = learnedAll()
        all[showId] = change(all[showId] ?: com.parcstream.tv.domain.Learned())
        while (all.size > 200) all.remove(all.keys.first())
        prefs.edit().putString("skipLearned", StremioJson.encodeToString(learnedSerializer, all)).apply()
    }

    var lastUpdateCheck: Long
        get() = prefs.getLong("lastUpdateCheck", 0)
        set(value) = prefs.edit().putLong("lastUpdateCheck", value).apply()

    /** The last release version we showed the update popup for. */
    var promptedUpdate: String?
        get() = prefs.getString("promptedUpdate", null)
        set(value) = prefs.edit().putString("promptedUpdate", value).apply()

    /** When the Stremio account's add-ons were last pulled (millis), 0 = never. */
    var lastAddonSync: Long
        get() = prefs.getLong("lastAddonSync", 0)
        set(value) = prefs.edit().putLong("lastAddonSync", value).apply()
}
