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

    val meta by produceState<Meta?>(repo.catalogs.cachedMeta(screen.meta.type, screen.meta.id), screen.meta.id) {
        value = repo.catalogs.meta(addons, screen.meta.type, screen.meta.id) ?: value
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

    val resume = item?.takeIf { it.inContinueWatching || it.state.videoId != null }
    val playRequester = remember { FocusRequester() }
    LaunchedEffect(meta?.id) { runCatching { playRequester.requestFocus() } }

    Box(Modifier.fillMaxSize()) {
        HeroBackdrop(Art.backdrop(preview.id, preview.background), height = 330.dp)
        Column(Modifier.fillMaxSize()) {
            HeroText(
                meta = preview,
                tag = listOfNotNull(typeLabel(preview.type), preview.genres?.firstOrNull()).joinToString(" · "),
                qualityBadge = qualityBadge(settings.maxQuality),
                modifier = Modifier.padding(start = ScreenPadding, top = 36.dp),
                buttons = {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val label = when {
                            !isSeries -> if (item != null && item.state.timeOffset > 1000) "Resume" else "Play"
                            resume != null -> episodeButton(resume.state.videoId, screen.meta.id, resume.state.timeOffset > 1000)
                            else -> "Play S1 · E1"
                        }
                        ParcButton(
                            label, primary = true, icon = Icons.Filled.PlayArrow,
                            modifier = Modifier.focusRequester(playRequester),
                            onClick = {
                                val video = if (isSeries) {
                                    resume?.state?.videoId?.let { id -> meta?.videos?.firstOrNull { it.id == id } }
                                        ?: meta?.videos?.firstOrNull { it.season == activeSeason }
                                } else null
                                app.navigator.open(Screen.Streams(preview, video))
                            },
                        )
                        ParcButton(
                            if (inList) "In My List" else "Add to My List",
                            icon = if (inList) Icons.Filled.Check else Icons.Filled.Add,
                            onClick = { repo.toggleList(preview) },
                        )
                    }
                },
            )
            Box(Modifier.weight(1f))
            if (isSeries && meta != null && seasons.isNotEmpty()) {
                Episodes(meta!!, seasons, activeSeason, onSeason = { season = it }) { video ->
                    app.navigator.open(Screen.Streams(preview, video))
                }
            } else if (isSeries && meta == null) {
                CenterMessage("Loading episodes…", Modifier.padding(bottom = 40.dp))
            }
            Box(Modifier.padding(bottom = 24.dp))
        }
    }
}

private fun episodeButton(videoId: String?, id: String, resuming: Boolean): String {
    val parts = videoId?.removePrefix("$id:")?.split(":")?.mapNotNull { it.toIntOrNull() }.orEmpty()
    val code = if (parts.size >= 2) "S${parts[0]} · E${parts[1]}" else ""
    return (if (resuming) "Resume " else "Play ") + code
}

@Composable
private fun Episodes(meta: Meta, seasons: List<Int>, activeSeason: Int?, onSeason: (Int) -> Unit, onPlay: (Video) -> Unit) {
    val app = app()
    val library by app.repository.library.collectAsState()
    val item = remember(library) { library.firstOrNull { it.id == meta.id } }
    if (seasons.size > 1) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = ScreenPadding),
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
    CardRow(
        title = if (activeSeason == 0) "Specials" else "Episodes",
        items = episodes,
        key = { it.id },
        itemSpacing = 12.dp,
    ) { video ->
        val onThis = item?.state?.videoId == video.id
        EpisodeCard(
            video = video,
            onClick = { onPlay(video) },
            progress = if (onThis && item != null) item.progress else 0f,
            fallbackImage = Art.wide(meta.id, meta.background),
        )
    }
}
