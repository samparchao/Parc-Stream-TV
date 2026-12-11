package com.parcstream.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.parcstream.tv.data.People
import com.parcstream.tv.data.PersonInfo
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type

data class CastMember(val name: String, val role: String?, val photo: String? = null)

/** Netflix-style "Cast": round photos with names. People without a photo get their initials. */
@Composable
fun CastRow(people: List<CastMember>, modifier: Modifier = Modifier, onClick: (CastMember) -> Unit) {
    Column(modifier) {
        Text("Cast and crew", style = Type.rowTitle, color = Parc.Text, modifier = Modifier.padding(start = ScreenPadding, bottom = 6.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(people, key = { it.name + it.role }) { person -> CastTile(person) { onClick(person) } }
        }
    }
}

@Composable
fun Avatar(name: String, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, photo: String? = null) {
    // A photo from the add-on is used as is; Wikipedia is only asked when there is none.
    val info by produceState<PersonInfo?>(null, name, photo) { value = if (photo.isNullOrBlank()) People.info(name) else null }
    Box(modifier.size(size).clip(CircleShape).background(Parc.SurfaceHigh), contentAlignment = Alignment.Center) {
        val initials = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }.uppercase()
        Text(initials, style = Type.title, color = Parc.TextMuted)
        (photo?.takeIf { it.isNotBlank() } ?: info?.photo)?.let {
            AsyncImage(model = it, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun CastTile(person: CastMember, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent, focusedContainerColor = Parc.Surface),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        border = ClickableSurfaceDefaults.border(focusedBorder = FocusBorder),
    ) {
        Column(Modifier.width(112.dp).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(person.name, 84.dp, photo = person.photo)
            Text(person.name, style = Type.small, color = Parc.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            person.role?.let { Text(it, style = Type.small, color = Parc.TextMuted, maxLines = 1) }
        }
    }
}
