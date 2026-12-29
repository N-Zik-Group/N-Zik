package app.n_zik.android.integration.widgets.playback

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.xmlpull.v1.XmlPullParser

import app.n_zik.android.R
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.DefaultLightColorPalette
import app.n_zik.android.integration.widgets.NZikWidgetManager
import app.n_zik.android.integration.widgets.home.homeWidgetViews
import app.n_zik.android.integration.widgets.playlist.PlaylistWidgetManager

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 33], application = Application::class, qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetIdleLayoutTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val surface = DefaultDarkColorPalette.background1.toArgb()
    private val accent = DefaultDarkColorPalette.accent.toArgb()

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun cleanup() { Dispatchers.resetMain() }

    @Test fun `launcher layouts show the default controls before a service or library update`() {
        val record = inflate(initialLayout(R.xml.turntable_widget_info), 110, 110)
        record.checkColors(R.id.widget_turntable_nav_bg_image, R.id.widget_turntable_play_bg_image,
            R.id.widget_turntable_like_bg_image)
        record.checkLogo(R.id.widget_turntable_album_art)
        record.checkControls(R.id.widget_turntable_prev_button, R.id.widget_turntable_next_button,
            R.id.widget_turntable_play_pause, R.id.widget_turntable_like_button)
        record.checkHidden(R.id.widget_turntable_chronometer, R.id.widget_turntable_total_duration)
        val nav = record.boundsOf(R.id.widget_turntable_nav_bg_image)
        val like = record.boundsOf(R.id.widget_turntable_like_button)
        assertTrue(nav.bottom <= like.top && like.right <= record.width - record.paddingRight)

        val large = inflate(initialLayout(R.xml.turntable_widget_info), 200, 226)
        assertEquals(Rect(4, 17, 196, 209), large.boundsOf(R.id.widget_turntable_album_art))
        assertEquals(Rect(16, 153, 60, 197), large.boundsOf(R.id.widget_turntable_play_container))
        assertEquals(Rect(140, 153, 184, 197), large.boundsOf(R.id.widget_turntable_like_button))

        for (provider in listOf(R.xml.playlist_widget_info, R.xml.quick_access_widget_info, R.xml.quick_picks_widget_info)) {
            val root = inflate(initialLayout(provider), 200, 200)
            root.checkColors(R.id.widget_bg_image, R.id.widget_playlist_play_pause_bg_image,
                R.id.widget_playlist_like_button_bg_image)
            root.checkText(R.id.widget_playlist_song_title)
            root.checkText(R.id.widget_playlist_artist_name)
            if (provider != R.xml.playlist_widget_info) {
                root.checkHidden(R.id.widget_home_title)
                root.checkText(R.id.widget_home_empty)
            }
            root.checkLogo(R.id.widget_playlist_album_art)
            root.checkControls(R.id.widget_playlist_prev_icon, R.id.widget_playlist_play_pause,
                R.id.widget_playlist_next_icon, R.id.widget_playlist_like_button)
            root.checkHidden(R.id.widget_playlist_chronometer, R.id.widget_playlist_total_duration,
                R.id.widget_progress_track, R.id.widget_playlist_progress_fill)
        }
    }

    @Test fun `launcher music is centered at Pixel size and keeps controls within minimum bounds`() {
        val music = initialLayout(R.xml.music_widget_info)
        for ((width, height) in listOf(406 to 226, 200 to 40, 200 to 200)) {
            val root = inflate(music, width, height)
            root.checkColors(R.id.widget_bg_image, R.id.widget_play_pause_bg_image, R.id.widget_like_button_bg_image)
            root.checkText(R.id.widget_song_title)
            root.checkLogo(R.id.widget_album_art)
            root.checkControls(R.id.widget_prev_icon, R.id.widget_play_pause, R.id.widget_next_icon, R.id.widget_like_button)
            val card = root.boundsOf(R.id.widget_bg_image)
            val art = root.boundsOf(R.id.widget_album_art)
            val title = root.boundsOf(R.id.widget_song_title)
            val play = root.boundsOf(R.id.widget_play_pause_bg_image)
            assertEquals(minOf(152, height), card.height())
            assertEquals(height / 2, card.centerY())
            assertTrue(card.contains(art) && art.right <= title.left && title.bottom <= play.top)
            assertEquals(art.width(), art.height())
            if (width == 406) {
                assertEquals(96, art.width())
                assertEquals(16, art.left)
                assertEquals(48, play.width())
                assertEquals(48, play.height())
                root.checkText(R.id.widget_artist_name)
                assertTrue(root.boundsOf(R.id.widget_artist_name).bottom <= play.top)
            } else {
                assertTrue(art.width() >= 40)
            }
        }
    }

    @Test fun `music size variants have contrast before the dynamic palette arrives`() {
        val square = inflate(R.layout.widget_compact_square, 140, 140)
        square.checkColors(R.id.widget_compact_bg_image, R.id.widget_compact_play_pill_bg,
            R.id.widget_compact_like_button_bg)
        val pill = square.boundsOf(R.id.widget_compact_play_pill_bg)
        assertTrue(pill.contains(square.boundsOf(R.id.widget_compact_prev_icon)))
        assertTrue(pill.contains(square.boundsOf(R.id.widget_compact_next_icon)))
        square.checkControls(R.id.widget_compact_prev_icon, R.id.widget_compact_play_pause,
            R.id.widget_compact_next_icon, R.id.widget_compact_like_button)
        val full = inflate(R.layout.widget_music_player, 340, 200)
        full.checkColors(R.id.widget_bg_image, R.id.widget_play_pause_bg_image, R.id.widget_like_button_bg_image)
        full.checkText(R.id.widget_song_title)
        full.checkText(R.id.widget_artist_name)
        full.checkLogo(R.id.widget_album_art)
        full.checkControls(R.id.widget_prev_icon, R.id.widget_play_pause, R.id.widget_next_icon, R.id.widget_like_button)
        full.checkHidden(R.id.widget_chronometer, R.id.widget_total_duration, R.id.widget_progress_track,
            R.id.widget_progress_fill)
    }

    // Robolectric invokes synchronous tests while the widget factories suspend for measurement.
    @Test fun `idle refresh fits a narrow tall host and keeps the clock hidden`() = runBlocking {
        val views = NZikWidgetManager.createRemoteViewsForSize(
            context, options(200, 200), context.getString(R.string.widget_not_playing_status),
            context.getString(R.string.widget_action_tap_to_play), null, false, null, 0, 0, DefaultDarkColorPalette, null,
        )
        val root = inflate(views.layoutId, 200, 200)
        views.reapply(context, root)
        root.measureHost(200, 200)
        root.checkText(R.id.widget_song_title)
        assertTrue(root.boundsOf(R.id.widget_album_art).width() >= 56)
        root.checkControls(R.id.widget_prev_icon, R.id.widget_play_pause, R.id.widget_next_icon, R.id.widget_like_button)
        root.checkHidden(R.id.widget_chronometer, R.id.widget_total_duration, R.id.widget_progress_track,
            R.id.widget_progress_fill)
    }

    // Reapply production RemoteViews to the same host across all states before leaving this synchronous test.
    @Test fun `playback replaces the defaults and pause preserves the cover and real progress`() = runBlocking {
        val size = options(340, 240)
        val cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.CYAN) }
        val palette = DefaultLightColorPalette.copy(accent = DefaultLightColorPalette.blue)
        for (layout in listOf(R.layout.widget_music_player, R.layout.widget_playlist, R.layout.widget_home)) {
            val root = inflate(layout, 340, 240)
            val music = layout == R.layout.widget_music_player
            val clock = if (music) R.id.widget_chronometer else R.id.widget_playlist_chronometer
            val duration = if (music) R.id.widget_total_duration else R.id.widget_playlist_total_duration
            val progress = if (music) R.id.widget_progress_fill else R.id.widget_playlist_progress_fill
            val play = if (music) R.id.widget_play_pause_bg_image else R.id.widget_playlist_play_pause_bg_image
            val art = if (music) R.id.widget_album_art else R.id.widget_playlist_album_art
            for (playing in listOf(true, false)) {
                val views = playbackViews(layout, size, cover, playing, palette)
                views.reapply(context, root)
                root.measureHost(340, 240)
                if (layout == R.layout.widget_home) {
                    assertEquals(View.VISIBLE, root.findViewById<View>(R.id.widget_home_title).visibility)
                }
                assertEquals(palette.background1.toArgb(), root.centerColor(R.id.widget_bg_image))
                assertEquals(palette.accent.toArgb(), root.centerColor(play))
                assertEquals(Color.CYAN, root.centerColor(art))
                for (id in listOf(clock, duration, progress, R.id.widget_progress_track)) {
                    assertEquals(View.VISIBLE, root.findViewById<View>(id).visibility)
                }
                if (!playing) {
                    assertEquals("00:25", root.findViewById<TextView>(clock).text.toString())
                    assertEquals(" / 1:40", root.findViewById<TextView>(duration).text.toString())
                    assertEquals(2_500, root.findViewById<ImageView>(progress).drawable.level)
                }
            }
        }
    }

    private suspend fun playbackViews(
        layout: Int,
        size: Bundle,
        cover: Bitmap,
        playing: Boolean,
        palette: ColorPalette,
    ): RemoteViews {
        return when (layout) {
            R.layout.widget_music_player -> NZikWidgetManager.createRemoteViewsForSize(
                context, size, "Track", "Artist", cover, playing, null, 100_000, 25_000, palette, null,
            )
            R.layout.widget_playlist -> PlaylistWidgetManager.createRemoteViews(
                context, size, "Track", "Artist", cover, playing, null, 100_000, 25_000, palette, null,
                preparedPicks = emptyList(),
            )
            else -> homeWidgetViews(
                context, size, palette, emptyList(), songs = true,
                player = PlaylistWidgetManager.WidgetState(
                    "Track", "Artist", cover, null,
                    WidgetPlaybackSnapshot(100_000, 25_000, SystemClock.elapsedRealtime(), playing),
                ),
            )
        }
    }

    private fun initialLayout(provider: Int) = context.resources.getXml(provider).use { xml ->
        while (xml.eventType != XmlPullParser.START_TAG) {
            check(xml.next() != XmlPullParser.END_DOCUMENT)
        }
        xml.getAttributeResourceValue("http://schemas.android.com/apk/res/android", "initialLayout", 0)
    }

    private fun options(width: Int, height: Int) = Bundle().apply {
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
    }

    private fun inflate(layout: Int, width: Int, height: Int): ViewGroup {
        val root = RemoteViews(context.packageName, layout).apply(context, FrameLayout(context)) as ViewGroup
        root.measureHost(width, height)
        return root
    }

    private fun ViewGroup.measureHost(width: Int, height: Int) {
        measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        layout(0, 0, width, height)
    }

    private fun ViewGroup.checkColors(background: Int, play: Int, like: Int) {
        assertEquals(surface, centerColor(background))
        assertEquals(accent, centerColor(play))
        assertEquals(accent, centerColor(like))
    }

    private fun ViewGroup.checkText(id: Int) {
        val label = findViewById<TextView>(id)
        assertTrue(label.text.isNotBlank() && label.visibility == View.VISIBLE && label.width > 0)
        assertTrue(ColorUtils.calculateContrast(label.currentTextColor, surface) >= 4.5)
    }

    private fun ViewGroup.boundsOf(id: Int): Rect {
        val child = findViewById<View>(id)
        return Rect(0, 0, child.width, child.height).also { offsetDescendantRectToMyCoords(child, it) }
    }

    private fun ViewGroup.checkControls(vararg ids: Int) {
        for (id in ids) {
            val icon = findViewById<ImageView>(id)
            val bounds = boundsOf(id)
            assertTrue("Clipped control $id at $bounds", Rect(0, 0, width, height).contains(bounds))
            assertEquals(View.VISIBLE, icon.visibility)
            assertTrue(icon.width - icon.paddingLeft - icon.paddingRight >= 10)
            assertTrue(icon.height - icon.paddingTop - icon.paddingBottom >= 10)
            val background = when (id) {
                R.id.widget_prev_icon, R.id.widget_next_icon, R.id.widget_playlist_prev_icon,
                R.id.widget_playlist_next_icon, R.id.widget_turntable_prev_button, R.id.widget_turntable_next_button -> surface
                else -> accent
            }
            val bitmap = image(id)
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val visible = pixels.count { ColorUtils.calculateContrast(it, background) >= 3.0 }
            assertTrue("No contrasting glyph for $id at $bounds", visible >= 5)
        }
    }

    private fun ViewGroup.checkHidden(vararg ids: Int) {
        for (id in ids) assertEquals(View.GONE, findViewById<View>(id).visibility)
    }

    private fun ViewGroup.checkLogo(id: Int) {
        val logo = image(id)
        assertEquals(0, Color.alpha(logo.getPixel(0, 0)))
        assertEquals(255, Color.alpha(logo.getPixel(logo.width / 2, logo.height / 2)))
        if (id != R.id.widget_turntable_album_art) {
            val corner = logo.getPixel(logo.width / 8, logo.height / 8)
            assertEquals(255, Color.alpha(corner))
            assertTrue(Color.blue(corner) > Color.red(corner))
        }
    }

    private fun ViewGroup.centerColor(id: Int): Int {
        val bitmap = image(id)
        return bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
    }

    private fun ViewGroup.image(id: Int): Bitmap {
        val view = findViewById<ImageView>(id)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap
    }
}
