package app.n_zik.android.integration.widgets.playback

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.integration.widgets.appearance.syntheticWidgetPalette
import app.n_zik.android.integration.widgets.appearance.widgetMeanBrightness
import app.n_zik.android.integration.widgets.appearance.WidgetAppearance
import app.n_zik.android.integration.widgets.appearance.widgetArtworkPalette
import app.n_zik.android.integration.widgets.appearance.widgetIconTintArgb
import app.n_zik.android.integration.widgets.appearance.widgetTextArgb
import app.n_zik.android.integration.widgets.NZikWidgetManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NZikWidgetManagerExtractPaletteOffMainTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun solidBitmap(color: Int, size: Int = 16): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size) { color }
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        return bitmap
    }

    private class ThreadProbingContext(base: Context) : ContextWrapper(base) {
        @Volatile
        var sharedPreferencesThreadName: String? = null

        @Volatile
        var paletteThreadName: String? = null

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            val thread = Thread.currentThread()
            sharedPreferencesThreadName = thread.name
            // Later profile checks can run on DATA after the palette has already been resolved.
            if (thread.stackTrace.any { it.methodName == ::widgetArtworkPalette.name }) {
                paletteThreadName = thread.name
            }
            return super.getSharedPreferences(name, mode)
        }
    }

    // Block the test caller so the probe can distinguish it from the real media dispatcher.
    @Test
    fun `updateWidgets skips palette work if no widget is installed`() = runBlocking {
        val probeContext = ThreadProbingContext(context)
        NZikWidgetManager.updateWidgets(
            context = probeContext,
            title = "Title",
            artist = "Artist",
            artworkBitmap = solidBitmap(Color.BLUE),
            isPlaying = false,
            likeState = null,
        )
        assertNull(probeContext.sharedPreferencesThreadName)
    }

    // Block the test caller so the probe can distinguish it from the real media dispatcher.
    @Test
    fun `updateWidgets dispatches its internal work to a nzik-media thread, not the caller's thread`() = runBlocking {
        val probeContext = ThreadProbingContext(context)
        val callerThreadName = Thread.currentThread().name
        val bitmap = solidBitmap(Color.rgb(50, 150, 250))

        // Exercise the render path without binding launcher RemoteViews in this test.
        mockkObject(WidgetAppearance)
        try {
            every { WidgetAppearance.hasWidgets(probeContext) } returns true
            NZikWidgetManager.updateWidgets(
                context = probeContext,
                title = "Title",
                artist = "Artist",
                artworkBitmap = bitmap,
                isPlaying = false,
                likeState = null,
            )
        } finally {
            unmockkObject(WidgetAppearance)
        }
        val threadName = checkNotNull(probeContext.paletteThreadName) { "No preferences read by widgetArtworkPalette" }
        assertNotEquals(
            "updateWidgets' internal work must not run on the caller's (UI-simulating) thread",
            callerThreadName,
            threadName
        )
        assertTrue(
            "expected nzik-media-* but was $threadName",
            threadName.startsWith("nzik-media-")
        )
    }

    @Test
    fun `widgetTextArgb and widgetIconTintArgb follow the effective palette tone, not the system theme`() {
        val lightTone = syntheticWidgetPalette(toneIsDark = false)
        val darkTone = syntheticWidgetPalette(toneIsDark = true)

        // The pure helpers resolve exactly the palette's own fields.
        assertEquals(lightTone.text.toArgb(), widgetTextArgb(lightTone))
        assertEquals(darkTone.text.toArgb(), widgetTextArgb(darkTone))
        assertEquals(lightTone.iconButtonPlayer.toArgb(), widgetIconTintArgb(lightTone))
        assertEquals(darkTone.iconButtonPlayer.toArgb(), widgetIconTintArgb(darkTone))

        // A light tone must yield dark ARGBs and a dark tone light ARGBs -- no hardcoded
        // black/white keyed on isSystemInDarkMode (spec-achromatic-ramp-luminance-cap).
        assertTrue("light-tone text must be a dark ARGB", widgetMeanBrightness(widgetTextArgb(lightTone)) < 0.5f)
        assertTrue("dark-tone text must be a light ARGB", widgetMeanBrightness(widgetTextArgb(darkTone)) > 0.5f)
        assertTrue("light-tone icon tint must be a dark ARGB", widgetMeanBrightness(widgetIconTintArgb(lightTone)) < 0.5f)
        assertTrue("dark-tone icon tint must be a light ARGB", widgetMeanBrightness(widgetIconTintArgb(darkTone)) > 0.5f)
    }
}
