package app.n_zik.android.feature.player.components.lyrics.karaoke

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

internal fun karaokeInactiveText(
    line: KaraokeLine,
    displayedText: String,
    displayedSecondLine: Boolean,
    wordStarts: IntArray?,
    currentPositionMs: Long,
    lineInactive: Color,
    lineAccent: Color,
) = buildAnnotatedString {
    if (displayedText != line.text && displayedSecondLine) {
        val originalLen = line.text.trim().length
        val safeLen = originalLen.coerceAtMost(displayedText.length)
        withStyle(SpanStyle(color = lineInactive)) {
            append(displayedText.substring(0, safeLen))
        }
        withStyle(SpanStyle(color = lineAccent.copy(alpha = 0.85f))) {
            append(displayedText.substring(safeLen))
        }
    } else if (wordStarts != null) {
        // Per-word coloring: smooth fade for active long words
        var searchIdx = 0
        line.words.forEachIndexed { wordIndex, word ->
            // Append spaces between words
            val wordStartInText = wordStarts[wordIndex]
            if (wordStartInText > searchIdx) {
                withStyle(SpanStyle(color = lineInactive)) {
                    append(line.text.substring(searchIdx, wordStartInText))
                }
            }

            // Make sung words transparent here so the clipped foreground can settle without a dim halo.
            val wordColor = word.inactiveColor(currentPositionMs, lineInactive)
            withStyle(SpanStyle(color = wordColor)) {
                append(word.text)
            }
            searchIdx = wordStartInText + word.text.length
        }
        // Remaining text
        if (searchIdx < line.text.length) {
            withStyle(SpanStyle(color = lineInactive)) {
                append(line.text.substring(searchIdx))
            }
        }
    } else {
        withStyle(SpanStyle(color = lineInactive)) {
            append(displayedText)
        }
    }
}

private fun KaraokeWord.inactiveColor(currentPositionMs: Long, lineInactive: Color): Color {
    if (currentPositionMs >= endMs) return Color.Transparent
    val dur = endMs - startMs
    if (dur <= 500L || currentPositionMs < startMs) return lineInactive
    val linearProgress = ((currentPositionMs - startMs).toFloat() / dur.coerceAtLeast(1L)).coerceIn(0f, 1f)
    val fadeAlpha = (1f - linearProgress).coerceIn(0f, 1f)
    return lineInactive.copy(alpha = fadeAlpha * lineInactive.alpha)
}

internal fun karaokeGlowText(
    line: KaraokeLine,
    displayedText: String,
    wordStarts: IntArray,
    currentPositionMs: Long,
    lineAccent: Color,
    density: Density,
) = buildAnnotatedString {
    line.words.forEachIndexed { wordIndex, word ->
        val start = wordStarts[wordIndex]
        if (length < start) {
            withStyle(SpanStyle(color = Color.Transparent)) { append(line.text.substring(length, start)) }
        }
        val glow = word.glowStyle(currentPositionMs, lineAccent, density)
        withStyle(glow) { append(word.text) }
    }

    // Preserve layout identical to displayedText by appending the translation part transparently
    val builtLen = this.length
    if (builtLen < displayedText.length) {
        withStyle(SpanStyle(color = Color.Transparent)) {
            append(displayedText.substring(builtLen))
        }
    }
}

private fun KaraokeWord.glowStyle(currentPositionMs: Long, lineAccent: Color, density: Density): SpanStyle {
    val isWordSung = currentPositionMs >= endMs
    if (!isWordSung && currentPositionMs < startMs) return SpanStyle(color = Color.Transparent)
    val dur = endMs - startMs
    val sungFactor = if (isWordSung) 1f
        else ((currentPositionMs - startMs).toFloat() / dur.coerceAtLeast(1L)).coerceIn(0f, 1f)

    val wordLenText = text.length.coerceAtLeast(1)
    val impactRatio = dur.toFloat() / wordLenText
    val fadeFactor = (sungFactor * 5f).coerceIn(0f, 1f) * ((1f - sungFactor) * 8f).coerceIn(0f, 1f)
    val impactFactor = (
        ((impactRatio - 100f) / 250f).coerceIn(0f, 1f) * 0.6f +
            ((dur.toFloat() - 300f) / 1500f).coerceIn(0f, 1f) * 0.4f
    ).coerceIn(0f, 1f) * fadeFactor
    val glowAlpha = impactFactor.coerceIn(0f, 0.7f)
    val baseGlowRadius = with(density) { 8.dp.toPx() } * impactFactor
    val shadow = if (impactFactor > 0.01f && baseGlowRadius > 0f) {
        Shadow(color = lineAccent.copy(alpha = glowAlpha), blurRadius = baseGlowRadius)
    } else null
    return SpanStyle(color = Color.Transparent, shadow = shadow)
}

internal fun karaokeForegroundText(
    line: KaraokeLine,
    displayedText: String,
    wordStarts: IntArray?,
    currentPositionMs: Long,
    lineAccent: Color,
) = buildAnnotatedString {
    if (wordStarts != null) {
        var searchIdx = 0
        line.words.forEachIndexed { wordIndex, word ->
            val wordStartInText = wordStarts[wordIndex]
            if (wordStartInText > searchIdx) {
                append(line.text.substring(searchIdx, wordStartInText))
            }
            val wordColor = if (currentPositionMs >= word.endMs) {
                karaokeSungWordSettleColor(lineAccent, word.endMs, currentPositionMs)
            } else {
                lineAccent
            }
            withStyle(SpanStyle(color = wordColor)) {
                append(word.text)
            }
            searchIdx = wordStartInText + word.text.length
        }
        if (searchIdx < line.text.length) {
            append(line.text.substring(searchIdx))
        }
        // Translation part (never sung, never clipped here)
        if (displayedText.length > line.text.length) {
            append(displayedText.substring(line.text.length))
        }
    } else {
        append(displayedText)
    }
}
