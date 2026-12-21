package app.n_zik.android.feature.player.components.miniplayer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.android.app.navigation.header.topOverlayContentClearancePx

class TopMiniPlayerStackReserveTest {
    @Test fun `top navigation and mini each reserve space once as the mini appears`() {
        for (height in listOf(0f, 59f, 64f)) {
            assertEquals(height, topOverlayContentClearancePx(height, 0f))
            assertEquals(height + 40.5f, topOverlayContentClearancePx(height, 40.5f))
            assertEquals(height + 81f, topOverlayContentClearancePx(height, 81f))
        }
    }

    @Test fun `attached mini joins the row and reverses without changing initial scroll padding`() {
        for (height in listOf(59f, 64f)) {
            val inset = 24f + 64f + height + 8f
            for (offset in listOf(0f, -32f, -64f)) {
                fun padding(fold: Float) = miniPlayerTopDockPaddingPx(inset, offset, 64f, height, 48f, 8f, fold)
                assertEquals(inset + offset, padding(0f))
                assertEquals(88f + offset + (height - 48f) / 2f, padding(1f))
                assertEquals((padding(0f) + padding(1f)) / 2f, padding(.5f))
                assertEquals(padding(1f), padding(2f))
                assertEquals(padding(0f), padding(-1f))
            }
        }
    }

    @Test fun `standalone mini leaves the viewport with its header`() {
        assertEquals(96f, miniPlayerTopPaddingPx(96f, 0f, 64f, 64f))
        assertEquals(16f, miniPlayerTopPaddingPx(96f, -32f, 64f, 64f))
        assertEquals(-64f, miniPlayerTopPaddingPx(96f, -64f, 64f, 64f))
    }
}
