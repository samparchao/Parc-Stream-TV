package com.parcstream.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.parcstream.tv.ui.AppModel
import com.parcstream.tv.ui.LocalApp
import com.parcstream.tv.ui.Navigator
import com.parcstream.tv.ui.Screen
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.ParcTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val parc = application as ParcApp
        val signedIn = parc.repository.session.value != null || parc.repository.prefs.guestAddonUrls.isNotEmpty()
        val askWho = parc.profiles.all.size > 1 && !parc.profileChosen
        val navigator = Navigator(if (askWho) Screen.Profiles else if (signedIn) Screen.Home else Screen.Login)
        val model = AppModel(this, parc.repository, navigator, parc.updater)
        setContent { ParcTheme { CompositionLocalProvider(LocalApp provides model) { ParcRoot() } } }
        // Let the first frame draw from the cache before any network work starts.
        if (!askWho) parc.profileChosen = true
        window.decorView.postDelayed({
            parc.repository.refreshInBackground()
            parc.updater.checkOnStartup()
        }, 1200)
    }
}

private val TAB_ORDER = listOf(Screen.Home, Screen.Movies, Screen.Series, Screen.NewThisWeek, Screen.MyList, Screen.Search, Screen.Settings)

@Composable
private fun ParcRoot() {
    val nav = com.parcstream.tv.ui.app().navigator
    // Back steps through where you have been; leaving the app takes two presses.
    val context = androidx.compose.ui.platform.LocalContext.current
    var lastBack by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    BackHandler {
        if (!nav.back()) {
            val now = System.currentTimeMillis()
            if (now - lastBack < 2000) (context as? android.app.Activity)?.finish()
            else {
                lastBack = now
                android.widget.Toast.makeText(context, "Press back again to exit", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    val model = com.parcstream.tv.ui.app()
    Box(Modifier.fillMaxSize()) {
    androidx.compose.animation.AnimatedContent(
        targetState = nav.current,
        contentKey = { it.key },
        transitionSpec = {
            val from = TAB_ORDER.indexOf(initialState)
            val to = TAB_ORDER.indexOf(targetState)
            val ease = androidx.compose.animation.core.FastOutSlowInEasing
            if (targetState is Screen.Player || initialState is Screen.Player) {
                androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
            } else if (from >= 0 && to >= 0 && from != to) {
                // Moving between tabs: the new page slides in from the side you are heading to.
                val dir = if (to > from) 1 else -1
                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(340, 60, ease)) +
                    androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(420, easing = ease)) { dir * it / 7 }) togetherWith
                    (androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160)) +
                        androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(420, easing = ease)) { -dir * it / 7 })
            } else {
                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(300, 60, ease)) +
                    androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(300, 60, ease), initialScale = 0.96f)) togetherWith
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140))
            }
        },
        modifier = Modifier.fillMaxSize().background(Parc.Background),
        label = "screens",
    ) { screen ->
      Box(Modifier.fillMaxSize().background(Parc.Background)) {
        when (screen) {
            Screen.Home -> com.parcstream.tv.ui.home.HomeScreen()
            Screen.Movies -> com.parcstream.tv.ui.browse.BrowseScreen(Screen.Movies, "movie")
            Screen.Series -> com.parcstream.tv.ui.browse.BrowseScreen(Screen.Series, "series")
            Screen.MyList -> com.parcstream.tv.ui.browse.MyListScreen()
            Screen.Search -> com.parcstream.tv.ui.browse.SearchScreen()
            Screen.Settings -> com.parcstream.tv.ui.settings.SettingsScreen()
            Screen.Addons -> com.parcstream.tv.ui.addons.AddonsScreen()
            Screen.NewThisWeek -> com.parcstream.tv.ui.browse.NewThisWeekScreen()
            Screen.Profiles -> com.parcstream.tv.ui.profiles.ProfilesScreen()
            is Screen.Person -> com.parcstream.tv.ui.details.PersonScreen(screen)
            Screen.Login -> com.parcstream.tv.ui.login.LoginScreen(onDone = { nav.open(Screen.Home) })
            is Screen.Details -> com.parcstream.tv.ui.details.DetailsScreen(screen)
            is Screen.Streams -> com.parcstream.tv.ui.streams.StreamsScreen(screen)
            is Screen.Player -> com.parcstream.tv.ui.player.PlayerScreen(screen)
        }
      }
    }
    model.menu?.let { menu -> com.parcstream.tv.ui.components.ActionMenuOverlay(menu) { model.menu = null } }
    }
}
