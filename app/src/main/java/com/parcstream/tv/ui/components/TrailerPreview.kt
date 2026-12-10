package com.parcstream.tv.ui.components

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * A silent, looping trailer (YouTube's embedded player) that fades in behind the hero.
 * The view never takes focus, so the remote keeps driving the rows.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TrailerPreview(ytId: String, onLoaded: () -> Unit, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                isFocusable = false
                isFocusableInTouchMode = false
                setBackgroundColor(Color.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) = onLoaded()
                }
                val src = "https://www.youtube-nocookie.com/embed/$ytId?autoplay=1&mute=1&controls=0&modestbranding=1" +
                    "&playsinline=1&rel=0&loop=1&playlist=$ytId&disablekb=1&iv_load_policy=3"
                val html = "<html><body style=\"margin:0;background:#000;overflow:hidden\">" +
                    "<iframe src=\"$src\" style=\"border:0;position:absolute;inset:-6% -2%;width:104%;height:112%\" " +
                    "allow=\"autoplay; encrypted-media\"></iframe></body></html>"
                loadDataWithBaseURL("https://www.youtube-nocookie.com", html, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.destroy() },
    )
}
