package app.n_zik.android.feature.player.components.lyrics.rendering

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LyricsLineAlignmentTest {

    @Test
    fun `romanization sends CRLF boundaries and recognizes the provider escaped CR`() {
        val lines = listOf("\u661f\u304c\u5149\u308b", "\u6d77\u304c\u9759\u304b", "\u98a8\u304c\u5439\u304f")
        val request = buildRomanizationRequest(lines)
        val sameTextResponse = lines.joinToString("\\r\n")

        assertEquals(lines.joinToString("\r\n"), request)
        assertTrue(lyricsResponseMatchesSource(request, sameTextResponse, romanizationOnly = true))
        assertFalse(lyricsResponseMatchesSource(request, sameTextResponse, romanizationOnly = false))
        assertEquals(
            listOf("Hoshi ga hikaru", "umi ga shizuka", "kazegafuku"),
            alignLyricsResponse("Hoshi ga hikaru \\r umi ga shizuka \\r kazegafuku", expectedLineCount = lines.size),
        )
    }

    @Test
    fun `ordinary and escaped line endings keep the same response rows`() {
        val expected = listOf("first", "\"middle\"", "last")

        assertEquals(expected, alignLyricsResponse("first\r\n\"middle\"\nlast", expectedLineCount = 3))
        assertEquals(expected, alignLyricsResponse("first\\r\\n\\\"middle\\\"\\nlast", expectedLineCount = 3))
        assertEquals(expected, alignLyricsResponse("first\\r\"middle\"\rlast", expectedLineCount = 3))
    }

    @Test
    fun `escaped romanization stays with its original row in either display mode`() {
        val originals = listOf("\u305d\u3089", "\u3046\u307f")
        val response = checkNotNull(alignLyricsResponse("sora\\numi", expectedLineCount = originals.size))

        assertEquals(
            listOf("sora", "umi"),
            originals.mapIndexed { index, original ->
                formatAlignedLyricsLine(original, response[index], showSecondLine = false)
            },
        )
        assertEquals(
            listOf("\u305d\u3089\n[sora]", "\u3046\u307f\n[umi]"),
            originals.mapIndexed { index, original ->
                formatAlignedLyricsLine(original, response[index], showSecondLine = true)
            },
        )
    }

    @Test
    fun `ambiguous boundaries keep the originals in both display modes`() {
        val originals = listOf("first original", "second original")

        for (providerResponse in listOf("merged lines", "extra\\nresponse\\nrow")) {
            val response = alignLyricsResponse(providerResponse, expectedLineCount = originals.size)

            assertNull(response)
            for (showSecondLine in listOf(false, true)) {
                assertEquals(
                    originals,
                    originals.mapIndexed { index, original ->
                        formatAlignedLyricsLine(original, response?.get(index), showSecondLine)
                    },
                )
            }
        }
    }

    @Test
    fun `an empty provider row keeps its original and does not shift later rows`() {
        val response = checkNotNull(alignLyricsResponse("first\\n\\nthird", expectedLineCount = 3))

        assertEquals("second original", formatAlignedLyricsLine("second original", response[1], showSecondLine = true))
        assertEquals("third original\n[third]", formatAlignedLyricsLine("third original", response[2], showSecondLine = true))
    }
}
