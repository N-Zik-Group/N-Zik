package app.n_zik.android.feature.player.components.lyrics.rendering

import kotlin.math.abs

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

import app.n_zik.android.design.layout.modifiers.verticalFadingEdge
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.lyrics.options.LyricsColor
import app.n_zik.android.feature.player.components.artwork.lyricsThemeColor

@Composable
internal fun lyricLineAccent(
    lyricsColor: LyricsColor,
    dominantColor: Int,
    lyricsCustomColor: Int,
    onAccent: Boolean,
): Color = when (lyricsColor) {
    LyricsColor.White -> Color.White
    LyricsColor.Cover -> Color(dominantColor)
    LyricsColor.Custom -> Color(lyricsCustomColor)
    LyricsColor.Thememode -> lyricsThemeColor(colorPalette(), onAccent)
}

@Composable
internal fun lyricLineBackground(
    showBackground: Boolean,
    lyricsColor: LyricsColor,
    forcedCoverBackground: Color?,
): Modifier {
    val modifier = Modifier.verticalFadingEdge()
    if (!showBackground) return modifier
    val accent = if (lyricsColor == LyricsColor.Cover) forcedCoverBackground ?: colorPalette().accent else colorPalette().accent
    return modifier.background(accent)
}

internal suspend fun LazyListState.centerLyricItem(targetIndex: Int, finalFixedCenter: Int) {
    val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (itemInfo != null) {
        val currentPos = itemInfo.offset + itemInfo.size / 2
        val offset = currentPos - finalFixedCenter
        if (abs(offset) > 10) {
            animateScrollBy(
                value = offset.toFloat(),
                animationSpec = tween(durationMillis = 800)
            )
        }
    } else {
        scrollToItem(targetIndex, -finalFixedCenter)
    }
}
