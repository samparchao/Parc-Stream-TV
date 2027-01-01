package com.parcstream.tv.ui.streams

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.parcstream.tv.data.Meta
import com.parcstream.tv.data.Stream
import com.parcstream.tv.domain.StreamRanking
import com.parcstream.tv.ui.Screen
import com.parcstream.tv.ui.app
import com.parcstream.tv.ui.components.Art
import com.parcstream.tv.ui.components.ParcButton
import com.parcstream.tv.ui.components.ScreenPadding
import com.parcstream.tv.ui.components.episodeLabel
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type
import kotlinx.coroutines.async
import kotlinx.coroutines.delay

private const val COUNTDOWN_NOTE = "Press OK to play"

@Composable
internal fun rankedStreams(vm: StreamsState, videoId: String, type: String, showId: String, runtimeText: String?, year: Int? = null, title: String? = null): StreamRanking.Ranked {
    val app = app()
    val repo = app.repository
    val addons by repo.addons.collectAsState()
    val settings by repo.prefs.settings.collectAsState()
    // Ask every stream add-on at once; show whatever has arrived as soon as the first answers.
    LaunchedEffect(videoId, addons) {
        repo.cachedStreams(videoId)?.let { vm.groups = it; vm.loading = false; return@LaunchedEffect }
        vm.loading = true
        vm.groups = emptyList()
        val streamAddons = addons.filter { it.manifest.provides("stream", type, videoId) }
        if (streamAddons.isEmpty()) {
            vm.loading = false
            return@LaunchedEffect
        }
        kotlinx.coroutines.coroutineScope {
            val pending = streamAddons.map { addon ->
                async {
                    val streams = kotlinx.coroutines.withTimeoutOrNull(20_000) {
                        runCatching { repo.addonClient.streams(addon, type, videoId) }.getOrNull()
                    }
                    vm.groups = vm.groups + StreamRanking.Group(addon.manifest.name, streams.orEmpty().filter { it.playable })
                }
            }
            pending.forEach { it.await() }
        }
        vm.loading = false
    }

    val measured = repo.prefs.measuredMbps
    val connection = settings.connectionMbps ?: measured
    val runtime = StreamRanking.parseRuntime(runtimeText)
    val displayHdr = remember { com.parcstream.tv.player.DeviceCapabilities.hdrTypes(app.context) }
    val unsupportedCodecs = remember { com.parcstream.tv.player.DeviceCapabilities.unsupportedVideoCodecs() }
    // Series ids look like "tt0944947:1:2" (show, season, episode).
    val parts = videoId.split(':')
    val season = if (type == "series" && parts.size >= 3) parts[parts.size - 2].toIntOrNull() else null
    val episode = if (type == "series" && parts.size >= 3) parts[parts.size - 1].toIntOrNull() else null
    return remember(vm.groups, settings, connection, runtime) {
        StreamRanking.rank(
            vm.groups,
            StreamRanking.Prefs(settings.maxQuality, settings.sourceOrder, settings.cachedOnly, settings.language, settings.remux),
            StreamRanking.Context(type, runtime, connection, displayHdr, repo.prefs.lastStreamKey(showId), unsupportedCodecs, season, episode, year, title),
        )
    }
}

@Composable
fun StreamsScreen(screen: Screen.Streams) {
    val app = app()
    val repo = app.repository
    val addons by repo.addons.collectAsState()
    val settings by repo.prefs.settings.collectAsState()
    val library by repo.library.collectAsState()

    val videoId = screen.video?.id ?: screen.meta.id
    val type = screen.meta.type
    val vm = remember(videoId) { StreamsState() }

    val meta by androidx.compose.runtime.produceState<Meta?>(repo.catalogs.cachedMeta(type, screen.meta.id), screen.meta.id) {
        value = repo.catalogs.meta(addons, type, screen.meta.id) ?: value
    }

    val item = remember(library) { library.firstOrNull { it.id == screen.meta.id } }
    val ranked = rankedStreams(vm, videoId, type, screen.meta.id, meta?.runtime ?: screen.meta.runtime, screen.meta.year?.toIntOrNull(), screen.meta.name)
    val picks = remember(ranked) { StreamRanking.pickOptions(ranked.ranked) }
    val allChoices = remember(ranked) { StreamRanking.describeAll(ranked.ranked) }

    fun play(stream: Stream, forced: Boolean = true) {
        vm.stopped = true
        repo.prefs.setLastStreamKey(screen.meta.id, stream.behaviorHints?.bingeGroup ?: stream.url)
        val list = ranked.ranked.map { it.stream }
        val start = item?.takeIf { !screen.fromStart && it.state.videoId == videoId && it.state.timeOffset > 10_000 }?.state?.timeOffset
        app.navigator.replace(Screen.Player(screen.meta, screen.video, stream, list, start, forced))
    }

    // Countdown: starts once every add-on has answered and stops the moment anyone moves.
    val best = picks.best
    val counting = settings.autoStart && screen.autoPlay && best != null && !vm.loading && !vm.stopped
    var remaining by remember(videoId) { mutableIntStateOf(settings.countdownSeconds) }
    LaunchedEffect(counting, remaining) {
        if (!counting) return@LaunchedEffect
        if (remaining <= 0) {
            best?.let { play(it.stream, forced = false) }
            return@LaunchedEffect
        }
        delay(1000)
        remaining -= 1
    }

    val bestRequester = remember { FocusRequester() }
    LaunchedEffect(best?.stream) { if (best != null) runCatching { bestRequester.requestFocus() } }

    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && it.key in DPAD_KEYS) vm.stopped = true
            false
        },
    ) {
        AsyncImage(
            model = Art.backdrop(screen.meta.id, meta?.background ?: screen.meta.background),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xF20F0F11), Color(0xE60F0F11), Color(0x990F0F11), Color(0x330F0F11)))))

        val rise = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, androidx.compose.animation.core.tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
        Column(
            Modifier.fillMaxHeight().width(470.dp)
                .graphicsLayer { alpha = rise.value; translationY = (1f - rise.value) * 36.dp.toPx() }
                .padding(start = ScreenPadding, top = 28.dp, bottom = 20.dp),
        ) {
            Header(screen, meta)
            Spacer(Modifier.height(14.dp))
            when {
                vm.loading && best == null -> Text("Looking for streams…", style = Type.body, color = Parc.TextMuted)
                best == null -> NoStreams(vm, ranked, settings.maxQuality, settings.cachedOnly)
                vm.showAll -> AllStreams(allChoices, ::play)
                else -> {
                    BestCard(best, counting, remaining, settings.countdownSeconds, vm.optionFocused, bestRequester, onPlay = { play(best.stream) })
                    Spacer(Modifier.height(12.dp))
                    Text("Other good options", style = Type.rowTitle, color = Parc.Text, modifier = Modifier.padding(bottom = 6.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(picks.options, key = { it.stream.url ?: it.label }) { option ->
                            OptionRow(option, onFocus = { vm.optionFocused = it }, onPlay = { play(option.stream) })
                        }
                        item {
                            Spacer(Modifier.height(8.dp))
                            SeeAll(ranked.ranked.size, onClick = { vm.showAll = true; vm.stopped = true })
                            if (ranked.hiddenAboveMax > 0) {
                                Text(
                                    "${ranked.hiddenAboveMax} higher-quality streams hidden. Raise “Highest quality” in Settings to see them.",
                                    style = Type.small, color = Parc.TextDim, modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val DPAD_KEYS = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)

@androidx.compose.runtime.Stable
class StreamsState {
    var groups by mutableStateOf<List<StreamRanking.Group>>(emptyList())
    var loading by mutableStateOf(true)
    var stopped by mutableStateOf(false)
    var showAll by mutableStateOf(false)
    var optionFocused by mutableStateOf(false)
}

@Composable
private fun Header(screen: Screen.Streams, meta: Meta?) {
    val episode = screen.video?.let { v ->
        episodeLabel(v.id, screen.meta.id) ?: v.episode?.let { "S${v.season ?: 1} · E$it" }
    }
    Text(
        listOfNotNull(screen.meta.name, episode).joinToString(" · ").uppercase(),
        style = Type.tag, color = Parc.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    val title = screen.video?.label ?: meta?.name ?: screen.meta.name
    Text(title, style = Type.title, color = Parc.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun BestCard(
    best: StreamRanking.Choice,
    counting: Boolean,
    remaining: Int,
    totalSeconds: Int,
    dimmed: Boolean,
    requester: FocusRequester,
    onPlay: () -> Unit,
) {
    Surface(
        onClick = onPlay,
        modifier = Modifier.fillMaxWidth().focusRequester(requester),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (dimmed) Parc.Surface else Color.White,
            contentColor = if (dimmed) Parc.Text else Parc.OnFocus,
            focusedContainerColor = Color.White,
            focusedContentColor = Parc.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (counting) "Starting in $remaining…" else "Best match",
                    style = Type.small, color = if (dimmed) Parc.Accent else Color(0xFF6B4A00),
                )
                Text(best.quality, style = Type.hero.copy(fontSize = 30.sp, lineHeight = 34.sp), modifier = Modifier.padding(top = 2.dp))
                Text(best.detail, style = Type.bodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
                best.speed?.let { Text(it, style = Type.small, color = if (dimmed) Parc.TextMuted else Color(0xFF2E7D32)) }
            }
            Spacer(Modifier.width(12.dp))
            Row(
                Modifier.background(Parc.OnFocus, RoundedCornerShape(8.dp)).padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The ring fills over the countdown, then playback starts.
                val ring = remember { androidx.compose.animation.core.Animatable(0f) }
                LaunchedEffect(counting) {
                    if (counting) ring.animateTo(1f, androidx.compose.animation.core.tween(totalSeconds.coerceAtLeast(1) * 1000, easing = androidx.compose.animation.core.LinearEasing))
                    else ring.snapTo(0f)
                }
                Box(Modifier.size(24.dp).drawBehind {
                    val w = 2.5.dp.toPx()
                    drawArc(Color(0x55FFFFFF), 0f, 360f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                    drawArc(Parc.Accent, -90f, 360f * ring.value, false, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text("Watch now", style = Type.button, color = Color.White)
            }
        }
    }
}

@Composable
private fun OptionRow(option: StreamRanking.Choice, onFocus: (Boolean) -> Unit, onPlay: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onPlay,
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Parc.Text,
            focusedContainerColor = Color.White,
            focusedContentColor = Parc.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(option.label, style = Type.bodyStrong)
                Text(
                    "${option.quality} · ${option.detail}",
                    style = Type.small,
                    color = androidx.tv.material3.LocalContentColor.current.copy(alpha = 0.7f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(if (focused) COUNTDOWN_NOTE else option.speed.orEmpty(), style = Type.small)
        }
    }
}

@Composable
private fun SeeAll(count: Int, onClick: () -> Unit) {
    ParcButton(text = "See all $count streams", onClick = onClick)
}

@Composable
private fun AllStreams(choices: List<StreamRanking.Choice>, onPlay: (Stream) -> Unit) {
    Text("All streams", style = Type.rowTitle, color = Parc.Text, modifier = Modifier.padding(bottom = 6.dp))
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(choices, key = { (it.stream.url ?: "") + it.entry.position }) { choice ->
            OptionRow(StreamRanking.Choice(choice.entry, choice.label, choice.quality, choice.detail, choice.speed, choice.ready), onFocus = {}, onPlay = { onPlay(choice.stream) })
        }
    }
}

@Composable
private fun NoStreams(vm: StreamsState, ranked: StreamRanking.Ranked, maxQuality: Int, cachedOnly: Boolean) {
    val why = when {
        vm.groups.isEmpty() -> "None of your add-ons offered a stream for this. Check that Comet or Torrentio is installed on your Stremio account."
        ranked.total == 0 -> "Your add-ons didn't find anything to play. Try another episode, or check your debrid add-on."
        ranked.hiddenAboveMax > 0 && ranked.hiddenUncached == 0 -> "Only streams above ${if (maxQuality >= 2160) "4K" else "${maxQuality}p"} were found. Raise “Highest quality” in Settings."
        cachedOnly && ranked.hiddenUncached > 0 -> "The streams found aren't cached on your debrid yet. Turn off “Only show ready-to-play streams” in Settings to see them."
        else -> "Nothing playable was found."
    }
    Text("No streams", style = Type.title, color = Parc.Text)
    Text(why, style = Type.body, color = Parc.TextMuted, modifier = Modifier.padding(top = 6.dp))
}
