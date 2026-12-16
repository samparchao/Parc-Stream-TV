package com.parcstream.tv.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.parcstream.tv.ui.theme.Parc
import com.parcstream.tv.ui.theme.Type

/*
 * Small drawn marks for the rating sites, so scores read at a glance instead of as words. They are
 * simple stand-ins in each site's colours, drawn in code, not the sites' official artwork.
 */

/** IMDb: black on its yellow plate. */
@Composable
fun ImdbMark(modifier: Modifier = Modifier) {
    Box(modifier.background(Color(0xFFF5C518), RoundedCornerShape(3.dp)).size(width = 34.dp, height = 17.dp), contentAlignment = Alignment.Center) {
        Text("IMDb", style = TextStyle(fontWeight = FontWeight.Black, fontSize = 11.sp, letterSpacing = (-0.2).sp), color = Color.Black)
    }
}

/** Rotten Tomatoes: a red tomato with a green stem when fresh (60% and up), a green splat when rotten. */
@Composable
fun TomatoMark(fresh: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        if (fresh) {
            drawCircle(Color(0xFFFA320A), radius = w * 0.4f, center = Offset(w * 0.5f, h * 0.58f))
            val leaf = Path().apply {
                moveTo(w * 0.5f, h * 0.28f)
                lineTo(w * 0.34f, h * 0.1f); lineTo(w * 0.46f, h * 0.2f)
                lineTo(w * 0.5f, h * 0.04f); lineTo(w * 0.56f, h * 0.2f)
                lineTo(w * 0.7f, h * 0.1f); close()
            }
            drawPath(leaf, Color(0xFF2E9E3A))
        } else {
            val green = Color(0xFF6FAE3F)
            drawCircle(green, radius = w * 0.26f, center = Offset(w * 0.5f, h * 0.52f))
            drawCircle(green, radius = w * 0.16f, center = Offset(w * 0.22f, h * 0.38f))
            drawCircle(green, radius = w * 0.15f, center = Offset(w * 0.8f, h * 0.34f))
            drawCircle(green, radius = w * 0.14f, center = Offset(w * 0.78f, h * 0.76f))
            drawCircle(green, radius = w * 0.13f, center = Offset(w * 0.2f, h * 0.74f))
            drawCircle(green, radius = w * 0.1f, center = Offset(w * 0.5f, h * 0.9f))
        }
    }
}

/** Metacritic: the score on its green, yellow or red square. */
@Composable
fun MetacriticMark(score: String, modifier: Modifier = Modifier) {
    val n = score.toIntOrNull()
    val colour = when {
        n == null -> Color(0xFF8A8A92)
        n >= 61 -> Color(0xFF66CC33)
        n >= 40 -> Color(0xFFFFCC33)
        else -> Color(0xFFFF0000)
    }
    Box(modifier.background(colour, RoundedCornerShape(4.dp)).size(22.dp), contentAlignment = Alignment.Center) {
        Text(score, style = TextStyle(fontWeight = FontWeight.Black, fontSize = 12.sp), color = if (n != null && n in 40..60) Color.Black else Color.White)
    }
}

/** Letterboxd: its three overlapping dots. */
@Composable
fun LetterboxdMark(modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 26.dp, height = 14.dp)) {
        val r = size.height * 0.5f
        drawCircle(Color(0xFFFF8000), r, Offset(r, size.height / 2))
        drawCircle(Color(0xFF00E054).copy(alpha = 0.95f), r, Offset(size.width / 2, size.height / 2))
        drawCircle(Color(0xFF40BCF4).copy(alpha = 0.95f), r, Offset(size.width - r, size.height / 2))
    }
}

/** A mark followed by its value, e.g. the IMDb plate and "7.8". */
@Composable
fun RatingValue(value: String?, mark: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        mark()
        if (value != null) Text(value, style = Type.bodyStrong, color = Parc.Text)
    }
}
