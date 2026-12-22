package app.n_zik.android.feature.player.components.lyrics.karaoke

import androidx.compose.ui.graphics.Color

/** Finds lines active from 50 ms before their start through their final word, or the next line for wordless lines. */
fun computeActiveLineIndices(lines: List<KaraokeLine>, currentPositionMs: Long): Set<Int> {
    val active = mutableSetOf<Int>()
    for (i in lines.indices) {
        val line = lines[i]
        if (line.timeMs > currentPositionMs + 50L) break
        val lineEndMs = if (line.words.isNotEmpty()) {
            line.words.maxOf { it.endMs }
        } else {
            lines.getOrNull(i + 1)?.timeMs ?: Long.MAX_VALUE
        }
        if (currentPositionMs <= lineEndMs) {
            active.add(i)
        }
    }
    return active
}

/** Follows the latest active main line, then the latest active chorus, then the last passed main line. */
fun primaryLyricsIndex(lines: List<KaraokeLine>, activeIndices: Set<Int>, currentPositionMs: Long): Int {
    if (lines.isEmpty()) return 0
    val nonBgActive = activeIndices.filter { lines[it].isBackground.not() }
    if (nonBgActive.isNotEmpty()) return nonBgActive.max()
    val bgActive = activeIndices.filter { lines[it].isBackground }
    if (bgActive.isNotEmpty()) return bgActive.max()
    var lastNonBg = 0
    for (i in lines.indices) {
        if (lines[i].timeMs > currentPositionMs) break
        if (!lines[i].isBackground) lastNonBg = i
    }
    return lastNonBg
}

/** Maps lyric lines to item indices after the header and optional initial loader, accounting for interleaved gap loaders. */
fun lyricsLineItemIndices(
    lineCount: Int,
    gapWindows: Map<Int, Pair<Long, Long>>,
    showIntervalIndicator: Boolean,
    hasInitialLoader: Boolean
): IntArray {
    val base = 1 + (if (showIntervalIndicator && hasInitialLoader) 1 else 0)
    val indices = IntArray(lineCount)
    var next = base
    for (i in 0 until lineCount) {
        indices[i] = next
        next++ // the line item itself
        if (showIntervalIndicator && gapWindows.containsKey(i)) next++ // its gap-loader item
    }
    return indices
}

/** Finds the line whose gap loader should receive the scroll target at [currentPositionMs]. */
fun activeGapLine(gapWindows: Map<Int, Pair<Long, Long>>, currentPositionMs: Long): Int? =
    gapWindows.entries.firstOrNull { currentPositionMs in it.value.first until it.value.second }?.key

/** Changes the text opacity without resizing the line's slot. */
fun karaokeLineOpacity(isBackground: Boolean, isShown: Boolean, isPastState: Boolean): Float = when {
    isBackground -> when {
        !isShown -> 0f
        isPastState -> 0.35f
        else -> 0.8f
    }
    isShown -> 1f
    else -> 0.35f
}

/** Marks wordless lines as past at the next line, and sung lines after their settling tail. */
fun isKaraokeLineInPastState(line: KaraokeLine, currentPositionMs: Long, nextLineStartMs: Long?): Boolean {
    if (line.words.isNotEmpty()) {
        return currentPositionMs >= line.words.maxOf { it.endMs } + KARAOKE_SUNG_FADE_MS
    }
    return nextLineStartMs != null && currentPositionMs >= nextLineStartMs
}

/** Scales only active main lines so chorus text stays anchored as its slot expands. */
fun karaokeLineScale(isBackground: Boolean, isActive: Boolean, animate: Boolean, finishing: Boolean = false): Float = when {
    isBackground -> 0.85f
    animate && (isActive || finishing) -> 1.08f
    else -> 1f
}

/** Keeps the animated branch alive long enough to finish the last word's motion. */
const val KARAOKE_SUNG_FADE_MS = 1200L

/** Starts the chorus reveal before its first word so its slot has time to expand. */
const val CHORUS_LEAD_IN_MS = 2000L

/** Keeps chorus slots expanded from their lead-in through the past state to avoid shifting the list again. */
fun isChorusLineShown(line: KaraokeLine, currentPositionMs: Long): Boolean {
    if (!line.isBackground) return true
    val lineStartMs = line.words.firstOrNull()?.startMs ?: line.timeMs
    return currentPositionMs >= lineStartMs - CHORUS_LEAD_IN_MS
}

/** Tracks chorus slot changes so the view can recenter after the height animation. */
fun chorusShownIndices(lines: List<KaraokeLine>, currentPositionMs: Long): List<Int> =
    lines.indices.filter { i -> lines[i].isBackground && isChorusLineShown(lines[i], currentPositionMs) }

/** Lets chorus slots collapse while keeping main line slots full height. */
fun karaokeLineHeightFraction(isBackground: Boolean, isActive: Boolean): Float =
    if (isBackground) (if (isActive) 1f else 0f) else 1f

/** Keeps the final word's animation alive after the line has lost active status. */
fun isKaraokeLineStillAnimating(line: KaraokeLine, currentPositionMs: Long): Boolean {
    if (line.words.isEmpty()) return false
    val lineEndMs = line.words.maxOf { it.endMs }
    return currentPositionMs in (lineEndMs + 1L)..(lineEndMs + KARAOKE_SUNG_FADE_MS)
}

/** Settles color ahead of the motion decay to avoid a brightness gradient across the line. */
const val KARAOKE_SUNG_COLOR_SETTLE_MS = 300L

/** Shares the line height across animated and static text to keep the list steady when switching branches. */
const val KARAOKE_LINE_HEIGHT_MULTIPLIER = 1.4f

/** Eases each word to the static past-line accent so switching branches does not cause a visible jump. */
fun karaokeSungWordSettleColor(accent: Color, wordEndMs: Long, currentPositionMs: Long): Color {
    val fadeProgress = ((currentPositionMs - wordEndMs).toFloat() / KARAOKE_SUNG_COLOR_SETTLE_MS).coerceIn(0f, 1f)
    val settleFactor = 1f - (fadeProgress * fadeProgress * (3f - 2f * fadeProgress))
    return accent.copy(alpha = 0.5f + 0.5f * settleFactor)
}
