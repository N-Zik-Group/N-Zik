package app.n_zik.android.feature.player.components.lyrics.karaoke

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult

/** Preference key for the karaoke clip-rects debug overlay (red = fill envelope, green = per-character clip, blue = text layout bounds). */
const val karaokeClipRectsDebugKey = "karaokeClipRectsDebug"

/** Adapts [TextLayoutResult] so the reading-order geometry can be tested on the JVM. */
interface ActiveFillLayout {
    /** The 0-origin line containing [offset]. */
    fun getLineForOffset(offset: Int): Int

    /** The inclusive start offset of the line at [lineIndex]. */
    fun getLineStart(lineIndex: Int): Int

    /** The exclusive end offset of the line at [lineIndex]. */
    fun getLineEnd(lineIndex: Int, visibleEnd: Boolean): Int

    /** The bounding box of the character at [offset]. */
    fun getBoundingBox(offset: Int): Rect
}

/** Geometry in reading order, with one entry per physical line in every array. */
data class ActiveFillLineGeometry(
    val lineCharCounts: IntArray,
    val lineLefts: FloatArray,
    val lineRights: FloatArray,
    val lineTops: FloatArray,
    val lineBottoms: FloatArray
) {
    /** The number of physical lines crossed by the word range. */
    val lineCount: Int get() = lineCharCounts.size
}

/** Collects the first and last glyph bounds and character count per line for the inclusive range [startIdx]..[endIdx]. */
fun collectActiveFillGeometry(layout: ActiveFillLayout, startIdx: Int, endIdx: Int): ActiveFillLineGeometry {
    val firstLine = layout.getLineForOffset(startIdx)
    val lastLine = layout.getLineForOffset(endIdx)
    val lineCount = lastLine - firstLine + 1
    val lineCharCounts = IntArray(lineCount)
    val lineLefts = FloatArray(lineCount)
    val lineRights = FloatArray(lineCount)
    val lineTops = FloatArray(lineCount)
    val lineBottoms = FloatArray(lineCount)

    for (physLine in firstLine..lastLine) {
        val inRangeStart = maxOf(layout.getLineStart(physLine), startIdx)
        val inRangeEnd = minOf(layout.getLineEnd(physLine, visibleEnd = true) - 1, endIdx)
        val idx = physLine - firstLine
        if (inRangeStart <= inRangeEnd) {
            lineCharCounts[idx] = inRangeEnd - inRangeStart + 1
            val firstBox = layout.getBoundingBox(inRangeStart)
            val lastBox = layout.getBoundingBox(inRangeEnd)
            lineLefts[idx] = firstBox.left
            lineRights[idx] = lastBox.right
            lineTops[idx] = firstBox.top
            lineBottoms[idx] = lastBox.bottom
        }
    }

    return ActiveFillLineGeometry(lineCharCounts, lineLefts, lineRights, lineTops, lineBottoms)
}

/** Clip envelope in pixels for one physical line. Coordinates are meaningful only when [revealed] is true. */
data class FillLineRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val revealed: Boolean
)

/** Sweeps wrapped lines in character order (GH #820). Clip only rects with [FillLineRect.revealed] set. */
fun computeActiveFillRects(
    lineCharCounts: IntArray,
    lineLefts: FloatArray,
    lineRights: FloatArray,
    lineTops: FloatArray,
    lineBottoms: FloatArray,
    progress: Float,
    topHeadroom: Float,
    bottomHeadroom: Float,
    padding: Float
): List<FillLineRect> {
    val totalChars = lineCharCounts.sum()
    if (totalChars == 0) return emptyList()

    val progressChars = progress.coerceIn(0f, 1f) * totalChars

    var charOffset = 0
    return lineCharCounts.indices.map { i ->
        val count = lineCharCounts[i]
        val start = charOffset
        charOffset += count
        val end = charOffset

        if (count == 0 || progressChars <= start) {
            FillLineRect(lineLefts[i], lineTops[i], lineLefts[i], lineBottoms[i], revealed = false)
        } else if (progressChars >= end) {
            FillLineRect(
                left = lineLefts[i] - padding,
                top = lineTops[i] - topHeadroom - padding,
                right = lineRights[i] + padding,
                bottom = lineBottoms[i] + bottomHeadroom + padding,
                revealed = true
            )
        } else {
            val lineProgress = ((progressChars - start) / count).coerceIn(0f, 1f)
            val fillRight = lineLefts[i] + (lineRights[i] - lineLefts[i]) * lineProgress
            FillLineRect(
                left = lineLefts[i] - padding,
                top = lineTops[i] - topHeadroom - padding,
                right = fillRight + padding,
                bottom = lineBottoms[i] + bottomHeadroom + padding,
                revealed = true
            )
        }
    }
}

/** Returns line ranges relative to [startIdx] so overlapping fill envelopes cannot reveal the next line early (GH #820). */
fun activeWordLineCharRanges(layout: ActiveFillLayout, startIdx: Int, endIdx: Int): List<IntRange> {
    val firstLine = layout.getLineForOffset(startIdx)
    val lastLine = layout.getLineForOffset(endIdx)
    return (firstLine..lastLine).map { physLine ->
        val from = maxOf(layout.getLineStart(physLine), startIdx) - startIdx
        val to = minOf(layout.getLineEnd(physLine, visibleEnd = true) - 1, endIdx) - startIdx
        from..to
    }
}

/** Insets the clip to the true horizontal sweep frontier, keeping the vertical headroom. */
fun activeLineGateRect(lineRect: FillLineRect, horizontalPadding: Float): Rect =
    Rect(
        left = lineRect.left + horizontalPadding,
        top = lineRect.top,
        right = lineRect.right - horizontalPadding,
        bottom = lineRect.bottom
    )
