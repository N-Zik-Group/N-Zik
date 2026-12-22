package app.n_zik.android.feature.player.components.lyrics.rendering

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LyricsTextPainterTest {
    @Test
    fun `only enabled synced lyrics follow the active line`() {
        for (current in listOf(true, false)) {
            assertEquals(1f, lyricsLineScale(false, current, animate = true))
            assertEquals(1f, lyricsLineScale(false, current, animate = false))
            assertEquals(1f, lyricsLineScale(true, current, animate = false))
            assertEquals(if (current) 1.08f else 0.92f, lyricsLineScale(true, current, animate = true))
        }
    }
}
