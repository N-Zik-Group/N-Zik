package app.n_zik.android.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.R
import app.n_zik.android.components.ui.screens.home.quickpicks.HomeShortcut
import app.n_zik.android.components.ui.screens.home.quickpicks.widgetShortcuts
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.ui.styling.DefaultDarkColorPalette

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeWidgetArtworkKeyTest {
    @Test
    fun `only matching playback updates reuse the shelf and changed accents repaint fallbacks`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val key = HomeWidgetArtworkKey("a", 1, Color.RED)
        val shelf = HomeWidgetShelf(key, emptyList(), emptyList())
        assertSame(shelf, shelf.reuseFor(true, key.copy()))
        assertNull(shelf.reuseFor(false, key))
        assertNull(shelf.reuseFor(true, key.copy(profile = "b")))
        assertNull(shelf.reuseFor(true, key.copy(heart = 2)))
        val next = key.copy(accent = Color.BLUE)
        assertNull(shelf.reuseFor(true, next))
        for (type in listOf("favorites", "downloaded")) {
            assertEquals(Color.RED, widgetIcon(context, type, key.accent).getPixel(0, 0))
            assertEquals(Color.BLUE, widgetIcon(context, type, next.accent).getPixel(0, 0))
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    // Wait for each publication before inspecting its RemoteViews on the Robolectric thread.
    fun `successive playback publications repaint fallback artwork and preserve the loaded cover`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = mockk<AppWidgetManager>()
        val component = ComponentName(context, QuickAccessWidgetReceiver::class.java)
        val publications = mutableListOf<RemoteViews>()
        val source = "https://example.org/cover.jpg"
        val cover = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val shortcuts = listOf(
            HomeShortcut("downloaded", "downloads", "Downloads"),
            HomeShortcut("album", "album", "Album", source),
        )
        every { manager.getAppWidgetIds(any()) } answers {
            if (firstArg<ComponentName>() == component) intArrayOf(42) else intArrayOf()
        }
        every { manager.getAppWidgetOptions(42) } returns Bundle()
        every { manager.updateAppWidget(42, capture(publications)) } returns Unit

        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            mockkStatic(::widgetShortcuts, ::widgetBadges, ::widgetArtworkPalette)
            mockkObject(ImageCacheFactory)
            coEvery { widgetShortcuts(context, false) } returns shortcuts
            coEvery { widgetBadges(context, shortcuts) } returns List(shortcuts.size) { WidgetBadges(null, false) }
            coEvery { ImageCacheFactory.loadBitmap(source, requestSize = any(), profile = any()) } returns cover

            for ((index, accent) in listOf(Color.RED, Color.BLUE).withIndex()) {
                every { widgetArtworkPalette(context, any()) } returns DefaultDarkColorPalette.copy(accent = ComposeColor(accent))
                publishHomeWidgets(context, manager, playbackUpdate = true)
                assertEquals(index + 1, publications.size)
                val root = publications.last().apply(context, FrameLayout(context))
                val row = root.findViewById<LinearLayout>(R.id.widget_home_row)
                fun pixel(tile: Int): Int {
                    val art = row.getChildAt(tile).findViewById<ImageView>(R.id.widget_home_art)
                    val bitmap = (art.drawable as BitmapDrawable).bitmap
                    return bitmap.getPixel(bitmap.width / 2, bitmap.height / 8)
                }
                assertEquals(accent, pixel(0))
                assertEquals(Color.GREEN, pixel(1))
            }
        } finally {
            every { manager.getAppWidgetIds(any()) } returns intArrayOf()
            publishHomeWidgets(context, manager, playbackUpdate = true)
            unmockkObject(ImageCacheFactory)
            unmockkStatic(::widgetShortcuts, ::widgetBadges, ::widgetArtworkPalette)
            Dispatchers.resetMain()
        }
    }
}
