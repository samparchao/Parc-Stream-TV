package com.parcstream.tv.player

import android.app.Activity
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build
import android.view.Display
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the TV and sound system can do, and switching the TV's refresh rate to match a film. */
object DeviceCapabilities {

    @Suppress("DEPRECATION")
    private fun display(context: Context): Display? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) context.display
        else (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay

    /** HDR formats the connected TV accepts: "DV", "HDR10", "HLG", "HDR10+". */
    fun hdrTypes(context: Context): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return emptyList()
        val types: IntArray = display(context)?.hdrCapabilities?.supportedHdrTypes ?: return emptyList()
        return types.toList().mapNotNull { type: Int ->
            when (type) {
                Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "DV"
                Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
                else -> null
            }
        }
    }

    /** Video codecs ("AV1", "HEVC") with no decoder on this TV, so those streams can be ranked down. */
    fun unsupportedVideoCodecs(): Set<String> = runCatching {
        val types = android.media.MediaCodecList(android.media.MediaCodecList.ALL_CODECS).codecInfos
            .filter { !it.isEncoder }.flatMap { it.supportedTypes.toList() }.map { it.lowercase() }.toSet()
        buildSet {
            if ("video/av01" !in types) add("AV1")
            if ("video/hevc" !in types) add("HEVC")
        }
    }.getOrDefault(emptySet())

    /** Surround formats the receiver or soundbar takes as a passthrough bitstream. */
    fun passthroughFormats(context: Context): List<String> {
        val result = mutableListOf<String>()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return result
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return result
        manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).forEach { device ->
            device.encodings.forEach { encoding ->
                val name = when (encoding) {
                    AudioFormat.ENCODING_AC3 -> "AC3"
                    AudioFormat.ENCODING_E_AC3 -> "EAC3"
                    AudioFormat.ENCODING_DTS -> "DTS"
                    AudioFormat.ENCODING_DTS_HD -> "DTS-HD"
                    AudioFormat.ENCODING_DOLBY_TRUEHD -> "TrueHD"
                    else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && encoding == AudioFormat.ENCODING_E_AC3_JOC) "Atmos" else null
                }
                if (name != null && name !in result) result += name
            }
        }
        return result
    }

    fun supportsFrameRateSwitching(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        val modes = display(context)?.supportedModes ?: return false
        return modes.map { it.refreshRate.roundToInt() }.distinct().size > 1
    }

    /**
     * The display mode at the current resolution whose refresh rate is a whole multiple of
     * the video's frame rate, lowest multiple first (24 fps -> 24 Hz, 25 -> 50). 0 = default.
     */
    fun modeFor(context: Context, frameRate: Float): Int {
        if (frameRate <= 0f || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return 0
        val display = display(context) ?: return 0
        val current = display.mode
        var best: Display.Mode? = null
        var bestScore = Float.MAX_VALUE
        display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .forEach { mode ->
                val ratio = mode.refreshRate / frameRate
                val multiple = ratio.roundToInt()
                if (multiple < 1) return@forEach
                val error = abs(ratio - multiple) / multiple
                if (error > 0.002f) return@forEach
                val score = error * 1000 + multiple
                if (score < bestScore) { best = mode; bestScore = score }
            }
        return best?.modeId ?: 0
    }

    fun setMode(activity: Activity, modeId: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val params = activity.window.attributes
        if (params.preferredDisplayModeId == modeId) return
        params.preferredDisplayModeId = modeId
        activity.window.attributes = params
    }
}
