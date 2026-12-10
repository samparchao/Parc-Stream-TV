package com.parcstream.tv.ui.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.parcstream.tv.data.MetaPreview
import com.parcstream.tv.data.People
import com.parcstream.tv.data.PersonInfo
import com.parcstream.tv.ui.Screen
import com.parcstream.tv.ui.app
import com.parcstream.tv.ui.components.Avatar
import com.parcstream.tv.ui.components.CardRow
import com.parcstream.tv.ui.components.CenterMessage
import com.parcstream.tv.ui.components.PosterCard
import com.parcstream.tv.ui.components.ScreenPadding
import com.parcstream.tv.ui.components.TopBar
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** A person's page: who they are, and the films and shows the add-ons find for them. */
@Composable
fun PersonScreen(screen: Screen.Person) {
    val app = app()
    val repo = app.repository
    val addons by repo.addons.collectAsState()
    val seen by repo.seen.collectAsState()
    val info by produceState<PersonInfo?>(null, screen.name) { value = People.info(screen.name) }
    val credits by produceState<List<Pair<String, List<MetaPreview>>>?>(null, screen.name, addons) {
        val sources = addons.flatMap { addon ->
            addon.manifest.catalogs.filter { it.supportsSearch && (it.type == "movie" || it.type == "series") }.map { addon to it }
        }
        val found = coroutineScope {
            sources.map { (addon, catalog) ->
                async {
                    catalog.type to runCatching { repo.catalogs.catalog(addon, catalog.type, catalog.id, mapOf("search" to screen.name)) }.getOrDefault(emptyList())
                }
            }.map { it.await() }
        }
        value = listOf("Films" to "movie", "Shows" to "series").map { (title, type) ->
            title to found.filter { it.first == type }.flatMap { it.second }.distinctBy { it.id }
                .sortedByDescending { it.year?.toIntOrNull() ?: 0 }
        }.filter { it.second.isNotEmpty() }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Screen.Home, onOpen = app.navigator::open)
        Row(Modifier.padding(horizontal = ScreenPadding, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Avatar(screen.name, 132.dp)
            Column(Modifier.fillMaxWidth(0.7f)) {
                Text(screen.name, style = Type.title, color = Parc.Text)
                info?.description?.let { Text(it.replaceFirstChar { c -> c.uppercase() }, style = Type.label, color = Parc.Accent) }
                info?.summary?.let { Text(it, style = Type.body, color = Parc.TextMuted, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
            }
        }
        val list = credits
        when {
            list == null -> CenterMessage("Finding ${screen.name}’s titles…")
            list.isEmpty() -> CenterMessage("Your add-ons didn’t find anything for ${screen.name}.")
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 120.dp)) {
                list.forEach { (title, items) ->
                    item(key = title) {
                        CardRow(title = "$title · ${items.size}", items = items, key = { it.id }, modifier = Modifier.padding(bottom = 10.dp)) { meta ->
                            PosterCard(meta, onClick = { app.navigator.open(Screen.Details(meta)) }, watched = meta.id in seen)
                        }
                    }
                }
            }
        }
    }
}

@Suppress("unused")
private val keepWidth = Modifier.width(1.dp)
