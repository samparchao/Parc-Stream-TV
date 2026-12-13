package com.parcstream.tv.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.parcstream.tv.ui.Screen
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.parcstream.tv.data.LibraryItem
import com.parcstream.tv.data.MetaPreview
import com.parcstream.tv.data.Video
import com.parcstream.tv.ui.home.toPreview
import com.parcstream.tv.ui.openTitleMenu
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type

val PosterWidth = 96.dp
val PosterHeight = 144.dp
val CardShape = RoundedCornerShape(6.dp)
val FocusBorder = Border(BorderStroke(2.dp, Parc.Focus), inset = 0.dp, shape = CardShape)

/** Edge of the screen content, as in the mockup. */
val ScreenPadding = 48.dp

/** A titled row of cards that scrolls TV-style, keeping focus near the left edge. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> CardRow(
    title: String,
    items: List<T>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    itemSpacing: Dp = 10.dp,
    initialIndex: Int = 0,
    item: @Composable (T) -> Unit,
) {
    val pivot = with(LocalDensity.current) { ScreenPadding.toPx() }
    Column(modifier) {
        Text(title, style = Type.rowTitle, color = Parc.Text, modifier = Modifier.padding(start = ScreenPadding, bottom = 8.dp))
        CompositionLocalProvider(LocalBringIntoViewSpec provides remember(pivot) { PivotBringIntoViewSpec(pivot) }) {
            LazyRow(
                state = rememberLazyListState(initialIndex),
                contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(itemSpacing),
            ) {
                items(items, key = key) { item(it) }
            }
        }
    }
}

/** A poster. Focus lifts it with a white edge; partly watched titles show how far you got. */
@Composable
fun PosterCard(
    meta: MetaPreview,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
    onFocus: (() -> Unit)? = null,
    width: Dp = PosterWidth,
    watched: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val app = com.parcstream.tv.ui.app()
    Surface(
        onClick = onClick,
        onLongClick = onLongClick ?: { app.openTitleMenu(meta) },
        modifier = modifier
            .size(width, width * 1.5f)
            .onFocusChanged { if (it.isFocused) onFocus?.invoke() },
        shape = ClickableSurfaceDefaults.shape(CardShape),
        colors = ClickableSurfaceDefaults.colors(containerColor = Parc.Surface, focusedContainerColor = Parc.Surface),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        border = ClickableSurfaceDefaults.border(focusedBorder = FocusBorder),
        glow = ClickableSurfaceDefaults.glow(),
    ) {
        // The title shows until (and if) the poster loads.
        Text(
            meta.name,
            style = Type.small,
            color = Parc.TextMuted,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(8.dp),
        )
        AsyncImage(
            model = Art.poster(meta),
            contentDescription = meta.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (watched) WatchedBadge(Modifier.align(Alignment.TopEnd).padding(8.dp))
        else if (progress > 0f) {
            ProgressStrip(progress, Modifier.align(Alignment.BottomCenter))
        }
    }
}

/**
 * "Continue watching" card from the mockup: wide, title inside, amber progress
 * strip. The focused card widens and shows the episode and time left.
 */
@Composable
fun ContinueCard(
    item: LibraryItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    dim: Boolean = false,
    onFocus: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val app = com.parcstream.tv.ui.app()
    var focused by remember { mutableStateOf(false) }
    val alpha by androidx.compose.animation.core.animateFloatAsState(if (dim) 0.55f else 1f, tween(300), label = "dim")
    val width by animateDpAsState(if (focused) 240.dp else 158.dp, tween(380, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "width")
    val episode = episodeLabel(item.state.videoId, item.id)
    val started = item.state.timeOffset > 1000
    Surface(
        onClick = onClick,
        onLongClick = onLongClick ?: { app.openTitleMenu(item.toPreview()) },
        modifier = modifier
            .onPreviewKeyEvent { event ->
                if (item.type != "series" || event.key != Key.Menu) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyUp) app.navigator.open(Screen.Details(item.toPreview(), episodesOnly = true))
                true
            }
            .size(width, 105.dp)
            .graphicsLayer { this.alpha = alpha }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus?.invoke()
            },
        shape = ClickableSurfaceDefaults.shape(CardShape),
        colors = ClickableSurfaceDefaults.colors(containerColor = Parc.Surface, focusedContainerColor = Parc.Surface),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        border = ClickableSurfaceDefaults.border(focusedBorder = FocusBorder),
        glow = ClickableSurfaceDefaults.glow(),
    ) {
        // A fixed size, so the image isn't re-requested on every frame while the card widens.
        AsyncImage(
            model = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                .data(Art.wide(item.id, item.poster)).size(480, 210).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.requiredSize(240.dp, 105.dp),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000)))))
        if (focused && item.type == "series") {
            Badge("☰  Episodes", Modifier.align(Alignment.TopStart).padding(7.dp), accent = true)
        } else if (badge != null) Badge(badge, Modifier.align(Alignment.TopStart).padding(7.dp), accent = true)
        Column(Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 10.dp, bottom = 11.dp)) {
            Text(item.name, style = Type.bodyStrong, color = Parc.Text, maxLines = if (focused) 1 else 2, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                episode,
                if (started) item.minutesLeft?.let { "$it min left" } else if (episode != null) "Next up" else null,
            ).joinToString(" · ")
            androidx.compose.animation.AnimatedVisibility(
                visible = focused && sub.isNotEmpty(),
                enter = androidx.compose.animation.fadeIn(tween(300, 140, androidx.compose.animation.core.FastOutSlowInEasing)),
                exit = androidx.compose.animation.fadeOut(tween(120)),
            ) { Text(sub, style = Type.small, color = Parc.Accent) }
        }
        if (started) ProgressStrip(item.progress, Modifier.align(Alignment.BottomCenter))
    }
}

fun episodeLabel(videoId: String?, id: String): String? {
    if (videoId == null || !videoId.startsWith("$id:")) return null
    val parts = videoId.removePrefix("$id:").split(":").mapNotNull { it.toIntOrNull() }
    return if (parts.size >= 2) "S${parts[0]} · E${parts[1]}" else null
}

/** An episode: still image with its number, then the title. */
@Composable
fun EpisodeCard(
    video: Video,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
    watched: Boolean = false,
    fallbackImage: String? = null,
    onFocus: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    Column(modifier.width(210.dp)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier.size(210.dp, 118.dp).onFocusChanged { if (it.isFocused) onFocus?.invoke() },
            shape = ClickableSurfaceDefaults.shape(CardShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = Parc.Surface, focusedContainerColor = Parc.Surface),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
            border = ClickableSurfaceDefaults.border(focusedBorder = FocusBorder),
            glow = ClickableSurfaceDefaults.glow(),
        ) {
            AsyncImage(
                model = video.thumbnail ?: fallbackImage,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Badge("E${video.episode ?: "?"}", Modifier.align(Alignment.TopStart).padding(6.dp))
            if (watched) WatchedBadge(Modifier.align(Alignment.TopEnd).padding(6.dp), size = 22.dp)
            if (progress > 0f) ProgressStrip(progress, Modifier.align(Alignment.BottomCenter))
        }
        Text(
            video.label,
            style = Type.bodyStrong,
            color = Parc.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
        )
        video.summary?.let {
            Text(it, style = Type.small, color = Parc.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun RowSpacer() = Box(Modifier.height(18.dp))
