package com.parcstream.tv.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.parcstream.tv.data.MdbList
import com.parcstream.tv.ui.Screen
import com.parcstream.tv.ui.app
import com.parcstream.tv.ui.components.Badge
import com.parcstream.tv.ui.components.ParcButton
import com.parcstream.tv.ui.components.ScreenPadding
import com.parcstream.tv.ui.components.TextBox
import com.parcstream.tv.ui.components.TopBar
import com.parcstream.tv.ui.home.homeRowEntries
import com.parcstream.tv.ui.home.homeSeed
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type

/** Choose which rows Home shows, in what order, and what they are called. */
@Composable
fun HomeRowsScreen() {
    val app = app()
    val repo = app.repository
    val addons by repo.addons.collectAsState()
    val library by repo.library.collectAsState()
    val layout by repo.prefs.homeLayout.collectAsState()
    val mdbKey = repo.prefs.settings.collectAsState().value.mdblistKey
    val mdbLists by produceState<List<MdbList>>(emptyList(), mdbKey) { value = repo.mdblist.lists(mdbKey).take(8) }
    val entries = remember(addons, library, mdbLists, layout.order) {
        homeRowEntries(addons, homeSeed(library), mdbLists)
            .sortedBy { (key, _) -> layout.order.indexOf(key).let { if (it < 0) Int.MAX_VALUE else it } }
    }
    var open by remember { mutableStateOf<String?>(null) }

    fun move(key: String, by: Int) {
        val keys = entries.map { it.first }.toMutableList()
        val from = keys.indexOf(key)
        val to = (from + by).coerceIn(0, keys.lastIndex)
        if (from < 0 || from == to) return
        keys.add(to, keys.removeAt(from))
        repo.prefs.updateHomeLayout { it.copy(order = keys) }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Screen.Settings, onOpen = app.navigator::open)
        LazyColumn(
            contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, top = 8.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Home rows", style = Type.title, color = Parc.Text)
                    Text("Press OK on a row to move it, hide it or give it your own name.", style = Type.body, color = Parc.TextMuted)
                }
            }
            items(entries, key = { it.first }) { (key, defaultTitle) ->
                val hidden = key in layout.hidden
                val custom = layout.names[key]
                val expanded = open == key
                Column(Modifier.fillMaxWidth().background(Parc.Surface, RoundedCornerShape(12.dp))) {
                    Surface(
                        onClick = { open = if (expanded) null else key },
                        modifier = Modifier.fillMaxWidth(),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = androidx.compose.ui.graphics.Color.Transparent,
                            contentColor = if (hidden) Parc.TextMuted else Parc.Text,
                            focusedContainerColor = Parc.Focus,
                            focusedContentColor = Parc.OnFocus,
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
                    ) {
                        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(custom ?: defaultTitle, style = Type.label)
                                if (custom != null) Text("Originally: $defaultTitle", style = Type.small, color = androidx.tv.material3.LocalContentColor.current.copy(alpha = 0.7f))
                            }
                            if (hidden) Badge("Hidden")
                        }
                    }
                    if (expanded) {
                        Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ParcButton("Move up", { move(key, -1) })
                                ParcButton("Move down", { move(key, 1) })
                                ParcButton(if (hidden) "Show" else "Hide", {
                                    repo.prefs.updateHomeLayout { it.copy(hidden = if (hidden) it.hidden - key else it.hidden + key) }
                                })
                            }
                            TextBox(
                                value = custom.orEmpty(),
                                onChange = { v -> repo.prefs.updateHomeLayout { it.copy(names = if (v.isBlank()) it.names - key else it.names + (key to v)) } },
                                hint = "Your name for this row (empty = $defaultTitle)",
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            item {
                Row(Modifier.padding(top = 10.dp)) {
                    ParcButton("Reset to default", { repo.prefs.updateHomeLayout { com.parcstream.tv.data.HomeLayout() }; open = null })
                }
            }
        }
    }
}
