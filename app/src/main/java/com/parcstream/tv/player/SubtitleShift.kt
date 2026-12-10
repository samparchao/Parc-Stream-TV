package com.parcstream.tv.player

/** Shifts every time in an SRT or WebVTT file, for subtitles that run early or late. */
object SubtitleShift {
    private val TIME = Regex("""(?:(\d{1,2}):)?(\d{2}):(\d{2})([.,])(\d{3})""")

    fun isVtt(text: String) = text.trimStart('﻿', ' ', '\n', '\r').startsWith("WEBVTT")

    fun shift(text: String, deltaMs: Long): String {
        if (deltaMs == 0L) return text
        return text.lineSequence().joinToString("\n") { line ->
            if ("-->" !in line) line else TIME.replace(line) { m ->
                val h = m.groupValues[1].ifEmpty { "0" }.toLong()
                val total = ((h * 60 + m.groupValues[2].toLong()) * 60 + m.groupValues[3].toLong()) * 1000 + m.groupValues[5].toLong() + deltaMs
                val t = total.coerceAtLeast(0)
                val sep = m.groupValues[4]
                // Keep the hour out when the file had none (WebVTT allows that).
                val hours = t / 3_600_000
                val core = "%02d:%02d%s%03d".format((t / 60_000) % 60, (t / 1000) % 60, sep, t % 1000)
                if (m.groupValues[1].isEmpty() && hours == 0L) core else "%02d:%s".format(hours, core)
            }
        }
    }
}
