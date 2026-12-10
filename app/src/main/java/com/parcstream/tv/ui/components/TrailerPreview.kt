package com.parcstream.tv.ui.components

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * A silent, looping trailer (YouTube's embedded player) behind the hero. It reports back only
 * once the video is really playing, so a blocked or unavailable trailer never shows an error
 * screen; the artwork just stays. The view never takes focus, so the remote keeps driving the rows.
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
fun TrailerPreview(ytId: String, onPlaying: () -> Unit, modifier: Modifier = Modifier) {
    val playing = rememberUpdatedState(onPlaying)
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
                webViewClient = WebViewClient()
                addJavascriptInterface(object {
                    @JavascriptInterface fun playing() { post { playing.value() } }
                }, "ParcTrailer")
                val html = """
                    <html><body style="margin:0;background:#000;overflow:hidden">
                    <div id="p"></div>
                    <style>#p{position:absolute;left:-2%;top:-6%;width:104%;height:112%;border:0}</style>
                    <script src="https://www.youtube.com/iframe_api"></script>
                    <script>
                    function onYouTubeIframeAPIReady() {
                      new YT.Player('p', {
                        videoId: '$ytId', host: 'https://www.youtube-nocookie.com',
                        playerVars: { autoplay: 1, mute: 1, controls: 0, modestbranding: 1, playsinline: 1, rel: 0,
                                      loop: 1, playlist: '$ytId', disablekb: 1, iv_load_policy: 3, fs: 0 },
                        events: {
                          onReady: function (e) { e.target.mute(); e.target.playVideo(); },
                          onStateChange: function (e) { if (e.data === 1) ParcTrailer.playing(); }
                        }
                      });
                    }
                    </script></body></html>
                """.trimIndent()
                loadDataWithBaseURL("https://www.youtube-nocookie.com", html, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.removeJavascriptInterface("ParcTrailer"); it.destroy() },
    )
}
