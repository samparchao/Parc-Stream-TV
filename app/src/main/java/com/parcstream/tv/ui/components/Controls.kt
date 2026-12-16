package com.parcstream.tv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type
import kotlin.math.abs

/** White main action (Play) or grey secondary action, as in the mockup. Focus = white ring and a small lift. */
@Composable
fun ParcButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(40.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) Parc.Focus else Parc.SurfaceHigh,
            contentColor = if (primary) Parc.OnFocus else Parc.Text,
            focusedContainerColor = Parc.Focus,
            focusedContentColor = Parc.OnFocus,
            disabledContainerColor = Parc.Surface,
            disabledContentColor = Parc.TextDim,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, Parc.Focus), inset = (-4).dp, shape = RoundedCornerShape(11.dp)),
        ),
        glow = ClickableSurfaceDefaults.glow(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp).height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = Type.button)
        }
    }
}

/** A row in a settings-style list: label, description and a value or switch on the right. */
@Composable
fun SettingRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    value: String? = null,
    checked: Boolean? = null,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Parc.Surface,
            contentColor = Parc.Text,
            focusedContainerColor = Parc.Focus,
            focusedContentColor = Parc.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                Text(label, style = Type.label)
                if (description != null) {
                    Text(description, style = Type.body, color = androidx.tv.material3.LocalContentColor.current.copy(alpha = 0.7f))
                }
            }
            if (value != null) {
                Spacer(Modifier.width(16.dp))
                Text(value, style = Type.bodyStrong)
            }
            if (checked != null) {
                Spacer(Modifier.width(16.dp))
                Switch(checked)
            }
        }
    }
}

@Composable
private fun Switch(checked: Boolean) {
    val track = if (checked) Parc.Accent else Color(0x55FFFFFF)
    Box(
        Modifier.size(width = 40.dp, height = 22.dp).clip(RoundedCornerShape(11.dp)).background(track),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.padding(3.dp).size(16.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            if (checked) Icon(Icons.Filled.Check, null, tint = Parc.OnAccent, modifier = Modifier.size(12.dp))
        }
    }
}

/** A thin amber progress strip. */
@Composable
fun ProgressStrip(progress: Float, modifier: Modifier = Modifier, height: Dp = 3.dp) {
    Box(modifier.fillMaxWidth().height(height).background(Color(0x40FFFFFF))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(height).background(Parc.Accent))
    }
}

@Composable
fun Badge(text: String, modifier: Modifier = Modifier, accent: Boolean = false) {
    Box(
        modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (accent) Parc.Accent else Color(0x33FFFFFF))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text, style = Type.small, color = if (accent) Parc.OnAccent else Parc.Text)
    }
}

@Composable
fun CenterMessage(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = Type.body, color = Parc.TextMuted)
    }
}

/**
 * TV-style scrolling: the focused item is kept [offsetFraction] of the way into the
 * list (near the start), so the list moves and focus stays put, like Netflix.
 */
@OptIn(ExperimentalFoundationApi::class)
class PivotBringIntoViewSpec(private val offsetPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val target = offsetPx.coerceAtMost(containerSize - size).coerceAtLeast(0f)
        val distance = offset - target
        // Ignore sub-pixel nudges so focus changes don't jitter the list.
        return if (abs(distance) < 1f) 0f else distance
    }
}

@Composable
fun LoadingDots(modifier: Modifier = Modifier) {
    Text("Loading…", style = Type.body, color = Parc.TextMuted, modifier = modifier)
}

/** An obvious "seen it" mark: an amber disc with a dark eye. */
@Composable
fun WatchedBadge(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 26.dp) {
    androidx.compose.foundation.Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(Parc.Accent)
        val eye = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.18f, h * 0.5f)
            quadraticBezierTo(w * 0.5f, h * 0.18f, w * 0.82f, h * 0.5f)
            quadraticBezierTo(w * 0.5f, h * 0.82f, w * 0.18f, h * 0.5f)
            close()
        }
        drawPath(eye, Parc.OnAccent)
        drawCircle(Parc.Accent, radius = w * 0.14f, center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.5f))
        drawCircle(Parc.OnAccent, radius = w * 0.07f, center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.5f))
    }
}

/**
 * A single-line text box styled like the sign-in fields. Moving the remote over it only highlights it;
 * the keyboard opens when you press OK, and closing it (Done, or moving away) puts you back on the box.
 */
@Composable
fun TextBox(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, onDone: () -> Unit = {}) {
    var editing by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val boxFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val fieldFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var wasEditing by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(editing) {
        if (editing) {
            wasEditing = true
            runCatching { fieldFocus.requestFocus() }
        } else if (wasEditing) {
            wasEditing = false
            runCatching { boxFocus.requestFocus() }
        }
    }
    val shape = RoundedCornerShape(10.dp)
    if (!editing) {
        Surface(
            onClick = { editing = true },
            modifier = modifier.focusRequester(boxFocus),
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFF0F0F11), focusedContainerColor = Color(0xFF0F0F11)),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(2.dp, Color(0x22FFFFFF)), shape = shape),
                focusedBorder = Border(BorderStroke(2.dp, Parc.Accent), shape = shape),
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        ) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (value.isEmpty()) Text(hint, style = Type.label, color = Parc.TextDim)
                else Text(value, style = Type.label, color = Parc.Text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    } else {
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = Type.label.copy(color = Parc.Text),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Parc.Accent),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { editing = false; onDone() }),
            modifier = modifier.focusRequester(fieldFocus).onFocusChanged {
                if (it.isFocused) focused = true else if (focused) { focused = false; editing = false }
            },
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth()
                        .background(Color(0xFF0F0F11), shape)
                        .border(2.dp, Parc.Accent, shape)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    if (value.isEmpty()) Text(hint, style = Type.label, color = Parc.TextDim)
                    inner()
                }
            },
        )
    }
}
