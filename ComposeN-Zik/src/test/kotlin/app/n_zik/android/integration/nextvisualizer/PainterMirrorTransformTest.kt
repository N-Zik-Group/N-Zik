package app.n_zik.android.integration.nextvisualizer

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.nextvisualizer.painters.Painter
import app.n_zik.android.nextvisualizer.audio.VisualizerHelper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PainterMirrorTransformTest {
    private val painter = object : Painter() {
        override var paint = Paint().apply { color = Color.RED }
        override fun calc(helper: VisualizerHelper) = Unit
        override fun draw(canvas: Canvas, helper: VisualizerHelper) = Unit
    }

    @Test
    fun `dual sides mirror the same callback around the translated origin`() {
        val bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val initialSaveCount = canvas.saveCount

        painter.drawHelper(canvas, "ab", 0.5f, 0.5f) {
            canvas.drawRect(1f, 2f, 3f, 4f, painter.paint)
        }

        assertEquals(Color.RED, bitmap.getPixel(11, 12))
        assertEquals(Color.RED, bitmap.getPixel(11, 7))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(11, 10))
        assertEquals(initialSaveCount, canvas.saveCount)
    }

    @Test
    fun `dedicated second side callback draws without applying the shared mirror`() {
        val bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        painter.drawHelper(
            canvas, "b", 0.5f, 0.5f,
            da = { error("Unexpected first-side callback") },
            db = { canvas.drawRect(1f, 2f, 3f, 4f, painter.paint) },
            dab = { error("Unexpected combined callback") },
        )

        assertEquals(Color.RED, bitmap.getPixel(11, 12))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(11, 7))
    }
}
