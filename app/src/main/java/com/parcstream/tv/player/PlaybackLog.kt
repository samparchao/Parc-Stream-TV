package com.parcstream.tv.player

/** The last few times the picture dropped frames, with what was on at the time, to find the cause of stutter. */
object PlaybackLog {
    private val lines = ArrayDeque<String>()

    @Synchronized fun add(line: String) {
        lines.addFirst(line)
        while (lines.size > 12) lines.removeLast()
    }

    @Synchronized fun text(): String = if (lines.isEmpty()) "No dropped frames recorded." else lines.joinToString("\n")
}
