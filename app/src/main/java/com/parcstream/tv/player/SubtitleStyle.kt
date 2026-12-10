package com.parcstream.tv.player

import android.graphics.Color
import android.graphics.Typeface
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.parcstream.tv.data.Settings

/** How subtitles look, shared by the player and the live preview in Settings. */
object SubtitleStyle {
    val COLORS = listOf("White" to Color.WHITE, "Yellow" to 0xFFFFE066.toInt(), "Cyan" to 0xFF7FE8FF.toInt())
    val LOOKS = listOf("Outline", "Shadow", "Dark box")
    val POSITIONS = listOf("Low", "Normal", "High")
    private val BOTTOM = floatArrayOf(0.04f, 0.08f, 0.17f)

    fun apply(view: SubtitleView, s: Settings) {
        val color = COLORS.getOrElse(s.subtitleColor) { COLORS[0] }.second
        val style = when (s.subtitleLook) {
            2 -> CaptionStyleCompat(color, 0xB3000000.toInt(), Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_NONE, Color.BLACK, Typeface.DEFAULT_BOLD)
            1 -> CaptionStyleCompat(color, Color.TRANSPARENT, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW, Color.BLACK, Typeface.DEFAULT_BOLD)
            else -> CaptionStyleCompat(color, Color.TRANSPARENT, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, Typeface.DEFAULT_BOLD)
        }
        // Our style and size win over whatever styling a subtitle file carries.
        view.setApplyEmbeddedStyles(false)
        view.setApplyEmbeddedFontSizes(false)
        view.setStyle(style)
        view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * s.subtitleSize / 100f)
        view.setBottomPaddingFraction(BOTTOM.getOrElse(s.subtitlePosition) { BOTTOM[1] })
    }
}
