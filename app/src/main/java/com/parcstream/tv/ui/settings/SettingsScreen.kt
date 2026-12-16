package com.parcstream.tv.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.parcstream.tv.BuildConfig
import com.parcstream.tv.data.Settings
import com.parcstream.tv.player.DeviceCapabilities
import com.parcstream.tv.player.StreamTools
import com.parcstream.tv.ui.Screen
import com.parcstream.tv.ui.app
import com.parcstream.tv.ui.components.ParcButton
import com.parcstream.tv.ui.components.ScreenPadding
import com.parcstream.tv.ui.components.SettingRow
import com.parcstream.tv.ui.components.TopBar
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type
import com.parcstream.tv.update.UpdateState
import com.parcstream.tv.data.KeyCheck
import com.parcstream.tv.data.cleanOmdbKey
import kotlinx.coroutines.launch

private val QUALITIES = listOf(720 to "720p", 1080 to "1080p", 2160 to "4K")
private val COUNTDOWNS = listOf(3, 5, 8, 10)
private val SUB_SIZES = listOf(80, 100, 130, 160)
private val SPEEDS = listOf<Double?>(null, 5.0, 15.0, 30.0, 80.0)

private fun speedLabel(mbps: Double?, measured: Double?) = when (mbps) {
    null -> if (measured != null) "Measured: about ${measured.toInt()} Mbps" else "Measure it for me"
    5.0 -> "Slow (about 5 Mbps)"
    15.0 -> "OK (about 15 Mbps)"
    30.0 -> "Good (about 30 Mbps)"
    80.0 -> "Fast (80 Mbps or more)"
    else -> "About ${mbps.toInt()} Mbps"
}

private fun <T> List<T>.next(current: T): T = this[(indexOf(current) + 1).mod(size)]

private enum class Category(val label: String) {
    Account("Account"), Streams("Choosing a stream"), Tv("TV and sound"), Watching("Watching"), Appearance("Appearance"), Addons("Add-ons"), HomeScreen("Home screen"), Keys("API keys"), About("About and updates")
}

/** One entry in the left-hand list. Focusing it shows its settings on the right. */
@Composable
private fun RailItem(label: String, selected: Boolean, onFocus: () -> Unit, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Parc.Surface else Color.Transparent,
            contentColor = if (selected) Parc.Text else Parc.TextMuted,
            focusedContainerColor = Parc.Focus,
            focusedContentColor = Parc.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected) Box(Modifier.width(3.dp).height(16.dp).background(Parc.Accent, RoundedCornerShape(2.dp)))
            if (selected) Spacer(Modifier.width(10.dp))
            Text(label, style = Type.label)
        }
    }
}

@Composable
fun SettingsScreen() {
    val app = app()
    val repo = app.repository
    val settings by repo.prefs.settings.collectAsState()
    val session by repo.session.collectAsState()
    val addons by repo.addons.collectAsState()
    val scope = rememberCoroutineScope()
    val update by app.updater.state.collectAsState()
    fun change(block: (Settings) -> Settings) = repo.prefs.update(block)
    val passthrough = remember { DeviceCapabilities.passthroughFormats(app.context) }
    val hdr = remember { DeviceCapabilities.hdrTypes(app.context) }
    var addonMessage by remember { mutableStateOf<String?>(null) }
    var category by remember { mutableStateOf(Category.Account) }
    var testing by remember { mutableStateOf(false) }
    var activation by remember { mutableStateOf<String?>(null) }
    var measured by remember { mutableStateOf(repo.prefs.measuredMbps) }

    Column(Modifier.fillMaxSize()) {
        TopBar(Screen.Settings, onOpen = app.navigator::open)
        Row(Modifier.fillMaxSize().padding(start = ScreenPadding, top = 6.dp)) {
            val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
            Column(Modifier.width(230.dp).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Category.values().forEach { c ->
                    RailItem(c.label, selected = c == category, onFocus = { category = c }, onClick = { focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Right) })
                }
            }
            Spacer(Modifier.width(28.dp))
            androidx.compose.runtime.key(category) {
        LazyColumn(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(end = ScreenPadding, top = 8.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            if (category == Category.Account) {
            item {
                SettingRow(
                    "Profile: ${app.parc.profiles.active.name}",
                    onClick = { app.navigator.open(Screen.Profiles) },
                    description = "Switch, add or manage who's watching. Each profile has its own settings and remembered tracks.",
                    value = "Switch",
                )
            }
            item {
                if (session == null) {
                    SettingRow("Sign in", onClick = { app.navigator.open(Screen.Login) }, description = "Brings your Stremio add-ons, debrid settings and Continue watching.")
                } else {
                    SettingRow(
                        "Signed in as ${session?.email ?: "your account"}",
                        onClick = { scope.launch { repo.logout() } },
                        value = "Sign out",
                    )
                }
            }
            }
            if (category == Category.Streams) {
            item {
                SettingRow(
                    "Language",
                    onClick = { change { it.copy(language = com.parcstream.tv.domain.Languages.next(it.language)) } },
                    description = "Your language for streams, audio and subtitles. Streams in it come first, its audio track is picked when a file has several, and subtitles use it.",
                    value = com.parcstream.tv.domain.Languages.name(settings.language),
                )
            }
            item {
                SettingRow(
                    "Subtitles",
                    onClick = { change { it.copy(subtitleMode = (it.subtitleMode + 1) % 3) } },
                    description = when (settings.subtitleMode) {
                        1 -> "Always on, in your language."
                        2 -> "Off unless you turn them on in the player."
                        else -> "On only when the sound isn't in your language."
                    },
                    value = listOf("Auto", "Always", "Off")[settings.subtitleMode],
                )
            }
            item {
                SettingRow(
                    "Highest quality to use",
                    onClick = { change { it.copy(maxQuality = QUALITIES.map { q -> q.first }.next(it.maxQuality)) } },
                    description = if (settings.maxQuality == 2160) "4K streams only show up once 4K is also on in your debrid service's settings."
                    else "Streams above this are hidden, so nobody picks one that buffers.",
                    value = QUALITIES.first { it.first == settings.maxQuality }.second,
                )
            }
            item {
                SettingRow(
                    "Preferred source",
                    onClick = { change { it.copy(sourceOrder = it.sourceOrder.reversed()) } },
                    description = "Breaks ties when two streams are equally good.",
                    value = if (settings.sourceOrder.firstOrNull() == "torrentio") "Torrentio first" else "Comet first",
                )
            }
            item {
                SettingRow(
                    "Remux releases",
                    onClick = { change { it.copy(remux = (it.remux + 1) % 3) } },
                    description = "Remuxes are untouched Blu-ray copies: best quality, but very large. Only breaks ties between streams of the same quality.",
                    value = when (settings.remux) { 1 -> "Prefer"; 2 -> "Avoid"; else -> "No preference" },
                )
            }
            item {
                SettingRow(
                    "Your internet speed",
                    onClick = { change { it.copy(connectionMbps = SPEEDS.next(it.connectionMbps)) } },
                    description = "Files too big for this speed move down the list, so playback doesn't stop to buffer.",
                    value = speedLabel(settings.connectionMbps, measured),
                )
            }
            item {
                SettingRow(
                    if (testing) "Testing…" else "Test my connection now",
                    onClick = {
                        if (!testing) {
                            testing = true
                            scope.launch {
                                val mbps = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { StreamTools.speedTest() }
                                if (mbps != null) { repo.prefs.measuredMbps = mbps; measured = mbps }
                                testing = false
                            }
                        }
                    },
                    description = "Downloads for a few seconds to measure the real speed. Playback also keeps it up to date.",
                )
            }
            item {
                SettingRow(
                    "Only show ready-to-play streams",
                    onClick = { change { it.copy(cachedOnly = !it.cachedOnly) } },
                    description = "Hides streams your debrid hasn't cached yet, the ones that take minutes to start.",
                    checked = settings.cachedOnly,
                )
            }
            item {
                SettingRow(
                    "Start the best stream automatically",
                    onClick = { change { it.copy(autoStart = !it.autoStart) } },
                    description = "Plays the best match after a short countdown. Any arrow key stops it.",
                    checked = settings.autoStart,
                )
            }
            if (settings.autoStart) item {
                SettingRow("Countdown before it starts", onClick = { change { it.copy(countdownSeconds = COUNTDOWNS.next(it.countdownSeconds)) } }, value = "${settings.countdownSeconds} seconds")
            }
            }
            if (category == Category.Tv) {
            item {
                SettingRow(
                    "Match the film's frame rate",
                    onClick = { change { it.copy(matchFrameRate = !it.matchFrameRate) } },
                    description = if (DeviceCapabilities.supportsFrameRateSwitching(app.context)) "Switches the TV to 24 Hz for films, so slow pans don't judder. The screen blinks once."
                    else "This TV doesn't report switchable refresh rates, so this has no effect here.",
                    checked = settings.matchFrameRate,
                )
            }
            item {
                SettingRow(
                    "Surround sound passthrough",
                    onClick = { change { it.copy(audioPassthrough = !it.audioPassthrough) } },
                    description = if (passthrough.isNotEmpty()) "Sends ${passthrough.joinToString(", ")} straight to your soundbar. Turn off if a film plays without sound."
                    else "Sends Dolby and DTS straight to your soundbar. None was detected right now.",
                    checked = settings.audioPassthrough,
                )
            }
            item {
                SettingRow(
                    "HDR and Dolby Vision",
                    onClick = {},
                    description = if (hdr.isNotEmpty()) "This TV shows ${hdr.joinToString(", ")}. Formats it can't show move down the list."
                    else "This TV doesn't report HDR, so HDR streams move down the list.",
                )
            }
            }
            if (category == Category.Watching) {
            item {
                SettingRow(
                    "Remember audio and subtitles per show",
                    onClick = { change { it.copy(rememberTracks = !it.rememberTracks) } },
                    description = "Keeps the language and subtitles you picked for every episode after.",
                    checked = settings.rememberTracks,
                )
            }
            item {
                SettingRow(
                    "Play the next episode automatically",
                    onClick = { change { it.copy(bingeWatching = !it.bingeWatching) } },
                    checked = settings.bingeWatching,
                )
            }
            item {
                SettingRow(
                    "Skip intro and next episode prompts",
                    onClick = { change { it.copy(skipPrompts = !it.skipPrompts) } },
                    description = "Shows “Skip intro” and “Next episode” like a streaming service, from SkipDB and what you skip yourself.",
                    checked = settings.skipPrompts,
                )
            }
            if (settings.skipPrompts) item {
                SettingRow(
                    "Skip intros automatically",
                    onClick = { change { it.copy(autoSkipIntro = !it.autoSkipIntro) } },
                    checked = settings.autoSkipIntro,
                )
            }
            item {
                SettingRow(
                    "Get the next episode ready",
                    onClick = { change { it.copy(preloadNext = !it.preloadNext) } },
                    description = "Near the end, downloads the start of the next episode so it begins instantly.",
                    checked = settings.preloadNext,
                )
            }
            item {
                SettingRow(
                    "Trailer behind the hero",
                    onClick = { change { it.copy(trailerPreview = !it.trailerPreview) } },
                    description = "After a few seconds on a title at the top of Home, its trailer plays silently. Turn off for the smoothest scrolling on older sticks. Last try: ${com.parcstream.tv.ui.components.TrailerStatus.last}",
                    checked = settings.trailerPreview,
                )
            }
            item {
                SettingRow(
                    "Ask “Are you still watching?”",
                    onClick = { change { it.copy(stillWatching = !it.stillWatching) } },
                    description = "After three episodes in a row without touching the remote, pauses and asks.",
                    checked = settings.stillWatching,
                )
            }
            }
            if (category == Category.Appearance) {
            item {
                Text("Subtitles", style = Type.rowTitle, color = Parc.Text)
            }
            item { SubtitlePreview(settings) }
            item {
                SettingRow("Size", onClick = { change { it.copy(subtitleSize = SUB_SIZES.next(it.subtitleSize)) } }, value = "${settings.subtitleSize}%")
            }
            item {
                SettingRow("Colour", onClick = { change { it.copy(subtitleColor = (it.subtitleColor + 1) % com.parcstream.tv.player.SubtitleStyle.COLORS.size) } },
                    value = com.parcstream.tv.player.SubtitleStyle.COLORS.getOrElse(settings.subtitleColor) { com.parcstream.tv.player.SubtitleStyle.COLORS[0] }.first)
            }
            item {
                SettingRow("Style", onClick = { change { it.copy(subtitleLook = (it.subtitleLook + 1) % com.parcstream.tv.player.SubtitleStyle.LOOKS.size) } },
                    value = com.parcstream.tv.player.SubtitleStyle.LOOKS.getOrElse(settings.subtitleLook) { "Outline" })
            }
            item {
                SettingRow("Position", onClick = { change { it.copy(subtitlePosition = (it.subtitlePosition + 1) % com.parcstream.tv.player.SubtitleStyle.POSITIONS.size) } },
                    value = com.parcstream.tv.player.SubtitleStyle.POSITIONS.getOrElse(settings.subtitlePosition) { "Normal" })
            }
            }
            if (category == Category.HomeScreen) {
            item {
                SettingRow(
                    "Home rows",
                    onClick = { app.navigator.open(Screen.HomeRows) },
                    description = "Choose which rows Home shows, put them in your order and rename them. Your MDBList lists appear here too once you add a key.",
                    value = "Customise",
                )
            }
            }
            if (category == Category.Keys) {
            item { PhoneEntryCard(repo) }
            item {
                Text("Optional keys that unlock extra information. Both are free, and both are stored only on this device.", style = Type.body, color = Parc.TextMuted)
            }
            item {
                KeyCard(
                    title = "Rotten Tomatoes scores",
                    service = "OMDb",
                    steps = "1. Get a free key at omdbapi.com/apikey.aspx.\n2. OMDb emails you the key and an activation link. Open the link once to activate it.\n3. Paste the short key here (pasting a link that contains apikey= works too).",
                    value = settings.omdbKey,
                    onChange = { v ->
                        if (v.contains("verifykey", ignoreCase = true)) {
                            // The email's activation link has no key in it: open it for the user, then ask for the key.
                            activation = "Activating your key…"
                            scope.launch {
                                activation = if (repo.ratings.activate(v)) "Activated. Now paste the short key from the same email (or a link that contains it)."
                                else "Couldn't open the activation link. Open it in a browser, then paste the key here."
                            }
                        } else {
                            activation = null
                            change { it.copy(omdbKey = cleanOmdbKey(v)) }
                        }
                    },
                    note = activation,
                    check = { k -> repo.ratings.check(k) },
                    benefit = "Rotten Tomatoes and Metacritic scores appear next to IMDb on posters' info and details.",
                )
            }
            item {
                KeyCard(
                    title = "Curated lists and more scores",
                    service = "MDBList",
                    steps = "1. Make a free account at mdblist.com.\n2. Open your Preferences page and copy the API key.\n3. Paste it here.",
                    value = settings.mdblistKey,
                    onChange = { v -> change { it.copy(mdblistKey = v.trim()) } },
                    check = { k -> repo.mdblist.check(k) },
                    benefit = "Your MDBList lists appear as rows on Home, and Letterboxd scores show next to IMDb.",
                )
            }
            item {
                KeyCard(
                    title = "In cinemas",
                    service = "TMDB",
                    steps = "1. Make a free account at themoviedb.org.\n2. Open Settings > API and request a key.\n3. Paste the API key (or the longer Read Access Token) here.",
                    value = settings.tmdbKey,
                    onChange = { v -> change { it.copy(tmdbKey = v.trim()) } },
                    check = { k -> repo.tmdb.check(k) },
                    benefit = "The New tab gets an \"In cinemas now\" row.",
                )
            }
            }
            if (category == Category.Addons) {
            item {
                val syncing by repo.refreshing.collectAsState()
                val lastSynced by repo.lastSynced.collectAsState()
                SettingRow(
                    "Sync add-ons from Stremio",
                    onClick = { if (session == null) app.navigator.open(Screen.Login) else if (!syncing) repo.refreshInBackground() },
                    description = when {
                        session == null -> "Sign in to use the add-ons from your Stremio account."
                        else -> "Add-ons you change in Stremio on your PC are pulled in every time you open the app. Last synced: ${syncedAgo(lastSynced)}."
                    },
                    value = when { session == null -> "Sign in"; syncing -> "Syncing…"; else -> "Sync now" },
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingRow("Manage add-ons", onClick = { app.navigator.open(Screen.Addons) }, description = "Reorder, add by link or remove.")
                if (addons.isEmpty()) Text("Loading…", style = Type.body, color = Parc.TextMuted)
                }
            }
            addons.forEach { addon ->
                item(key = addon.transportUrl) {
                    val what = addon.manifest.resources.mapNotNull { r ->
                        (r as? kotlinx.serialization.json.JsonPrimitive)?.content ?: (r as? kotlinx.serialization.json.JsonObject)?.get("name")?.toString()?.trim('"')
                    }.distinct().joinToString(", ")
                    val guestAddon = session == null && addon.transportUrl in repo.prefs.guestAddonUrls
                    SettingRow(
                        addon.manifest.name.ifBlank { addon.manifest.id },
                        onClick = { if (guestAddon) { repo.removeGuestAddon(addon.transportUrl); addonMessage = "Removed ${addon.manifest.name}." } },
                        description = what.ifBlank { null },
                        value = if (guestAddon) "Remove" else null,
                    )
                }
            }
            item {
              Column {
                if (addonMessage != null) Text(addonMessage!!, style = Type.body, color = Parc.TextMuted)
                Text(
                    if (session != null) "Add or remove add-ons in Stremio or at stremio.com; they appear here after the next refresh."
                    else "Sign in to use the add-ons from your Stremio account.",
                    style = Type.small, color = Parc.TextDim, modifier = Modifier.padding(top = 4.dp),
                )
              }
            }
            }
            if (category == Category.About) {
            item {
                SettingRow(
                    "Playback log",
                    onClick = {},
                    description = com.parcstream.tv.player.PlaybackLog.text(),
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingRow(
                    "Parc Stream ${BuildConfig.VERSION_NAME}",
                    onClick = { if (update is UpdateState.Available) app.updater.install() else scope.launch { app.updater.check(force = true) } },
                    description = when (val u = update) {
                        UpdateState.Idle -> "Tap to check for a new version."
                        UpdateState.Checking -> "Checking…"
                        UpdateState.UpToDate -> "You're on the latest version."
                        is UpdateState.Available -> "Version ${u.version} is out."
                        is UpdateState.Downloading -> "Downloading… ${(u.progress * 100).toInt()}%"
                        UpdateState.Installing -> "Opening the installer…"
                        is UpdateState.Failed -> u.message
                    },
                    value = if (update is UpdateState.Available) "Update now" else "Check",
                )
                SettingRow(
                    "Check for updates on start-up",
                    onClick = { change { it.copy(checkUpdates = !it.checkUpdates) } },
                    checked = settings.checkUpdates,
                )
                }
            }
            item {
                Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingRow("Made by", onClick = {}, value = "Samuel Teixeira Parchao")
                    SettingRow(
                        "Credits",
                        onClick = {},
                        description = "Parc Stream is built on Stremio: your account, library, watch progress and add-ons all come from Stremio’s open add-on protocol and services, and titles, posters and details come from Stremio’s Cinemeta catalogue. Thank you to the Stremio team. Parc Stream is an independent app and is not affiliated with or endorsed by Stremio. Playback uses Android Media3 (ExoPlayer); skip-intro timings come from SkipDB; subtitles from your OpenSubtitles add-on.",
                    )
                }
            }
            item {
                Row(Modifier.padding(top = 20.dp, bottom = 80.dp)) {
                    ParcButton("Refresh library and add-ons", onClick = { repo.refreshInBackground() })
                }
            }
            }
        }
            }
        }
    }
}


/** The real subtitle renderer on a sample scene, so every change shows straight away. */
@Composable
private fun SubtitlePreview(settings: com.parcstream.tv.data.Settings) {
    Box(
        Modifier.width(340.dp).height(191.dp).clip(RoundedCornerShape(10.dp))
            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF22303C), Color(0xFF8A9BA8), Color(0xFFE8E2D4)))),
    ) {
        androidx.compose.ui.viewinterop.AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx -> androidx.media3.ui.SubtitleView(ctx) },
            update = { view ->
                com.parcstream.tv.player.SubtitleStyle.apply(view, settings)
                view.setCues(listOf(androidx.media3.common.text.Cue.Builder().setText("This is how subtitles will look.").build()))
            },
        )
    }
}

/** One API key: what it unlocks, how to get it, a text box, and a live "working / not working" status. */
@Composable
private fun KeyCard(
    title: String,
    service: String,
    steps: String,
    benefit: String,
    value: String,
    onChange: (String) -> Unit,
    check: suspend (String) -> KeyCheck,
    note: String? = null,
) {
    // null = nothing to check or still typing; the check runs shortly after the last keystroke.
    var status by remember { mutableStateOf<KeyCheck?>(null) }
    var checking by remember { mutableStateOf(false) }
    var retry by remember { mutableStateOf(0) }
    LaunchedEffect(value, retry) {
        status = null
        if (value.isBlank()) { checking = false; return@LaunchedEffect }
        checking = true
        kotlinx.coroutines.delay(700)
        status = check(value)
        checking = false
    }
    Column(
        Modifier.fillMaxWidth().background(Parc.Surface, RoundedCornerShape(14.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = Type.rowTitle, color = Parc.Text)
                Text("via $service", style = Type.small, color = Parc.TextMuted)
            }
            val (label, accent) = when {
                value.isBlank() -> "Not set" to false
                checking -> "Checking…" to false
                status is KeyCheck.Working -> "Working" to true
                status is KeyCheck.Rejected -> "Not working" to false
                else -> "Unchecked" to false
            }
            com.parcstream.tv.ui.components.Badge(label, accent = accent)
        }
        Text(benefit, style = Type.body, color = Color(0xD9FFFFFF))
        Text(steps, style = Type.small, color = Parc.TextMuted)
        com.parcstream.tv.ui.components.TextBox(value, onChange, "Paste your $service key", Modifier.fillMaxWidth())
        when (val st = status) {
            is KeyCheck.Rejected -> Text(st.reason, style = Type.body, color = Color(0xFFFF8A80))
            is KeyCheck.Unreachable -> Text(st.reason, style = Type.body, color = Color(0xFFFFD180))
            is KeyCheck.Working -> Text("The key works.", style = Type.body, color = Parc.Accent)
            null -> {}
        }
        if (note != null) Text(note, style = Type.body, color = Parc.Accent)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (value.isNotBlank()) {
                com.parcstream.tv.ui.components.ParcButton("Check again", { retry++ })
                com.parcstream.tv.ui.components.ParcButton("Remove key", { onChange("") })
            }
        }
    }
}

private fun syncedAgo(at: Long): String {
    if (at == 0L) return "not yet"
    val minutes = (System.currentTimeMillis() - at) / 60_000
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 48 * 60 -> "${minutes / 60} h ago"
        else -> "${minutes / (24 * 60)} days ago"
    }
}

/** Shows an address to open on a phone, so keys can be pasted there instead of typed with the remote. */
@Composable
private fun PhoneEntryCard(repo: com.parcstream.tv.data.Repository) {
    val server = remember {
        com.parcstream.tv.data.KeyServer { omdb, tmdb, mdb ->
            repo.prefs.update { st ->
                st.copy(
                    omdbKey = omdb?.let { cleanOmdbKey(it) } ?: st.omdbKey,
                    tmdbKey = tmdb ?: st.tmdbKey,
                    mdblistKey = mdb ?: st.mdblistKey,
                )
            }
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        server.start()
        onDispose { server.stop() }
    }
    Column(
        Modifier.fillMaxWidth().background(Parc.Surface, RoundedCornerShape(14.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Easier: enter keys from your phone", style = Type.rowTitle, color = Parc.Text)
        val url = server.url
        if (url != null) {
            Text("On a phone connected to the same Wi-Fi, open this address, paste your keys and tap Send. They appear below and are checked straight away.", style = Type.body, color = Parc.TextMuted)
            Text(url, style = Type.title, color = Parc.Accent)
        } else {
            Text("Connect the TV to your home network to use your phone here.", style = Type.body, color = Parc.TextMuted)
        }
    }
}
