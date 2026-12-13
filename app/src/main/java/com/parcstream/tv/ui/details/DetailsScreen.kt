package com.parcstream.tv.ui.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.parcstream.tv.data.Meta
import com.parcstream.tv.data.MetaPreview
import com.parcstream.tv.data.Video
import com.parcstream.tv.ui.Screen
import com.parcstream.tv.ui.app
import com.parcstream.tv.ui.components.Art
import com.parcstream.tv.ui.components.CardRow
import com.parcstream.tv.ui.components.CastMember
import com.parcstream.tv.ui.components.CastRow
import com.parcstream.tv.ui.openEpisodeMenu
import com.parcstream.tv.ui.components.CenterMessage
import com.parcstream.tv.ui.components.EpisodeCard
import com.parcstream.tv.ui.components.HeroBackdrop
import com.parcstream.tv.ui.components.HeroText
import com.parcstream.tv.ui.components.ParcButton
import com.parcstream.tv.ui.components.ScreenPadding
import com.parcstream.tv.ui.components.qualityBadge
import com.parcstream.tv.ui.home.typeLabel
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type

@Composable
fun DetailsScreen(screen: Screen.Details) {
    val app = app()
    val repo = app.repository
    val addons by repo.addons.collectAsState()
    val library by repo.library.collectAsState()
    val settings by repo.prefs.settings.collectAsState()

    var fetched by remember { mutableStateOf(false) }
    val meta by produceState<Meta?>(repo.catalogs.cachedMeta(screen.meta.type, screen.meta.id), screen.meta.id) {
        value = repo.catalogs.meta(addons, screen.meta.type, screen.meta.id) ?: value
        fetched = true
    }
    val preview: MetaPreview = meta?.toPreview() ?: screen.meta
    val item = remember(library) { library.firstOrNull { it.id == screen.meta.id } }
    val inList = item?.inLibrary == true
    val isSeries = screen.meta.type == "series"

    val seasons = meta?.seasons.orEmpty()
    var season by rememberSaveable(screen.meta.id) { mutableStateOf<Int?>(null) }
    val activeSeason = season ?: item?.state?.videoId?.let { id ->
        id.removePrefix("${screen.meta.id}:").split(":").firstOrNull()?.toIntOrNull()?.takeIf { it in seasons }
    } ?: seasons.firstOrNull { it != 0 } ?: seasons.firstOrNull()

    val overrides by repo.prefs.overrides.collectAsState()
    if (screen.episodesOnly) {
        Column(Modifier.fillMaxSize().padding(top = 48.dp)) {
            Text(preview.name, style = Type.rowTitle, color = Parc.Text,
                modifier = Modifier.padding(start = ScreenPadding, bottom = 24.dp))
            if (meta != null && seasons.isNotEmpty()) {
                Episodes(meta!!, seasons, activeSeason, onSeason = { season = it }, overrides, focusCurrent = true) { video, fromStart ->
                    app.navigator.open(Screen.Streams(preview, video, fromStart = fromStart))
                }
            } else {
                CenterMessage(if (fetched) "No episodes available" else "Loading episodes…")
            }
        }
        return
    }

    val resume = item?.takeIf { it.inContinueWatching || it.state.videoId != null }
    val playRequester = remember { FocusRequester() }
    // Start-up: while you read the page, the streams for what Play would start are already being fetched.
    val playTarget = if (isSeries) {
        resume?.state?.videoId?.takeIf { id -> meta?.videos?.any { it.id == id } == true }
            ?: meta?.videos?.firstOrNull { it.season == activeSeason }?.id
    } else screen.meta.id
    LaunchedEffect(playTarget, addons) {
        if (playTarget != null && meta != null) repo.prefetchStreams(addons, screen.meta.type, playTarget)
    }
    LaunchedEffect(meta?.id) { runCatching { playRequester.requestFocus() } }
    val seenIds by repo.seen.collectAsState()
    val isSeen = screen.meta.id in seenIds
    val started = item != null && item.state.timeOffset > 1000

    val people = remember(meta?.id) {
        // app_extras has the whole cast with photos; the plain cast list is short, so it only adds names that are missing.
        buildList {
            val extras = meta?.appExtras
            val directors = extras?.directors.orEmpty().filter { it.name.isNotBlank() }
            if (directors.isNotEmpty()) directors.forEach { add(CastMember(it.name, "Director", it.photo)) }
            else meta?.director.orEmpty().forEach { add(CastMember(it, "Director")) }
            extras?.cast.orEmpty().filter { it.name.isNotBlank() }.forEach { add(CastMember(it.name, it.character?.takeIf { c -> c.isNotBlank() }, it.photo)) }
            meta?.cast.orEmpty().forEach { add(CastMember(it, null)) }
        }.distinctBy { it.name }
    }
    val collection by produceState<List<MetaPreview>>(emptyList(), meta?.id, addons) {
        val base = com.parcstream.tv.domain.Franchise.baseOf(screen.meta.name) ?: return@produceState
        val sources = addons.flatMap { addon -> addon.manifest.catalogs.filter { it.supportsSearch && it.type == screen.meta.type }.map { addon to it } }
        val found = sources.flatMap { (addon, catalog) ->
            runCatching { repo.catalogs.catalog(addon, catalog.type, catalog.id, mapOf("search" to base)) }.getOrDefault(emptyList())
        }
        value = com.parcstream.tv.domain.Franchise.related(screen.meta, found)
    }

    Box(Modifier.fillMaxSize()) {
        HeroBackdrop(Art.backdrop(preview.id, preview.background), height = 330.dp)
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 60.dp)) {
            item {
                HeroText(
                    meta = preview,
                    tag = listOfNotNull(typeLabel(preview.type), preview.genres?.firstOrNull()).joinToString(" · "),
                    qualityBadge = qualityBadge(settings.maxQuality),
                    modifier = Modifier.padding(start = ScreenPadding, top = 36.dp, bottom = 40.dp),
                    buttons = {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            val label = when {
                                !isSeries -> if (started) "Resume" else "Play"
                                resume != null -> episodeButton(resume.state.videoId, screen.meta.id, resume.state.timeOffset > 1000)
                                else -> "Play S1 · E1"
                            }
                            fun currentEpisode(): Video? = if (isSeries) {
                                resume?.state?.videoId?.let { id -> meta?.videos?.firstOrNull { it.id == id } }
                                    ?: meta?.videos?.firstOrNull { it.season == activeSeason }
                            } else null
                            ParcButton(
                                label, primary = true, icon = Icons.Filled.PlayArrow,
                                modifier = Modifier.focusRequester(playRequester),
                                onClick = { app.navigator.open(Screen.Streams(preview, currentEpisode())) },
                            )
                            if (started) {
                                ParcButton("Start over", onClick = { app.navigator.open(Screen.Streams(preview, currentEpisode(), fromStart = true)) })
                            }
                            ParcButton(
                                if (inList) "In My List" else "Add to My List",
                                icon = if (inList) Icons.Filled.Check else Icons.Filled.Add,
                                onClick = { repo.toggleList(preview) },
                            )
                            ParcButton(
                                if (isSeen) "Watched ✓" else "Mark watched",
                                onClick = { repo.setTitleWatched(preview, !isSeen) },
                            )
                        }
                    },
                )
            }
            if (isSeries && meta != null && seasons.isNotEmpty()) {
                item {
                    Episodes(meta!!, seasons, activeSeason, onSeason = { season = it }, overrides) { video, fromStart ->
                        app.navigator.open(Screen.Streams(preview, video, fromStart = fromStart))
                    }
                }
            } else if (isSeries && meta == null) {
                item { CenterMessage("Loading episodes…", Modifier.padding(bottom = 40.dp)) }
            }
            if (people.isNotEmpty()) {
                item { CastRow(people, Modifier.padding(top = 8.dp)) { app.navigator.open(Screen.Person(it.name)) } }
            }
            if (collection.isNotEmpty()) {
                item {
                    val base = com.parcstream.tv.domain.Franchise.baseOf(screen.meta.name)
                    CardRow(title = "More in the $base collection", items = collection, key = { it.id }, modifier = Modifier.padding(top = 8.dp)) { m ->
                        com.parcstream.tv.ui.components.PosterCard(m, onClick = { app.navigator.open(Screen.Details(m)) }, watched = m.id in seenIds)
                    }
                }
            }
        }
    }
}

private fun episodeButton(videoId: String?, id: String, resuming: Boolean): String {
    val parts = videoId?.removePrefix("$id:")?.split(":")?.mapNotNull { it.toIntOrNull() }.orEmpty()
    val code = if (parts.size >= 2) "S${parts[0]} · E${parts[1]}" else ""
    return (if (resuming) "Resume " else "Play ") + code
}

@Composable
private fun Episodes(meta: Meta, seasons: List<Int>, activeSeason: Int?, onSeason: (Int) -> Unit, overrides: com.parcstream.tv.data.Overrides, focusCurrent: Boolean = false, onPlay: (Video, Boolean) -> Unit) {
    val app = app()
    val library by app.repository.library.collectAsState()
    val item = remember(library) { library.firstOrNull { it.id == meta.id } }
    if (seasons.size > 1) {
        LazyRow(
            state = rememberLazyListState(seasons.indexOf(activeSeason).coerceAtLeast(0)),
            contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 8.dp),
        ) {
            items(seasons) { s ->
                val selected = s == activeSeason
                Surface(
                    onClick = { onSeason(s) },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(16.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (selected) Parc.Text else Parc.Surface,
                        contentColor = if (selected) Parc.OnFocus else Parc.Text,
                        focusedContainerColor = Parc.Focus,
                        focusedContentColor = Parc.OnFocus,
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
                ) {
                    Text(if (s == 0) "Specials" else "Season $s", style = Type.bodyStrong, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
                }
            }
        }
    }
    val episodes = if (activeSeason != null) meta.episodes(activeSeason) else emptyList()
    val initial = if (focusCurrent) episodes.indexOfFirst { it.id == item?.state?.videoId }.coerceAtLeast(0) else 0
    val focus = remember { FocusRequester() }
    var needsFocus by remember { mutableStateOf(focusCurrent) }
    androidx.compose.runtime.key(activeSeason) {
        CardRow(
            initialIndex = initial,
            title = if (activeSeason == 0) "Specials" else "Episodes",
            items = episodes,
            key = { it.id },
            itemSpacing = 12.dp,
        ) { video ->
            val target = focusCurrent && video.id == episodes[initial].id
            if (target && needsFocus) LaunchedEffect(Unit) {
                focus.requestFocus()
                needsFocus = false
            }
            val onThis = item?.state?.videoId == video.id
            val watched = app.repository.isEpisodeWatched(meta, video) && overrides == overrides
            val hasProgress = onThis && item != null && item.state.timeOffset > 1000
            EpisodeCard(
                modifier = if (target) Modifier.focusRequester(focus) else Modifier,
                video = video,
                onClick = { onPlay(video, false) },
                progress = if (hasProgress && item != null) item.progress else 0f,
                watched = watched,
                fallbackImage = Art.wide(meta.id, meta.background),
                onLongClick = { app.openEpisodeMenu(meta.toPreview(), video, watched, hasProgress) { fromStart -> onPlay(video, fromStart) } },
            )
        }
    }
}
