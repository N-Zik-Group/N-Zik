package app.n_zik.android.feature.player.components.lyrics.karaoke

import app.n_zik.android.betterlyrics.TTMLParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TtmlKaraokeRoundTripTest {
    @Test
    fun `TTML foreground words and background text survive the LRC handoff`() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body>
                <div>
                  <p begin="00:10.000" ttm:agent="v1">
                    <span begin="00:10.000" end="00:10.500">Hello</span>
                    <span begin="00:10.600" end="00:11.000">world</span>
                  </p>
                  <p begin="00:11.200" ttm:agent="v1">
                    <span ttm:role="x-bg">Echo</span>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val parsed = TTMLParser.parseTTML(ttml)
        val lines = parseKaraokeLrc(TTMLParser.toLRC(parsed))

        assertEquals(2, lines.size)
        assertEquals("Hello world", lines[0].text)
        assertEquals("v1", lines[0].agent)
        assertFalse(lines[0].isBackground)
        assertEquals(
            listOf(
                KaraokeWord("Hello", 10_000, 10_500, charStartIndex = 0),
                KaraokeWord("world", 10_600, 11_000, charStartIndex = 6),
            ),
            lines[0].words,
        )
        assertEquals("Echo", lines[1].text)
        assertEquals(11_200L, lines[1].timeMs)
        assertTrue(lines[1].isBackground)
    }
}
