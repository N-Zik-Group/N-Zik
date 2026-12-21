package app.n_zik.android.core.resources

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.R

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaybackDrawableTest {
    @Test
    fun `shuffle and period icons keep distinct ids and visible pixels`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val ids = listOf(R.drawable.shuffle, R.drawable.shuffle_ok, R.drawable.shuffle_filled,
            R.drawable.stat_3months, R.drawable.stat_6months)
        assertEquals(ids.size, ids.distinct().size)
        for (id in ids) {
            val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            val icon = requireNotNull(app.getDrawable(id))
            icon.setBounds(0, 0, 96, 96)
            icon.draw(Canvas(bitmap))
            val pixels = IntArray(96 * 96)
            bitmap.getPixels(pixels, 0, 96, 0, 0, 96, 96)
            assertTrue(app.resources.getResourceEntryName(id), pixels.any { it ushr 24 != 0 })
        }
    }
}
