package com.parcstream.tv.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.time.Instant

const val CINEMETA_URL = "https://v3-cinemeta.strem.io/manifest.json"

/**
 * The app's single source of truth: who is signed in, which add-ons are installed
 * and what is in the library. Everything is cached on disk so the home screen can
 * draw immediately on launch, then refreshes from the network in the background.
 */
class Repository(
    private val context: Context,
    val prefs: Prefs,
    private val filePrefix: String = "",
    val api: StremioApi = StremioApi(),
    val addonClient: AddonClient = AddonClient(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val catalogs = Catalogs(addonClient)
    val ratings = Ratings(context)
    val tmdb = Tmdb()
    val mdblist = Mdblist()

    private val streamCache = android.util.LruCache<String, Pair<Long, List<com.parcstream.tv.domain.StreamRanking.Group>>>(12)

    /** Streams fetched in the last few minutes for [videoId], if any. */
    fun cachedStreams(videoId: String): List<com.parcstream.tv.domain.StreamRanking.Group>? =
        streamCache.get(videoId)?.takeIf { System.currentTimeMillis() - it.first < 5 * 60_000 }?.second

    /** Quietly asks the stream add-ons ahead of time, so the stream list opens instantly. */
    fun prefetchStreams(addons: List<Addon>, type: String, videoId: String) {
        if (cachedStreams(videoId) != null) return
        scope.launch {
            val answers = runCatching { addonClient.allStreams(addons, type, videoId, timeoutMs = 15_000) }.getOrNull() ?: return@launch
            if (answers.any { it.failed }) return@launch
            val groups = answers.map { com.parcstream.tv.domain.StreamRanking.Group(it.addon.manifest.name, it.streams.filter { s -> s.playable }) }
            if (groups.any { it.streams.isNotEmpty() }) streamCache.put(videoId, System.currentTimeMillis() to groups)
        }
    }

    private val _session = MutableStateFlow(prefs.session)
    val session: StateFlow<Session?> = _session.asStateFlow()

    private val _addons = MutableStateFlow(readCache("addons.json", ListSerializer(Addon.serializer())) ?: listOf(defaultCinemeta()))
    val addons: StateFlow<List<Addon>> = _addons.asStateFlow()

    private val _library = MutableStateFlow(readCache("library.json", ListSerializer(LibraryItem.serializer())) ?: emptyList())
    val library: StateFlow<List<LibraryItem>> = _library.asStateFlow()

    /** True while the first network refresh after launch or sign-in is running. */
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _lastSynced = MutableStateFlow(prefs.lastAddonSync)
    /** When add-ons were last pulled from the Stremio account (millis), 0 = never. */
    val lastSynced: StateFlow<Long> = _lastSynced.asStateFlow()

    /** Pull the account's add-ons again if it has been a while, e.g. when the app comes back to the front. */
    fun syncIfStale(maxAgeMs: Long = 10 * 60_000L) {
        if (_session.value == null || _refreshing.value) return
        if (System.currentTimeMillis() - _lastSynced.value > maxAgeMs) refreshInBackground()
    }

    private fun <T> readCache(name: String, serializer: kotlinx.serialization.KSerializer<T>): T? = runCatching {
        File(context.filesDir, filePrefix + name).takeIf { it.exists() }?.readText()?.let { StremioJson.decodeFromString(serializer, it) }
    }.getOrNull()

    private fun <T> writeCache(name: String, serializer: kotlinx.serialization.KSerializer<T>, value: T) {
        runCatching {
            val file = File(context.filesDir, filePrefix + name)
            val tmp = File(context.filesDir, "$filePrefix$name.tmp")
            tmp.writeText(StremioJson.encodeToString(serializer, value))
            tmp.renameTo(file)
        }
    }

    // --- Account -------------------------------------------------------------------

    suspend fun login(email: String, password: String) {
        val session = api.login(email.trim(), password)
        prefs.session = session
        _session.value = session
        // The guest library stays on this TV; the account's library replaces it.
        refresh()
    }

    suspend fun logout() {
        _session.value?.let { api.logout(it.authKey) }
        prefs.session = null
        _session.value = null
        _library.value = emptyList()
        writeCache("library.json", ListSerializer(LibraryItem.serializer()), emptyList())
        refresh()
    }

    // --- Refresh ---------------------------------------------------------------------

    fun refreshInBackground(): Job = scope.launch { refresh() }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _refreshing.value = true
        try {
            coroutineScope {
                val addons = async { runCatching { loadAddons() }.getOrNull() }
                val library = async { runCatching { loadLibrary() }.getOrNull() }
                addons.await()?.takeIf { it.isNotEmpty() }?.let {
                    if (_session.value != null) {
                        val now = System.currentTimeMillis()
                        prefs.lastAddonSync = now
                        _lastSynced.value = now
                    }
                    _addons.value = it
                    writeCache("addons.json", ListSerializer(Addon.serializer()), it)
                }
                library.await()?.let {
                    _library.value = it
                    writeCache("library.json", ListSerializer(LibraryItem.serializer()), it)
                }
            }
        } finally {
            _refreshing.value = false
        }
    }

    private suspend fun loadAddons(): List<Addon> {
        val session = _session.value
        if (session != null) return api.addons(session.authKey)
        val urls = listOf(CINEMETA_URL) + prefs.guestAddonUrls
        return coroutineScope {
            urls.distinct().map { url ->
                async { runCatching { Addon(url, addonClient.manifest(url)) }.getOrNull() }
            }.awaitAll().filterNotNull()
        }
    }

    private suspend fun loadLibrary(): List<LibraryItem>? {
        val session = _session.value ?: return null
        return try {
            api.library(session.authKey)
        } catch (error: StremioApiException) {
            // An expired session: sign out cleanly instead of failing every request.
            if (error.message?.contains("signed out") == true) {
                prefs.session = null
                _session.value = null
            }
            null
        }
    }

    // --- Guest add-ons -----------------------------------------------------------------

    suspend fun addGuestAddon(url: String) {
        val clean = url.trim().replace(Regex("^stremio://"), "https://")
        val manifestUrl = if (clean.endsWith("/manifest.json")) clean else clean.trimEnd('/') + "/manifest.json"
        addonClient.manifest(manifestUrl) // Throws if it isn't an add-on.
        prefs.guestAddonUrls = (prefs.guestAddonUrls + manifestUrl).distinct()
        refresh()
    }

    private fun manifestUrlOf(link: String): String {
        val clean = link.trim().replace(Regex("^stremio://"), "https://")
        return if (clean.endsWith("/manifest.json")) clean else clean.trimEnd('/') + "/manifest.json"
    }

    private fun publishAddons(list: List<Addon>) {
        _addons.value = list
        writeCache("addons.json", ListSerializer(Addon.serializer()), list)
    }

    /** Installs an add-on from its link, on the account when signed in, else on this TV. */
    suspend fun installAddon(link: String) {
        val session = _session.value
        if (session == null) { addGuestAddon(link); return }
        val url = manifestUrlOf(link)
        val addon = Addon(url, addonClient.manifest(url))
        val next = _addons.value.filterNot { it.transportUrl == url } + addon
        api.setAddons(session.authKey, next)
        publishAddons(next)
    }

    /** Removes an add-on (protected built-ins stay). */
    suspend fun uninstallAddon(addon: Addon) {
        if (addon.flags.protected) return
        val session = _session.value
        if (session == null) { removeGuestAddon(addon.transportUrl); return }
        val next = _addons.value.filterNot { it.transportUrl == addon.transportUrl }
        api.setAddons(session.authKey, next)
        publishAddons(next)
    }

    /** Moves an add-on up (-1) or down (+1): earlier add-ons are asked first and shown first. */
    suspend fun moveAddon(addon: Addon, delta: Int) {
        val list = _addons.value.toMutableList()
        val from = list.indexOfFirst { it.transportUrl == addon.transportUrl }
        val to = from + delta
        if (from < 0 || to !in list.indices) return
        list.add(to, list.removeAt(from))
        val session = _session.value
        if (session != null) api.setAddons(session.authKey, list)
        else prefs.guestAddonUrls = list.map { it.transportUrl }.filter { it != CINEMETA_URL }
        publishAddons(list)
    }

    fun removeGuestAddon(url: String) {
        prefs.guestAddonUrls = prefs.guestAddonUrls - url
        _addons.value = _addons.value.filterNot { it.transportUrl == url }
        writeCache("addons.json", ListSerializer(Addon.serializer()), _addons.value)
    }

    // --- Library -------------------------------------------------------------------------

    fun libraryItem(id: String): LibraryItem? = _library.value.firstOrNull { it.id == id }

    private fun now() = Instant.now().toString()

    /** Saves a changed item here and, when signed in, to the account. */
    fun saveLibraryItem(item: LibraryItem, sync: Boolean = true, persist: Boolean = true) {
        val updated = item.copy(mtime = now())
        _library.value = _library.value.filterNot { it.id == item.id } + updated
        scope.launch {
            if (persist) writeCache("library.json", ListSerializer(LibraryItem.serializer()), _library.value)
            val session = _session.value
            if (sync && session != null) {
                // Retry once: a dropped request would lose the user's place.
                for (attempt in 0..1) {
                    if (runCatching { api.putLibrary(session.authKey, listOf(updated)) }.isSuccess) break
                    delay(3000)
                }
            }
        }
    }

    private fun itemFor(meta: MetaPreview): LibraryItem = libraryItem(meta.id) ?: LibraryItem(
        id = meta.id,
        name = meta.name,
        type = meta.type,
        poster = meta.poster,
        posterShape = meta.posterShape ?: "poster",
        removed = true,
        temp = true,
        ctime = now(),
    )

    fun isInList(id: String) = libraryItem(id)?.inLibrary == true

    fun toggleList(meta: MetaPreview) {
        val item = itemFor(meta)
        val add = !item.inLibrary
        saveLibraryItem(item.copy(removed = !add, temp = false))
    }

    /** Records where playback is, so "Continue watching" and other devices pick it up. */
    fun saveProgress(meta: MetaPreview, videoId: String, positionMs: Long, durationMs: Long, watchedDeltaMs: Long, sync: Boolean) {
        val item = itemFor(meta)
        val sameVideo = item.state.videoId == videoId
        val state = item.state.copy(
            lastWatched = now(),
            videoId = videoId,
            timeOffset = positionMs,
            duration = durationMs,
            timeWatched = (if (sameVideo) item.state.timeWatched else 0) + watchedDeltaMs,
            overallTimeWatched = item.state.overallTimeWatched + watchedDeltaMs,
        )
        // While playing, the whole library file is only rewritten once a minute (and on exit): it is big.
        val persist = sync || System.currentTimeMillis() - lastLibraryWrite > 60_000
        if (persist) lastLibraryWrite = System.currentTimeMillis()
        saveLibraryItem(item.copy(state = state, temp = item.temp && item.removed), sync, persist)
    }

    private var lastLibraryWrite = 0L

    /**
     * Finished a video. Movies leave "Continue watching"; a series moves on to the
     * next episode so it shows as "Next up".
     */
    fun markFinished(meta: MetaPreview, videoId: String, nextVideoId: String?) {
        val item = itemFor(meta)
        val state = item.state.copy(
            lastWatched = now(),
            timesWatched = item.state.timesWatched + 1,
            flaggedWatched = 1,
            videoId = nextVideoId ?: videoId,
            timeOffset = if (nextVideoId != null) 1 else 0,
            duration = if (nextVideoId != null) item.state.duration else 0,
        )
        saveLibraryItem(item.copy(state = state))
    }

    // --- Watched marks and Continue watching, set by hand -----------------------------------

    /** Titles shown with the eye: films the library says are watched, and shows marked watched. */
    val seen: StateFlow<Set<String>> = kotlinx.coroutines.flow.combine(_library, prefs.overrides) { library, o ->
        library.filter { it.watched && it.id !in o.unwatchedTitles }.map { it.id }.toSet() + o.watchedTitles
    }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    /** Whether a title belongs in Continue watching and Up next right now. */
    fun showsInContinue(item: LibraryItem): Boolean {
        if (!item.inContinueWatching || item.id in seen.value) return false
        val gone = prefs.overrides.value.dismissed[item.id] ?: return true
        return (item.state.lastWatched ?: "") > gone
    }

    /** Take a title off Continue watching and Up next until it is watched again. */
    fun dismissFromContinueWatching(id: String) {
        val item = libraryItem(id) ?: return
        prefs.updateOverrides { it.copy(dismissed = it.dismissed + (id to (item.state.lastWatched ?: now()))) }
        saveLibraryItem(item.copy(state = item.state.copy(timeOffset = 0)))
    }

    /** Marks a film or a whole show watched or unwatched. Films are saved to the account; shows are kept on this TV. */
    fun setTitleWatched(meta: MetaPreview, watched: Boolean) {
        val id = meta.id
        if (meta.type == "movie") {
            val item = itemFor(meta)
            val state = if (watched) item.state.copy(lastWatched = now(), timesWatched = maxOf(1, item.state.timesWatched), flaggedWatched = 1, timeOffset = 0)
            else item.state.copy(timesWatched = 0, flaggedWatched = 0, timeOffset = 0)
            saveLibraryItem(item.copy(state = state))
            prefs.updateOverrides { it.copy(unwatchedTitles = it.unwatchedTitles - id, dismissed = it.dismissed - id) }
        } else {
            prefs.updateOverrides { o ->
                o.copy(
                    watchedTitles = if (watched) o.watchedTitles + id else o.watchedTitles - id,
                    watchedVideos = o.watchedVideos.filterNot { it.startsWith("$id:") }.toSet(),
                    unwatchedVideos = o.unwatchedVideos.filterNot { it.startsWith("$id:") }.toSet(),
                )
            }
            if (watched) libraryItem(id)?.let { saveLibraryItem(it.copy(state = it.state.copy(timeOffset = 0))) }
        }
    }

    fun setEpisodeWatched(meta: MetaPreview, videoId: String, watched: Boolean) {
        prefs.updateOverrides { o ->
            o.copy(
                watchedVideos = if (watched) o.watchedVideos + videoId else o.watchedVideos - videoId,
                unwatchedVideos = if (watched) o.unwatchedVideos - videoId else o.unwatchedVideos + videoId,
                // Marking one episode on a show marked as a whole means the whole mark no longer holds.
                watchedTitles = o.watchedTitles - meta.id,
            )
        }
    }

    /** Whether an episode counts as watched: marked by hand, else anything before where the show is up to. */
    fun isEpisodeWatched(meta: Meta, video: Video): Boolean {
        val o = prefs.overrides.value
        if (video.id in o.watchedVideos) return true
        if (video.id in o.unwatchedVideos) return false
        if (meta.id in o.watchedTitles) return true
        val item = libraryItem(meta.id) ?: return false
        val current = item.state.videoId ?: return false
        val order = meta.videos.orEmpty().filter { (it.season ?: 0) > 0 }.sortedWith(compareBy({ it.season }, { it.episode }))
        val at = order.indexOfFirst { it.id == current }
        val me = order.indexOfFirst { it.id == video.id }
        if (at < 0 || me < 0) return false
        return me < at || (me == at && item.progress >= 0.92f)
    }

    companion object {
        /** Lets the app work before Cinemeta's manifest has ever been fetched. */
        fun defaultCinemeta(): Addon = Addon(
            transportUrl = CINEMETA_URL,
            manifest = StremioJson.decodeFromString(
                Manifest.serializer(),
                """
                {"id":"com.linvo.cinemeta","name":"Cinemeta","version":"3.0.0","types":["movie","series"],"idPrefixes":["tt"],
                 "resources":["catalog","meta"],
                 "catalogs":[
                  {"type":"movie","id":"top","name":"Popular","extra":[{"name":"genre"},{"name":"search"},{"name":"skip"}]},
                  {"type":"series","id":"top","name":"Popular","extra":[{"name":"genre"},{"name":"search"},{"name":"skip"}]}
                 ]}
                """.trimIndent(),
            ),
            flags = AddonFlags(official = true, protected = true),
        )
    }
}
