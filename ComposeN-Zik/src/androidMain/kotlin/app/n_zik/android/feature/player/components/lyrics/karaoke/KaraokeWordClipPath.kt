package app.n_zik.android.feature.player.components.lyrics.karaoke

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextLayoutResult

internal fun karaokeWordClipPath(layout: TextLayoutResult, startIdx: Int, endIdx: Int): Path {
    val path = Path()
    if (startIdx > endIdx || startIdx < 0 || endIdx >= layout.layoutInput.text.length) return path

    val startLine = layout.getLineForOffset(startIdx)
    val endLine = layout.getLineForOffset(endIdx)

    for (i in startLine..endLine) {
        val lineStartIdx = layout.getLineStart(i)
        val lineEndIdx = layout.getLineEnd(i, visibleEnd = true)
        val clipStartIdx = maxOf(startIdx, lineStartIdx)
        val clipEndIdx = minOf(endIdx, lineEndIdx - 1)

        if (clipStartIdx <= clipEndIdx) {
            val startBox = layout.getBoundingBox(clipStartIdx)
            val endBox = layout.getBoundingBox(clipEndIdx)
            path.addRect(Rect(startBox.left, startBox.top, endBox.right, endBox.bottom))
        }
    }
    return path
}
