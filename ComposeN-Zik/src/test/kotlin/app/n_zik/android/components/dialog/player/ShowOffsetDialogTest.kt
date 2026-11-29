package app.n_zik.android.components.dialog.player

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ShowOffsetDialogTest {
    @Test
    fun `pasted offsets keep only a leading minus and allow a pending sign`() {
        assertEquals("-12", filterLyricsOffsetInput("-1-2"))
        assertEquals("-500", filterLyricsOffsetInput("--500"))
        assertEquals("12", filterLyricsOffsetInput("1-2"))
        assertEquals("-", filterLyricsOffsetInput("-"))
        assertEquals("-", filterLyricsOffsetInput("0-"))
        assertEquals("", filterLyricsOffsetInput(""))
    }

    @Test
    fun `step controls preserve fine adjustment beyond three seconds`() {
        assertEquals(4950, steppedLyricsOffset(5000, -50))
        assertEquals(-4950, steppedLyricsOffset(-5000, 50))
        assertEquals(9999, steppedLyricsOffset(9990, 50))
        assertEquals(-9999, steppedLyricsOffset(-9990, -50))
    }

    @Test
    fun `slider reaches both manual entry limits and rounds to the nearest hundred`() {
        assertEquals(-9999, sliderLyricsOffset(-9999f))
        assertEquals(9999, sliderLyricsOffset(9999f))
        assertEquals(5000, sliderLyricsOffset(4975f))
        assertEquals(-5000, sliderLyricsOffset(-4975f))
    }
}
