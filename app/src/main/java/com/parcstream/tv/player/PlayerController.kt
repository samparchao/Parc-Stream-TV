package com.parcstream.tv.player

import android.app.Activity
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.parcstream.tv.data.Http
import com.parcstream.tv.data.Settings
import com.parcstream.tv.data.Stream
import com.parcstream.tv.data.Subtitle
import java.util.Locale

data class TrackOption(val id: String, val label: String, val language: String?, val selected: Boolean)

data class MediaInfo(
    val width: Int?,
    val height: Int?,
    val frameRate: Float?,
    val refreshRate: Float?,
    val hdr: String?,
    val hdrSupported: Boolean,
    val audio: String?,
    val channels: Int?,
    val passthrough: Boolean,
)

/** "eng", "en", "en-US" all become "eng", so languages from add-ons and files compare equal. */
fun iso3(language: String?): String? {
    if (language.isNullOrBlank() || language == "und") return null
    return runCatching { Locale(language.substringBefore('-')).isO3Language }.getOrNull()?.takeIf { it.isNotBlank() }
}

/**
 * One playback session. ExoPlayer draws straight onto a SurfaceView (hardware
 * decoding, no Compose in the video path) and everything the screen shows is
 * read from the small observable state below, so the UI never slows playback.
 */
@OptIn(UnstableApi::class)
class PlayerController(
    private val activity: Activity,
    private val settings: Settings,
    private val streams: List<Stream>,
    initial: Stream,
    private val startMs: Long?,
    private val onBackup: () -> Unit,
    private val onFatal: (String) -> Unit,
    private val onEnded: () -> Unit,
    private val onThroughput: (Double) -> Unit = {},
    private val onUserSeek: (from: Long, to: Long) -> Unit = { _, _ -> },
    initialAudioDelayMs: Int = 0,
    initialSubtitleDelayMs: Int = 0,
    private val forced: Boolean = false,
) : Player.Listener {

    private val audioDelay = AudioDelay().also { it.set(initialAudioDelayMs) }

    /** With an audio delay set from the start the sound is decoded here, so the delay can be applied. */
    private val decodesAudio = !settings.audioPassthrough || initialAudioDelayMs != 0

    var audioDelayMs by mutableStateOf(initialAudioDelayMs)
        private set
    var subtitleDelayMs by mutableStateOf(initialSubtitleDelayMs)
        private set

    private val handler = Handler(Looper.getMainLooper())
    private val meter = StreamTools.ThroughputMeter()
    private var reportedMbps: Double? = null
    private val background = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var preloadUrl: String? = null
    private var preloadWriter: androidx.media3.datasource.cache.CacheWriter? = null
    val exo: ExoPlayer

    var buffering by mutableStateOf(true)
        private set
    var playing by mutableStateOf(false)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var audioTracks by mutableStateOf<List<TrackOption>>(emptyList())
        private set
    var textTracks by mutableStateOf<List<TrackOption>>(emptyList())
        private set
    var mediaInfo by mutableStateOf<MediaInfo?>(null)
        private set
    var speed by mutableStateOf(1f)
        private set

    /** Width / height of the picture as it should look (pixel shape included); 0 until known. */
    var videoAspect by mutableStateOf(0f)
        private set

    /** False until the first picture is ready, and again while a backup stream starts. */
    var started by mutableStateOf(false)
        private set

    private var current: Stream = initial
    private var videoDecoder: String? = null
    private val errorTimes = ArrayDeque<Long>()
    private var switches = 0
    private val tried = mutableSetOf<String>().also { s -> initial.url?.let { s += it } }
    private var stallStartedAt = 0L
    private val stallTimes = ArrayDeque<Long>()
    private var startedAt = System.currentTimeMillis()
    private var firstFrame = false
    private var matchedFrameRate = 0f
    private var externalSubtitles: List<Subtitle> = emptyList()
    private var chosenExternal: Subtitle? = null

    val position: Long get() = exo.currentPosition

    private val playback = PlaybackState()

    fun finishLoading() {
        playback.loaded = true
        updatePlayback()
    }

    private fun updatePlayback() {
        exo.playWhenReady = playback.shouldPlay
    }

    fun setForeground(active: Boolean) {
        playback.foreground = active
        updatePlayback()
        if (active) startedAt = System.currentTimeMillis() else stallStartedAt = 0L
    }

    private val watchdog = object : Runnable {
        override fun run() {
            if (playback.foreground && playback.requested) checkHealth()
            meter.mbps?.let { if (it != reportedMbps) { reportedMbps = it; onThroughput(it) } }
            handler.postDelayed(this, 1000)
        }
    }

    init {
        val renderers = object : DefaultRenderersFactory(activity) {
            // With passthrough off, Dolby/DTS is decoded to PCM on the Fire TV instead of
            // being sent as a bitstream to the receiver.
            override fun buildAudioSink(context: android.content.Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink? {
                @Suppress("DEPRECATION")
                val builder = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(audioDelay))
                if (decodesAudio) builder.setAudioCapabilities(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                return builder.build()
            }
        }.setEnableDecoderFallback(true)

        // A deeper buffer rides out slow patches on weak Wi-Fi, capped in bytes so a
        // high-bitrate file can't exhaust a Fire TV Stick's memory.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(30_000, 120_000, 2_000, 4_000)
            .setTargetBufferBytes(64 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        // Disk-cached source with the add-on's request headers; the meter learns how fast this connection is.
        val dataSource = StreamTools.cachedFactory(activity, initial.behaviorHints?.proxyHeaders?.request.orEmpty(), meter, writable = false)
        exo = ExoPlayer.Builder(activity, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .setLoadControl(loadControl)
            .build()
            .also { it.addListener(this) }
        exo.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onVideoDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                videoDecoder = decoderName
            }

            override fun onDroppedVideoFrames(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                if (droppedFrames < 3) return
                val text = exo.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
                val clock = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
                val h = mediaInfo?.height
                PlaybackLog.add("$clock  $droppedFrames frames in ${elapsedMs / 1000}s · subtitles ${if (text) "on" else "off"} · ${if (h != null) "${h}p" else "?"} · ${mediaInfo?.audio ?: "?"}${if (mediaInfo?.passthrough == true) " passthrough" else ""} · ${decoderLabel()} · ${mediaInfo?.frameRate?.let { "%.3g".format(it) } ?: "?"} fps on ${mediaInfo?.refreshRate?.let { "%.1f".format(it) } ?: "?"} Hz")
            }
        })
        // Subtitles start off; the matching language is switched on once tracks are known.
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .setPreferredAudioLanguage(settings.language)
            .build()

        load(initial, startMs ?: 0L)
        handler.postDelayed(watchdog, 1000)
    }

    /** "hw" or "SOFTWARE" plus the decoder's name, to tell a slow software decoder from a hardware one. */
    private fun decoderLabel(): String {
        val name = videoDecoder ?: return "decoder ?"
        val software = name.startsWith("OMX.google.", true) || name.startsWith("c2.android.", true) || name.contains(".sw.", true)
        return (if (software) "SOFTWARE " else "hw ") + name
    }

    private fun load(stream: Stream, positionMs: Long, subtitle: Subtitle? = null) {
        current = stream
        startedAt = System.currentTimeMillis()
        firstFrame = false
        started = false
        stallStartedAt = 0L
        val builder = MediaItem.Builder().setUri(Uri.parse(stream.url.orEmpty()))
        val config = subtitle?.let {
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(it.url))
                .setMimeType(if (it.url.substringBefore('?').endsWith(".vtt", true)) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP)
                .setLanguage(it.lang)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
        }
        if (config != null) builder.setSubtitleConfigurations(listOf(config))
        exo.setMediaItem(builder.build(), positionMs.coerceAtLeast(0))
        exo.prepare()
    }

    // --- Backup streams ---------------------------------------------------------------

    /** Moves to the next-best stream at the same position. Returns false when there is none left. */
    private fun switchToBackup(): Boolean {
        if (switches >= 3) return false
        val next = streams.firstOrNull { it.playable && it.url !in tried } ?: return false
        switches++
        tried += next.url.orEmpty()
        stallTimes.clear()
        val at = exo.currentPosition
        load(next, at, chosenExternal)
        onBackup()
        return true
    }

    /**
     * A stream that never starts, buffers for a long stretch, or keeps stalling is swapped
     * for the next one: 60 s to start, 30 s in one stall, or 4 stalls within 3 minutes.
     * A stream the viewer picked by hand is never swapped.
     */
    private fun checkHealth() {
        if (forced) return
        val now = System.currentTimeMillis()
        if (!firstFrame && now - startedAt > 60_000) {
            if (!switchToBackup()) startedAt = now
            return
        }
        if (stallStartedAt != 0L && now - stallStartedAt > 30_000) {
            if (!switchToBackup()) stallStartedAt = now
        }
    }

    // --- Player.Listener -------------------------------------------------------------

    override fun onPlaybackStateChanged(state: Int) {
        val isBuffering = state == Player.STATE_BUFFERING
        buffering = isBuffering
        if (state == Player.STATE_READY) {
            firstFrame = true
            started = true
            stallStartedAt = 0L
            durationMs = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        }
        if (isBuffering && firstFrame && exo.playWhenReady) {
            if (stallStartedAt == 0L) {
                stallStartedAt = System.currentTimeMillis()
                val now = stallStartedAt
                stallTimes.addLast(now)
                while (stallTimes.isNotEmpty() && now - stallTimes.first() > 180_000) stallTimes.removeFirst()
                if (stallTimes.size >= 4 && !forced) switchToBackup()
            }
        } else if (!isBuffering) {
            stallStartedAt = 0L
        }
        if (state == Player.STATE_ENDED) onEnded()
    }

    override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
        videoAspect = if (size.width > 0 && size.height > 0) size.width * size.pixelWidthHeightRatio / size.height else 0f
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        playing = isPlaying
    }

    override fun onPlayerError(error: PlaybackException) {
        val code = error.errorCodeName.removePrefix("ERROR_CODE_")
        val clock = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        // Only names go in the log: error messages can carry the debrid link.
        PlaybackLog.add("$clock  error $code (${error.cause?.javaClass?.simpleName ?: "?"}) · ${mediaInfo?.height?.let { "${it}p" } ?: "?"} · ${mediaInfo?.audio ?: "?"} · ${decoderLabel()}")
        // A hand-picked stream can't be swapped, so try it again a couple of times before giving up.
        if (forced) {
            val now = System.currentTimeMillis()
            while (errorTimes.isNotEmpty() && now - errorTimes.first() > 60_000) errorTimes.removeFirst()
            if (errorTimes.size < 2) {
                errorTimes.addLast(now)
                handler.postDelayed({ exo.prepare() }, 1_500)
                return
            }
        }
        if (forced || !switchToBackup()) {
            onFatal(
                when (error.errorCode) {
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED -> "This TV can't play this file. Try another stream."
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "The connection dropped. Check your Wi-Fi and try again."
                    else -> if (forced) "This stream stopped working. Pick another one." else "This stream stopped working and no backups were left."
                } + " (${code})",
            )
        }
    }

    override fun onTracksChanged(tracks: Tracks) {
        audioTracks = options(tracks, C.TRACK_TYPE_AUDIO)
        textTracks = options(tracks, C.TRACK_TYPE_TEXT)
        updateMediaInfo(tracks)
        durationMs = exo.duration.takeIf { it != C.TIME_UNSET } ?: durationMs
        trackListener?.invoke()
    }

    /** Called when the track lists change so the screen can apply remembered languages. */
    var trackListener: (() -> Unit)? = null

    private fun options(tracks: Tracks, type: Int): List<TrackOption> {
        val list = mutableListOf<TrackOption>()
        tracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != type) return@forEachIndexed
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val format = group.getTrackFormat(i)
                val lang = iso3(format.language)
                val name = lang?.let { Locale(it).getDisplayLanguage(Locale.ENGLISH) }?.takeIf { it.isNotBlank() }
                val detail = if (type == C.TRACK_TYPE_AUDIO) describeAudio(format) else null
                val label = listOfNotNull(name ?: format.label ?: "Track ${list.size + 1}", detail).joinToString(" · ")
                list += TrackOption("$groupIndex:$i", label, lang, group.isTrackSelected(i))
            }
        }
        return list
    }

    private fun describeAudio(format: Format): String? {
        val codec = when (format.sampleMimeType) {
            MimeTypes.AUDIO_AC3 -> "Dolby Digital"
            MimeTypes.AUDIO_E_AC3 -> "Dolby Digital Plus"
            MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Atmos"
            MimeTypes.AUDIO_TRUEHD -> "TrueHD"
            MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD -> "DTS"
            MimeTypes.AUDIO_AAC -> "AAC"
            else -> null
        }
        val layout = when (format.channelCount) { 1 -> "Mono"; 2 -> "Stereo"; 6 -> "5.1"; 8 -> "7.1"; else -> null }
        return listOfNotNull(codec, layout).joinToString(" ").ifEmpty { null }
    }

    private fun updateMediaInfo(tracks: Tracks) {
        var video: Format? = null
        var audio: Format? = null
        tracks.groups.forEach { group ->
            for (i in 0 until group.length) {
                if (!group.isTrackSelected(i)) continue
                when (group.type) {
                    C.TRACK_TYPE_VIDEO -> video = group.getTrackFormat(i)
                    C.TRACK_TYPE_AUDIO -> audio = group.getTrackFormat(i)
                }
            }
        }
        val frameRate = video?.frameRate?.takeIf { it > 0f }
        if (settings.matchFrameRate && frameRate != null && frameRate != matchedFrameRate) {
            matchedFrameRate = frameRate
            DeviceCapabilities.setMode(activity, DeviceCapabilities.modeFor(activity, frameRate))
        }
        val hdr = video?.let {
            when {
                it.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION -> "DV"
                it.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR10"
                it.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG"
                else -> null
            }
        }
        val displayHdr = DeviceCapabilities.hdrTypes(activity)
        val audioName = when (audio?.sampleMimeType) {
            MimeTypes.AUDIO_AC3 -> "AC3"
            MimeTypes.AUDIO_E_AC3 -> "EAC3"
            MimeTypes.AUDIO_E_AC3_JOC -> "Atmos"
            MimeTypes.AUDIO_TRUEHD -> "TrueHD"
            MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD -> "DTS"
            null -> null
            else -> audio?.sampleMimeType?.substringAfter('/')?.uppercase()
        }
        val passthroughFormats = DeviceCapabilities.passthroughFormats(activity)
        mediaInfo = MediaInfo(
            width = video?.width?.takeIf { it > 0 },
            height = video?.height?.takeIf { it > 0 },
            frameRate = frameRate,
            refreshRate = activity.window.decorView.display?.refreshRate,
            hdr = hdr,
            hdrSupported = hdr == null || displayHdr.contains(hdr) || (hdr == "DV" && displayHdr.contains("HDR10")),
            audio = audioName,
            channels = audio?.channelCount?.takeIf { it > 0 },
            passthrough = settings.audioPassthrough && audioName != null &&
                passthroughFormats.any { audioName.startsWith(it) || (audioName == "Atmos" && it == "EAC3") },
        )
    }

    // --- Controls ---------------------------------------------------------------------

    fun togglePlay() { if (playback.requested) pause() else resume() }

    fun pause() { playback.requested = false; updatePlayback() }

    fun resume() { playback.requested = true; updatePlayback() }

    fun seekBy(deltaMs: Long) {
        val before = exo.currentPosition
        seekByInternal(deltaMs)
        onUserSeek(before, exo.currentPosition)
    }

    /** Seeks without counting as the viewer skipping something (used by Skip intro). */
    fun seekByInternal(deltaMs: Long) {
        val target = exo.currentPosition + deltaMs
        val max = if (exo.duration != C.TIME_UNSET) exo.duration - 1000 else Long.MAX_VALUE
        exo.seekTo(target.coerceIn(0, max.coerceAtLeast(0)))
    }

    fun seekTo(ms: Long) = exo.seekTo(ms.coerceAtLeast(0))

    fun changeSpeed(value: Float) {
        speed = value
        exo.playbackParameters = PlaybackParameters(value)
    }

    fun selectAudio(id: String) = selectTrack(C.TRACK_TYPE_AUDIO, id)

    fun selectText(id: String?) {
        chosenExternal = null
        if (id == null) {
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            textTracks = textTracks.map { it.copy(selected = false) }
        } else {
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build()
            selectTrack(C.TRACK_TYPE_TEXT, id)
        }
    }

    private fun selectTrack(type: Int, id: String) {
        val (groupIndex, trackIndex) = id.split(":").map { it.toIntOrNull() ?: return }.let { it[0] to it[1] }
        val group = exo.currentTracks.groups.getOrNull(groupIndex)?.takeIf { it.type == type } ?: return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            .build()
    }

    /** Subtitles from add-ons (OpenSubtitles etc.), shown in the menu next to the embedded ones. */
    fun setExternalSubtitles(list: List<Subtitle>) {
        externalSubtitles = list
    }

    val externalOptions: List<Subtitle> get() = externalSubtitles

    /** Loads an add-on subtitle. ExoPlayer needs the file attached to the media, so this reloads at the same spot. */
    fun useExternalSubtitle(subtitle: Subtitle) {
        chosenExternal = subtitle
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build()
        if (subtitleDelayMs == 0) load(current, exo.currentPosition, subtitle) else reloadShifted()
    }

    // --- Sync: audio and subtitle delay ----------------------------------------------------

    /** True when the sound is decoded here, so [changeAudioDelay] takes effect now. */
    val audioDelayLive: Boolean get() = decodesAudio || mediaInfo?.passthrough != true

    fun changeAudioDelay(ms: Int) {
        audioDelayMs = ms.coerceIn(-3000, 3000)
        audioDelay.set(audioDelayMs)
    }

    /** Add-on subtitles can move either way; subtitles inside the file can only be shown later. */
    val subtitleDelayWorks: Boolean get() = chosenExternal != null || subtitleDelayMs >= 0

    /** How long to hold back cues from a subtitle inside the file. */
    val embeddedCueDelayMs: Long get() = if (chosenExternal == null && subtitleDelayMs > 0) subtitleDelayMs.toLong() else 0L

    fun changeSubtitleDelay(ms: Int) {
        subtitleDelayMs = ms.coerceIn(-10_000, 10_000)
        if (chosenExternal != null) {
            handler.removeCallbacks(applyShift)
            handler.postDelayed(applyShift, 700)
        }
    }

    private val applyShift = Runnable { reloadShifted() }
    private val subtitleText = HashMap<String, String>()

    /** Downloads the chosen subtitle, shifts its times and reloads the video with the shifted copy. */
    private fun reloadShifted() {
        val chosen = chosenExternal ?: return
        val delay = subtitleDelayMs.toLong()
        background.execute {
            val shifted = runCatching {
                val raw = subtitleText.getOrPut(chosen.url) {
                    Http.client.newCall(okhttp3.Request.Builder().url(chosen.url).build()).execute().use { it.body?.string().orEmpty() }
                }
                val vtt = SubtitleShift.isVtt(raw)
                val file = java.io.File(activity.cacheDir, "subtitle-shifted.${if (vtt) "vtt" else "srt"}")
                file.writeText(SubtitleShift.shift(raw, delay))
                chosen.copy(url = android.net.Uri.fromFile(file).toString() + "?t=${System.currentTimeMillis()}")
            }.getOrNull()
            handler.post {
                if (background.isShutdown || chosenExternal != chosen) return@post
                load(current, exo.currentPosition, shifted ?: chosen)
            }
        }
    }

    /** Downloads the first part of another stream into the disk cache so it starts instantly later. */
    fun preload(stream: Stream) {
        val url = stream.url ?: return
        if (url == preloadUrl) return
        cancelPreload()
        val source = StreamTools.cachedFactory(activity, stream.behaviorHints?.proxyHeaders?.request.orEmpty(), null).createDataSource()
        val spec = androidx.media3.datasource.DataSpec.Builder().setUri(url).setPosition(0).setLength(StreamTools.PRELOAD_BYTES).build()
        val writer = androidx.media3.datasource.cache.CacheWriter(source, spec, null, null)
        preloadUrl = url
        preloadWriter = writer
        background.execute { runCatching { writer.cache() } }
    }

    private fun cancelPreload() {
        preloadWriter?.cancel()
        preloadWriter = null
        preloadUrl = null
    }

    fun release() {
        cancelPreload()
        background.shutdown()
        handler.removeCallbacksAndMessages(null)
        exo.removeListener(this)
        exo.release()
        // Back to the TV's normal refresh rate for the menus.
        DeviceCapabilities.setMode(activity, 0)
    }
}
