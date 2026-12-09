package com.parcstream.tv.ui.player

import android.app.Activity
import android.view.SurfaceView
import android.view.ViewGroup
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
import com.parcstream.tv.player.PlayerController
import com.parcstream.tv.player.TrackOption
import com.parcstream.tv.player.iso3
import com.parcstream.tv.ui.Screen
import com.parcstream.tv.ui.app
import com.parcstream.tv.ui.components.Badge
import com.parcstream.tv.ui.components.CenterMessage
import com.parcstream.tv.ui.components.LoadingDots
import com.parcstream.tv.ui.components.ParcButton
import com.parcstream.tv.ui.components.ProgressStrip
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type
import kotlinx.coroutines.delay

private enum class MenuKind { None, Audio, Subtitles, Speed, Sleep }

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

    fun goNext(auto: Boolean) {
        finishing = true
        repo.markFinished(screen.meta, videoId, nextVideo?.id)
        if (nextVideo != null) {
            if (auto) unattendedEpisodes++
            app.navigator.replace(Screen.Streams(screen.meta, nextVideo))
        } else {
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
            onEnded = {
                if (settings.bingeWatching && nextVideo != null) {
                    if (settings.stillWatching && unattendedEpisodes >= 3) {
                        askStill = true
                    } else goNext(true)
                } else {
                    finishing = true
                    repo.markFinished(screen.meta, videoId, null)
                    app.navigator.back()
                }
            },
        )
    }
    holder[0] = controller

    // Remembered audio/subtitle language for this show, then the global subtitle default.
    DisposableEffect(controller) {
        var applied = false
        controller.trackListener = {
            if (!applied && controller.audioTracks.isNotEmpty()) {
                applied = true
                val remembered = if (settings.rememberTracks) repo.prefs.showTracks(screen.meta.id) else null
                remembered?.audio?.let { lang -> controller.audioTracks.firstOrNull { it.language == lang && !it.selected }?.let { controller.selectAudio(it.id) } }
                val subLang = remembered?.subtitles ?: settings.subtitleLanguage.takeIf { remembered?.subtitlesOff != true }
                if (subLang != null) controller.textTracks.firstOrNull { it.language == subLang }?.let { controller.selectText(it.id) }
            }
        }
        onDispose { controller.trackListener = null }
    }

    // Add-on subtitles (e.g. OpenSubtitles) next to the ones inside the file.
    LaunchedEffect(videoId, addons) {
        val found = addons.filter { it.manifest.provides("subtitles", type, videoId) }.flatMap { addon ->
            runCatching {
                val hash = screen.stream.behaviorHints?.filename?.let { mapOf("filename" to it) }.orEmpty()
                repo.addonClient.subtitles(addon, type, videoId, hash)
            }.getOrDefault(emptyList())
        }
        controller.setExternalSubtitles(found)
    }

    // Progress every 10 s, position for the seek bar, overlay auto-hide, sleep timer, up-next.
    LaunchedEffect(controller) {
        var ticks = 0
        while (true) {
            delay(500)
            position = controller.position
            ticks++
            if (ticks % 20 == 0 && controller.playing) save(false)
            if (overlay && menu == MenuKind.None && controller.playing && System.currentTimeMillis() - lastKey > 5000) overlay = false
            if (sleepAt != 0L && System.currentTimeMillis() >= sleepAt) {
                sleepAt = 0
                save(true)
                finishing = true
                app.navigator.back()
            }
            val dur = controller.durationMs
            upNextSeconds = if (settings.bingeWatching && nextVideo != null && dur > 120_000 && dur - position in 1..45_000) ((dur - position) / 1000).toInt() else -1
        }
    }

    DisposableEffect(controller) {
        onDispose {
            save(true)
            controller.release()
        }
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(menu, askStill, message) { if (menu == MenuKind.None && !askStill && message == null) focus.requestFocus() }

    fun poke() {
        lastKey = System.currentTimeMillis()
        unattendedEpisodes = 0
    }

    fun exit() {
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
                when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.MediaPlayPause, Key.Spacebar -> { controller.togglePlay(); overlay = true; true }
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
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    controller.exo.setVideoSurfaceView(this)
                }
            },
        )
        // Subtitles are drawn by ExoPlayer's own view so they stay sharp.
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                androidx.media3.ui.SubtitleView(ctx).apply {
                    setUserDefaultStyle()
                    setUserDefaultTextSize()
                    controller.exo.addListener(object : androidx.media3.common.Player.Listener {
                        override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) { setCues(cueGroup.cues) }
                    })
                }
            },
        )

        if (controller.buffering && message == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingDots() }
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
                    Text("◀ 10 s   ▶ 30 s   OK play/pause   ▼ audio, subtitles & more", style = Type.small, color = Parc.TextDim)
                }
            }
        }

        toast?.let {
            Box(Modifier.align(Alignment.TopEnd).padding(32.dp).background(Parc.Surface, RoundedCornerShape(10.dp)).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(it, style = Type.bodyStrong, color = Parc.Text)
            }
        }

        if (upNextSeconds >= 0 && !askStill && menu == MenuKind.None && message == null) {
            Column(
                Modifier.align(Alignment.BottomEnd).padding(48.dp).background(Parc.Surface, RoundedCornerShape(12.dp)).padding(20.dp),
            ) {
                Text("Up next in $upNextSeconds s", style = Type.tag, color = Parc.Accent)
                Text(nextVideo?.label.orEmpty(), style = Type.rowTitle, color = Parc.Text)
                Spacer(Modifier.height(10.dp))
                ParcButton("Play now", { goNext(false) }, primary = true)
            }
        }

        if (menu != MenuKind.None) {
            TrackMenu(
                kind = menu,
                onKind = { menu = it },
                audio = controller.audioTracks,
                text = controller.textTracks,
                externalLabels = controller.externalOptions.map { it.lang to it },
                speed = controller.speed,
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
                        option.language?.let { lang -> repo.prefs.rememberShowTracks(screen.meta.id) { s -> s.copy(subtitles = lang, subtitlesOff = false) } }
                    }
                    menu = MenuKind.None
                },
                onExternal = { controller.useExternalSubtitle(it); menu = MenuKind.None },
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
    onAudio: (TrackOption) -> Unit,
    onText: (TrackOption?) -> Unit,
    onExternal: (com.parcstream.tv.data.Subtitle) -> Unit,
    onSpeed: (Float) -> Unit,
    onSleep: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val firstFocus = remember(kind) { FocusRequester() }
    LaunchedEffect(kind) { delay(60); runCatching { firstFocus.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.CenterEnd) {
        Column(Modifier.width(380.dp).fillMaxSize().background(Parc.Background).padding(24.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((k, label) in listOf(MenuKind.Audio to "Audio", MenuKind.Subtitles to "Subtitles", MenuKind.Speed to "Speed", MenuKind.Sleep to "Sleep")) {
                    ParcButton(label, { onKind(k) }, primary = k == kind)
                }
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
                    MenuKind.Speed -> items(listOf(0.75f, 1f, 1.25f, 1.5f, 2f)) { v ->
                        ParcButton((if (v == speed) "✓ " else "") + "${v}x", { onSpeed(v) }, Modifier.fillMaxWidth().then(if (v == speed) Modifier.focusRequester(firstFocus) else Modifier))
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
