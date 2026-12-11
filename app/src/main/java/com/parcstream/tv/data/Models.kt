package com.parcstream.tv.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Add-ons write loose JSON (numbers as strings, extra fields), so parsing is forgiving. */
val StremioJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = true
}

// --- Add-ons -----------------------------------------------------------------

@Serializable
data class ExtraProp(
    val name: String,
    val isRequired: Boolean = false,
    val options: List<String>? = null,
)

@Serializable
data class ManifestCatalog(
    val type: String,
    val id: String,
    val name: String? = null,
    val extra: List<ExtraProp>? = null,
    val extraRequired: List<String>? = null,
    val extraSupported: List<String>? = null,
) {
    private fun required(): Set<String> =
        (extra?.filter { it.isRequired }?.map { it.name } ?: emptyList()).toSet() + (extraRequired ?: emptyList())

    private fun supported(): Set<String> =
        (extra?.map { it.name } ?: emptyList()).toSet() + (extraSupported ?: emptyList())

    /** A catalog the home screen can show as-is (nothing like a search query is required). */
    val isBoardCatalog: Boolean get() = required().isEmpty()
    val supportsSearch: Boolean get() = "search" in supported()
    val supportsSkip: Boolean get() = "skip" in supported()
    val supportsGenre: Boolean get() = "genre" in supported()
    val genres: List<String> get() = extra?.firstOrNull { it.name == "genre" }?.options ?: emptyList()
}

@Serializable
data class Manifest(
    val id: String,
    val name: String = "",
    val version: String = "",
    val description: String? = null,
    val logo: String? = null,
    val types: List<String> = emptyList(),
    val idPrefixes: List<String>? = null,
    val catalogs: List<ManifestCatalog> = emptyList(),
    // Strings ("stream") or objects ({ name, types, idPrefixes }).
    val resources: List<JsonElement> = emptyList(),
) {
    /** Whether this add-on answers `resource` requests for this type and id. */
    fun provides(resource: String, type: String, id: String): Boolean {
        resources.forEach { entry ->
            when (entry) {
                is JsonPrimitive -> if (entry.contentOrNull == resource) {
                    return types.contains(type) && prefixMatches(idPrefixes, id)
                }
                is JsonObject -> if (entry["name"]?.jsonPrimitive?.contentOrNull == resource) {
                    val entryTypes = (entry["types"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: types
                    val prefixes = (entry["idPrefixes"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: idPrefixes
                    return entryTypes.contains(type) && prefixMatches(prefixes, id)
                }
                else -> Unit
            }
        }
        return false
    }

    private fun prefixMatches(prefixes: List<String>?, id: String) =
        prefixes.isNullOrEmpty() || prefixes.any { id.startsWith(it) }
}

@Serializable
data class AddonFlags(val official: Boolean = false, val protected: Boolean = false)

@Serializable
data class Addon(
    val transportUrl: String,
    val manifest: Manifest,
    val flags: AddonFlags = AddonFlags(),
) {
    /** Base URL for resource requests: the manifest URL without "/manifest.json". */
    val base: String get() = transportUrl.removeSuffix("/manifest.json").trimEnd('/')
}

// --- Catalog items and details --------------------------------------------------

@Serializable
data class TrailerStream(val ytId: String? = null, val title: String? = null)

@Serializable
data class MetaLink(val name: String? = null, val category: String? = null, val url: String? = null)

@Serializable
data class MetaPreview(
    val id: String,
    val type: String,
    val name: String = "",
    val poster: String? = null,
    val posterShape: String? = null,
    val background: String? = null,
    val logo: String? = null,
    val description: String? = null,
    val releaseInfo: String? = null,
    val imdbRating: String? = null,
    val runtime: String? = null,
    val genres: List<String>? = null,
    val trailerStreams: List<TrailerStream>? = null,
) {
    val year: String? get() = releaseInfo?.take(4)?.takeIf { it.all(Char::isDigit) }
}

@Serializable
data class Video(
    val id: String,
    val title: String? = null,
    val name: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val released: String? = null,
    val thumbnail: String? = null,
    val overview: String? = null,
    val description: String? = null,
) {
    val label: String get() = title ?: name ?: (if (episode != null) "Episode $episode" else id)
    val summary: String? get() = overview ?: description
}

@Serializable
data class MetaBehaviorHints(val defaultVideoId: String? = null)

/** Cast and crew as Cinemeta's "app_extras" gives them: the full list, with a photo and the character played. */
@Serializable
data class ExtraPerson(val name: String = "", val character: String? = null, val photo: String? = null)

@Serializable
data class MetaExtras(
    val cast: List<ExtraPerson>? = null,
    val directors: List<ExtraPerson>? = null,
)

@Serializable
data class Meta(
    val id: String,
    val type: String,
    val name: String = "",
    val poster: String? = null,
    val background: String? = null,
    val logo: String? = null,
    val description: String? = null,
    val releaseInfo: String? = null,
    val imdbRating: String? = null,
    val runtime: String? = null,
    val genres: List<String>? = null,
    val cast: List<String>? = null,
    val director: List<String>? = null,
    val videos: List<Video>? = null,
    val trailerStreams: List<TrailerStream>? = null,
    val behaviorHints: MetaBehaviorHints? = null,
    @kotlinx.serialization.SerialName("app_extras") val appExtras: MetaExtras? = null,
) {
    val year: String? get() = releaseInfo?.take(4)?.takeIf { it.all(Char::isDigit) }

    /** Episodes grouped by season, specials (season 0) last. */
    val seasons: List<Int>
        get() = videos.orEmpty().mapNotNull { it.season }.distinct().sortedWith(compareBy({ it == 0 }, { it }))

    fun episodes(season: Int): List<Video> =
        videos.orEmpty().filter { it.season == season }.sortedBy { it.episode ?: 0 }

    fun toPreview() = MetaPreview(
        id = id, type = type, name = name, poster = poster, background = background, logo = logo,
        description = description, releaseInfo = releaseInfo, imdbRating = imdbRating, runtime = runtime,
        genres = genres, trailerStreams = trailerStreams,
    )
}

// --- Streams and subtitles ------------------------------------------------------

@Serializable
data class ProxyHeaders(val request: Map<String, String>? = null)

@Serializable
data class StreamHints(
    val filename: String? = null,
    val videoSize: Long? = null,
    val bingeGroup: String? = null,
    val proxyHeaders: ProxyHeaders? = null,
)

@Serializable
data class Subtitle(val id: String? = null, val url: String, val lang: String = "und")

@Serializable
data class Stream(
    val name: String? = null,
    val title: String? = null,
    val description: String? = null,
    val url: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val ytId: String? = null,
    val externalUrl: String? = null,
    val behaviorHints: StreamHints? = null,
    val subtitles: List<Subtitle>? = null,
) {
    /** The text add-ons put their quality, cache state and size in. */
    val text: String
        get() = listOfNotNull(name, description, title, behaviorHints?.filename).joinToString("\n")

    /** Only direct links play without a torrent engine (debrid add-ons give these). */
    val playable: Boolean get() = !url.isNullOrBlank() && (url.startsWith("http://") || url.startsWith("https://"))
}

@Serializable
data class StreamsResponse(val streams: List<Stream> = emptyList())

@Serializable
data class SubtitlesResponse(val subtitles: List<Subtitle> = emptyList())

@Serializable
data class CatalogResponse(val metas: List<MetaPreview> = emptyList())

@Serializable
data class MetaResponse(val meta: Meta? = null)

// --- Library (synced with the Stremio account) ---------------------------------

@Serializable
data class LibraryState(
    val lastWatched: String? = null,
    val timeWatched: Long = 0,
    val timeOffset: Long = 0,
    val overallTimeWatched: Long = 0,
    val timesWatched: Int = 0,
    val flaggedWatched: Int = 0,
    val duration: Long = 0,
    @SerialName("video_id") val videoId: String? = null,
    val watched: String? = null,
    val noNotif: Boolean = false,
)

@Serializable
data class LibraryHints(
    val defaultVideoId: String? = null,
    val featuredVideoId: String? = null,
    val hasScheduledVideos: Boolean = false,
)

@Serializable
data class LibraryItem(
    @SerialName("_id") val id: String,
    val name: String = "",
    val type: String,
    val poster: String? = null,
    val posterShape: String = "poster",
    val removed: Boolean = false,
    val temp: Boolean = false,
    @SerialName("_ctime") val ctime: String? = null,
    @SerialName("_mtime") val mtime: String? = null,
    val state: LibraryState = LibraryState(),
    val behaviorHints: LibraryHints = LibraryHints(),
) {
    val progress: Float
        get() = if (state.duration > 0) (state.timeOffset.toFloat() / state.duration).coerceIn(0f, 1f) else 0f

    /** Stremio's rule for "Continue watching": started, and in the library or watched without adding it. */
    val inContinueWatching: Boolean
        get() = (!removed || temp) && state.timeOffset > 0

    /** In "My List": added on purpose, not just watched once. */
    val inLibrary: Boolean get() = !removed && !temp

    /**
     * A film counts as watched when Stremio says so, or it's nearly over: a few minutes left is
     * just the credits. Shows are judged per episode, so they never count here.
     */
    val watched: Boolean
        get() = type == "movie" && (
            state.flaggedWatched > 0 || state.timesWatched > 0 || progress >= 0.92f ||
                (state.duration > 0 && state.timeOffset > 0 && state.duration - state.timeOffset <= 6 * 60_000)
            )

    val minutesLeft: Int?
        get() = if (state.duration > 0 && state.timeOffset > 0) ((state.duration - state.timeOffset) / 60000).toInt().coerceAtLeast(1) else null
}
