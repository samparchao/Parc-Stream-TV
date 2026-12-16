package com.parcstream.tv.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.parcstream.tv.data.LibraryItem
import com.parcstream.tv.data.Meta
import com.parcstream.tv.data.MetaPreview
import com.parcstream.tv.ui.components.PosterCard
import com.parcstream.tv.data.Video
import com.parcstream.tv.ui.Screen
import com.parcstream.tv.ui.app
import com.parcstream.tv.ui.components.Art
import com.parcstream.tv.ui.components.CardRow
import com.parcstream.tv.ui.components.CenterMessage
import com.parcstream.tv.ui.components.CardShape
import com.parcstream.tv.ui.components.FocusBorder
import com.parcstream.tv.ui.components.TopBar
import com.parcstream.tv.ui.home.toPreview
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private data class Airing(val show: LibraryItem, val meta: Meta, val video: Video, val at: Instant)

/** Episodes of shows you follow: out in the last week, and coming in the next. */
@Composable
fun NewThisWeekScreen() {
    val app = app()
    val repo = app.repository
    val addons by repo.addons.collectAsState()
    val library by repo.library.collectAsState()
    val seen by repo.seen.collectAsState()
    val followed = remember(library, seen) {
        library.filter { it.type == "series" && it.id.startsWith("tt") && it.id !in seen && (it.inLibrary || it.state.lastWatched != null) }
            .sortedByDescending { it.state.lastWatched ?: it.mtime ?: "" }.take(40)
    }
    val airings by produceState<List<Airing>?>(null, followed, addons) {
        val now = Instant.now()
        val found = mutableListOf<Airing>()
        followed.chunked(5).forEach { batch ->
            coroutineScope {
                batch.map { item ->
                    async {
                        val meta = runCatching { repo.catalogs.meta(addons, "series", item.id) }.getOrNull() ?: return@async emptyList()
                        meta.videos.orEmpty().filter { (it.season ?: 0) > 0 }.mapNotNull { video ->
                            val at = runCatching { Instant.parse(video.released) }.getOrNull() ?: return@mapNotNull null
                            if (at.isAfter(now.minusSeconds(7 * 86_400)) && at.isBefore(now.plusSeconds(7 * 86_400))) Airing(item, meta, video, at) else null
                        }
                    }
                }.forEach { found += it.await() }
            }
            value = found.toList()
        }
        if (followed.isEmpty()) value = emptyList()
        else if (value == null) value = found
    }

    // Discover rows from the add-ons' own popular lists.
    val trendingMovies by produceState<List<MetaPreview>?>(null, addons) { value = firstList(repo, addons, "movie") }
    val trendingSeries by produceState<List<MetaPreview>?>(null, addons) { value = firstList(repo, addons, "series") }
    val tmdbKey = repo.prefs.settings.collectAsState().value.tmdbKey
    val cinemas by produceState<List<MetaPreview>?>(null, tmdbKey) { value = repo.tmdb.inCinemas(tmdbKey) }
    // Only new titles: popular right now AND released this year or last.
    val thisYear = java.time.Year.now().value
    fun List<MetaPreview>?.recent() = orEmpty().filter { it.year?.toIntOrNull()?.let { y -> y >= thisYear - 1 } == true }
    val newMovies = remember(trendingMovies) { trendingMovies.recent() }
    val newSeries = remember(trendingSeries) { trendingSeries.recent() }

    Column(Modifier.fillMaxSize()) {
        TopBar(Screen.NewThisWeek, onOpen = app.navigator::open)
        val list = airings.orEmpty()
        val now = Instant.now()
        val out = list.filter { !it.at.isAfter(now) }.sortedByDescending { it.at }
        val soon = list.filter { it.at.isAfter(now) }.sortedBy { it.at }
        LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp)) {
            if (out.isNotEmpty()) item("out") {
                CardRow(title = "Out now · ${out.size}", items = out, key = { "${it.video.id}" }, modifier = Modifier.padding(bottom = 14.dp)) { a ->
                    AiringCard(a, upcoming = false) { app.navigator.open(Screen.Streams(a.show.toPreview(), a.video)) }
                }
            }
            if (soon.isNotEmpty()) item("soon") {
                CardRow(title = "Coming up · ${soon.size}", items = soon, key = { "${it.video.id}" }, modifier = Modifier.padding(bottom = 14.dp)) { a ->
                    AiringCard(a, upcoming = true) { app.navigator.open(Screen.Details(a.meta.toPreview())) }
                }
            }
            if (tmdbKey.isBlank()) item("cinemaHint") {
                Text(
                    "Want to see what's in cinemas now? Add a free TMDB key in Settings > API keys.",
                    style = Type.body, color = Parc.TextMuted,
                    modifier = Modifier.padding(start = com.parcstream.tv.ui.components.ScreenPadding, bottom = 14.dp),
                )
            }
            discoverRow("In cinemas now", cinemas.orEmpty(), app)
            discoverRow("Trending new movies", newMovies, app)
            discoverRow("Trending new series", newSeries, app)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.discoverRow(title: String, items: List<MetaPreview>, app: com.parcstream.tv.ui.AppModel) {
    if (items.isEmpty()) return
    item(title) {
        CardRow(title = title, items = items, key = { it.id }, modifier = Modifier.padding(bottom = 14.dp)) { meta ->
            PosterCard(meta, onClick = { app.navigator.open(Screen.Details(meta)) })
        }
    }
}

private suspend fun firstList(repo: com.parcstream.tv.data.Repository, addons: List<com.parcstream.tv.data.Addon>, type: String): List<MetaPreview>? {
    val (addon, catalog) = addons.flatMap { a -> a.manifest.catalogs.filter { it.type == type && it.isBoardCatalog }.map { a to it } }.firstOrNull() ?: return null
    return runCatching { repo.catalogs.catalog(addon, type, catalog.id, emptyMap()) }.getOrNull()
}

private fun dayLabel(at: Instant): String {
    val zone = ZoneId.systemDefault()
    val date = at.atZone(zone).toLocalDate()
    val today = java.time.LocalDate.now(zone)
    return when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        today.plusDays(1) -> "Tomorrow"
        else -> (date.dayOfWeek as DayOfWeek).getDisplayName(TextStyle.FULL, Locale.getDefault())
    }
}

@Composable
private fun AiringCard(a: Airing, upcoming: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(240.dp, 135.dp),
        shape = ClickableSurfaceDefaults.shape(CardShape),
        colors = ClickableSurfaceDefaults.colors(containerColor = Parc.Surface, focusedContainerColor = Parc.Surface),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        border = ClickableSurfaceDefaults.border(focusedBorder = FocusBorder),
    ) {
        AsyncImage(
            model = a.video.thumbnail ?: Art.wide(a.show.id, null),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))))
        Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
            Text(a.show.name, style = Type.bodyStrong, color = Parc.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("S${a.video.season} · E${a.video.episode} · ${dayLabel(a.at)}", style = Type.small, color = if (upcoming) Parc.TextMuted else Parc.Accent)
        }
    }
}
