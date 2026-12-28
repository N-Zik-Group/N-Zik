package app.n_zik.android.feature.player.components.lyrics.karaoke

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawContext
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class KaraokeGlyphDrawingTest {
    private val canvas = mockk<Canvas>(relaxed = true)
    private val context = mockk<DrawContext>()
    private val scope = mockk<ContentDrawScope>(relaxed = true)
    private val box = Rect(10f, 4f, 18f, 16f)

    init {
        every { scope.drawContext } returns context
        every { context.canvas } returns canvas
    }

    @Test
    fun `the baseline is the pivot and clipping precedes the foreground draw`() {
        scope.drawKaraokeGlyph(box, offsetY = 3f, scale = 1.05f, showDebug = false, rise = 2f)
        verifyOrder {
            canvas.save()
            canvas.translate(14f, 17f)
            canvas.scale(1.05f, 1.05f)
            canvas.translate(-14f, -16f)
            canvas.clipRect(box)
            scope.drawContent()
            canvas.restore()
        }
        verify(exactly = 1) { scope.drawContent() }
    }

    @Test
    fun `the prior clip is restored even if the foreground draw fails`() {
        every { scope.drawContent() } throws IllegalStateException("Frame unavailable")
        assertThrows(IllegalStateException::class.java) {
            scope.drawKaraokeGlyph(box, offsetY = -1f, scale = 1f, showDebug = false)
        }
        verifyOrder {
            canvas.save()
            canvas.translate(14f, 15f)
            scope.drawContent()
            canvas.restore()
        }
    }
}
