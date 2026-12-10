package com.parcstream.tv.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type

/**
 * The show's logo while a stream loads: a dim, colourless copy that fills with colour from the
 * bottom like a progress bar. [progress] runs 0..1; at 1 the logo is fully lit. With no logo
 * artwork the title is filled the same way.
 */
@Composable
fun LogoLoader(logoUrl: String?, title: String, progress: () -> Float, modifier: Modifier = Modifier, width: Dp = 380.dp, height: Dp = 150.dp) {
    // Only the draw phase reads the progress, so filling never recomposes anything.
    val wipe = Modifier.drawWithContent {
        clipRect(top = size.height * (1f - progress().coerceIn(0f, 1f))) { this@drawWithContent.drawContent() }
    }
    val grey = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    Box(modifier.size(width, height), contentAlignment = Alignment.Center) {
        if (logoUrl != null) {
            AsyncImage(
                model = logoUrl,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                colorFilter = grey,
                alpha = 0.28f,
                modifier = Modifier.size(width, height),
            )
            AsyncImage(
                model = logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(width, height).then(wipe),
            )
        } else {
            Text(title, style = Type.hero, color = Parc.TextDim)
            Text(title, style = Type.hero, color = Parc.Text, modifier = wipe)
        }
    }
}
