package app.n_zik.android.feature.player.components.lyrics.karaoke

import kotlin.random.Random

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KaraokeLrcParserTest {
    private class CountedText(private val text: String) : CharSequence by text {
        var reads = 0

        override fun get(index: Int): Char {
            reads++
            return text[index]
        }
    }

    @Test
    fun `oversized words keep exact offsets without building an unbounded index`() {
        val match = "x".repeat(16_384)
        val tokens = listOf("bad", "xyz", "z".repeat(1_048_576), match, "end", match)
        val words = tokens.map { KaraokeWord(it, 0, 1) }
        for (line in listOf("a end", "a $match end")) {
            assertEquals(sequentialAlignment(line, words), alignKaraokeWords(line, words))
        }
    }

    @Test
    fun `a saturated word index remembers repeated misses and preserves later offsets`() {
        val line = "x".repeat(8192)
        val tokens = listOf("a", "b", "z".repeat(8192)) + List(2048) { "absent" } +
            listOf("xx", "absent", "xxx", "other", "absent", "x")
        val actual = measuredAlignment(line, tokens, baselinePasses = 2000, maxPasses = 6)
        assertEquals(listOf(0, 0, 2, 0, 0, 5), actual.takeLast(6).map(KaraokeWord::charStartIndex))
    }

    @Test
    fun `mismatched timings skip repeated failures without consuming later words or suffix matches`() {
        val line = "x".repeat(4096) + " she he"
        val tokens = List(512) { "absent-$it" } + listOf("he", "she", "he", "he", "")
        val actual = measuredAlignment(line, tokens, baselinePasses = 500, maxPasses = 5)
        assertEquals(listOf(4098, 0, 4101, 0, 4103), actual.takeLast(5).map(KaraokeWord::charStartIndex))
    }

    private fun measuredAlignment(
        line: String,
        tokens: List<String>,
        baselinePasses: Int,
        maxPasses: Int,
    ): List<KaraokeWord> {
        val words = tokens.map { KaraokeWord(it, 0, 1) }
        val baseline = CountedText(line)
        val expected = sequentialAlignment(baseline, words)
        val indexed = CountedText(line)
        val actual = alignKaraokeWords(indexed, words)
        assertEquals(expected, actual)
        assertTrue(baseline.reads > baselinePasses * line.length, "Sequential reads: ${baseline.reads}")
        assertTrue(indexed.reads <= maxPasses * line.length, "Indexed reads: ${indexed.reads}")
        return actual
    }

    @Test
    fun `indexed and sequential alignment agree on partial matches and repeated Unicode tokens`() {
        val random = Random(606)
        val alphabet = listOf("a", "ba", "aba", " ", "é", "音", "🎵", "")
        repeat(150) {
            val line = List(random.nextInt(35)) { alphabet.random(random) }.joinToString("")
            val words = List(45) { index ->
                val token = if (index % 7 == 0) "absent" else alphabet.random(random)
                KaraokeWord(token, index.toLong(), index + 1L, hasExplicitEnd = index % 2 == 0)
            }
            assertEquals(sequentialAlignment(line, words), alignKaraokeWords(line, words))
        }
    }

    private fun sequentialAlignment(text: CharSequence, words: List<KaraokeWord>): List<KaraokeWord> {
        var cursor = 0
        return words.map { word ->
            val index = text.indexOf(word.text, cursor)
            if (index < 0) word else {
                cursor = index + word.text.length
                word.copy(charStartIndex = index)
            }
        }
    }

    @Test
    fun `unsorted duet windows compare against all later gaps including discarded ones`() {
        fun line(
            time: Long,
            end: Long,
        ) = KaraokeLine(time, "", listOf(KaraokeWord("", time, end)))
        val lines =
            listOf(
                line(0, 0),
                line(5650, 4000),
                line(10650, 9000),
                line(15650, 30000),
                line(2000, 15000).copy(isBackground = true),
                line(4000, 15000),
                line(20650, 30000),
            )
        // [0,5000] overlaps [4000,10000], which overlaps [9000,15000]. Touching at 15000 survives.
        val windows = computeKaraokeGapWindows(lines).second
        assertEquals(listOf(2, 5), windows.keys.toList())
        assertEquals(9000L to 15000L, windows[2])
        assertEquals(15000L to 20000L, windows[5])
    }

    @Test
    fun `parseKaraokeLrc parses lines, word timings, agent and background tags`() {
        val lrc = """
            [00:01.00]{agent:v1}Hello world
            <Hello:1.0:1.5|world:1.5:2.0>
            [00:02.50]{bg}oh oh
            <oh:2.5:2.9|oh:2.9:3.3>
        """.trimIndent()

        val lines = parseKaraokeLrc(lrc)

        assertEquals(2, lines.size)

        val first = lines[0]
        assertEquals(1000L, first.timeMs)
        assertEquals("Hello world", first.text)
        assertEquals("v1", first.agent)
        assertFalse(first.isBackground)
        assertEquals(2, first.words.size)
        assertEquals("Hello", first.words[0].text)
        assertEquals(1000L, first.words[0].startMs)
        assertEquals(1500L, first.words[0].endMs)
        assertEquals(0, first.words[0].charStartIndex)
        assertEquals("world", first.words[1].text)
        assertEquals(6, first.words[1].charStartIndex)

        val second = lines[1]
        assertEquals(2500L, second.timeMs)
        assertEquals("oh oh", second.text)
        assertNull(second.agent)
        assertTrue(second.isBackground)
        assertEquals(2900L, second.words[1].startMs)
    }

    @Test
    fun `parseKaraokeLrc returns empty list for text without timestamps`() {
        assertTrue(parseKaraokeLrc("just some plain text without any tags").isEmpty())
    }

    @Test
    fun `computeKaraokeGapWindows reports initial gap when first line starts after 3 seconds`() {
        val lines = listOf(KaraokeLine(5000L, "a", listOf(KaraokeWord("a", 5000L, 6000L))))

        val (initialGap, gapWindows) = computeKaraokeGapWindows(lines)

        assertEquals(0L, initialGap?.first)
        assertEquals(4350L, initialGap?.second)
        // The last line uses a synthetic trailing window.
        assertEquals(setOf(0), gapWindows.keys)
        assertEquals(6000L, gapWindows[0]?.first)
        assertEquals(14350L, gapWindows[0]?.second)
    }

    @Test
    fun `computeKaraokeGapWindows detects gaps longer than 2500 ms between lines`() {
        val lines = listOf(
            KaraokeLine(0L, "first", listOf(KaraokeWord("first", 0L, 2000L))),
            KaraokeLine(6000L, "second", listOf(KaraokeWord("second", 6000L, 7000L)))
        )

        val (initialGap, gapWindows) = computeKaraokeGapWindows(lines)

        assertNull(initialGap)
        assertEquals(setOf(0, 1), gapWindows.keys)
        assertEquals(2000L, gapWindows[0]?.first)
        assertEquals(5350L, gapWindows[0]?.second)
        assertEquals(7000L, gapWindows[1]?.first)
        assertEquals(15350L, gapWindows[1]?.second)
    }

    @Test
    fun `computeKaraokeGapWindows removes overlapping windows keeping the later one`() {
        val lines = listOf(
            KaraokeLine(0L, "a", emptyList()),
            KaraokeLine(6000L, "b", listOf(KaraokeWord("b", 6000L, 1000L))),
            KaraokeLine(20000L, "c", emptyList())
        )

        val (_, gapWindows) = computeKaraokeGapWindows(lines)

        // The earlier overlapping gap is dropped and the independent trailing gap stays.
        assertEquals(setOf(1, 2), gapWindows.keys)
        assertEquals(1000L, gapWindows[1]?.first)
        assertEquals(19350L, gapWindows[1]?.second)
        assertEquals(22000L, gapWindows[2]?.first)
        assertEquals(29350L, gapWindows[2]?.second)
    }

    @Test
    fun `computeKaraokeGapWindows skips background lines`() {
        val lines = listOf(
            KaraokeLine(0L, "bg hum", emptyList(), isBackground = true),
            KaraokeLine(4000L, "vocal", emptyList())
        )

        val (initialGap, gapWindows) = computeKaraokeGapWindows(lines)

        assertEquals(0L, initialGap?.first)
        assertEquals(3350L, initialGap?.second)
        assertEquals(setOf(1), gapWindows.keys)
    }
}
