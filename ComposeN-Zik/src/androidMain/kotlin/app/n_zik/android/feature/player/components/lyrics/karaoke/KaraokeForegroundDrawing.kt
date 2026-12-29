package app.n_zik.android.feature.player.components.lyrics.karaoke

import kotlin.math.sin

import androidx.compose.runtime.LongState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import timber.log.Timber

internal fun ContentDrawScope.drawKaraokeForeground(
    layout: TextLayoutResult,
    line: KaraokeLine,
    displayedText: String,
    isTextReplaced: Boolean,
    positionState: LongState,
    density: Density,
    showClipRectsDebug: Boolean,
) {
    val currentPositionMs by positionState
    // A mode or translation change can briefly leave a layout for the previous text.
    val layoutTextLength = layout.layoutInput.text.length
    val isLayoutStale = layoutTextLength != displayedText.length
    if (isLayoutStale) {
        drawContent()
        return
    }

    if (showClipRectsDebug) {
        val layoutSize = layout.size
        drawRect(Color.Blue.copy(alpha = 0.2f), Offset(0f, 0f), Size(layoutSize.width.toFloat(), layoutSize.height.toFloat()))
    }

    if (isTextReplaced) {
        drawTranslatedLine(layout, line, displayedText, currentPositionMs, density)
        return
    }
    line.words.forEach { word ->
        drawTimedWord(layout, word, layoutTextLength, currentPositionMs, density, showClipRectsDebug)
    }
}

private fun ContentDrawScope.drawTranslatedLine(
    layout: TextLayoutResult,
    line: KaraokeLine,
    displayedText: String,
    currentPositionMs: Long,
    density: Density,
) {
    val lineStartMs = line.timeMs
    val lineEndMs = line.words.maxOfOrNull { it.endMs } ?: (lineStartMs + 2000L)

    if (currentPositionMs >= lineEndMs) {
        drawContent()
    } else if (currentPositionMs > lineStartMs) {
        val progress = ((currentPositionMs - lineStartMs).toFloat() / (lineEndMs - lineStartMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
        val totalLength = displayedText.length

        if (totalLength > 0) {
            val activeCharIdx = (progress * totalLength).toInt().coerceAtMost(totalLength - 1)
            val charLp = ((progress * totalLength) - activeCharIdx).coerceIn(0f, 1f)

            if (activeCharIdx > 0) {
                val path = getFastPathForRange(layout, 0, activeCharIdx - 1)
                drawContext.canvas.save()
                drawContext.canvas.clipPath(path)
                drawContent()
                drawContext.canvas.restore()
            }
            val charBox = layout.getBoundingBox(activeCharIdx)
            drawBouncingGlyph(charBox, charLp, density, false)
        }
    }
}

private fun ContentDrawScope.drawBouncingGlyph(charBox: Rect, charLp: Float, density: Density, debug: Boolean) {
    val ease = { t: Float -> t * t * (3f - 2f * t) }
    val bounceFactor = when {
        charLp < 0.4f -> ease(charLp / 0.4f)
        charLp > 0.6f -> ease((1f - charLp) / 0.4f)
        else -> 1f
    }
    val charBounceY = -bounceFactor * with(density) { 0.8.dp.toPx() }
    val scaleFactor = 1f + (bounceFactor * 0.05f)
    drawKaraokeGlyph(charBox, charBounceY, scaleFactor, debug)
}

private fun ContentDrawScope.drawTimedWord(
    layout: TextLayoutResult,
    word: KaraokeWord,
    layoutTextLength: Int,
    currentPositionMs: Long,
    density: Density,
    debug: Boolean,
) {
    val isWordActive = currentPositionMs >= word.startMs && currentPositionMs < word.endMs
    val isWordSung = currentPositionMs >= word.endMs

    val maxIdx = layoutTextLength.coerceAtLeast(1) - 1
    val wStartIdx = word.charStartIndex.coerceIn(0, maxIdx)
    val wEndIdx = (word.charStartIndex + word.text.length - 1).coerceIn(0, maxIdx)

    val startBox = layout.getBoundingBox(wStartIdx)
    val endBox = layout.getBoundingBox(wEndIdx)
    val dur = word.endMs - word.startMs
    if (isWordSung) {
        if (dur > 500L) {
            drawFadingWord(layout, word, layoutTextLength, currentPositionMs, density, debug, wStartIdx, wEndIdx, dur)
        } else {
            drawCompletedWord(layout, word, layoutTextLength)
        }
    } else if (isWordActive) {
        val linearProgress = ((currentPositionMs - word.startMs).toFloat() / dur.coerceAtLeast(1L)).coerceIn(0f, 1f)
        if (dur > 500L) {
            drawSweepingWord(
                layout, word, layoutTextLength, currentPositionMs, density, debug,
                wStartIdx, wEndIdx, dur, linearProgress, startBox, endBox,
            )
        } else {
            drawBouncingWord(layout, word, layoutTextLength, density, debug, wStartIdx, linearProgress)
        }
    }
}

private fun ContentDrawScope.drawCompletedWord(layout: TextLayoutResult, word: KaraokeWord, textLength: Int) {
    // Character clips retain both physical lines when a short word wraps.
    val wordLen = word.text.length
    for (charIdx in 0 until wordLen) {
        val globalIdx = (word.charStartIndex + charIdx).coerceIn(0, textLength - 1)
        val charBox = layout.getBoundingBox(globalIdx)
        drawContext.canvas.save()
        drawContext.canvas.clipRect(charBox)
        drawContent()
        drawContext.canvas.restore()
    }
}

private fun ContentDrawScope.drawBouncingWord(
    layout: TextLayoutResult,
    word: KaraokeWord,
    textLength: Int,
    density: Density,
    debug: Boolean,
    wStartIdx: Int,
    linearProgress: Float,
) {
    val wordLen = word.text.length
    val activeCharIdxInWord = (linearProgress * wordLen).toInt().coerceAtMost(wordLen - 1)
    val charLp = ((linearProgress * wordLen) - activeCharIdxInWord).coerceIn(0f, 1f)

    val activeCharGlobalIdx = (word.charStartIndex + activeCharIdxInWord).coerceIn(0, textLength.coerceAtLeast(1) - 1)
    val charBox = layout.getBoundingBox(activeCharGlobalIdx)

    val path = getFastPathForRange(layout, wStartIdx, activeCharGlobalIdx - 1)
    drawContext.canvas.save()
    drawContext.canvas.clipPath(path)
    drawContent()
    drawContext.canvas.restore()
    drawBouncingGlyph(charBox, charLp, density, debug)
}

private class KaraokeFillLayout(private val layout: TextLayoutResult) : ActiveFillLayout {
    override fun getLineForOffset(offset: Int) = layout.getLineForOffset(offset)
    override fun getLineStart(lineIndex: Int) = layout.getLineStart(lineIndex)
    override fun getLineEnd(lineIndex: Int, visibleEnd: Boolean) = layout.getLineEnd(lineIndex, visibleEnd)
    override fun getBoundingBox(offset: Int) = layout.getBoundingBox(offset)
}

private fun ActiveFillLayout.sweepRects(
    wStartIdx: Int,
    wEndIdx: Int,
    progress: Float,
    waveAmplitude: Float,
    riseAmount: Float,
    pad: Float,
): List<FillLineRect> {
    val geometry = collectActiveFillGeometry(this, wStartIdx, wEndIdx)
    return computeActiveFillRects(
        lineCharCounts = geometry.lineCharCounts,
        lineLefts = geometry.lineLefts,
        lineRights = geometry.lineRights,
        lineTops = geometry.lineTops,
        lineBottoms = geometry.lineBottoms,
        progress = progress,
        topHeadroom = waveAmplitude + riseAmount,
        bottomHeadroom = waveAmplitude,
        padding = pad
    )
}

private fun ContentDrawScope.drawSweepDebug(rects: List<FillLineRect>) {
    rects.forEach { rect ->
        if (rect.revealed) {
            drawRect(Color.Red.copy(alpha = 0.35f), Offset(rect.left, rect.top), Size(rect.right - rect.left, rect.bottom - rect.top))
        }
    }
}

private inline fun ContentDrawScope.drawSweepGlyphs(
    layout: TextLayoutResult,
    word: KaraokeWord,
    textLength: Int,
    showClipRectsDebug: Boolean,
    fillLayout: ActiveFillLayout,
    wStartIdx: Int,
    wEndIdx: Int,
    fillRects: List<FillLineRect>,
    pad: Float,
    scaleAmount: Float,
    riseAmount: Float,
    waveY: (Float) -> Float,
) {
    val wordLen = word.text.length
    // A gate per physical line prevents the padding from revealing the next line early.
    activeWordLineCharRanges(fillLayout, wStartIdx, wEndIdx).forEachIndexed { k, charRange ->
        val lineRect = fillRects.getOrNull(k) ?: return@forEachIndexed
        if (charRange.isEmpty() || !lineRect.revealed || lineRect.right <= lineRect.left) {
            return@forEachIndexed
        }
        drawContext.canvas.save()
        drawContext.canvas.clipRect(activeLineGateRect(lineRect, pad))
        for (charIdx in charRange) {
            val globalIdx = (word.charStartIndex + charIdx).coerceIn(0, textLength - 1)
            val charBox = layout.getBoundingBox(globalIdx)
            val charPos = charIdx.toFloat() / wordLen.coerceAtLeast(1)
            drawKaraokeGlyph(charBox, waveY(charPos), scaleAmount, showClipRectsDebug, riseAmount)
        }
        drawContext.canvas.restore()
    }
}

private fun ContentDrawScope.drawFadingWord(
    layout: TextLayoutResult,
    word: KaraokeWord,
    textLength: Int,
    currentPositionMs: Long,
    density: Density,
    showClipRectsDebug: Boolean,
    wStartIdx: Int,
    wEndIdx: Int,
    dur: Long,
) {
    val fadeProgress = ((currentPositionMs - word.endMs).toFloat() / KARAOKE_SUNG_FADE_MS).coerceIn(0f, 1f)
    val fadeFactor = 1f - (fadeProgress * fadeProgress * (3f - 2f * fadeProgress))
    val durFactor = (dur / 800f).coerceIn(0.6f, 2f)
    val scaleAmount = 1f + (fadeFactor * 0.04f)
    val waveAmplitude = fadeFactor * with(density) { (4f * durFactor).dp.toPx() }
    val waveFrequency = (600f / dur.toFloat().coerceAtLeast(100f)).coerceIn(2f, 8f)
    val riseAmount = fadeFactor * with(density) { (2.5f * durFactor).dp.toPx() }
    // Reuse the completed sweep so a wrapped word keeps its second line at the active-to-sung transition.
    val pad = with(density) { 8.dp.toPx() }
    val fillLayout = KaraokeFillLayout(layout)
    val rects = fillLayout.sweepRects(wStartIdx, wEndIdx, 1f, waveAmplitude, riseAmount, pad)
    if (showClipRectsDebug) drawSweepDebug(rects)
    drawSweepGlyphs(
        layout, word, textLength, showClipRectsDebug, fillLayout, wStartIdx, wEndIdx,
        rects, pad, scaleAmount, riseAmount,
    ) { charPos ->
        val endPhase = charPos * waveFrequency - waveFrequency * 1.5f
        val wavePhase = endPhase + fadeProgress * 0.5f // slight forward motion
        sin(wavePhase) * waveAmplitude
    }
}

private fun ContentDrawScope.drawSweepingWord(
    layout: TextLayoutResult,
    word: KaraokeWord,
    textLength: Int,
    currentPositionMs: Long,
    density: Density,
    showClipRectsDebug: Boolean,
    wStartIdx: Int,
    wEndIdx: Int,
    dur: Long,
    linearProgress: Float,
    startBox: Rect,
    endBox: Rect,
) {
    val easedProgress = linearProgress * linearProgress * (3f - 2f * linearProgress)
    val durFactor = (dur / 800f).coerceIn(0.6f, 2f)
    val waveAmplitude = with(density) { (4f * durFactor).dp.toPx() }
    val waveFrequency = (600f / dur.toFloat().coerceAtLeast(100f)).coerceIn(2f, 8f)
    val scaleAmount = 1f + (easedProgress * 0.04f)

    val riseCurve = linearProgress * linearProgress // quadratic - rises fast
    val riseAmount = riseCurve * with(density) { (2.5f * durFactor).dp.toPx() }
    val pad = with(density) { 8.dp.toPx() }
    val firstLine = layout.getLineForOffset(wStartIdx)
    val lastLine = layout.getLineForOffset(wEndIdx)
    val spannedLines = lastLine - firstLine + 1
    val fillLayout = KaraokeFillLayout(layout)
    val fillRects = fillLayout.sweepRects(wStartIdx, wEndIdx, easedProgress, waveAmplitude, riseAmount, pad)
    if (spannedLines == 1) {
        val fillRight = startBox.left + (endBox.right - startBox.left) * easedProgress
        drawContext.canvas.save()
        drawContext.canvas.clipRect(Rect(startBox.left - pad, startBox.top - waveAmplitude - riseAmount - pad, fillRight + pad, endBox.bottom + waveAmplitude + pad))
        if (showClipRectsDebug) {
            drawRect(
                Color.Red.copy(alpha = 0.35f),
                Offset(startBox.left - pad, startBox.top - waveAmplitude - riseAmount - pad),
                Size(fillRight + pad - (startBox.left - pad), endBox.bottom + waveAmplitude + pad - (startBox.top - waveAmplitude - riseAmount - pad))
            )
        }
    } else {
        if (currentPositionMs - word.startMs < 50L) {
            Timber.tag("KaraokeLyricsView").d("Active word spans $spannedLines physical lines (chars $wStartIdx..$wEndIdx)")
        }
        clipWrappedSweep(fillRects, showClipRectsDebug)
    }
    drawSweepGlyphs(
        layout, word, textLength, showClipRectsDebug, fillLayout, wStartIdx, wEndIdx,
        fillRects, pad, scaleAmount, riseAmount,
    ) { charPos ->
        val wavePhase = charPos * waveFrequency - linearProgress * waveFrequency * 1.5f
        sin(wavePhase) * waveAmplitude
    }
    drawContext.canvas.restore()
}

private fun ContentDrawScope.clipWrappedSweep(fillRects: List<FillLineRect>, debug: Boolean) {
    drawContext.canvas.save()
    val fillClipPath = Path()
    // NonZero prevents overlapping padded rects from cutting holes into rising characters.
    fillClipPath.fillType = PathFillType.NonZero
    fillRects.forEach { rect ->
        if (rect.revealed) {
            fillClipPath.addRect(Rect(rect.left, rect.top, rect.right, rect.bottom))
        }
    }
    drawContext.canvas.clipPath(fillClipPath)
    if (debug) drawSweepDebug(fillRects)
}

/** Clip in the transformed glyph coordinates while keeping the parent line gate intact. */
internal fun ContentDrawScope.drawKaraokeGlyph(
    box: Rect,
    offsetY: Float,
    scale: Float,
    showDebug: Boolean,
    rise: Float = 0f,
) {
    val pivotX = box.left + box.width / 2f
    val pivotY = box.bottom
    val canvas = drawContext.canvas
    canvas.save()
    try {
        canvas.translate(pivotX, pivotY + offsetY - rise)
        canvas.scale(scale, scale)
        canvas.translate(-pivotX, -pivotY)
        canvas.clipRect(box)
        drawContent()
        if (showDebug) drawRect(Color.Green.copy(alpha = 0.35f), box.topLeft, box.size)
    } finally {
        canvas.restore()
    }
}
