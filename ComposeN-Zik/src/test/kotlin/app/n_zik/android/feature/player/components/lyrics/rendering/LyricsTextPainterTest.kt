package app.n_zik.android.feature.player.components.lyrics.rendering

import androidx.compose.ui.graphics.Color
import app.n_zik.android.feature.lyrics.options.LyricsFontSize
import app.n_zik.android.feature.lyrics.options.LyricsHighlight
import app.n_zik.android.feature.lyrics.options.LyricsOutline
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class LyricsTextPainterTest {
    @Test
    fun `only solid outlines use palette colors and font specific widths`() {
        assertEquals(Color.White, LyricsOutline.Thememode.solidColor(true))
        assertEquals(Color.Black, LyricsOutline.Thememode.solidColor(false))
        assertEquals(Color.Black, LyricsOutline.Black.solidColor(true))
        assertEquals(Color.White, LyricsOutline.White.solidColor(false))
        for (outline in listOf(LyricsOutline.None, LyricsOutline.Glow, LyricsOutline.Rainbow)) {
            assertNull(outline.solidColor(true))
        }
        assertEquals(1.3f, solidOutlineWidth(LyricsFontSize.Light, 30f, true))
        assertEquals(10f, solidOutlineWidth(LyricsFontSize.Large, 30f, false))
        assertEquals(34f / 3.4f, solidOutlineWidth(LyricsFontSize.Custom, 34f, false))
        assertEquals(34f / 5.6f, solidOutlineWidth(LyricsFontSize.Custom, 34f, true))
    }

    @Test
    fun `karaoke and synced lyrics share active line colors`() {
        assertEquals(Color.Transparent, LyricsHighlight.None.lineBackground(true))
        assertEquals(Color.Transparent, LyricsHighlight.White.lineBackground(false))
        assertEquals(Color.White.copy(alpha = 0.5f), LyricsHighlight.White.lineBackground(true))
        assertEquals(Color.Black.copy(alpha = 0.5f), LyricsHighlight.Black.lineBackground(true))
    }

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
