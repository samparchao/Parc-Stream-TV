package com.parcstream.tv.ui.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.parcstream.tv.data.Prefs
import com.parcstream.tv.data.Profile
import com.parcstream.tv.ui.app
import com.parcstream.tv.ui.components.Logo
import com.parcstream.tv.ui.components.ParcButton
import com.parcstream.tv.ui.components.TextBox
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.Color as C

/** "Who's watching?": pick a profile, add one, or manage them. */
@Composable
fun ProfilesScreen() {
    val app = app()
    val profiles = app.parc.profiles
    var list by remember { mutableStateOf(profiles.all) }
    var managing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Profile?>(null) }
    var adding by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    BackHandler(enabled = editing != null || adding) { editing = null; adding = false }

    Box(Modifier.fillMaxSize().background(Parc.Background)) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Logo(height = 30.dp)
            Spacer(Modifier.height(28.dp))
            Text(if (managing) "Manage profiles" else "Who's watching?", style = Type.title, color = Parc.Text)
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                list.forEachIndexed { index, profile ->
                    Avatar(
                        profile,
                        active = profile.id == profiles.activeId,
                        modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                        onClick = {
                            if (managing) editing = profile
                            else if (profile.id == profiles.activeId) {
                                app.parc.profileChosen = true
                                if (app.navigator.stack.size > 1) app.navigator.back() else app.navigator.open(com.parcstream.tv.ui.Screen.Home)
                            } else app.switchProfile(profile.id)
                        },
                    )
                }
                if (list.size < 6) AddTile { adding = true }
            }
            Spacer(Modifier.height(36.dp))
            ParcButton(if (managing) "Done" else "Manage profiles", { managing = !managing })
        }

        editing?.let { profile ->
            Panel("Edit ${profile.name}") {
                var name by remember { mutableStateOf(profile.name) }
                TextBox(name, { name = it }, "Name", Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ParcButton("Save", {
                        profiles.rename(profile.id, name); list = profiles.all; editing = null
                    }, primary = true)
                    if (list.size > 1) ParcButton("Delete profile", {
                        val wasActive = profile.id == profiles.activeId
                        app.parc.deleteProfile(profile.id)
                        list = profiles.all
                        editing = null
                        if (wasActive) app.switchProfile(profiles.activeId)
                    })
                    ParcButton("Cancel", { editing = null })
                }
                Spacer(Modifier.height(10.dp))
                Text("Deleting a profile removes its settings and saved tracks from this TV. It never touches a Stremio account.", style = Type.small, color = Parc.TextMuted)
            }
        }

        if (adding) {
            Panel("New profile") {
                var name by remember { mutableStateOf("") }
                val current = app.repository.session.value
                TextBox(name, { name = it }, "Name", Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ParcButton("Sign in with their own Stremio account", {
                        val p = profiles.add(name); app.switchProfile(p.id)
                    }, primary = true, modifier = Modifier.fillMaxWidth())
                    if (current != null) {
                        ParcButton("Share ${profiles.active.name}'s account (same list)", {
                            val p = profiles.add(name)
                            Prefs(app.context, profiles.storeName(p.id)).session = current
                            app.switchProfile(p.id)
                        }, modifier = Modifier.fillMaxWidth())
                    }
                    ParcButton("Cancel", { adding = false }, modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Each profile keeps its own settings, language and remembered audio and subtitles. A profile with its own account also has its own list and Continue watching.",
                    style = Type.small, color = Parc.TextMuted,
                )
            }
        }
    }
}

@Composable
private fun Panel(title: String, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(460.dp).background(Parc.Surface, RoundedCornerShape(14.dp)).padding(28.dp)) {
            Text(title, style = Type.title, color = Parc.Text)
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

@Composable
private fun Avatar(profile: Profile, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            modifier = modifier.size(112.dp),
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = C(profile.color), focusedContainerColor = C(profile.color)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
            border = ClickableSurfaceDefaults.border(focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.dp, Parc.Text), shape = CircleShape)),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(profile.name.take(1).uppercase(), style = Type.title.copy(fontSize = androidx.compose.ui.unit.TextUnit(44f, androidx.compose.ui.unit.TextUnitType.Sp)), color = C(0xFF0F0F11))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(profile.name, style = Type.label, color = if (active) Parc.Text else Parc.TextMuted)
    }
}

@Composable
private fun AddTile(onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(112.dp),
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = Parc.Surface, focusedContainerColor = Parc.Focus),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("+", style = Type.title, color = Parc.Text) }
        }
        Spacer(Modifier.height(10.dp))
        Text("Add profile", style = Type.label, color = Parc.TextMuted)
    }
}
