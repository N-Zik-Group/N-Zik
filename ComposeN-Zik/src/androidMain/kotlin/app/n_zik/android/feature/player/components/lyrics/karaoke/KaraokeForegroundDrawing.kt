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
        val lineStartMs = line.timeMs
        val lineEndMs = line.words.maxOfOrNull { it.endMs } ?: (lineStartMs + 2000L)

        if (currentPositionMs >= lineEndMs) {
            this@drawKaraokeForeground.drawContent()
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
                    this@drawKaraokeForeground.drawContent()
                    drawContext.canvas.restore()
                }

                val ease = { t: Float -> t * t * (3f - 2f * t) }
                val bounceFactor = when {
                    charLp < 0.4f -> ease(charLp / 0.4f)
                    charLp > 0.6f -> ease((1f - charLp) / 0.4f)
                    else -> 1f
                }
                val charBounceY = -bounceFactor * with(density) { 0.8.dp.toPx() }
                val scaleFactor = 1f + (bounceFactor * 0.05f)

                val charBox = layout.getBoundingBox(activeCharIdx)

                drawContext.canvas.save()
                val pivotX = charBox.left + charBox.width / 2f
                val pivotY = charBox.bottom
                drawContext.canvas.translate(pivotX, pivotY + charBounceY)
                drawContext.canvas.scale(scaleFactor, scaleFactor)
                drawContext.canvas.translate(-pivotX, -pivotY)

                drawContext.canvas.clipRect(Rect(charBox.left, charBox.top, charBox.right, charBox.bottom))
                this@drawKaraokeForeground.drawContent()
                drawContext.canvas.restore()
            }
        }
    } else {
        line.words.forEach { word ->
            val isWordActive = currentPositionMs >= word.startMs && currentPositionMs < word.endMs
            val isWordSung = currentPositionMs >= word.endMs

            val maxIdx = layoutTextLength.coerceAtLeast(1) - 1
            val wStartIdx = word.charStartIndex.coerceIn(0, maxIdx)
            val wEndIdx = (word.charStartIndex + word.text.length - 1).coerceIn(0, maxIdx)

            val startBox = layout.getBoundingBox(wStartIdx)
            val endBox = layout.getBoundingBox(wEndIdx)

            if (isWordSung) {
                val dur = word.endMs - word.startMs
                if (dur > 500L) {
                    val fadeProgress = ((currentPositionMs - word.endMs).toFloat() / KARAOKE_SUNG_FADE_MS).coerceIn(0f, 1f)
                    val fadeFactor = 1f - (fadeProgress * fadeProgress * (3f - 2f * fadeProgress))
                    val wordLen = word.text.length
                    val durFactor = (dur / 800f).coerceIn(0.6f, 2f)
                    val scaleAmount = 1f + (fadeFactor * 0.04f)
                    val waveAmplitude = fadeFactor * with(density) { (4f * durFactor).dp.toPx() }
                    val waveFrequency = (600f / dur.toFloat().coerceAtLeast(100f)).coerceIn(2f, 8f)
                    val riseAmount = fadeFactor * with(density) { (2.5f * durFactor).dp.toPx() }
                    // Reuse the completed sweep so a wrapped word keeps its second line at the active-to-sung transition.
                    val pad = with(density) { 8.dp.toPx() }
                    val sungLayout = object : ActiveFillLayout {
                        override fun getLineForOffset(offset: Int) = layout.getLineForOffset(offset)
                        override fun getLineStart(lineIndex: Int) = layout.getLineStart(lineIndex)
                        override fun getLineEnd(lineIndex: Int, visibleEnd: Boolean) = layout.getLineEnd(lineIndex, visibleEnd)
                        override fun getBoundingBox(offset: Int) = layout.getBoundingBox(offset)
                    }
                    val sungGeometry = collectActiveFillGeometry(sungLayout, wStartIdx, wEndIdx)
                    val sungRects = computeActiveFillRects(
                        lineCharCounts = sungGeometry.lineCharCounts,
                        lineLefts = sungGeometry.lineLefts,
                        lineRights = sungGeometry.lineRights,
                        lineTops = sungGeometry.lineTops,
                        lineBottoms = sungGeometry.lineBottoms,
                        progress = 1f,
                        topHeadroom = waveAmplitude + riseAmount,
                        bottomHeadroom = waveAmplitude,
                        padding = pad
                    )
                    val sungRanges = activeWordLineCharRanges(sungLayout, wStartIdx, wEndIdx)
                    if (showClipRectsDebug) {
                        sungRects.forEach { rect ->
                            if (rect.revealed) {
                                drawRect(Color.Red.copy(alpha = 0.35f), Offset(rect.left, rect.top), Size(rect.right - rect.left, rect.bottom - rect.top))
                            }
                        }
                    }

                    // Clip each physical line separately to prevent overlap from revealing pixels on the next line.
                    sungRanges.forEachIndexed { k, charRange ->
                        val lineRect = sungRects.getOrNull(k) ?: return@forEachIndexed
                        if (charRange.isEmpty() || !lineRect.revealed || lineRect.right <= lineRect.left) {
                            return@forEachIndexed
                        }
                        drawContext.canvas.save()
                        drawContext.canvas.clipRect(activeLineGateRect(lineRect, pad))
                        for (charIdx in charRange) {
                            val globalIdx = (word.charStartIndex + charIdx).coerceIn(0, displayedText.length - 1)
                            val charBox = layout.getBoundingBox(globalIdx)
                            val charPos = charIdx.toFloat() / wordLen.coerceAtLeast(1)
                            // Oscillation continues from where it ended, fading out
                            val endPhase = charPos * waveFrequency - waveFrequency * 1.5f
                            val wavePhase = endPhase + fadeProgress * 0.5f // slight forward motion
                            val charWaveY = sin(wavePhase).toFloat() * waveAmplitude

                            val pivotX = charBox.left + charBox.width / 2f
                            val pivotY = charBox.bottom
                            drawContext.canvas.save()
                            drawContext.canvas.translate(pivotX, pivotY + charWaveY - riseAmount)
                            drawContext.canvas.scale(scaleAmount, scaleAmount)
                            drawContext.canvas.translate(-pivotX, -pivotY)
                            drawContext.canvas.clipRect(Rect(charBox.left, charBox.top, charBox.right, charBox.bottom))
                            this@drawKaraokeForeground.drawContent()
                            if (showClipRectsDebug) {
                                drawRect(Color.Green.copy(alpha = 0.35f), Offset(charBox.left, charBox.top), Size(charBox.width, charBox.height))
                            }
                            drawContext.canvas.restore()
                        }
                        drawContext.canvas.restore()
                    }
                } else {
                    // Keep short words visually consistent with long ones by clipping each character.
                    // A single envelope collapses when a word wraps.
                    val wordLen = word.text.length
                    for (charIdx in 0 until wordLen) {
                        val globalIdx = (word.charStartIndex + charIdx).coerceIn(0, displayedText.length - 1)
                        val charBox = layout.getBoundingBox(globalIdx)
                        drawContext.canvas.save()
                        drawContext.canvas.clipRect(Rect(charBox.left, charBox.top, charBox.right, charBox.bottom))
                        this@drawKaraokeForeground.drawContent()
                        drawContext.canvas.restore()
                    }
                }
            } else if (isWordActive) {
                val dur = word.endMs - word.startMs
                val linearProgress = ((currentPositionMs - word.startMs).toFloat() / dur.coerceAtLeast(1L)).coerceIn(0f, 1f)

                if (dur > 500L) {
                    val easedProgress = linearProgress * linearProgress * (3f - 2f * linearProgress)
                    val wordLen = word.text.length
                    val durFactor = (dur / 800f).coerceIn(0.6f, 2f)
                    val waveAmplitude = with(density) { (4f * durFactor).dp.toPx() }
                    val waveFrequency = (600f / dur.toFloat().coerceAtLeast(100f)).coerceIn(2f, 8f)
                    val scaleAmount = 1f + (easedProgress * 0.04f)

                    val riseCurve = linearProgress * linearProgress // quadratic - rises fast
                    val riseAmount = riseCurve * with(density) { (2.5f * durFactor).dp.toPx() }

                    // Reveal wrapped words one physical line at a time (GH #820).
                    val pad = with(density) { 8.dp.toPx() }
                    val firstLine = layout.getLineForOffset(wStartIdx)
                    val lastLine = layout.getLineForOffset(wEndIdx)
                    val spannedLines = lastLine - firstLine + 1
                    // Keep the legacy envelope for unwrapped words.
                    val fillLayout = object : ActiveFillLayout {
                        override fun getLineForOffset(offset: Int) = layout.getLineForOffset(offset)
                        override fun getLineStart(lineIndex: Int) = layout.getLineStart(lineIndex)
                        override fun getLineEnd(lineIndex: Int, visibleEnd: Boolean) = layout.getLineEnd(lineIndex, visibleEnd)
                        override fun getBoundingBox(offset: Int) = layout.getBoundingBox(offset)
                    }
                    val geometry = collectActiveFillGeometry(
                        layout = fillLayout,
                        startIdx = wStartIdx,
                        endIdx = wEndIdx
                    )
                    val fillRects = computeActiveFillRects(
                        lineCharCounts = geometry.lineCharCounts,
                        lineLefts = geometry.lineLefts,
                        lineRights = geometry.lineRights,
                        lineTops = geometry.lineTops,
                        lineBottoms = geometry.lineBottoms,
                        progress = easedProgress,
                        topHeadroom = waveAmplitude + riseAmount,
                        bottomHeadroom = waveAmplitude,
                        padding = pad
                    )
                    if (spannedLines == 1) {
                        val fillRight = startBox.left + (endBox.right - startBox.left) * easedProgress
                        drawContext.canvas.save()
                        drawContext.canvas.clipRect(Rect(startBox.left - pad, startBox.top - waveAmplitude - riseAmount - pad, fillRight + pad, endBox.bottom + waveAmplitude + pad))
                        if (showClipRectsDebug) {
                            drawRect(
                                Color.Red.copy(alpha = 0.35f),
                                Offset(startBox.left - pad, startBox.top - waveAmplitude - riseAmount - pad),
                                Size((fillRight + pad) - (startBox.left - pad), (endBox.bottom + waveAmplitude + pad) - (startBox.top - waveAmplitude - riseAmount - pad))
                            )
                        }
                    } else {
                        if (currentPositionMs - word.startMs < 50L) {
                            Timber.tag("KaraokeLyricsView").d("Active word spans $spannedLines physical lines (chars $wStartIdx..$wEndIdx)")
                        }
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
                        if (showClipRectsDebug) {
                            fillRects.forEach { rect ->
                                if (rect.revealed) {
                                    drawRect(Color.Red.copy(alpha = 0.35f), Offset(rect.left, rect.top), Size(rect.right - rect.left, rect.bottom - rect.top))
                                }
                            }
                        }
                    }

                    // Gate each line at its true frontier so the padding cannot reveal the next line early.
                    // Keep vertical headroom for the wave and rise.
                    activeWordLineCharRanges(fillLayout, wStartIdx, wEndIdx).forEachIndexed { k, charRange ->
                        val lineRect = fillRects.getOrNull(k) ?: return@forEachIndexed
                        if (charRange.isEmpty() || !lineRect.revealed || lineRect.right <= lineRect.left) {
                            return@forEachIndexed
                        }
                        drawContext.canvas.save()
                        drawContext.canvas.clipRect(activeLineGateRect(lineRect, pad))
                        for (charIdx in charRange) {
                            val globalIdx = (word.charStartIndex + charIdx).coerceIn(0, displayedText.length - 1)
                            val charBox = layout.getBoundingBox(globalIdx)
                            val charPos = charIdx.toFloat() / wordLen.coerceAtLeast(1)

                            val wavePhase = charPos * waveFrequency - linearProgress * waveFrequency * 1.5f
                            val charWaveY = sin(wavePhase).toFloat() * waveAmplitude

                            val pivotX = charBox.left + charBox.width / 2f
                            val pivotY = charBox.bottom

                            drawContext.canvas.save()
                            drawContext.canvas.translate(pivotX, pivotY + charWaveY - riseAmount)
                            drawContext.canvas.scale(scaleAmount, scaleAmount)
                            drawContext.canvas.translate(-pivotX, -pivotY)
                            drawContext.canvas.clipRect(Rect(charBox.left, charBox.top, charBox.right, charBox.bottom))
                            this@drawKaraokeForeground.drawContent()
                            if (showClipRectsDebug) {
                                drawRect(Color.Green.copy(alpha = 0.35f), Offset(charBox.left, charBox.top), Size(charBox.width, charBox.height))
                            }
                            drawContext.canvas.restore()
                        }
                        drawContext.canvas.restore()
                    }
                    drawContext.canvas.restore()
                } else {
                    val wordLen = word.text.length
                    val activeCharIdxInWord = (linearProgress * wordLen).toInt().coerceAtMost(wordLen - 1)
                    val charLp = ((linearProgress * wordLen) - activeCharIdxInWord).coerceIn(0f, 1f)

                    val activeCharGlobalIdx = (word.charStartIndex + activeCharIdxInWord).coerceIn(0, displayedText.length.coerceAtLeast(1) - 1)
                    val charBox = layout.getBoundingBox(activeCharGlobalIdx)

                    val path = getFastPathForRange(layout, wStartIdx, activeCharGlobalIdx - 1)
                    drawContext.canvas.save()
                    drawContext.canvas.clipPath(path)
                    this@drawKaraokeForeground.drawContent()
                    drawContext.canvas.restore()

                    val ease = { t: Float -> t * t * (3f - 2f * t) }
                    val bounceFactor = when {
                        charLp < 0.4f -> ease(charLp / 0.4f)
                        charLp > 0.6f -> ease((1f - charLp) / 0.4f)
                        else -> 1f
                    }
                    val charBounceY = -bounceFactor * with(density) { 0.8.dp.toPx() }
                    val scaleFactor = 1f + (bounceFactor * 0.05f)

                    drawContext.canvas.save()
                    val pivotX = charBox.left + charBox.width / 2f
                    val pivotY = charBox.bottom
                    drawContext.canvas.translate(pivotX, pivotY + charBounceY)
                    drawContext.canvas.scale(scaleFactor, scaleFactor)
                    drawContext.canvas.translate(-pivotX, -pivotY)

                    drawContext.canvas.save()
                    drawContext.canvas.clipRect(Rect(charBox.left, charBox.top, charBox.right, charBox.bottom))
                    this@drawKaraokeForeground.drawContent()
                    if (showClipRectsDebug) {
                        drawRect(Color.Green.copy(alpha = 0.35f), Offset(charBox.left, charBox.top), Size(charBox.width, charBox.height))
                    }
                    drawContext.canvas.restore()

                    drawContext.canvas.restore()
                }
            }
        }
    }
}
