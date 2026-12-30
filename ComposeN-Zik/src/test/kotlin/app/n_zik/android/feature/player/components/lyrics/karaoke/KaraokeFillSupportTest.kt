package app.n_zik.android.feature.player.components.lyrics.karaoke

import androidx.compose.ui.graphics.Color
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KaraokeFillSupportTest {

    @Test
    fun wordStartsPreservePunctuationAndRejectMissingWords() {
        val a = KaraokeWord("A", 0L, 500L)
        val line = KaraokeLine(0L, "A, A", words = listOf(a, a))
        assertArrayEquals(intArrayOf(0, 3), karaokeWordStarts(line))
        assertNull(karaokeWordStarts(line.copy(text = "ABC")))
        assertNull(karaokeWordStarts(line.copy(text = "ABC", words = listOf(a, KaraokeWord("X", 500L, 800L)))))
    }


    private val karaokeFillGeometryScenarios by lazy { KaraokeFillGeometryScenarios(delta) }

    private val delta = 1e-3f

    @Test
    fun `a single line mid progress produces the legacy rect`() =
        karaokeFillGeometryScenarios.`a single line mid progress produces the legacy rect`()

    @Test
    fun `zero progress reveals no line`() =
        karaokeFillGeometryScenarios.`zero progress reveals no line`()

    @Test
    fun `full progress reveals the whole line`() =
        karaokeFillGeometryScenarios.`full progress reveals the whole line`()

    @Test
    fun `a wrapped word fills line 1 before touching line 2`() =
        karaokeFillGeometryScenarios.`a wrapped word fills line 1 before touching line 2`()

    @Test
    fun `a wrapped word fills line 2 only after line 1 is complete`() =
        karaokeFillGeometryScenarios.`a wrapped word fills line 2 only after line 1 is complete`()

    @Test
    fun `full progress on a wrapped word reveals every line`() =
        karaokeFillGeometryScenarios.`full progress on a wrapped word reveals every line`()

    @Test
    fun `full progress keeps each wrapped line's own bounds for the sung envelope`() =
        karaokeFillGeometryScenarios.`full progress keeps each wrapped line's own bounds for the sung envelope`()

    @Test
    fun `a right aligned line uses its own bounds`() =
        karaokeFillGeometryScenarios.`a right aligned line uses its own bounds`()

    @Test
    fun `a line with zero in range characters stays hidden`() =
        karaokeFillGeometryScenarios.`a line with zero in range characters stays hidden`()

    @Test
    fun `an empty range produces no rects`() =
        karaokeFillGeometryScenarios.`an empty range produces no rects`()

    @Test
    fun `a frontier exactly on a line boundary completes the line without starting the next`() =
        karaokeFillGeometryScenarios.`a frontier exactly on a line boundary completes the line without starting the next`()

    @Test
    fun `progress outside the zero to one range is clamped`() =
        karaokeFillGeometryScenarios.`progress outside the zero to one range is clamped`()

    @Test
    fun `a three line wrap fills the middle line after the first line is complete`() =
        karaokeFillGeometryScenarios.`a three line wrap fills the middle line after the first line is complete`()

    @Test
    fun `the geometry collects per-line bounds in reading order`() =
        karaokeFillGeometryScenarios.`the geometry collects per-line bounds in reading order`()

    @Test
    fun `the geometry clamps the word range to the per-line intersection`() =
        karaokeFillGeometryScenarios.`the geometry clamps the word range to the per-line intersection`()

    @Test
    fun `a single character word produces one entry for its own line only`() =
        karaokeFillGeometryScenarios.`a single character word produces one entry for its own line only`()

    @Test
    fun `line char ranges map a wrapped word onto its physical lines`() =
        karaokeFillGeometryScenarios.`line char ranges map a wrapped word onto its physical lines`()

    @Test
    fun `line char ranges clamp a partial word to the per-line intersection`() =
        karaokeFillGeometryScenarios.`line char ranges clamp a partial word to the per-line intersection`()

    @Test
    fun `line char ranges keep a single entry for a single line word`() =
        karaokeFillGeometryScenarios.`line char ranges keep a single entry for a single line word`()

    @Test
    fun `line gate rect strips the horizontal pad but keeps the vertical headroom`() =
        karaokeFillGeometryScenarios.`line gate rect strips the horizontal pad but keeps the vertical headroom`()

    @Test
    fun `line gate rect starts closed at the line frontier`() =
        karaokeFillGeometryScenarios.`line gate rect starts closed at the line frontier`()

    @Test
    fun `no line stays active in the gap after a line finished`() {
        val lines = listOf(
            KaraokeLine(timeMs = 0L, text = "A", words = listOf(KaraokeWord("A", 0L, 1000L))),
            KaraokeLine(timeMs = 5000L, text = "B", words = listOf(KaraokeWord("B", 5000L, 6000L)))
        )

        // 2s after line 0's last word ended, before line 1 starts: nothing is lit
        val active = computeActiveLineIndices(lines, currentPositionMs = 3000L)

        assertTrue(active.isEmpty())
    }

    @Test
    fun `no line re-selected after a background line finished`() {
        val lines = listOf(
            KaraokeLine(timeMs = 0L, text = "A", words = listOf(KaraokeWord("A", 0L, 1000L))),
            KaraokeLine(timeMs = 2000L, text = "(chorus)", words = listOf(KaraokeWord("ch", 2000L, 3000L)), isBackground = true),
            KaraokeLine(timeMs = 6000L, text = "B", words = listOf(KaraokeWord("B", 6000L, 7000L)))
        )

        // the chorus ended: the gap before the next line must be empty - the
        // previous non-background line must NOT snap back to selected
        val active = computeActiveLineIndices(lines, currentPositionMs = 4000L)

        assertTrue(active.isEmpty())
    }

    @Test
    fun `line is active within its word window with the 50ms early window`() {
        val lines = listOf(
            KaraokeLine(timeMs = 1000L, text = "A", words = listOf(KaraokeWord("A", 1000L, 2000L)))
        )

        assertTrue(0 in computeActiveLineIndices(lines, currentPositionMs = 950L)) // 50ms early window
        assertTrue(0 in computeActiveLineIndices(lines, currentPositionMs = 1500L)) // mid window
        assertTrue(computeActiveLineIndices(lines, currentPositionMs = 2001L).isEmpty()) // just after the end
    }

    @Test
    fun `wordless line stays active until the next line starts`() {
        val lines = listOf(
            KaraokeLine(timeMs = 0L, text = "A", words = listOf(KaraokeWord("A", 0L, 1000L))),
            KaraokeLine(timeMs = 3000L, text = "   ", words = emptyList()),
            KaraokeLine(timeMs = 6000L, text = "B", words = listOf(KaraokeWord("B", 6000L, 7000L)))
        )

        // the blank line's window is [2950, 6000]: only it is active until the
        // next line's 50ms early window opens
        assertEquals(setOf(1), computeActiveLineIndices(lines, currentPositionMs = 4000L))
        assertEquals(setOf(1), computeActiveLineIndices(lines, currentPositionMs = 5940L))
        assertEquals(setOf(1, 2), computeActiveLineIndices(lines, currentPositionMs = 5950L))
    }

    @Test
    fun `chorus line is hidden before its reveal`() {
        assertEquals(0f, karaokeLineOpacity(isBackground = true, isShown = false, isPastState = false))
    }

    @Test
    fun `chorus line is revealed while sung`() {
        assertEquals(0.8f, karaokeLineOpacity(isBackground = true, isShown = true, isPastState = false))
    }

    @Test
    fun `chorus line fades to the regular past-line dim level once in the past state`() {
        assertEquals(0.35f, karaokeLineOpacity(isBackground = true, isShown = true, isPastState = true))
    }

    @Test
    fun `regular line is opaque while active`() {
        assertEquals(1f, karaokeLineOpacity(isBackground = false, isShown = true, isPastState = false))
    }

    @Test
    fun `regular line is dimmed while idle`() {
        assertEquals(0.35f, karaokeLineOpacity(isBackground = false, isShown = false, isPastState = false))
    }

    @Test
    fun `line with words enters the past state after its sung settling tail`() {
        val line = KaraokeLine(timeMs = 0L, text = "hello", words = listOf(KaraokeWord("hello", 0L, 1000L)))

        assertFalse(isKaraokeLineInPastState(line, currentPositionMs = 1000L, nextLineStartMs = 3000L))
        assertFalse(isKaraokeLineInPastState(line, currentPositionMs = 2199L, nextLineStartMs = 3000L))
        assertTrue(isKaraokeLineInPastState(line, currentPositionMs = 2200L, nextLineStartMs = 3000L))
    }

    @Test
    fun `wordless line enters the past state from the next line start`() {
        val line = KaraokeLine(timeMs = 0L, text = "break", words = emptyList())

        assertFalse(isKaraokeLineInPastState(line, currentPositionMs = 1000L, nextLineStartMs = 2000L))
        assertFalse(isKaraokeLineInPastState(line, currentPositionMs = 1999L, nextLineStartMs = 2000L))
        assertTrue(isKaraokeLineInPastState(line, currentPositionMs = 2000L, nextLineStartMs = 2000L))
        // last line of the list: no next start, never in the past state
        assertFalse(isKaraokeLineInPastState(line, currentPositionMs = 999999L, nextLineStartMs = null))
    }

    @Test
    fun `regular line pops up while active`() {
        assertEquals(1.08f, karaokeLineScale(isBackground = false, isActive = true, animate = true))
    }

    @Test
    fun `regular line stays at base scale while idle`() {
        assertEquals(1f, karaokeLineScale(isBackground = false, isActive = false, animate = true))
    }

    @Test
    fun `chorus line never scales so its pop cannot shift the text`() {
        // Loader behavior: height + opacity only, constant scale.
        assertEquals(0.85f, karaokeLineScale(isBackground = true, isActive = true, animate = true), delta)
        assertEquals(0.85f, karaokeLineScale(isBackground = true, isActive = false, animate = true), delta)
    }

    @Test
    fun `chorus line collapses its slot while not sung`() {
        assertEquals(0f, karaokeLineHeightFraction(isBackground = true, isActive = false))
    }

    @Test
    fun `chorus line takes back its slot while sung`() {
        assertEquals(1f, karaokeLineHeightFraction(isBackground = true, isActive = true))
    }

    @Test
    fun `regular line always keeps its full slot`() {
        assertEquals(1f, karaokeLineHeightFraction(isBackground = false, isActive = true))
        assertEquals(1f, karaokeLineHeightFraction(isBackground = false, isActive = false))
    }

    @Test
    fun `regular line keeps animating inside its sung fade tail`() {
        val line = KaraokeLine(timeMs = 0L, text = "hello", words = listOf(KaraokeWord("hello", 0L, 1000L)))

        assertTrue(isKaraokeLineStillAnimating(line, currentPositionMs = 1300L))
        assertTrue(isKaraokeLineStillAnimating(line, currentPositionMs = 2200L)) // fade tail ends exactly
    }

    @Test
    fun `regular line stops animating while active or once the fade completed`() {
        val line = KaraokeLine(timeMs = 0L, text = "hello", words = listOf(KaraokeWord("hello", 0L, 1000L)))

        assertFalse(isKaraokeLineStillAnimating(line, currentPositionMs = 500L)) // still active
        assertFalse(isKaraokeLineStillAnimating(line, currentPositionMs = 1000L)) // deactivating frame
        assertFalse(isKaraokeLineStillAnimating(line, currentPositionMs = 2201L)) // past the fade tail
    }

    @Test
    fun `every branch shares one line height multiplier so branch switches never resize the item`() {
        // The animated and the static branch must lay a line out with the same height: a line
        // flips between the two branches on activation and at the end of the sung-fade tail, so

        // if either branch used a different line height the LazyColumn item would resize on the
        // switch and the whole list would jump. Both branches read this one shared constant;

        // pin the value so a drift re-creates the jump.
        assertEquals(1.4f, KARAOKE_LINE_HEIGHT_MULTIPLIER)
        // The regular line also keeps its full slot fraction in every state,
        // so only pixels (never the layout) change on the switch.
        assertEquals(1f, karaokeLineHeightFraction(isBackground = false, isActive = true))
        assertEquals(1f, karaokeLineHeightFraction(isBackground = false, isActive = false))
    }

    @Test
    fun `the scroll index switches to a chorus line when it is the only active line`() {
        // main line 0 ended, chorus line 1 is the active one -> the index must
        // point at the chorus so it advances to the center like a main line
        val lines = listOf(
            KaraokeLine(timeMs = 0L, text = "main", words = listOf(KaraokeWord("main", 0L, 1000L))),
            KaraokeLine(timeMs = 2000L, text = "oh", words = listOf(KaraokeWord("oh", 2000L, 3000L)), isBackground = true)
        )
        assertEquals(1, primaryLyricsIndex(lines, activeIndices = setOf(1), currentPositionMs = 2500L))
    }

    @Test
    fun `the scroll index keeps the furthest main line when main and chorus are both active`() {
        // a main line and a chorus are active at once -> the main line wins
        val lines = listOf(
            KaraokeLine(timeMs = 0L, text = "a", words = listOf(KaraokeWord("a", 0L, 4000L))),
            KaraokeLine(timeMs = 2000L, text = "b", words = listOf(KaraokeWord("b", 2000L, 4000L)), isBackground = true),
            KaraokeLine(timeMs = 3000L, text = "c", words = listOf(KaraokeWord("c", 3000L, 5000L)))
        )
        assertEquals(2, primaryLyricsIndex(lines, activeIndices = setOf(1, 2), currentPositionMs = 3500L))
    }

    @Test
    fun `the scroll index keeps the last passed main line when no line is active`() {
        // inside the gap after the chorus ended, before the next main line:
        // nothing is active, the list stays on the last passed main line
        val lines = listOf(
            KaraokeLine(timeMs = 0L, text = "main", words = listOf(KaraokeWord("main", 0L, 1000L))),
            KaraokeLine(timeMs = 2000L, text = "oh", words = listOf(KaraokeWord("oh", 2000L, 3000L)), isBackground = true)
        )
        assertEquals(0, primaryLyricsIndex(lines, activeIndices = emptySet(), currentPositionMs = 4000L))
    }

    @Test
    fun `the active gap resolves to the line that owns its window`() {
        val gapWindows = mapOf(0 to (5000L to 9000L))
        assertEquals(0, activeGapLine(gapWindows, currentPositionMs = 7000L))
        assertNull(activeGapLine(gapWindows, currentPositionMs = 4999L))
        assertNull(activeGapLine(gapWindows, currentPositionMs = 9000L)) // window is until (exclusive)
        assertNull(activeGapLine(emptyMap(), currentPositionMs = 7000L))
    }

    @Test
    fun `line item indices account for the header, initial loader and interleaved gap loaders`() {
        // Layout with the initial loader ON and a gap loader owned by line 1:
        //   0 = header, 1 = initial loader, 2 = line 0, 3 = line 1, 4 = line 1's gap loader,

        //   5 = line 2, 6 = line 3
        // Each line item AND its gap-loader item must advance the cursor, otherwise the

        // re-centering targets the wrong item and the text scrolls out of the visible area.
        val gapWindows = mapOf(1 to (5000L to 9000L))
        val indices = lyricsLineItemIndices(
            lineCount = 4,
            gapWindows = gapWindows,
            showIntervalIndicator = true,
            hasInitialLoader = true
        )
        assertArrayEquals(intArrayOf(2, 3, 5, 6), indices)
    }

    @Test
    fun `line item indices are contiguous when there are no gap loaders`() {
        // Without interleaved gap loaders every line is exactly one item apart:
        // header(0) + optional initial loader(1), then lines back to back.
        val withoutInitial = lyricsLineItemIndices(
            lineCount = 3,
            gapWindows = emptyMap(),
            showIntervalIndicator = true,
            hasInitialLoader = false
        )
        assertArrayEquals(intArrayOf(1, 2, 3), withoutInitial)

        val withInitial = lyricsLineItemIndices(
            lineCount = 3,
            gapWindows = emptyMap(),
            showIntervalIndicator = true,
            hasInitialLoader = true
        )
        assertArrayEquals(intArrayOf(2, 3, 4), withInitial)
    }

    @Test
    fun `line item indices ignore gap loaders when the indicator is disabled`() {
        // When the interval indicator is off, no gap-loader item is laid out,
        // so the lines stay contiguous even if gap windows exist.
        val gapWindows = mapOf(1 to (5000L to 9000L))
        val indices = lyricsLineItemIndices(
            lineCount = 3,
            gapWindows = gapWindows,
            showIntervalIndicator = false,
            hasInitialLoader = false
        )
        assertArrayEquals(intArrayOf(1, 2, 3), indices)
    }

    @Test
    fun `chorus line keeps animating inside its sung fade tail`() {
        // With the lead-out window the chorus stays revealed after deactivation,
        // so its last word must finish settling before the branch flips.
        val line = KaraokeLine(
            timeMs = 0L,
            text = "oh",
            words = listOf(KaraokeWord("oh", 0L, 1000L)),
            isBackground = true
        )

        assertTrue(isKaraokeLineStillAnimating(line, currentPositionMs = 1300L))
        assertFalse(isKaraokeLineStillAnimating(line, currentPositionMs = 2201L)) // past the fade tail
    }

    @Test
    fun `line without words never keeps animating`() {
        val line = KaraokeLine(timeMs = 0L, text = "break", words = emptyList())

        assertFalse(isKaraokeLineStillAnimating(line, currentPositionMs = 1300L))
    }

    @Test
    fun `sung word starts its settle at full accent color`() {
        val accent = Color(0xFF00FF00)

        assertEquals(accent, karaokeSungWordSettleColor(accent, wordEndMs = 1000L, currentPositionMs = 1000L))
    }

    @Test
    fun `sung word settles to the dimmed past-line accent after the color settle window`() {
        val accent = Color(0xFF00FF00)

        assertEquals(
            accent.copy(alpha = 0.5f),
            karaokeSungWordSettleColor(accent, wordEndMs = 1000L, currentPositionMs = 1300L)
        )
        // Clamped: stays on the dimmed past-line color past the settle
        assertEquals(
            accent.copy(alpha = 0.5f),
            karaokeSungWordSettleColor(accent, wordEndMs = 1000L, currentPositionMs = 5000L)
        )
    }

    @Test
    fun `sung word settle follows the same smoothstep easing as the motion decay`() {
        val accent = Color(0xFF00FF00)

        // Mid-settle (300ms window): smoothstep(0.5) = 0.5 -> alpha = 0.5 + 0.5 * 0.5 = 0.75
        val settled = karaokeSungWordSettleColor(accent, wordEndMs = 1000L, currentPositionMs = 1150L)
        assertEquals(0.75f, settled.alpha, delta)
    }

    @Test
    fun `chorus line is revealed during its lead in`() {
        val line = KaraokeLine(
            timeMs = 10000L,
            text = "oh",
            words = listOf(KaraokeWord("oh", 10000L, 12000L)),
            isBackground = true
        )

        // inside the 2s lead-in window: shown before the first word is sung
        assertTrue(isChorusLineShown(line, currentPositionMs = 8500L))
        // just outside the lead-in window: not shown yet
        assertFalse(isChorusLineShown(line, currentPositionMs = 7999L))
    }

    @Test
    fun `chorus line stays shown after it is sung`() {
        val line = KaraokeLine(
            timeMs = 10000L,
            text = "oh",
            words = listOf(KaraokeWord("oh", 10000L, 12000L)),
            isBackground = true
        )

        // just past the last word: the slot is kept (no de-pop)
        assertTrue(isChorusLineShown(line, currentPositionMs = 14001L))
        // far past the line: still shown, rendered in the past state
        assertTrue(isChorusLineShown(line, currentPositionMs = 50000L))
    }

    @Test
    fun `regular line is always shown`() {
        val line = KaraokeLine(timeMs = 0L, text = "A", words = listOf(KaraokeWord("A", 0L, 1000L)))

        assertTrue(isChorusLineShown(line, currentPositionMs = 500L))
        assertTrue(isChorusLineShown(line, currentPositionMs = 5000L))
    }

    @Test
    fun `chorus shown indices track the lead in window and stay after being sung`() {
        val regular = KaraokeLine(timeMs = 0L, text = "A", words = listOf(KaraokeWord("A", 0L, 1000L)))
        val chorus = KaraokeLine(
            timeMs = 10000L,
            text = "oh",
            words = listOf(KaraokeWord("oh", 10000L, 12000L)),
            isBackground = true
        )
        val lines = listOf(regular, chorus)

        // lead-in window starts at 10000 - 2000 = 8000
        assertEquals(emptyList<Int>(), chorusShownIndices(lines, currentPositionMs = 7999L))
        assertEquals(listOf(1), chorusShownIndices(lines, currentPositionMs = 8000L))
        // once sung, the chorus stays shown (no de-pop)
        assertEquals(listOf(1), chorusShownIndices(lines, currentPositionMs = 14001L))
        assertEquals(listOf(1), chorusShownIndices(lines, currentPositionMs = 50000L))
        // regular lines are never part of the chorus set
        assertEquals(emptyList<Int>(), chorusShownIndices(lines, currentPositionMs = 500L))
    }


    @Test
    fun `zoom respects finishing lines and the disabled preference`() {
        assertEquals(1.08f, karaokeLineScale(false, false, animate = true, finishing = true))
        assertEquals(1f, karaokeLineScale(false, true, animate = false))
        assertEquals(1f, karaokeLineScale(false, false, animate = false, finishing = true))
        assertEquals(0.85f, karaokeLineScale(true, true, animate = false))
    }
}
