package com.parcstream.tv.player

/** Keep the user's play/pause choice independent of loading and activity transitions. */
internal class PlaybackState {
    var foreground = false
    var requested = true
    var loaded = false

    val shouldPlay: Boolean get() = foreground && loaded && requested
}
