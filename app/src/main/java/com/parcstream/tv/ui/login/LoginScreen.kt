package com.parcstream.tv.ui.login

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

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.width(420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Logo()
            Spacer(Modifier.height(18.dp))
            Text("Sign in with your Stremio account", style = Type.title, color = Parc.Text)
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
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ParcButton(if (busy) "Signing in…" else "Sign in", onClick = ::submit, primary = true, enabled = !busy, modifier = Modifier.width(260.dp))
                ParcButton("Continue without an account", onClick = onDone, modifier = Modifier.width(260.dp))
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
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = Type.label.copy(color = Parc.Text),
        cursorBrush = SolidColor(Parc.Accent),
        visualTransformation = transformation,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onNext = { onImeAction() }, onDone = { onImeAction() }),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().background(Parc.Surface, RoundedCornerShape(10.dp)).padding(horizontal = 16.dp, vertical = 12.dp)) {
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
