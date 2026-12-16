package com.parcstream.tv.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.parcstream.tv.data.MetaPreview
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type

/**
 * The backdrop: artwork on the right that fades into the black on the left and
 * at the bottom, cross-fading when the focused title changes.
 */
@Composable
fun HeroBackdrop(
    imageUrl: String?,
    modifier: Modifier = Modifier,
    height: Dp = 360.dp,
    startFraction: Float = 0.22f,
    /** Drawn over the artwork but under the fades, e.g. the trailer. */
    overlay: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxWidth().height(height)) {
        val left = maxWidth * startFraction
        Box(Modifier.padding(start = left).fillMaxSize().clipToBounds()) {
            Crossfade(targetState = imageUrl, animationSpec = tween(450), label = "backdrop") { url ->
                if (url != null) {
                    // A slow drift (a few percent over 24 s) on the GPU layer, like the mockup.
                    val drift by rememberInfiniteTransition(label = "drift").animateFloat(
                        initialValue = 0f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Reverse),
                        label = "driftValue",
                    )
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            val s = 1.02f + 0.06f * drift
                            scaleX = s
                            scaleY = s
                            translationX = -size.width * 0.012f * drift
                        },
                    )
                }
            }
            overlay?.invoke(this)
            // Fade into the background on the left and at the bottom.
            Box(
                Modifier.fillMaxHeight().width(this@BoxWithConstraints.maxWidth * 0.4f)
                    .background(Brush.horizontalGradient(listOf(Parc.Background, Color.Transparent))),
            )
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(height * 0.45f)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Parc.Background))),
            )
            Box(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().height(70.dp)
                    .background(Brush.verticalGradient(listOf(Color(0x990F0F11), Color.Transparent))),
            )
        }
    }
}

/** Tag line, title, facts and description. [compact] shortens the description to one line and hides the buttons while browsing rows. */
@Composable
fun HeroText(
    meta: MetaPreview,
    tag: String?,
    qualityBadge: String?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    buttons: (@Composable () -> Unit)? = null,
) {
    // The text fades and slides up whenever the focused title changes.
    AnimatedContent(
        targetState = meta,
        contentKey = { it.id },
        transitionSpec = {
            (fadeIn(tween(320, delayMillis = 90)) + slideInVertically(tween(320, delayMillis = 90)) { it / 8 }) togetherWith
                fadeOut(tween(110)) using SizeTransform(clip = false) { _, _ -> androidx.compose.animation.core.snap() }
        },
        modifier = modifier,
        label = "heroText",
    ) { meta ->
    Column(Modifier.widthIn(max = 430.dp)) {
        if (tag != null) {
            Text(tag.uppercase(), style = Type.tag, color = Parc.Accent, modifier = Modifier.padding(bottom = 6.dp))
        }
        Text(meta.name, style = Type.hero, color = Parc.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        // Rating and description stay visible on every row; only the buttons fold away while browsing.
        Facts(meta, qualityBadge, Modifier.padding(top = 8.dp))
        meta.description?.let {
            Text(
                it,
                style = Type.body,
                color = Color(0xD9FFFFFF),
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (buttons != null) {
            AnimatedVisibility(
                visible = !compact,
                enter = fadeIn(tween(200)) + expandVertically(tween(250)),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(250)),
            ) { Box(Modifier.padding(top = 16.dp)) { buttons() } }
        }
    }
    }
}

@Composable
fun Facts(meta: MetaPreview, qualityBadge: String?, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        meta.imdbRating?.takeIf { it.isNotBlank() }?.let { Text("IMDb $it", style = Type.bodyStrong, color = Color(0xFFF5C518)) }
        val app = com.parcstream.tv.ui.app()
        val key = app.repository.prefs.settings.collectAsState().value.omdbKey
        val scores by produceState<com.parcstream.tv.data.Scores?>(null, meta.id, key) { value = app.repository.ratings.scores(meta.id, key) }
        scores?.rottenTomatoes?.let { rt ->
            val fresh = rt.removeSuffix("%").toIntOrNull()?.let { it >= 60 } ?: true
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(12.dp).background(if (fresh) Color(0xFFFA320A) else Color(0xFF6FAE3F), androidx.compose.foundation.shape.CircleShape))
                Text(rt, style = Type.bodyStrong, color = Parc.Text)
            }
        }
        val mdbKey = app.repository.prefs.settings.collectAsState().value.mdblistKey
        val mdb by produceState<com.parcstream.tv.data.MdbScores?>(null, meta.id, mdbKey) { value = app.repository.mdblist.scores(meta.id, mdbKey) }
        (scores?.metacritic ?: mdb?.metacritic)?.let { Text("Metacritic $it", style = Type.body, color = Parc.TextMuted) }
        mdb?.letterboxd?.let { Text("Letterboxd $it", style = Type.body, color = Parc.TextMuted) }
        meta.year?.let { Text(it, style = Type.body, color = Parc.TextMuted) }
        meta.runtime?.takeIf { it.isNotBlank() }?.let { Text(it, style = Type.body, color = Parc.TextMuted) }
        meta.genres?.take(2)?.takeIf { it.isNotEmpty() }?.let {
            Text(it.joinToString(", "), style = Type.body, color = Parc.TextMuted, maxLines = 1)
        }
        if (qualityBadge != null) Badge(qualityBadge)
    }
}

fun qualityBadge(maxQuality: Int) = when (maxQuality) {
    2160 -> "4K"
    720 -> "720p"
    else -> "1080p"
}
