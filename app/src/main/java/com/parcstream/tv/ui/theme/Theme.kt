package com.parcstream.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import com.parcstream.tv.R

/** The Parc look from the final mockup: near-black, white focus, amber accent. */
object Parc {
    val Background = Color(0xFF0F0F11)
    val Surface = Color(0xFF1B1B1F)
    val SurfaceHigh = Color(0xFF2A2A30)
    val Text = Color(0xFFFFFFFF)
    val TextMuted = Color(0xFFA6A6AE)
    val TextDim = Color(0xFF6E6E76)
    val Accent = Color(0xFFF5B640)
    val OnAccent = Color(0xFF0F0F11)
    val Success = Color(0xFF46D369)
    val Danger = Color(0xFFE5484D)
    val Focus = Color(0xFFFFFFFF)
    val OnFocus = Color(0xFF0F0F11)
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

object Type {
    val hero = TextStyle(fontFamily = Inter, fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.8).sp)
    val title = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 27.sp, letterSpacing = (-0.3).sp)
    val rowTitle = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp)
    val body = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp)
    val bodyStrong = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp)
    val label = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp)
    val small = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp)
    val tag = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.sp)
    val button = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp)
}

@Composable
fun ParcTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Parc.Accent,
            onPrimary = Parc.OnAccent,
            background = Parc.Background,
            onBackground = Parc.Text,
            surface = Parc.Surface,
            onSurface = Parc.Text,
            surfaceVariant = Parc.SurfaceHigh,
            onSurfaceVariant = Parc.TextMuted,
            border = Parc.Focus,
        ),
        typography = Typography(
            bodyMedium = Type.body,
            bodyLarge = Type.body,
            labelLarge = Type.button,
            titleMedium = Type.rowTitle,
        ),
        content = content,
    )
}
