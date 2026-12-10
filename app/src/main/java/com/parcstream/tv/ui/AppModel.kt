package com.parcstream.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.parcstream.tv.data.Repository

/** The repository and navigator, available to every screen. */
class AppModel(
    val context: android.content.Context,
    val repository: Repository,
    val navigator: Navigator,
    val updater: com.parcstream.tv.update.Updater,
) {
    /** A pop-up list of actions, e.g. from long-pressing a poster. */
    var menu by androidx.compose.runtime.mutableStateOf<ActionMenu?>(null)

    val parc: com.parcstream.tv.ParcApp get() = context.applicationContext as com.parcstream.tv.ParcApp

    /** Opens a profile and restarts the screen so everything reads from it. */
    fun switchProfile(id: String) {
        parc.switchProfile(id)
        (context as? android.app.Activity)?.recreate()
    }
}

data class MenuAction(val label: String, val run: () -> Unit)

data class ActionMenu(val title: String, val subtitle: String?, val actions: List<MenuAction>)

val LocalApp = staticCompositionLocalOf<AppModel> { error("No AppModel") }

@Composable
fun app(): AppModel = LocalApp.current
