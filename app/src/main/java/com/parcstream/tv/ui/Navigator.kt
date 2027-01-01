package com.parcstream.tv.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.parcstream.tv.data.MetaPreview
import com.parcstream.tv.data.Stream
import com.parcstream.tv.data.Video

sealed class Screen(val key: String) {
    data object Home : Screen("home")
    data object Movies : Screen("movies")
    data object Series : Screen("series")
    data object MyList : Screen("mylist")
    data object Search : Screen("search")
    data object Settings : Screen("settings")
    data object Login : Screen("login")
    data object Addons : Screen("addons")
    data object NewThisWeek : Screen("new")
    data object Profiles : Screen("profiles")
    data object HomeRows : Screen("homerows")
    data class Person(val name: String) : Screen("person:$name")
    data class Details(val meta: MetaPreview, val episodesOnly: Boolean = false) : Screen("details:${meta.id}:$episodesOnly")

    /** Choosing a stream for a movie (video id = meta id) or an episode. */
    data class Streams(val meta: MetaPreview, val video: Video?, val autoPlay: Boolean = true, val fromStart: Boolean = false) :
        Screen("streams:${meta.id}:${video?.id ?: meta.id}")

    /** [streams] is the ranked list, best first, used for backups if one fails. */
    data class Player(
        val meta: MetaPreview,
        val video: Video?,
        val stream: Stream,
        val streams: List<Stream>,
        val startMs: Long?,
        /** The viewer picked this stream by hand: never swap it for a backup, however slow it is. */
        val forced: Boolean = false,
    ) : Screen("player:${meta.id}:${video?.id}")

    val isTab: Boolean get() = this is Home || this is Movies || this is Series || this is NewThisWeek || this is MyList || this is Search || this is Settings
}

/** A simple back stack. Tabs replace the stack; everything else is pushed on top. */
class Navigator(start: Screen) {
    val stack = mutableStateListOf(start)
    val current: Screen get() = stack.last()

    /** The tab under whatever is open, for the top bar's underline. */
    var tab by mutableStateOf(if (start.isTab) start else Screen.Home)
        private set

    /** Tabs left behind, most recent last, so Back can return to them. */
    private val history = ArrayDeque<Screen>()

    fun open(screen: Screen) {
        if (screen.isTab) {
            if (screen != tab) {
                history.remove(tab)
                history.addLast(tab)
                while (history.size > 8) history.removeFirst()
            }
            stack.clear()
            stack.add(screen)
            tab = screen
        } else {
            stack.add(screen)
        }
    }

    /** Replaces the top screen, e.g. the stream chooser with the player. */
    fun replace(screen: Screen) {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
        else stack.clear()
        stack.add(screen)
    }

    /** Goes back one step. False when there is nowhere left, i.e. the app would exit. */
    fun back(): Boolean {
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
            return true
        }
        // From a tab: the tab you were on before, then Home.
        val previous = history.removeLastOrNull()
        if (previous != null) {
            stack.clear()
            stack.add(previous)
            tab = previous
            return true
        }
        if (current != Screen.Home && current != Screen.Login) {
            stack.clear()
            stack.add(Screen.Home)
            tab = Screen.Home
            return true
        }
        return false
    }
}
