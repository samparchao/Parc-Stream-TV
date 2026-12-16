package com.parcstream.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.focusable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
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
    override fun onResume() {
        super.onResume()
        // Add-ons edited on a PC show up when you come back to the app.
        (application as ParcApp).repository.syncIfStale()
    }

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
            Screen.HomeRows -> com.parcstream.tv.ui.settings.HomeRowsScreen()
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
    UpdatePrompt(nav.current)
    model.menu?.let { menu -> com.parcstream.tv.ui.components.ActionMenuOverlay(menu) { model.menu = null } }
    }
}

/** Once per new version: install it right here, or skip (the settings icon keeps a dot). Never over playback. */
@Composable
private fun UpdatePrompt(current: Screen) {
    val updater = com.parcstream.tv.ui.app().updater
    val offer by updater.prompt.collectAsState()
    val update = offer ?: return
    if (current is Screen.Player || current == Screen.Login || current == Screen.Profiles) return
    BackHandler { updater.dismissPrompt() }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xCC000000)), contentAlignment = androidx.compose.ui.Alignment.Center) {
        androidx.compose.foundation.layout.Column(
            Modifier.background(Parc.Surface, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                .padding(32.dp).focusRequester(focus).focusable(),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        ) {
            androidx.tv.material3.Text("Update available", style = com.parcstream.tv.ui.theme.Type.title, color = Parc.Text)
            androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
            androidx.tv.material3.Text("Parc Stream ${update.version} is ready to install.", style = com.parcstream.tv.ui.theme.Type.body, color = Parc.TextMuted)
            androidx.compose.foundation.layout.Spacer(Modifier.height(20.dp))
            androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                com.parcstream.tv.ui.components.ParcButton("Install now", { updater.installFromPrompt() }, primary = true)
                com.parcstream.tv.ui.components.ParcButton("Not now", { updater.dismissPrompt() })
            }
        }
    }
}
