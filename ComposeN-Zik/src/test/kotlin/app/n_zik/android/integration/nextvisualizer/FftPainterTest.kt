package app.n_zik.android.integration.nextvisualizer

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.apache.commons.math3.analysis.interpolation.LinearInterpolator
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.nextvisualizer.audio.VisualizerHelper
import app.n_zik.android.nextvisualizer.audio.VisualizerSnapshot
import app.n_zik.android.nextvisualizer.painters.fft.FftCBar
import app.n_zik.android.nextvisualizer.painters.fft.FftCPoly
import app.n_zik.android.nextvisualizer.painters.fft.FftCWave
import app.n_zik.android.nextvisualizer.painters.fft.FftPoly
import utils.ShadowVisualizerCaptureSizeRange

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, shadows = [ShadowVisualizerCaptureSizeRange::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FftPainterTest {
    private val helper = VisualizerHelper(7)

    @After
    fun resetProvider() {
        VisualizerHelper.resetForTests()
    }

    private fun spectrum(value: Int) {
        val bins = ByteArray(1024) { if (it % 2 == 0) value.toByte() else 0 }
        val snapshot = VisualizerSnapshot(bins, ByteArray(1024), 44100)
        VisualizerHelper.snapshotProvider = { snapshot }
    }

    @Test
    fun `circular seam and mirrored linear samples keep distinct amplitude rules`() {
        spectrum(20)
        val circle = FftCBar(power = true, ampR = 2f)
        val line = FftPoly(mirror = true, power = false, ampR = 3f)
        circle.calc(helper)
        line.calc(helper)
        assertEquals(8.0, circle.psf.value(0.0), 0.0001)
        assertEquals(8.0, circle.psf.value(circle.num.toDouble()), 0.0001)
        assertEquals(60.0, line.psf.value(0.0), 0.0001)
        assertEquals(60.0, line.psf.value(line.num.toDouble()), 0.0001)
        assertEquals(helper.hzToFftIndex(line.endHz) * 2, line.psf.knots.size)
    }

    @Test
    fun `circular bars hold each sample while polygons join adjacent samples on every side`() {
        val bars = FftCBar(num = 16, gapX = 0f, power = false)
        val poly = FftCPoly(num = 16, gapX = 0f, power = false)
        poly.paint.style = Paint.Style.FILL
        spectrum(12)
        bars.calc(helper)
        poly.calc(helper)
        val knots = DoubleArray(17) { it.toDouble() }
        val varying = LinearInterpolator().interpolate(knots, DoubleArray(17) { if (it % 2 == 0) 8.0 else 20.0 })
        val flat = LinearInterpolator().interpolate(knots, DoubleArray(17) { 12.0 })
        for (side in listOf("a", "b", "ab")) {
            bars.side = side
            poly.side = side
            val a = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            val b = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            bars.psf = flat
            poly.psf = flat
            bars.draw(Canvas(a), helper)
            poly.draw(Canvas(b), helper)
            assertTrue(side, a.sameAs(b))
            assertEquals(side, if (side == "b") Color.TRANSPARENT else Color.WHITE, a.getPixel(146, 104))
            assertEquals(side, if (side == "a") Color.TRANSPARENT else Color.WHITE, a.getPixel(133, 104))
            a.eraseColor(Color.TRANSPARENT)
            b.eraseColor(Color.TRANSPARENT)
            bars.psf = varying
            poly.psf = varying
            bars.draw(Canvas(a), helper)
            poly.draw(Canvas(b), helper)
            assertFalse(side, a.sameAs(b))
        }
    }

    @Test
    fun `quiet strokes skip drawing while combined filled waves retain a cutout`() {
        val bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val wave = FftCWave(Color.WHITE, side = "ab", power = false, ampR = 1f)
        wave.paint.style = Paint.Style.STROKE
        spectrum(5)
        wave.calc(helper)
        wave.draw(canvas, helper)
        assertTrue(bitmap.sameAs(Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)))
        wave.paint.style = Paint.Style.FILL
        wave.calc(helper)
        wave.draw(canvas, helper)
        assertEquals(Color.WHITE, bitmap.getPixel(140, 100))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(100, 100))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(152, 100))
    }
}
