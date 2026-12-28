package app.n_zik.android.feature.player.screen.artwork

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.feature.player.components.artwork.ArtworkDisplayColors
import app.n_zik.android.feature.player.components.artwork.M3ECoverColors

class PlayerArtworkBackgroundTest {
    private val palette = DefaultDarkColorPalette
    private val empty = PlayerBackgroundArtwork("track", null, 0, null, palette)
    private val art = ArtworkDisplayColors(
        palette = null, colors = null, dominant = null, background = Color.Magenta, foreground = null,
        forceDark = false, isMonochrome = false,
    )

    @Test
    fun `missing artwork and empty swatches retain the accent and background`() {
        val accent = palette.accent.toArgb()
        for (frame in listOf(empty, empty.copy(display = art))) {
            assertEquals(palette.background1, frame.playerCoverBackground())
            assertEquals(M3ECoverColors(accent, accent, accent, accent, accent, accent, accent), frame.playerCoverSwatches())
        }
    }

    @Test
    fun `dark artwork can supply a background without swatches`() {
        assertEquals(Color.Magenta, empty.copy(display = art.copy(forceDark = true)).playerCoverBackground())
    }

    @Test
    fun `the displayed cover owns both swatches and background during transitions`() {
        val swatches = M3ECoverColors(1, 2, 3, 4, 5, 6, 7)
        val frame = empty.copy(display = art.copy(colors = swatches))
        assertSame(swatches, frame.playerCoverSwatches())
        assertEquals(Color.Magenta, frame.playerCoverBackground())
        assertEquals(palette.background1, empty.copy(display = art.copy(colors = swatches, background = null)).playerCoverBackground())
    }
}
