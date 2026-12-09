package com.parcstream.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.parcstream.tv.data.Repository

/** The repository and navigator, available to every screen. */
class AppModel(
    val context: android.content.Context,
    val repository: Repository,
    val navigator: Navigator,
    val updater: com.parcstream.tv.update.Updater,
)

val LocalApp = staticCompositionLocalOf<AppModel> { error("No AppModel") }

@Composable
fun app(): AppModel = LocalApp.current
