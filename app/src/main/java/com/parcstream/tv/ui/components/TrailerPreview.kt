package com.parcstream.tv.ui.components

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/** What happened the last time a trailer was tried; shown in Settings so a failure can be explained. */
object TrailerStatus {
    @Volatile var last: String = "Not tried yet"
}

/**
 * A silent, looping trailer (YouTube's embedded player) behind the hero. It reports back only
 * once the video is really playing, so a blocked or unavailable trailer never shows an error
 * screen; [onFailed] is called instead (so the next trailer can be tried) and the artwork stays.
 * The view never takes focus, so the remote keeps driving the rows. [alpha] is applied to the view
 * itself: a Compose graphics layer can hide a WebView's video surface on some TVs.
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
fun TrailerPreview(
    ytId: String,
    onPlaying: () -> Unit,
    onFailed: (String) -> Unit,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    val playing = rememberUpdatedState(onPlaying)
    val failed = rememberUpdatedState(onFailed)
    AndroidView(
        modifier = modifier,
        update = { it.alpha = alpha },
        factory = { context ->
            WebView(context).apply {
                isFocusable = false
                isFocusableInTouchMode = false
                setBackgroundColor(Color.TRANSPARENT)
                this.alpha = 0f
                settings.javaScriptEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun onReceivedError(view: WebView, request: android.webkit.WebResourceRequest, error: android.webkit.WebResourceError) {
                        if (request.isForMainFrame) post { failed.value("page error ${error.errorCode}") }
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                        if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) TrailerStatus.last = "script: ${m.message().take(80)}"
                        return true
                    }
                }
                addJavascriptInterface(object {
                    @JavascriptInterface fun playing() { post { playing.value() } }
                    @JavascriptInterface fun failed(reason: String) { post { failed.value(reason) } }
                }, "ParcTrailer")
                // The page must look like youtube.com, or the embed refuses to play (error 153).
                val html = """
                    <html><body style="margin:0;background:#000;overflow:hidden">
                    <div id="p"></div>
                    <style>#p{position:absolute;left:-2%;top:-6%;width:104%;height:112%;border:0}</style>
                    <script src="https://www.youtube.com/iframe_api"></script>
                    <script>
                    var t = setTimeout(function () { ParcTrailer.failed('no start after 12 s'); }, 12000);
                    function onYouTubeIframeAPIReady() {
                      new YT.Player('p', {
                        videoId: '$ytId',
                        playerVars: { autoplay: 1, mute: 1, controls: 0, modestbranding: 1, playsinline: 1, rel: 0,
                                      loop: 1, playlist: '$ytId', disablekb: 1, iv_load_policy: 3, fs: 0,
                                      origin: 'https://www.youtube.com' },
                        events: {
                          onReady: function (e) { e.target.mute(); e.target.playVideo(); },
                          onStateChange: function (e) { if (e.data === 1) { clearTimeout(t); ParcTrailer.playing(); } },
                          onError: function (e) { clearTimeout(t); ParcTrailer.failed('YouTube error ' + e.data); }
                        }
                      });
                    }
                    </script></body></html>
                """.trimIndent()
                loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.removeJavascriptInterface("ParcTrailer"); it.destroy() },
    )
}
