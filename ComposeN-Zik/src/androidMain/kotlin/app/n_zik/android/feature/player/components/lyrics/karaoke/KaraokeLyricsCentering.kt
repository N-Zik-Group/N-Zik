package app.n_zik.android.feature.player.components.lyrics.karaoke

import app.n_zik.android.feature.lyrics.options.LyricsFontSize

internal data class KaraokeLyricCentering(val multiplier: Float, val lineCount: Int)

internal fun karaokeLyricCentering(
    text: String,
    fontSize: LyricsFontSize,
    customSize: Float,
    showThumbnail: Boolean,
    hasBackgroundBelow: Boolean,
): KaraokeLyricCentering {
    val trueLineCount = text.lines().size.coerceIn(1, 5)

    val fontSizeIndex = when (fontSize) {
        LyricsFontSize.Light -> 0
        LyricsFontSize.Medium -> 1
        LyricsFontSize.Heavy -> 2
        LyricsFontSize.Large -> 3
        else -> 4
    }
    val charsPerLine = if (fontSize == LyricsFontSize.Custom) {
        (40f * 16f / customSize).toInt().coerceAtLeast(10)
    } else {
        (50 - fontSizeIndex * 10).coerceAtLeast(10)
    }
    val wrappedLines = when {
        text.length > charsPerLine * 2 -> 3
        text.length > charsPerLine -> 2
        else -> 1
    }
    val lineCount = maxOf(trueLineCount, wrappedLines)
    val lineMultiplier = when (lineCount) {
        1 -> 0.45f
        2 -> 0.46f
        3 -> 0.48f
        4 -> 0.46f
        else -> 0.44f
    }
    var multiplier = if (showThumbnail) lineMultiplier else 0.42f

    if (hasBackgroundBelow) {
        multiplier -= if (showThumbnail) 0.12f else 0.06f
    }
    return KaraokeLyricCentering(multiplier, lineCount)
}
