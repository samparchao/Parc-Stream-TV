package com.parcstream.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.parcstream.tv.ui.Screen
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type

private val TABS = listOf(Screen.Home to "Home", Screen.Movies to "Movies", Screen.Series to "Series", Screen.NewThisWeek to "New", Screen.MyList to "My List")

/** Logo, text tabs with an amber underline on the current one, search and settings on the right. */
@Composable
fun TopBar(current: Screen, onOpen: (Screen) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(56.dp).padding(horizontal = ScreenPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Logo()
        Spacer(Modifier.width(30.dp))
        TABS.forEach { (screen, label) ->
            TabItem(label, selected = current == screen, onClick = { onOpen(screen) })
            Spacer(Modifier.width(6.dp))
        }
        Spacer(Modifier.weight(1f))
        IconTab(Icons.Filled.Search, "Search", selected = current == Screen.Search) { onOpen(Screen.Search) }
        Spacer(Modifier.width(8.dp))
        // A dot means a newer version is waiting (the popup was skipped or has not been answered).
        val update by com.parcstream.tv.ui.app().updater.state.collectAsState()
        IconTab(Icons.Filled.Settings, "Settings", selected = current == Screen.Settings, badge = update is com.parcstream.tv.update.UpdateState.Available) { onOpen(Screen.Settings) }
    }
}

/** The Parc Stream wordmark. */
@Composable
fun Logo(height: androidx.compose.ui.unit.Dp = 26.dp) {
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(com.parcstream.tv.R.drawable.logo_wordmark),
        contentDescription = "Parc Stream",
        modifier = Modifier.height(height),
    )
}

@Composable
private fun TabItem(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(16.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = if (selected) Parc.Text else Parc.TextMuted,
            focusedContainerColor = Parc.Focus,
            focusedContentColor = Parc.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = Type.label)
            Box(
                Modifier.padding(top = 3.dp).width(22.dp).height(2.dp)
                    .background(if (selected) Parc.Accent else Color.Transparent),
            )
        }
    }
}

@Composable
private fun IconTab(icon: ImageVector, label: String, selected: Boolean, badge: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(34.dp),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Parc.SurfaceHigh else Color.Transparent,
            contentColor = Parc.Text,
            focusedContainerColor = Parc.Focus,
            focusedContentColor = Parc.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.align(Alignment.Center).size(20.dp))
        if (badge) {
            Box(Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp).size(9.dp).background(Parc.Accent, CircleShape))
        }
    }
}

@Suppress("unused")
private val TopBarSpacing = Arrangement.spacedBy(6.dp)
