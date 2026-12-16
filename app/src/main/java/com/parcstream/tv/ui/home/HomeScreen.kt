package com.parcstream.tv.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import com.parcstream.tv.data.Addon
import com.parcstream.tv.data.LibraryItem
import com.parcstream.tv.data.ManifestCatalog
import com.parcstream.tv.data.MetaPreview
import com.parcstream.tv.data.Video
import com.parcstream.tv.ui.Screen
import com.parcstream.tv.ui.app
import com.parcstream.tv.ui.components.CardRow
import com.parcstream.tv.ui.components.CenterMessage
import com.parcstream.tv.ui.components.ContinueCard
import com.parcstream.tv.ui.components.HeroBackdrop
import com.parcstream.tv.ui.components.HeroText
import com.parcstream.tv.ui.components.PivotBringIntoViewSpec
import com.parcstream.tv.ui.components.PosterCard
import com.parcstream.tv.ui.components.ScreenPadding
import com.parcstream.tv.ui.components.TopBar
import com.parcstream.tv.ui.components.episodeLabel
import com.parcstream.tv.ui.components.qualityBadge
import com.parcstream.tv.ui.components.Art
import com.parcstream.tv.ui.components.TrailerPreview
import com.parcstream.tv.ui.components.TrailerStatus
import androidx.compose.ui.graphics.graphicsLayer
import com.parcstream.tv.domain.UpNext
import kotlinx.coroutines.async
import kotlinx.coroutines.delay

sealed class HomeRow(val key: String) {
    data object Continue : HomeRow("continue")
    data class UpNext(val items: List<Pair<LibraryItem, Video>>) : HomeRow("upnext")
    data class Because(val seed: LibraryItem) : HomeRow("because:${seed.id}")
    data class Catalog(val addon: Addon, val catalog: ManifestCatalog) :
        HomeRow("cat:${addon.transportUrl}:${catalog.type}:${catalog.id}")
    data class Mdb(val list: com.parcstream.tv.data.MdbList) : HomeRow("mdb:${list.id}")
}

/** Every row that can appear on Home, as (key, default title): what the "Home rows" screen lists. */
fun homeRowEntries(addons: List<Addon>, seed: LibraryItem?, mdbLists: List<com.parcstream.tv.data.MdbList>): List<Pair<String, String>> = buildList {
    add("continue" to "Continue watching")
    add("upnext" to "Up next")
    if (seed != null) add(HomeRow.Because(seed).key to "Because you watched ${seed.name}")
    addons.forEach { addon ->
        addon.manifest.catalogs.filter { it.isBoardCatalog && (it.type == "movie" || it.type == "series") }
            .forEach { add(HomeRow.Catalog(addon, it).let { r -> r.key to rowTitle(r) }) }
    }
    mdbLists.forEach { add(HomeRow.Mdb(it).key to it.name) }
}

/** The library item the "Because you watched" row is built from. */
fun homeSeed(library: List<LibraryItem>): LibraryItem? =
    library.filter { it.id.startsWith("tt") && (it.type == "movie" || it.type == "series") && it.state.lastWatched != null }
        .maxByOrNull { it.state.lastWatched ?: "" }

/** What the hero shows: a title plus the tag line above it. */
data class HeroState(val meta: MetaPreview, val tag: String?)

fun typeLabel(type: String) = when (type) {
    "movie" -> "Movie"
    "series" -> "Series"
    "channel" -> "Channel"
    "tv" -> "TV"
    else -> type.replaceFirstChar { it.uppercase() }
}

fun LibraryItem.toPreview() = MetaPreview(id = id, type = type, name = name, poster = poster)

/** The episode a library item is on, as a Video the stream chooser understands. */
fun LibraryItem.currentVideo(): Video? {
    val videoId = state.videoId ?: return null
    if (type != "series" || videoId == id) return null
    val parts = videoId.removePrefix("$id:").split(":").mapNotNull { it.toIntOrNull() }
    return Video(id = videoId, season = parts.getOrNull(0), episode = parts.getOrNull(1))
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen() {
    val app = app()
    val repo = app.repository
    val addons by repo.addons.collectAsState()
    val library by repo.library.collectAsState()
    val settings by repo.prefs.settings.collectAsState()

    val seenIds by repo.seen.collectAsState()
    val overrides by repo.prefs.overrides.collectAsState()
    val continueWatching = remember(library, seenIds, overrides) {
        library.filter { repo.showsInContinue(it) }.sortedByDescending { it.state.lastWatched ?: it.mtime ?: "" }.take(20)
    }
    val seed = remember(library) {
        library.filter { it.id.startsWith("tt") && (it.type == "movie" || it.type == "series") && it.state.lastWatched != null }
            .maxByOrNull { it.state.lastWatched ?: "" }
    }
    // Shows you follow with a new episode out since the last one you watched.
    val followed = remember(library, continueWatching, overrides) {
        library.filter { it.type == "series" && it.inLibrary && overrides.dismissed[it.id]?.let { gone -> (it.state.lastWatched ?: "") > gone } != false && it.state.lastWatched != null && continueWatching.none { c -> c.id == it.id } }
            .sortedByDescending { it.state.lastWatched ?: "" }.take(12)
    }
    val upNext by produceState<List<Pair<LibraryItem, Video>>>(emptyList(), followed, addons) {
        value = emptyList()
        val found = mutableListOf<Pair<LibraryItem, Video>>()
        followed.chunked(4).forEach { batch ->
            kotlinx.coroutines.coroutineScope {
                batch.map { item ->
                    async {
                        val meta = runCatching { repo.catalogs.meta(addons, "series", item.id) }.getOrNull() ?: return@async null
                        UpNext.find(meta, item)?.let { item to it }
                    }
                }.forEach { deferred -> deferred.await()?.let { found += it } }
            }
            value = found.sortedByDescending { it.second.released ?: "" }
        }
    }
    val layout by repo.prefs.homeLayout.collectAsState()
    val mdbKey = settings.mdblistKey
    val mdbLists by produceState<List<com.parcstream.tv.data.MdbList>>(emptyList(), mdbKey) { value = repo.mdblist.lists(mdbKey).take(8) }
    val baseRows = remember(addons, continueWatching.isNotEmpty(), seed?.id, upNext, mdbLists) {
        buildList {
            if (continueWatching.isNotEmpty()) add(HomeRow.Continue)
            if (upNext.isNotEmpty()) add(HomeRow.UpNext(upNext))
            if (seed != null) add(HomeRow.Because(seed))
            addons.forEach { addon ->
                addon.manifest.catalogs.filter { it.isBoardCatalog && (it.type == "movie" || it.type == "series") }
                    .forEach { add(HomeRow.Catalog(addon, it)) }
            }
            mdbLists.forEach { add(HomeRow.Mdb(it)) }
        }
    }
    // The user's choices: hidden rows drop out, the saved order wins, new rows go last.
    val rows = remember(baseRows, layout) {
        baseRows.filter { it.key !in layout.hidden }.sortedBy { r -> layout.order.indexOf(r.key).let { if (it < 0) Int.MAX_VALUE else it } }
    }

    // The hero follows focus, after a short pause so fast scrolling doesn't load every backdrop.
    var heroTarget by remember { mutableStateOf<HeroState?>(null) }
    var hero by remember { mutableStateOf<HeroState?>(null) }
    LaunchedEffect(heroTarget) {
        val target = heroTarget ?: return@LaunchedEffect
        if (hero == null) hero = target else {
            delay(220)
            hero = target
        }
    }
    // Library items have no description or rating: fill those in from the add-ons.
    val heroMeta by produceState(hero?.meta, hero) {
        value = hero?.meta
        val current = hero ?: return@produceState
        if (current.meta.description == null || current.meta.imdbRating == null) {
            repo.catalogs.meta(addons, current.meta.type, current.meta.id)?.let { full ->
                // The catalog entry stays the base; the details only fill what it lacks.
                val m = current.meta
                val f = full.toPreview()
                value = m.copy(
                    poster = m.poster ?: f.poster, posterShape = m.posterShape ?: f.posterShape, background = m.background ?: f.background,
                    logo = m.logo ?: f.logo, description = m.description ?: f.description, releaseInfo = m.releaseInfo ?: f.releaseInfo,
                    imdbRating = m.imdbRating ?: f.imdbRating, runtime = m.runtime ?: f.runtime, genres = m.genres ?: f.genres,
                    trailerStreams = m.trailerStreams ?: f.trailerStreams,
                )
            }
        }
    }

    var focusedRow by rememberSaveable { mutableStateOf(0) }
    var lastFocusKey by rememberSaveable { mutableStateOf<String?>(null) }
    val restoreRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { restoreRequester.requestFocus() }
    }

    Box(Modifier.fillMaxSize()) {
        val shown = heroMeta
        // After a few seconds on a title, its trailer plays silently behind the hero.
        var trailers by remember { mutableStateOf<List<String>>(emptyList()) }
        var trailerTry by remember { mutableStateOf(0) }
        var trailerShown by remember { mutableStateOf(false) }
        LaunchedEffect(shown?.id, settings.trailerPreview) {
            trailers = emptyList()
            trailerTry = 0
            trailerShown = false
            val current = shown ?: return@LaunchedEffect
            if (!settings.trailerPreview) return@LaunchedEffect
            delay(4000)
            // Catalog entries carry no trailer, so ask for the full details (cached).
            var ids = current.trailerStreams?.mapNotNull { it.ytId }.orEmpty()
            if (ids.isEmpty()) ids = repo.catalogs.meta(addons, current.type, current.id)?.trailerStreams?.mapNotNull { it.ytId }.orEmpty()
            if (ids.isEmpty()) TrailerStatus.last = "${current.name}: no trailer in the add-on data"
            trailers = ids.distinct().take(3)
        }
        val trailer = trailers.getOrNull(trailerTry)
        val trailerAlpha by androidx.compose.animation.core.animateFloatAsState(if (trailerShown) 1f else 0f, androidx.compose.animation.core.tween(700), label = "trailer")
        HeroBackdrop(shown?.let { Art.backdrop(it.id, it.background) }, height = 360.dp, overlay = {
            trailer?.let { id ->
                androidx.compose.runtime.key(id) {
                    TrailerPreview(
                        ytId = id,
                        onPlaying = { trailerShown = true; TrailerStatus.last = "${shown?.name}: playing" },
                        onFailed = { why ->
                            TrailerStatus.last = "${shown?.name}: $why"
                            trailerShown = false
                            trailerTry++
                        },
                        alpha = trailerAlpha,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        })
        Column(Modifier.fillMaxSize()) {
            TopBar(Screen.Home, onOpen = app.navigator::open)
            if (shown != null) {
                HeroText(
                    meta = shown,
                    tag = hero?.tag,
                    qualityBadge = qualityBadge(settings.maxQuality),
                    compact = focusedRow > 0,
                    modifier = Modifier.padding(start = ScreenPadding, top = 8.dp, bottom = 18.dp),
                )
            }
            if (rows.isEmpty()) {
                CenterMessage("Loading your add-ons…")
                return@Column
            }
            val listState = rememberLazyListState()
            // Keep the row's title and the top of the posters in view when scrolling down.
            val rowPivot = with(androidx.compose.ui.platform.LocalDensity.current) { 58.dp.toPx() }
            CompositionLocalProvider(LocalBringIntoViewSpec provides remember(rowPivot) { PivotBringIntoViewSpec(rowPivot) }) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(bottom = 200.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(rows.size, key = { rows[it].key }) { index ->
                        val row = rows[index]
                        val onRowFocus = { focusedRow = index }
                        fun focusKey(itemId: String) = "${row.key}|$itemId"
                        fun Modifier.restorable(itemId: String, first: Boolean): Modifier {
                            val key = focusKey(itemId)
                            val wanted = lastFocusKey == key || (lastFocusKey == null && index == 0 && first)
                            return (if (wanted) this.focusRequester(restoreRequester) else this)
                                .onFocusChanged { if (it.isFocused) lastFocusKey = key }
                        }
                        when (row) {
                            HomeRow.Continue -> {
                              var cwFocus by remember { mutableStateOf<String?>(null) }
                              CardRow(
                                title = layout.names["continue"] ?: "Continue watching",
                                items = continueWatching,
                                key = { it.id },
                                modifier = Modifier.onFocusChanged { if (!it.hasFocus) cwFocus = null }.padding(bottom = 16.dp),
                              ) { item ->
                                ContinueCard(
                                    item = item,
                                    dim = cwFocus != null && cwFocus != item.id,
                                    onClick = { app.navigator.open(Screen.Streams(item.toPreview(), item.currentVideo())) },
                                    modifier = Modifier.restorable(item.id, item == continueWatching.first()),
                                    onFocus = {
                                        onRowFocus()
                                        cwFocus = item.id
                                        heroTarget = HeroState(item.toPreview(), continueTag(item))
                                    },
                                )
                              }
                            }
                            is HomeRow.UpNext -> {
                                var upFocus by remember { mutableStateOf<String?>(null) }
                                CardRow(
                                    title = layout.names["upnext"] ?: "Up next",
                                    items = row.items,
                                    key = { it.first.id },
                                    modifier = Modifier.onFocusChanged { if (!it.hasFocus) upFocus = null }.padding(bottom = 16.dp),
                                ) { (item, video) ->
                                    ContinueCard(
                                        item = item.copy(state = item.state.copy(videoId = video.id, timeOffset = 0, duration = 0)),
                                        onClick = { app.navigator.open(Screen.Streams(item.toPreview(), video)) },
                                        modifier = Modifier.restorable(item.id, item == row.items.first().first),
                                        badge = "New episode",
                                        dim = upFocus != null && upFocus != item.id,
                                        onFocus = {
                                            onRowFocus()
                                            upFocus = item.id
                                            heroTarget = HeroState(item.toPreview(), "New episode · S${video.season} · E${video.episode}")
                                        },
                                    )
                                }
                            }
                            is HomeRow.Because -> BecauseRow(row.seed, index, onRowFocus, { heroTarget = it }, layout.names[row.key]) { meta, first ->
                                Modifier.restorable(meta.id, first)
                            }
                            is HomeRow.Catalog -> CatalogRow(row, onRowFocus, { heroTarget = it }, layout.names[row.key]) { meta, first ->
                                Modifier.restorable(meta.id, first && index == 0)
                            }
                            is HomeRow.Mdb -> MdbRow(row, mdbKey, layout.names[row.key], onRowFocus, { heroTarget = it }) { meta, first ->
                                Modifier.restorable(meta.id, first && index == 0)
                            }
                        }
                    }
                }
            }
        }
    }
}

fun continueTag(item: LibraryItem): String {
    val parts = mutableListOf(typeLabel(item.type))
    episodeLabel(item.state.videoId, item.id)?.let { parts += it }
    item.minutesLeft?.let { if (item.state.timeOffset > 1000) parts += "$it min left" }
    return parts.joinToString(" · ")
}

@Composable
private fun CatalogRow(
    row: HomeRow.Catalog,
    onRowFocus: () -> Unit,
    onHero: (HeroState) -> Unit,
    customTitle: String?,
    restorable: @Composable (MetaPreview, Boolean) -> Modifier,
) {
    val app = app()
    val items by produceState<List<MetaPreview>?>(null, row.key) {
        value = runCatching { app.repository.catalogs.catalog(row.addon, row.catalog.type, row.catalog.id) }.getOrDefault(emptyList())
    }
    val list = items ?: return
    if (list.isEmpty()) return
    val title = customTitle ?: rowTitle(row)
    val library by app.repository.library.collectAsState()
    val progress = remember(library) { library.filter { it.state.timeOffset > 0 }.associate { it.id to it.progress } }
    val watchedIds by app.repository.seen.collectAsState()
    CardRow(title = title, items = list.take(30), key = { it.id }, modifier = Modifier.padding(bottom = 16.dp)) { meta ->
        PosterCard(
            meta = meta,
            onClick = { app.navigator.open(Screen.Details(meta)) },
            modifier = restorable(meta, meta == list.first()),
            progress = progress[meta.id] ?: 0f,
            watched = meta.id in watchedIds,
            onFocus = {
                onRowFocus()
                onHero(HeroState(meta, listOfNotNull(typeLabel(meta.type), meta.genres?.firstOrNull()).joinToString(" · ")))
            },
        )
    }
}

fun rowTitle(row: HomeRow.Catalog): String {
    val name = row.catalog.name?.takeIf { it.isNotBlank() } ?: row.catalog.id.replaceFirstChar { it.uppercase() }
    val type = if (row.catalog.type == "movie") "Movies" else "Series"
    val addon = row.addon.manifest.name.takeIf { !row.addon.flags.official && it.isNotBlank() && it != "Cinemeta" }
    return listOfNotNull(name, type, addon).joinToString(" · ").let {
        if (name.equals("Popular", true) && addon == null) "Popular $type" else it
    }
}

/** Popular titles in the same genre as the last thing you watched, minus your library. */
@Composable
private fun BecauseRow(
    seed: LibraryItem,
    @Suppress("UNUSED_PARAMETER") index: Int,
    onRowFocus: () -> Unit,
    onHero: (HeroState) -> Unit,
    customTitle: String?,
    restorable: @Composable (MetaPreview, Boolean) -> Modifier,
) {
    val app = app()
    val repo = app.repository
    val addons by repo.addons.collectAsState()
    val items by produceState<List<MetaPreview>>(emptyList(), seed.id) {
        val meta = repo.catalogs.meta(addons, seed.type, seed.id) ?: return@produceState
        val genre = meta.genres?.firstOrNull() ?: return@produceState
        val source = addons.firstOrNull { addon ->
            addon.manifest.catalogs.any { it.type == seed.type && it.id == "top" && it.supportsGenre }
        } ?: return@produceState
        val known = repo.library.value.map { it.id }.toSet()
        value = runCatching { repo.catalogs.catalog(source, seed.type, "top", mapOf("genre" to genre)) }
            .getOrDefault(emptyList())
            .filter { it.id != seed.id && it.id !in known }
            .take(20)
    }
    if (items.isEmpty()) return
    CardRow(title = customTitle ?: "Because you watched ${seed.name}", items = items, key = { it.id }, modifier = Modifier.padding(bottom = 16.dp)) { meta ->
        PosterCard(
            meta = meta,
            onClick = { app.navigator.open(Screen.Details(meta)) },
            modifier = restorable(meta, false),
            onFocus = {
                onRowFocus()
                onHero(HeroState(meta, listOfNotNull(typeLabel(meta.type), meta.genres?.firstOrNull()).joinToString(" · ")))
            },
        )
    }
}

/** A curated list from MDBList. */
@Composable
private fun MdbRow(
    row: HomeRow.Mdb,
    key: String,
    customTitle: String?,
    onRowFocus: () -> Unit,
    onHero: (HeroState) -> Unit,
    restorable: @Composable (MetaPreview, Boolean) -> Modifier,
) {
    val app = app()
    val items by produceState<List<MetaPreview>>(emptyList(), row.key, key) { value = app.repository.mdblist.items(row.list.id, key) }
    if (items.isEmpty()) return
    CardRow(title = customTitle ?: row.list.name, items = items, key = { it.id }, modifier = Modifier.padding(bottom = 16.dp)) { meta ->
        PosterCard(
            meta = meta,
            onClick = { app.navigator.open(Screen.Details(meta)) },
            modifier = restorable(meta, meta == items.first()),
            onFocus = {
                onRowFocus()
                onHero(HeroState(meta, listOfNotNull(typeLabel(meta.type), meta.releaseInfo).joinToString(" · ")))
            },
        )
    }
}
