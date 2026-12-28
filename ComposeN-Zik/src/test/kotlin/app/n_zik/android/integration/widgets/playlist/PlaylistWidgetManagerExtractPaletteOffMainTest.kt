package app.n_zik.android.integration.widgets.playlist

import app.n_zik.android.integration.widgets.appearance.widgetIconTintArgb
import app.n_zik.android.integration.widgets.appearance.widgetSecondaryTextArgb
import app.n_zik.android.integration.widgets.appearance.widgetTextArgb

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.integration.widgets.appearance.syntheticWidgetPalette
import app.n_zik.android.integration.widgets.appearance.widgetMeanBrightness
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaylistWidgetManagerExtractPaletteOffMainTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun solidBitmap(color: Int, size: Int = 16): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size) { color }
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        return bitmap
    }

    private class ProbeCompleteException : RuntimeException()

    private class ThreadProbingContext(base: Context) : ContextWrapper(base) {
        val firstPreferencesThreadName = AtomicReference<String?>(null)

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            firstPreferencesThreadName.compareAndSet(null, Thread.currentThread().name)
            throw ProbeCompleteException()
        }
    }

    // Block the test caller so the probe can distinguish it from the real media dispatcher.
    @Test
    fun `updateIdleWidget dispatches its internal work to a nzik-media thread, not the caller's thread`() = runBlocking {
        val bitmap = solidBitmap(Color.rgb(80, 40, 220))

        // updateWidgets() sets lastWidgetState as its very first statement, before its own early
        // return (no widgets registered under Robolectric) -- this is enough to populate the

        // state updateIdleWidget() needs, without going through its own withContext(MEDIA) block.
        PlaylistWidgetManager.updateWidgets(
            context = context,
            title = "Title",
            artist = "Artist",
            artworkBitmap = bitmap,
            isPlaying = false,
            likeState = null,
        )

        val probeContext = ThreadProbingContext(context)
        val callerThreadName = Thread.currentThread().name

        try {
            // Stop at the measured boundary; later rendering needs a live UI looper and database.
            PlaylistWidgetManager.updateIdleWidget(probeContext, appWidgetId = 1, options = Bundle())
        } catch (_: ProbeCompleteException) {
            // Only the deliberate probe stop is expected; unrelated failures must fail the test.
        }

        val threadName = probeContext.firstPreferencesThreadName.get()
        assertTrue("expected the initial palette/profile preferences access to have been observed", threadName != null)
        assertNotEquals(
            "updateIdleWidget's internal work must not run on the caller's (UI-simulating) thread",
            callerThreadName,
            threadName
        )
        assertTrue(
            "expected nzik-media-* but was $threadName",
            threadName?.startsWith("nzik-media-") == true
        )
    }

    @Test
    fun `widgetTextArgb, widgetSecondaryTextArgb and widgetIconTintArgb follow the effective palette tone`() {
        val lightTone = syntheticWidgetPalette(toneIsDark = false)
        val darkTone = syntheticWidgetPalette(toneIsDark = true)

        // The pure helpers resolve exactly the palette's own fields -- the legacy
        // light-mode branch hardcoded black for the text instead of following the tone.
        assertEquals(lightTone.text.toArgb(), widgetTextArgb(lightTone))
        assertEquals(darkTone.text.toArgb(), widgetTextArgb(darkTone))
        assertEquals(lightTone.textSecondary.toArgb(), widgetSecondaryTextArgb(lightTone))
        assertEquals(darkTone.textSecondary.toArgb(), widgetSecondaryTextArgb(darkTone))
        assertEquals(lightTone.iconButtonPlayer.toArgb(), widgetIconTintArgb(lightTone))
        assertEquals(darkTone.iconButtonPlayer.toArgb(), widgetIconTintArgb(darkTone))

        // A light tone must yield dark ARGBs and a dark tone light ARGBs -- no hardcoded
        // black/white keyed on isSystemInDarkMode (spec-achromatic-ramp-luminance-cap).
        assertTrue("light-tone text must be a dark ARGB", widgetMeanBrightness(widgetTextArgb(lightTone)) < 0.5f)
        assertTrue("dark-tone text must be a light ARGB", widgetMeanBrightness(widgetTextArgb(darkTone)) > 0.5f)
        assertTrue("light-tone secondary text must be a dark ARGB", widgetMeanBrightness(widgetSecondaryTextArgb(lightTone)) < 0.5f)
        assertTrue("dark-tone secondary text must be a light ARGB", widgetMeanBrightness(widgetSecondaryTextArgb(darkTone)) > 0.5f)
        assertTrue("light-tone icon tint must be a dark ARGB", widgetMeanBrightness(widgetIconTintArgb(lightTone)) < 0.5f)
        assertTrue("dark-tone icon tint must be a light ARGB", widgetMeanBrightness(widgetIconTintArgb(darkTone)) > 0.5f)
    }
}
