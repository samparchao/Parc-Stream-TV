package com.parcstream.tv.ui.login

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.parcstream.tv.ui.components.Logo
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.parcstream.tv.ui.Screen
import com.parcstream.tv.ui.app
import com.parcstream.tv.ui.components.Logo
import com.parcstream.tv.ui.components.ParcButton
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type
import kotlinx.coroutines.launch

/** Sign in with the Stremio account that already has your debrid add-ons, or keep going as a guest. */
@Composable
fun LoginScreen(onDone: () -> Unit) {
    val app = app()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (busy || email.isBlank() || password.isEmpty()) return
        busy = true
        error = null
        scope.launch {
            runCatching { app.repository.login(email, password) }
                .onSuccess { onDone() }
                .onFailure { error = explain(it) }
            busy = false
        }
    }

    // Slow-moving amber glow and fine diagonal lines behind everything, like the banner art.
    val drift by androidx.compose.animation.core.rememberInfiniteTransition(label = "glow").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(14_000, easing = androidx.compose.animation.core.LinearEasing),
            androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "glowDrift",
    )
    val enter = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        enter.animateTo(1f, androidx.compose.animation.core.tween(600, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Parc.Background)
            .drawBehind {
                val cx = size.width * (0.25f + 0.5f * drift)
                drawRect(
                    Brush.radialGradient(
                        listOf(Color(0x40F5B640), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(cx, size.height * 0.15f),
                        radius = size.width * 0.55f,
                    ),
                )
                val step = 46.dp.toPx()
                var x = -size.height
                while (x < size.width) {
                    drawLine(Color(0x0DFFFFFF), androidx.compose.ui.geometry.Offset(x, size.height), androidx.compose.ui.geometry.Offset(x + size.height, 0f), 1.dp.toPx())
                    x += step
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.width(460.dp).graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * 28.dp.toPx() },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Logo(height = 58.dp)
            Spacer(Modifier.height(10.dp))
            Text("Everything you watch, one remote away.", style = Type.body, color = Parc.TextMuted)
            Spacer(Modifier.height(26.dp))
            Column(
                Modifier.fillMaxWidth().background(Color(0xE61B1B1F), RoundedCornerShape(18.dp)).padding(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Sign in with Stremio", style = Type.title, color = Parc.Text)
                Text(
                    "Your add-ons, debrid settings and Continue watching come with it.",
                    style = Type.body, color = Parc.TextMuted, modifier = Modifier.padding(top = 4.dp, bottom = 18.dp),
                )
                Field("Email", email, { email = it }, KeyboardType.Email, ImeAction.Next, VisualTransformation.None) { focus.moveFocus(FocusDirection.Down) }
                Spacer(Modifier.height(10.dp))
                Field("Password", password, { password = it }, KeyboardType.Password, ImeAction.Done, PasswordVisualTransformation()) { submit() }
                if (error != null) {
                    Text(error!!, style = Type.body, color = Parc.Danger, modifier = Modifier.padding(top = 10.dp))
                }
                Spacer(Modifier.height(18.dp))
                ParcButton(if (busy) "Signing in…" else "Sign in", onClick = ::submit, primary = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                ParcButton("Continue without an account", onClick = onDone, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Field(
    hint: String,
    value: String,
    onChange: (String) -> Unit,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    transformation: VisualTransformation,
    onImeAction: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = Type.label.copy(color = Parc.Text),
        cursorBrush = SolidColor(Parc.Accent),
        visualTransformation = transformation,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onNext = { onImeAction() }, onDone = { onImeAction() }),
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth()
                    .background(Color(0xFF0F0F11), RoundedCornerShape(10.dp))
                    .border(2.dp, if (focused) Parc.Accent else Color(0x22FFFFFF), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                if (value.isEmpty()) Text(hint, style = Type.label, color = Parc.TextDim)
                inner()
            }
        },
    )
}

@Suppress("unused")
private val keepScreenImport = Screen.Login

/** Says what actually went wrong, so a failed sign-in can be fixed instead of guessed at. */
private fun explain(error: Throwable): String = when (error) {
    is com.parcstream.tv.data.StremioApiException -> error.message ?: "Stremio refused the sign-in."
    is java.net.UnknownHostException -> "Can't reach Stremio (api.strem.io). Check the TV's Wi-Fi and DNS."
    is javax.net.ssl.SSLException -> "Secure connection to Stremio failed. Check the TV's date and time in Settings."
    is java.net.SocketTimeoutException -> "Stremio took too long to answer. Try again."
    is com.parcstream.tv.data.HttpException -> "Stremio answered with an error (${error.code}). Try again in a minute."
    is kotlinx.serialization.SerializationException, is IllegalArgumentException -> "Stremio sent an answer the app couldn't read (${error.javaClass.simpleName})."
    else -> "Couldn't sign in: ${error.javaClass.simpleName}${error.message?.let { " – $it" } ?: ""}"
}
