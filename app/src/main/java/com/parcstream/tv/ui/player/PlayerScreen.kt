package com.parcstream.tv.ui.player

import android.app.Activity
import android.view.SurfaceView
import android.view.View.MeasureSpec
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.Text
import com.parcstream.tv.data.Meta
import androidx.compose.runtime.produceState
import com.parcstream.tv.domain.IntroOutro
import com.parcstream.tv.domain.SkipSegments
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.parcstream.tv.ui.streams.StreamsState
import com.parcstream.tv.ui.streams.rankedStreams
import com.parcstream.tv.player.NextEpisode
import com.parcstream.tv.player.StreamTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.parcstream.tv.player.PlayerController
import com.parcstream.tv.player.TrackOption
import com.parcstream.tv.player.iso3
import com.parcstream.tv.ui.Screen
import com.parcstream.tv.ui.app
import com.parcstream.tv.ui.components.Badge
import com.parcstream.tv.ui.components.CenterMessage
import com.parcstream.tv.ui.components.LoadingDots
import com.parcstream.tv.ui.components.LogoLoader
import com.parcstream.tv.ui.components.ParcButton
import com.parcstream.tv.ui.components.ProgressStrip
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type
import kotlinx.coroutines.delay

private enum class MenuKind { None, Audio, Subtitles, Sync, Speed, Picture, Sleep }

/**
 * Holds the video surface and gives it the film's own shape: fit keeps it undistorted with black
 * bars, zoom fills the screen and crops the edges, stretch fills the screen and distorts.
 */
private class VideoFrame(context: android.content.Context) : android.widget.FrameLayout(context) {
    var aspect = 0f
        set(value) { if (field != value) { field = value; requestLayout() } }
    var mode = 0
        set(value) { if (field != value) { field = value; requestLayout() } }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        setMeasuredDimension(w, h)
        var cw = w
        var ch = h
        if (aspect > 0f && mode != 2 && w > 0 && h > 0) {
            val wider = aspect > w.toFloat() / h
            if (wider == (mode == 0)) { cw = w; ch = (w / aspect).toInt() } else { ch = h; cw = (h * aspect).toInt() }
        }
        for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            val left = (r - l - c.measuredWidth) / 2
            val top = (b - t - c.measuredHeight) / 2
            c.layout(left, top, left + c.measuredWidth, top + c.measuredHeight)
        }
    }
}

private fun clock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Episodes played back-to-back without anyone touching the remote; resets on any key press. */
private var unattendedEpisodes = 0

@Composable
fun PlayerScreen(screen: Screen.Player) {
    val app = app()
    val repo = app.repository
    val activity = LocalContext.current as Activity
    val settings by repo.prefs.settings.collectAsState()
    val addons by repo.addons.collectAsState()
    val type = screen.meta.type
    val videoId = screen.video?.id ?: screen.meta.id

    var message by remember { mutableStateOf<String?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    var overlay by remember { mutableStateOf(true) }
    var lastKey by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var menu by remember { mutableStateOf(MenuKind.None) }
    var position by remember { mutableLongStateOf(screen.startMs ?: 0L) }
    var sleepAt by remember { mutableLongStateOf(0L) }
    var finishing by remember { mutableStateOf(false) }
    var askStill by remember { mutableStateOf(false) }
    var upNextSeconds by remember { mutableIntStateOf(-1) }
    var meta by remember { mutableStateOf<Meta?>(app.repository.catalogs.cachedMeta(type, screen.meta.id)) }

    LaunchedEffect(screen.meta.id) {
        meta = repo.catalogs.meta(addons, type, screen.meta.id) ?: meta
    }

    val nextVideo = remember(meta, videoId) {
        val videos = meta?.videos.orEmpty().filter { (it.season ?: 0) > 0 || it.season == null }
            .sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }))
        val i = videos.indexOfFirst { it.id == videoId }
        if (i >= 0) videos.getOrNull(i + 1) else null
    }

    // Saves where playback is. The last call (on exit) is the one that syncs to the account.
    var lastSavedAt = remember { 0L }
    var watchedSince = remember { 0L }
    val holder = remember { arrayOfNulls<PlayerController>(1) }
    fun save(sync: Boolean) {
        val c = holder[0]
        if (c == null || finishing) return
        val dur = c.durationMs
        val pos = c.position
        if (dur <= 0 || pos <= 0) return
        val delta = (pos - watchedSince).coerceIn(0, 60_000)
        watchedSince = pos
        repo.saveProgress(screen.meta, videoId, pos, dur, delta, sync)
    }

    var advancing by remember { mutableStateOf(false) }
    fun goNext(auto: Boolean) {
        if (finishing || app.navigator.current != screen) return
        if (!auto && type == "series") holder[0]?.let { SkipSegments.learnCreditsExit(repo.prefs, screen.meta.id, it.position, it.durationMs) }
        finishing = true
        repo.markFinished(screen.meta, videoId, nextVideo?.id)
        if (nextVideo != null) {
            if (auto) unattendedEpisodes++
            holder[0]?.pause()
            advancing = true
        } else {
            app.navigator.back()
        }
    }

    val handleEnd by rememberUpdatedState<() -> Unit> end@{
        if (finishing || app.navigator.current != screen) return@end
        if (settings.bingeWatching && nextVideo != null) {
            if (settings.stillWatching && unattendedEpisodes >= 3) {
                askStill = true
            } else goNext(true)
        } else {
            finishing = true
            repo.markFinished(screen.meta, videoId, null)
            app.navigator.back()
        }
    }

    val controller = remember(screen) {
        PlayerController(
            activity = activity,
            settings = settings,
            streams = screen.streams,
            initial = screen.stream,
            startMs = screen.startMs,
            onBackup = { toast = "That stream was struggling, so we switched to a backup." },
            onFatal = { message = it },
            onThroughput = { mbps -> repo.prefs.measuredMbps = mbps },
            initialAudioDelayMs = repo.prefs.showTracks(screen.meta.id)?.audioDelayMs ?: 0,
            initialSubtitleDelayMs = repo.prefs.showTracks(screen.meta.id)?.subtitleDelayMs ?: 0,
            onUserSeek = { from, to ->
                if (type == "series" && screen.meta.id.startsWith("tt")) SkipSegments.learnSeek(repo.prefs, screen.meta.id, from, to)
            },
            onEnded = { handleEnd() },
            forced = screen.forced,
        )
    }
    holder[0] = controller

    // Audio and subtitles: what this show remembers, else your language (Settings).
    var wantExternal by remember(controller) { mutableStateOf<String?>(null) }
    var externalsVersion by remember(controller) { mutableIntStateOf(0) }
    DisposableEffect(controller) {
        var applied = false
        controller.trackListener = {
            if (!applied && controller.audioTracks.isNotEmpty()) {
                applied = true
                val lang = settings.language
                val remembered = if (settings.rememberTracks) repo.prefs.showTracks(screen.meta.id) else null
                val audioLang = remembered?.audio ?: lang
                val audioPick = controller.audioTracks.firstOrNull { com.parcstream.tv.domain.Languages.trackIs(it.language, it.label, audioLang) }
                if (audioPick != null && !audioPick.selected) controller.selectAudio(audioPick.id)
                // Is the sound in a language we know and isn't yours? Then subtitles are needed.
                val audioKnown = controller.audioTracks.any { it.language != null }
                val wantSubs = remembered?.subtitlesOff != true && when {
                    remembered?.subtitles != null -> true
                    settings.subtitleMode == 2 -> false
                    settings.subtitleMode == 1 -> true
                    else -> audioPick == null && audioKnown
                }
                if (wantSubs) {
                    val subLang = remembered?.subtitles ?: lang
                    val embedded = controller.textTracks.firstOrNull { com.parcstream.tv.domain.Languages.trackIs(it.language, it.label, subLang) }
                    if (embedded != null) controller.selectText(embedded.id) else wantExternal = subLang
                }
            }
        }
        onDispose { controller.trackListener = null }
    }

    // The file's OpenSubtitles hash, so add-ons return subtitles timed for this exact release.
    val fileParams by produceState(screen.stream.behaviorHints?.filename?.let { mapOf("filename" to it) }.orEmpty(), screen.stream.url) {
        val url = screen.stream.url ?: return@produceState
        val info = withContext(Dispatchers.IO) { StreamTools.fileInfo(url, screen.stream.behaviorHints?.proxyHeaders?.request.orEmpty()) } ?: return@produceState
        value = buildMap {
            put("videoHash", info.hash)
            put("videoSize", info.size.toString())
            (info.filename ?: screen.stream.behaviorHints?.filename)?.let { put("filename", it) }
        }
    }

    // Add-on subtitles (e.g. OpenSubtitles) next to the ones inside the file.
    LaunchedEffect(videoId, addons, fileParams) {
        val found = addons.filter { it.manifest.provides("subtitles", type, videoId) }.flatMap { addon ->
            runCatching { repo.addonClient.subtitles(addon, type, videoId, fileParams) }.getOrDefault(emptyList())
        }
        controller.setExternalSubtitles(found)
        externalsVersion++
    }

    // No subtitle of the wanted language inside the file: take one from the add-ons once they have answered.
    LaunchedEffect(wantExternal, externalsVersion) {
        val lang = wantExternal ?: return@LaunchedEffect
        if (controller.externalOptions.isEmpty()) return@LaunchedEffect
        wantExternal = null
        controller.externalOptions.firstOrNull { iso3(it.lang) == lang }?.let { controller.useExternalSubtitle(it) }
    }

    // Where the intro and the credits are: SkipDB, then what this TV has learned about the show.
    var segments by remember { mutableStateOf<IntroOutro?>(null) }
    val season = screen.video?.season
    val episode = screen.video?.episode
    LaunchedEffect(videoId, controller.durationMs > 0) {
        if (type != "series" || season == null || episode == null || !screen.meta.id.startsWith("tt")) return@LaunchedEffect
        val dur = controller.durationMs.takeIf { it > 0 }
        val db = SkipSegments.fetchSkipDb(screen.meta.id, season, episode, dur)
        segments = SkipSegments.merge(db, SkipSegments.fromLearned(repo.prefs.learned(screen.meta.id), dur))
    }
    val intro = segments?.intro
    val skipIntroVisible = settings.skipPrompts && intro != null && menu == MenuKind.None && message == null && !askStill &&
        position >= intro.from - 1000 && position < intro.to - 1500
    var autoSkipped by remember(videoId) { mutableStateOf(false) }
    LaunchedEffect(skipIntroVisible) {
        if (skipIntroVisible && settings.autoSkipIntro && !autoSkipped && intro != null) {
            autoSkipped = true
            controller.seekTo(intro.to)
        }
    }

    // Keep the same lookup alive from preload through Play next, even while add-ons are answering.
    var preload by remember(videoId) { mutableStateOf(false) }
    val readyToPreload = settings.preloadNext && settings.bingeWatching && nextVideo != null &&
        NextEpisode.shouldPreload(position, controller.durationMs)
    LaunchedEffect(readyToPreload) { if (readyToPreload) preload = true }
    if (nextVideo != null && (preload || advancing)) {
        val lookup = remember(nextVideo.id) { StreamsState() }
        val ranked = rankedStreams(lookup, nextVideo.id, type, screen.meta.id, meta?.runtime ?: screen.meta.runtime, screen.meta.year?.toIntOrNull(), screen.meta.name)
        var impatient by remember(nextVideo.id) { mutableStateOf(false) }
        LaunchedEffect(advancing) {
            if (advancing) {
                delay(4000)
                impatient = true
            }
        }
        // Use the loading flag from the same composition as the ranked results.
        val loading = lookup.loading
        LaunchedEffect(advancing, loading, impatient, ranked) {
            val best = ranked.ranked.firstOrNull()?.stream
            if (!NextEpisode.ready(loading, advancing && impatient, best != null)) return@LaunchedEffect
            if (!advancing) {
                best?.let { controller.preload(it) }
            } else if (app.navigator.current == screen) {
                if (best == null) {
                    app.navigator.replace(Screen.Streams(screen.meta, nextVideo))
                } else {
                    repo.prefs.setLastStreamKey(screen.meta.id, best.behaviorHints?.bingeGroup ?: best.url)
                    app.navigator.replace(Screen.Player(screen.meta, nextVideo, best, ranked.ranked.map { it.stream }, null))
                }
            }
        }
    }

    // Progress every 10 s, position for the seek bar, overlay auto-hide, sleep timer, up-next.
    LaunchedEffect(controller) {
        var ticks = 0
        while (true) {
            delay(500)
            ticks++
            // Moving the seek bar recomposes the whole screen, so while it is hidden update once a second.
            if (overlay || menu != MenuKind.None || !controller.playing || ticks % 2 == 0) position = controller.position
            if (ticks % 20 == 0 && controller.playing) save(false)
            if (overlay && menu == MenuKind.None && controller.playing && System.currentTimeMillis() - lastKey > 5000) overlay = false
            if (!finishing && sleepAt != 0L && System.currentTimeMillis() >= sleepAt) {
                sleepAt = 0
                save(true)
                finishing = true
                app.navigator.back()
            }
            val dur = controller.durationMs
            val outro = segments?.outro
            val inCredits = if (outro != null && settings.skipPrompts) position >= outro && dur - position > 0 else dur - position in 1..45_000
            upNextSeconds = if (settings.bingeWatching && nextVideo != null && dur > 120_000 && inCredits) ((dur - position) / 1000).toInt() else -1
        }
    }

    DisposableEffect(controller) {
        onDispose {
            controller.release()
        }
    }

    LifecycleResumeEffect(controller) {
        controller.setForeground(true)
        onPauseOrDispose {
            controller.setForeground(false)
            save(true)
        }
    }

    val focus = remember { FocusRequester() }

    fun poke() {
        lastKey = System.currentTimeMillis()
        unattendedEpisodes = 0
    }

    fun exit() {
        if (type == "series") SkipSegments.learnCreditsExit(repo.prefs, screen.meta.id, controller.position, controller.durationMs)
        save(true)
        finishing = true
        app.navigator.back()
    }

    BackHandler {
        when {
            menu != MenuKind.None -> menu = MenuKind.None
            askStill -> exit()
            else -> exit()
        }
    }

    if (advancing) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) { LoadingDots() }
        return
    }

    LaunchedEffect(menu, askStill, message) { if (menu == MenuKind.None && !askStill && message == null) focus.requestFocus() }
    LaunchedEffect(toast) { if (toast != null) { delay(4000); toast = null } }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || menu != MenuKind.None || askStill || message != null) return@onPreviewKeyEvent false
                poke()
                if (skipIntroVisible && intro != null && (e.key == Key.DirectionCenter || e.key == Key.Enter)) {
                    controller.seekTo(intro.to)
                    return@onPreviewKeyEvent true
                }
                // While "Up next" is on screen, OK means "play it now", never pause.
                if (upNextSeconds >= 0 && nextVideo != null && (e.key == Key.DirectionCenter || e.key == Key.Enter)) {
                    goNext(false)
                    return@onPreviewKeyEvent true
                }
                when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.MediaPlayPause, Key.Spacebar -> { controller.togglePlay(); overlay = true; true }
                    Key.MediaNext, Key.MediaSkipForward -> { if (nextVideo != null) goNext(false); nextVideo != null }
                    Key.MediaPlay -> { controller.resume(); true }
                    Key.MediaPause -> { controller.pause(); overlay = true; true }
                    Key.DirectionLeft, Key.MediaRewind -> { controller.seekBy(-10_000); position = controller.position; overlay = true; true }
                    Key.DirectionRight, Key.MediaFastForward -> { controller.seekBy(30_000); position = controller.position; overlay = true; true }
                    Key.DirectionUp -> { overlay = true; true }
                    Key.DirectionDown, Key.Menu -> { overlay = true; menu = MenuKind.Audio; true }
                    else -> false
                }
            },
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            update = { frame ->
                frame.aspect = controller.videoAspect
                frame.mode = settings.pictureMode
            },
            factory = { ctx ->
                VideoFrame(ctx).apply {
                    keepScreenOn = true
                    addView(SurfaceView(ctx).apply { controller.exo.setVideoSurfaceView(this) })
                }
            },
        )
        // Subtitles are drawn by ExoPlayer's own view so they stay sharp.
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            update = { view ->
                // Only when a setting changed: re-styling every recomposition makes the picture hitch.
                val key = listOf(settings.subtitleSize, settings.subtitleColor, settings.subtitleLook, settings.subtitlePosition)
                if (view.tag != key) { view.tag = key; com.parcstream.tv.player.SubtitleStyle.apply(view, settings) }
            },
            factory = { ctx ->
                androidx.media3.ui.SubtitleView(ctx).apply {
                    com.parcstream.tv.player.SubtitleStyle.apply(this, settings)
                    controller.exo.addListener(object : androidx.media3.common.Player.Listener {
                        override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                            // A "later" delay for subtitles inside the file holds each change back.
                            val wait = controller.embeddedCueDelayMs
                            if (wait <= 0) setCues(cueGroup.cues) else postDelayed({ setCues(cueGroup.cues) }, wait)
                        }
                    })
                }
            },
        )

        // The logo fills up while the stream loads. At 100% the picture starts.
        val fill = remember(controller) { androidx.compose.animation.core.Animatable(0f) }
        var loaderDone by remember(controller) { mutableStateOf(false) }
        LaunchedEffect(controller) {
            while (!controller.started) {
                // Creeps towards 90%, slowing down, so it always looks like it's getting somewhere.
                fill.animateTo(fill.value + (0.9f - fill.value) * 0.12f, androidx.compose.animation.core.tween(300, easing = androidx.compose.animation.core.LinearEasing))
            }
            fill.animateTo(1f, androidx.compose.animation.core.tween(500, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            loaderDone = true
            if (message == null) controller.finishLoading()
        }
        if (!loaderDone && message == null) {
            // Before the first picture: the show's logo filling up with colour, as in Stremio.
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                LogoLoader(
                    logoUrl = com.parcstream.tv.ui.components.Art.logo(screen.meta.id, meta?.logo ?: screen.meta.logo),
                    title = screen.meta.name,
                    progress = { fill.value },
                )
            }
        } else if (controller.buffering && message == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingDots() }
        } else if (!controller.playing && message == null && menu == MenuKind.None && !askStill) {
            // Paused: a clear pause symbol in the middle.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(Modifier.size(96.dp).background(Color(0x99000000), androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(2) { Box(Modifier.size(width = 12.dp, height = 38.dp).background(Color.White, RoundedCornerShape(3.dp))) }
                    }
                }
            }
        }

        if (!controller.playing && !controller.buffering && controller.started && nextVideo != null && menu == MenuKind.None && message == null && !askStill) {
            Row(
                Modifier.align(Alignment.CenterEnd).padding(end = 48.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(10.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("▼", style = Type.button, color = Parc.Accent)
                Spacer(Modifier.width(10.dp))
                Text("Next episode", style = Type.button, color = Parc.Text)
            }
        }

        AnimatedVisibility(overlay || !controller.playing, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(140.dp).background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent))))
                Box(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().height(200.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))),
                )
                Column(Modifier.padding(start = 48.dp, top = 28.dp)) {
                    Text(screen.meta.name, style = Type.title, color = Parc.Text)
                    screen.video?.let {
                        val tag = if (it.season != null && it.episode != null) "S${it.season} · E${it.episode} · " else ""
                        Text(tag + it.label, style = Type.body, color = Parc.TextMuted)
                    }
                }
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 48.dp, vertical = 32.dp)) {
                    val info = controller.mediaInfo
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        info?.height?.let { Badge(if (it >= 2000) "4K" else "${it}p") }
                        info?.hdr?.let { Badge(if (info.hdrSupported) it else "$it · not shown on this TV", accent = info.hdrSupported) }
                        info?.audio?.let { Badge(it + (info.channels?.let { c -> if (c == 6) " 5.1" else if (c == 8) " 7.1" else "" } ?: "") + if (info.passthrough) " · passthrough" else "") }
                        info?.frameRate?.let { Badge("%.3g fps".format(it)) }
                        if (sleepAt != 0L) Badge("Sleep in ${((sleepAt - System.currentTimeMillis()) / 60000 + 1)} min")
                    }
                    Spacer(Modifier.height(12.dp))
                    val dur = controller.durationMs
                    ProgressStrip(if (dur > 0) position.toFloat() / dur else 0f, Modifier.fillMaxWidth(), height = 5.dp)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(clock(position), style = Type.small, color = Parc.TextMuted)
                        Text(if (dur > 0) "-" + clock(dur - position) else "", style = Type.small, color = Parc.TextMuted)
                    }
                    Text("◀ 10 s   ▶ 30 s   OK play/pause   ▼ next episode, audio, subtitles & more", style = Type.small, color = Parc.TextDim)
                }
            }
        }

        toast?.let {
            Box(Modifier.align(Alignment.TopEnd).padding(32.dp).background(Parc.Surface, RoundedCornerShape(10.dp)).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(it, style = Type.bodyStrong, color = Parc.Text)
            }
        }

        if (skipIntroVisible) {
            Row(
                Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = if (overlay) 150.dp else 56.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(10.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Skip intro", style = Type.button, color = Parc.Text)
                Spacer(Modifier.width(10.dp))
                Text("press OK", style = Type.small, color = Parc.TextMuted)
            }
        }

        if (upNextSeconds >= 0 && !askStill && menu == MenuKind.None && message == null) {
            Column(
                Modifier.align(Alignment.BottomEnd).padding(48.dp).background(Parc.Surface, RoundedCornerShape(12.dp)).padding(20.dp),
            ) {
                Text("Up next in $upNextSeconds s", style = Type.tag, color = Parc.Accent)
                Text(nextVideo?.label.orEmpty(), style = Type.rowTitle, color = Parc.Text)
                Spacer(Modifier.height(10.dp))
                ParcButton("Play now  (press OK)", { goNext(false) }, primary = true)
            }
        }

        if (menu != MenuKind.None) {
            TrackMenu(
                kind = menu,
                onKind = { menu = it },
                audio = controller.audioTracks.sortedBy { if (com.parcstream.tv.domain.Languages.trackIs(it.language, it.label, settings.language)) 0 else 1 },
                text = controller.textTracks.sortedBy { if (com.parcstream.tv.domain.Languages.trackIs(it.language, it.label, settings.language)) 0 else 1 },
                externalLabels = controller.externalOptions.sortedBy { if (iso3(it.lang) == settings.language) 0 else 1 }.map { it.lang to it },
                speed = controller.speed,
                picture = settings.pictureMode,
                onPicture = { m -> repo.prefs.update { it.copy(pictureMode = m) } },
                nextLabel = nextVideo?.let { v -> listOfNotNull(v.season?.let { "S$it" }, v.episode?.let { "E$it" }).joinToString(" · ") + " " + v.label },
                onNext = { menu = MenuKind.None; goNext(false) },
                onEpisodes = if (type == "series") ({
                    controller.pause()
                    save(true)
                    finishing = true
                    val episodes = Screen.Details(screen.meta, episodesOnly = true)
                    if (app.navigator.stack.getOrNull(app.navigator.stack.lastIndex - 1) == episodes) {
                        app.navigator.back()
                    } else {
                        app.navigator.replace(episodes)
                    }
                    Unit
                }) else null,
                audioDelayMs = controller.audioDelayMs,
                subtitleDelayMs = controller.subtitleDelayMs,
                audioDelayLive = controller.audioDelayLive,
                subtitleDelayWorks = controller.subtitleDelayWorks,
                onAudioDelay = { ms ->
                    controller.changeAudioDelay(ms)
                    repo.prefs.rememberShowTracks(screen.meta.id) { s -> s.copy(audioDelayMs = controller.audioDelayMs) }
                },
                onSubtitleDelay = { ms ->
                    controller.changeSubtitleDelay(ms)
                    repo.prefs.rememberShowTracks(screen.meta.id) { s -> s.copy(subtitleDelayMs = controller.subtitleDelayMs) }
                },
                onAudio = {
                    controller.selectAudio(it.id)
                    it.language?.let { lang -> repo.prefs.rememberShowTracks(screen.meta.id) { s -> s.copy(audio = lang) } }
                    menu = MenuKind.None
                },
                onText = { option ->
                    if (option == null) {
                        controller.selectText(null)
                        repo.prefs.rememberShowTracks(screen.meta.id) { s -> s.copy(subtitles = null, subtitlesOff = true) }
                    } else {
                        controller.selectText(option.id)
                        val lang = option.language ?: settings.language
                        repo.prefs.rememberShowTracks(screen.meta.id) { s -> s.copy(subtitles = lang, subtitlesOff = false) }
                    }
                    menu = MenuKind.None
                },
                onExternal = { sub ->
                    controller.useExternalSubtitle(sub)
                    val lang = iso3(sub.lang) ?: settings.language
                    repo.prefs.rememberShowTracks(screen.meta.id) { s -> s.copy(subtitles = lang, subtitlesOff = false) }
                    menu = MenuKind.None
                },
                onSpeed = { controller.changeSpeed(it); menu = MenuKind.None },
                onSleep = { minutes -> sleepAt = if (minutes == 0) 0 else System.currentTimeMillis() + minutes * 60_000L; menu = MenuKind.None },
                onClose = { menu = MenuKind.None },
            )
        }

        if (askStill) {
            Dialog("Are you still watching?", "Playback paused after a few episodes in a row.") {
                ParcButton("Keep watching", { askStill = false; unattendedEpisodes = 0; goNext(false) }, primary = true)
                ParcButton("Stop", { exit() })
            }
        }

        message?.let {
            Dialog("Can't play this", it) {
                ParcButton("Back to streams", { finishing = true; app.navigator.back() }, primary = true)
            }
        }
    }
}

@Composable
private fun Dialog(title: String, body: String, buttons: @Composable () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.background(Parc.Surface, RoundedCornerShape(14.dp)).padding(32.dp).focusRequester(focus).focusable(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = Type.title, color = Parc.Text)
            Spacer(Modifier.height(8.dp))
            Text(body, style = Type.body, color = Parc.TextMuted)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { buttons() }
        }
    }
}

@Composable
private fun TrackMenu(
    kind: MenuKind,
    onKind: (MenuKind) -> Unit,
    audio: List<TrackOption>,
    text: List<TrackOption>,
    externalLabels: List<Pair<String, com.parcstream.tv.data.Subtitle>>,
    speed: Float,
    picture: Int,
    onPicture: (Int) -> Unit,
    nextLabel: String?,
    onNext: () -> Unit,
    onEpisodes: (() -> Unit)?,
    audioDelayMs: Int,
    subtitleDelayMs: Int,
    audioDelayLive: Boolean,
    subtitleDelayWorks: Boolean,
    onAudioDelay: (Int) -> Unit,
    onSubtitleDelay: (Int) -> Unit,
    onAudio: (TrackOption) -> Unit,
    onText: (TrackOption?) -> Unit,
    onExternal: (com.parcstream.tv.data.Subtitle) -> Unit,
    onSpeed: (Float) -> Unit,
    onSleep: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val firstFocus = remember(kind) { FocusRequester() }
    val nextFocus = remember { FocusRequester() }
    // Opening the menu with ▼ lands on "Next episode" when there is one; switching tabs keeps the tab's own list.
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(kind) {
        delay(60)
        if (!opened && (nextLabel != null || onEpisodes != null)) runCatching { nextFocus.requestFocus() } else runCatching { firstFocus.requestFocus() }
        opened = true
    }
    Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.CenterEnd) {
        Column(Modifier.width(620.dp).fillMaxSize().background(Parc.Background).padding(24.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((k, label) in listOf(MenuKind.Audio to "Audio", MenuKind.Subtitles to "Subtitles", MenuKind.Sync to "Sync", MenuKind.Speed to "Speed", MenuKind.Picture to "Picture", MenuKind.Sleep to "Sleep")) {
                    ParcButton(label, { onKind(k) }, primary = k == kind)
                }
            }
            if (nextLabel != null) {
                Spacer(Modifier.height(10.dp))
                ParcButton("Next episode  ▶  $nextLabel", onNext, Modifier.fillMaxWidth().focusRequester(nextFocus), primary = true)
            }
            if (onEpisodes != null) {
                Spacer(Modifier.height(10.dp))
                ParcButton("All episodes", onEpisodes, Modifier.fillMaxWidth().then(
                    if (nextLabel == null) Modifier.focusRequester(nextFocus) else Modifier
                ))
            }
            Spacer(Modifier.height(16.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (kind) {
                    MenuKind.Audio -> items(audio) { t ->
                        ParcButton((if (t.selected) "✓ " else "") + t.label, { onAudio(t) }, Modifier.fillMaxWidth().then(if (t == audio.firstOrNull { it.selected } ?: audio.firstOrNull()) Modifier.focusRequester(firstFocus) else Modifier))
                    }
                    MenuKind.Subtitles -> {
                        item { ParcButton((if (text.none { it.selected }) "✓ " else "") + "Off", { onText(null) }, Modifier.fillMaxWidth().focusRequester(firstFocus)) }
                        items(text) { t -> ParcButton((if (t.selected) "✓ " else "") + t.label, { onText(t) }, Modifier.fillMaxWidth()) }
                        if (externalLabels.isNotEmpty()) {
                            item { Text("From add-ons", style = Type.tag, color = Parc.TextMuted, modifier = Modifier.padding(top = 8.dp)) }
                            items(externalLabels.take(15)) { (lang, sub) ->
                                val name = iso3(lang)?.let { java.util.Locale(it).getDisplayLanguage(java.util.Locale.ENGLISH) }?.takeIf { it.isNotBlank() } ?: lang
                                ParcButton(name, { onExternal(sub) }, Modifier.fillMaxWidth())
                            }
                        }
                    }
                    MenuKind.Sync -> {
                        item { SyncRow("Audio delay", audioDelayMs, onAudioDelay, Modifier.focusRequester(firstFocus)) }
                        item {
                            if (!audioDelayLive) Text(
                                "This file's sound is sent untouched to your receiver, which can't be delayed here. Turn off surround passthrough in Settings, or restart the show after setting a delay.",
                                style = Type.small, color = Parc.TextMuted,
                            ) else Text("Positive: sound later. Negative: sound earlier.", style = Type.small, color = Parc.TextDim)
                        }
                        item { Column { Spacer(Modifier.height(10.dp)); SyncRow("Subtitle delay", subtitleDelayMs, onSubtitleDelay) } }
                        item {
                            Text(
                                if (subtitleDelayWorks) "Positive: subtitles later. Negative: earlier. Saved for this show."
                                else "Subtitles inside the file can only be shown later. Pick one from add-ons to move them earlier.",
                                style = Type.small, color = Parc.TextDim,
                            )
                        }
                    }
                    MenuKind.Speed -> items(listOf(0.75f, 1f, 1.25f, 1.5f, 2f)) { v ->
                        ParcButton((if (v == speed) "✓ " else "") + "${v}x", { onSpeed(v) }, Modifier.fillMaxWidth().then(if (v == speed) Modifier.focusRequester(firstFocus) else Modifier))
                    }
                    MenuKind.Picture -> {
                        items(listOf(0 to "Fit  ·  the film's own shape, black bars if needed", 1 to "Zoom  ·  fill the screen, crop the edges", 2 to "Stretch  ·  fill the screen, distorts the picture")) { (m, label) ->
                            ParcButton((if (m == picture) "✓ " else "") + label, { onPicture(m) }, Modifier.fillMaxWidth().then(if (m == picture) Modifier.focusRequester(firstFocus) else Modifier))
                        }
                    }
                    MenuKind.Sleep -> items(listOf(0 to "Off", 15 to "15 minutes", 30 to "30 minutes", 60 to "1 hour", 90 to "90 minutes")) { (m, label) ->
                        ParcButton(label, { onSleep(m) }, Modifier.fillMaxWidth().then(if (m == 0) Modifier.focusRequester(firstFocus) else Modifier))
                    }
                    MenuKind.None -> {}
                }
            }
        }
    }
}


/** "−0.1 s / value / +0.1 s" for one delay, with a reset. */
@Composable
private fun SyncRow(label: String, valueMs: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("$label: ${if (valueMs > 0) "+" else ""}${"%.1f".format(valueMs / 1000f)} s", style = Type.bodyStrong, color = Parc.Text)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ParcButton("−0.5", { onChange(valueMs - 500) }, modifier)
            ParcButton("−0.1", { onChange(valueMs - 100) })
            ParcButton("+0.1", { onChange(valueMs + 100) })
            ParcButton("+0.5", { onChange(valueMs + 500) })
            ParcButton("Reset", { onChange(0) })
        }
    }
}
