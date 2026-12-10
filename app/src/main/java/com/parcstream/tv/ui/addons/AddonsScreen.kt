package com.parcstream.tv.ui.addons

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.parcstream.tv.data.Addon
import com.parcstream.tv.ui.app
import com.parcstream.tv.ui.components.ParcButton
import com.parcstream.tv.ui.components.ScreenPadding
import com.parcstream.tv.ui.components.SettingRow
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type
import kotlinx.coroutines.launch

/**
 * The add-on manager: reorder, see the address of, remove, and add add-ons by link.
 * Earlier add-ons are asked first, which is also the order streams are listed in.
 */
@Composable
fun AddonsScreen() {
    val app = app()
    val repo = app.repository
    val addons by repo.addons.collectAsState()
    val session by repo.session.collectAsState()
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<Addon?>(null) }
    var link by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showAddress by remember { mutableStateOf(false) }

    BackHandler { if (selected != null) { selected = null; showAddress = false } else app.navigator.back() }

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { block() }.onFailure { message = it.message ?: "That didn't work. Check the link and your connection." }
            busy = false
        }
    }

    Row(Modifier.fillMaxSize().padding(start = ScreenPadding, top = 28.dp, end = ScreenPadding)) {
        Column(Modifier.weight(1.2f).fillMaxHeight()) {
            Text("Add-ons", style = Type.title, color = Parc.Text)
            Text(
                if (session != null) "Changes are saved to your Stremio account." else "Saved on this TV. Sign in to use your account's add-ons.",
                style = Type.body, color = Parc.TextMuted, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
            )
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(addons, key = { it.transportUrl }) { addon ->
                    val index = addons.indexOf(addon)
                    SettingRow(
                        "${index + 1}. ${addon.manifest.name.ifBlank { addon.manifest.id }}",
                        onClick = { selected = addon; showAddress = false },
                        description = addon.manifest.description?.take(90),
                        value = if (selected?.transportUrl == addon.transportUrl) "Selected" else null,
                    )
                }
            }
        }
        Spacer(Modifier.width(24.dp))
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val addon = selected
            if (addon == null) {
                Text("Add an add-on", style = Type.rowTitle, color = Parc.Text)
                Text("Paste or type the add-on's link (it ends in manifest.json, or starts with stremio://).", style = Type.body, color = Parc.TextMuted)
                BasicTextField(
                    value = link,
                    onValueChange = { link = it },
                    singleLine = true,
                    textStyle = Type.label.copy(color = Parc.Text),
                    cursorBrush = SolidColor(Parc.Accent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { run { repo.installAddon(link); link = ""; message = "Installed." } }),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxWidth().background(Parc.Surface, RoundedCornerShape(10.dp)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                            if (link.isEmpty()) Text("https://…/manifest.json", style = Type.label, color = Parc.TextDim)
                            inner()
                        }
                    },
                )
                ParcButton(if (busy) "Working…" else "Install", onClick = {
                    if (link.isNotBlank()) run { repo.installAddon(link); link = ""; message = "Installed." }
                }, primary = true, enabled = !busy)
            } else {
                Text(addon.manifest.name.ifBlank { addon.manifest.id }, style = Type.rowTitle, color = Parc.Text)
                Text("Version ${addon.manifest.version}", style = Type.small, color = Parc.TextMuted)
                val index = addons.indexOf(addon)
                ParcButton("Move up", onClick = { run { repo.moveAddon(addon, -1) } }, enabled = !busy && index > 0)
                ParcButton("Move down", onClick = { run { repo.moveAddon(addon, 1) } }, enabled = !busy && index in 0 until addons.lastIndex)
                ParcButton(if (showAddress) "Hide address" else "Show address and settings", onClick = { showAddress = !showAddress })
                if (showAddress) {
                    Text(addon.transportUrl, style = Type.small, color = Parc.TextMuted)
                    Text("To change its settings, open ${addon.base}/configure on your phone or computer and install the new link here.", style = Type.small, color = Parc.TextDim)
                }
                ParcButton(
                    if (addon.flags.protected) "Built in, can't be removed" else "Remove",
                    onClick = { run { repo.uninstallAddon(addon); selected = null; message = "Removed ${addon.manifest.name}." } },
                    enabled = !busy && !addon.flags.protected,
                )
                ParcButton("Done", onClick = { selected = null; showAddress = false })
            }
            message?.let { Text(it, style = Type.body, color = Parc.Accent) }
        }
    }
}
