package com.parcstream.tv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.parcstream.tv.ui.ActionMenu
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type

/** Centre-screen list of actions. Back closes it. */
@Composable
fun ActionMenuOverlay(menu: ActionMenu, onClose: () -> Unit) {
    val first = remember(menu) { FocusRequester() }
    LaunchedEffect(menu) { kotlinx.coroutines.delay(60); runCatching { first.requestFocus() } }
    BackHandler { onClose() }
    Box(Modifier.fillMaxSize().background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(420.dp).background(Parc.Surface, RoundedCornerShape(14.dp)).padding(24.dp)) {
            Text(menu.title, style = Type.title, color = Parc.Text, maxLines = 2)
            menu.subtitle?.let { Text(it, style = Type.small, color = Parc.Accent) }
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                menu.actions.forEachIndexed { i, action ->
                    ParcButton(action.label, action.run, Modifier.fillMaxWidth().then(if (i == 0) Modifier.focusRequester(first) else Modifier))
                }
            }
        }
    }
}
