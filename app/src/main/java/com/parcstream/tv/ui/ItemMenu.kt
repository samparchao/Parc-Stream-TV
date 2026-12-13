package com.parcstream.tv.ui

import com.parcstream.tv.data.MetaPreview
import com.parcstream.tv.data.Video
import com.parcstream.tv.ui.home.currentVideo

/** The long-press menu for a film or show: resume, start over, watched, remove, list. */
fun AppModel.openTitleMenu(meta: MetaPreview) {
    val repo = repository
    val item = repo.libraryItem(meta.id)
    val actions = mutableListOf<MenuAction>()
    val started = item != null && item.state.timeOffset > 1000
    val seen = meta.id in repo.seen.value
    fun close() { menu = null }

    if (started && item != null) {
        val label = item.minutesLeft?.let { "Resume · $it min left" } ?: "Resume"
        actions += MenuAction(label) { close(); navigator.open(Screen.Streams(meta, item.currentVideo())) }
        actions += MenuAction("Start over") { close(); navigator.open(Screen.Streams(meta, item.currentVideo(), fromStart = true)) }
    }
    if (meta.type == "series") {
        actions += MenuAction("All episodes") { close(); navigator.open(Screen.Details(meta, episodesOnly = true)) }
    }
    actions += MenuAction("Open details") { close(); navigator.open(Screen.Details(meta)) }
    if (item != null && repo.showsInContinue(item)) {
        actions += MenuAction("Remove from Continue watching") { close(); repo.dismissFromContinueWatching(meta.id) }
    }
    actions += if (seen) MenuAction("Mark as unwatched") { close(); repo.setTitleWatched(meta, false) }
    else MenuAction("Mark as watched") { close(); repo.setTitleWatched(meta, true) }
    actions += MenuAction(if (repo.isInList(meta.id)) "Remove from My List" else "Add to My List") { close(); repo.toggleList(meta) }
    menu = ActionMenu(meta.name, if (seen) "Watched" else null, actions)
}

/** The long-press menu for one episode. */
fun AppModel.openEpisodeMenu(meta: MetaPreview, video: Video, watched: Boolean, hasProgress: Boolean, onPlay: (fromStart: Boolean) -> Unit) {
    val repo = repository
    val actions = mutableListOf<MenuAction>()
    actions += MenuAction(if (hasProgress) "Resume" else "Play") { menu = null; onPlay(false) }
    if (hasProgress) actions += MenuAction("Start over") { menu = null; onPlay(true) }
    actions += if (watched) MenuAction("Mark as unwatched") { menu = null; repo.setEpisodeWatched(meta, video.id, false) }
    else MenuAction("Mark as watched") { menu = null; repo.setEpisodeWatched(meta, video.id, true) }
    menu = ActionMenu(video.label, listOfNotNull(video.season?.let { "Season $it" }, video.episode?.let { "Episode $it" }).joinToString(" · ").ifEmpty { null }, actions)
}
