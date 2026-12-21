package app.n_zik.android.integration.widgets.home

import app.n_zik.android.integration.widgets.appearance.WidgetAppearance
import app.n_zik.android.integration.widgets.appearance.WidgetBadges
import app.n_zik.android.integration.widgets.appearance.widgetBadgesFor

import kotlin.math.abs
import kotlin.math.roundToInt

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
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

import app.n_zik.android.R
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.feature.home.screen.shortcuts.ShortcutBadges
import app.n_zik.android.design.theme.options.IconLikeType
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.feature.player.components.controls.likedIconResource
import app.n_zik.android.integration.widgets.QuickAccessWidgetReceiver
import app.n_zik.android.integration.widgets.QuickPicksWidgetReceiver
import app.n_zik.android.integration.widgets.intents.getOpenAppIntent
import app.n_zik.android.integration.widgets.playback.WidgetPlaybackSnapshot
import app.n_zik.android.integration.widgets.playlist.PlaylistWidgetManager

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeWidgetTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun cleanup() { Dispatchers.resetMain() }

    private suspend fun render(width: Int, height: Int, songs: Boolean, count: Int, playing: Boolean = false): View {
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
        }
        val cover = widgetIcon(context, "downloaded", Color.BLUE)
        val items = List(count) { HomeWidgetItem("Title $it", "Artist $it", cover, getOpenAppIntent(context)) }
        val player = PlaylistWidgetManager.WidgetState(
            "Current title", "Current artist", cover, true,
            WidgetPlaybackSnapshot(if (playing) 180_000 else 0, 20_000, SystemClock.elapsedRealtime(), playing),
        )
        val views = homeWidgetViews(context, options, DefaultDarkColorPalette, items, songs, player)
        return views.apply(context, FrameLayout(context)).apply {
            measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            layout(0, 0, width, height)
        }
    }

    @Test
    // Robolectric inflates the suspend renderer synchronously.
    fun `home backgrounds follow successive content heights at the same launcher size`() = runBlocking {
        val heights = mutableSetOf<Int>()
        for ((songs, count) in listOf(false to 0, false to 1, false to 8, true to 8, true to 2, true to 0)) {
            val root = render(320, 720, songs, count)
            val card = root.findViewById<View>(android.R.id.background)
            val background = card.findViewById<ImageView>(R.id.widget_bg_image)
            val bitmap = (background.drawable as BitmapDrawable).bitmap
            heights.add(card.height)
            assertEquals(card.height, background.height)
            val scale = minOf(1f, 400f / maxOf(card.width, card.height))
            assertEquals((card.width * scale).roundToInt(), bitmap.width)
            assertEquals((card.height * scale).roundToInt(), bitmap.height)
            assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
            assertEquals(255, Color.alpha(bitmap.getPixel(bitmap.width / 2, 0)))
        }
        assertTrue(heights.size >= 4)
    }

    @Test
    // Robolectric inflates the suspend renderer synchronously.
    fun `extra launcher space centers the content without stretching artwork or song rows`() = runBlocking {
        for (songs in listOf(false, true)) {
            val root = render(400, 720, songs, 8)
            val card = root.findViewById<View>(android.R.id.background)
            assertTrue(card.top > 0)
            assertTrue(abs(card.top - (root.height - card.bottom)) <= 1)
            val rows = root.findViewById<LinearLayout>(R.id.widget_home_rows)
            val art = rows.findViewById<View>(R.id.widget_home_art)
            if (songs) assertEquals(60, rows.getChildAt(0).height)
            else {
                assertEquals(64, art.height)
                assertEquals(6, rows.findViewById<View>(R.id.widget_home_name).top - art.bottom)
            }
        }
    }

    @Test
    // Robolectric inflates the suspend renderer synchronously.
    fun `access shows all eight tiles at full width and reduces columns on resize`() = runBlocking {
        for ((width, columns) in listOf(320 to 4, 200 to 3)) {
            val rows = render(width, 300, false, 8).findViewById<LinearLayout>(R.id.widget_home_rows)
            assertEquals(2, rows.childCount)
            val row = rows.getChildAt(1) as LinearLayout
            assertEquals(columns, row.childCount)
            val last = row.getChildAt(columns - 1)
            assertEquals("Title ${columns * 2 - 1}", last.findViewById<TextView>(R.id.widget_home_name).text.toString())
            assertTrue(last.width >= 48 && last.height >= 48)
            assertTrue(last.hasOnClickListeners())
        }
    }

    @Test
    // Robolectric inflates the suspend renderer synchronously.
    fun `song rows keep the first songs in order and clear on an empty profile`() = runBlocking {
        val root = render(320, 320, true, 12)
        val rows = root.findViewById<LinearLayout>(R.id.widget_home_rows)
        assertEquals(3, rows.childCount)
        for (index in 0 until rows.childCount) {
            val row = rows.getChildAt(index)
            assertEquals("Title $index", row.findViewById<TextView>(R.id.widget_home_name).text.toString())
            assertEquals("Artist $index", row.findViewById<TextView>(R.id.widget_home_artist).text.toString())
            assertTrue(row.height >= 48 && row.hasOnClickListeners())
            assertEquals(54, row.findViewById<View>(R.id.widget_home_art).height)
        }
        val empty = render(320, 200, true, 0)
        assertEquals(View.VISIBLE, empty.findViewById<TextView>(R.id.widget_home_empty).visibility)
        assertEquals(0, empty.findViewById<LinearLayout>(R.id.widget_home_rows).childCount)
    }

    @Test
    // Exercise the same player bindings for both RemoteViews variants.
    fun `each shelf keeps the player and its controls at minimum height`() = runBlocking {
        for (songs in listOf(false, true)) {
            val root = render(320, 200, songs, 8, playing = true)
            val heading = root.findViewById<TextView>(R.id.widget_home_title)
            assertEquals(View.VISIBLE, heading.visibility)
            assertTrue(heading.height > 0)
            assertEquals(context.getString(if (songs) R.string.recommendations_quick_picks_title else R.string.recommendations_quick_access), heading.text.toString())
            assertEquals("Current title", root.findViewById<TextView>(R.id.widget_playlist_song_title).text.toString())
            assertEquals("Current artist", root.findViewById<TextView>(R.id.widget_playlist_artist_name).text.toString())
            assertEquals(View.VISIBLE, root.findViewById<View>(R.id.widget_playlist_chronometer).visibility)
            assertEquals(View.VISIBLE, root.findViewById<View>(R.id.widget_playlist_progress_fill).visibility)
            listOf(
                R.id.widget_playlist_prev_container, R.id.widget_playlist_play_pause_container,
                R.id.widget_playlist_next_container, R.id.widget_playlist_like_button, R.id.widget_playlist_album_art,
            ).forEach { id -> assertTrue(root.findViewById<View>(id).hasOnClickListeners()) }
            val rows = root.findViewById<LinearLayout>(R.id.widget_home_rows)
            assertEquals(1, rows.childCount)
            assertTrue(rows.getChildAt(0).height >= 48)
        }
    }

    @Test
    fun `either home widget alone enables playback service updates`() {
        val app = context
        val manager = mockk<AppWidgetManager>()
        mockkStatic(AppWidgetManager::class)
        try {
            every { AppWidgetManager.getInstance(app) } returns manager
            for (receiver in listOf(QuickAccessWidgetReceiver::class.java, QuickPicksWidgetReceiver::class.java)) {
                val component = ComponentName(app, receiver)
                every { manager.getAppWidgetIds(any()) } answers {
                    if (firstArg<ComponentName>() == component) intArrayOf(42) else intArrayOf()
                }
                assertTrue(WidgetAppearance.hasWidgets(app))
            }
        } finally {
            unmockkStatic(AppWidgetManager::class)
        }
    }

    @Test
    fun `badges distinguish a suggested song from an artist or playlist with the same id`() {
        val states = ShortcutBadges(
            likes = mapOf("id" to true, "negative" to false),
            artists = mapOf("id" to false),
            albums = mapOf("id" to true),
            bookmarks = mapOf("id" to true),
        )
        val heart = likedIconResource(IconLikeType.Gift)
        fun badge(type: String, id: String = "id") =
            states.widgetBadgesFor(HomeShortcut(type, id, type), heart, setOf("id"))
        for (type in listOf("quickPick", "track", "episode")) {
            assertEquals(WidgetBadges(R.drawable.heart_gift, true), badge(type))
        }
        assertEquals(WidgetBadges(R.drawable.heart_dislike, false), badge("quickPick", "negative"))
        assertEquals(WidgetBadges(R.drawable.bookmark_slash, false), badge("artist"))
        assertEquals(WidgetBadges(R.drawable.bookmark, false), badge("album"))
        assertEquals(WidgetBadges(R.drawable.bookmark, false), badge("youtubePlaylist"))
        assertTrue(badge("track", "unknown").empty)
        assertTrue(badge("podcast", "unknown").empty)
    }

    @Test
    // Robolectric inflates the suspend renderer synchronously.
    fun `extra space never stretches song rows`() = runBlocking {
        val root = render(400, 640, true, 6)
        val rows = root.findViewById<LinearLayout>(R.id.widget_home_rows)
        assertEquals(6, rows.childCount)
        for (index in 0 until rows.childCount) assertEquals(60, rows.getChildAt(index).height)
    }

    @Test
    fun `star and like occupy opposite corners without covering the center`() {
        val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.BLUE)
        WidgetBadges(R.drawable.heart, true).draw(context, image, DefaultDarkColorPalette)
        assertTrue(image.getPixel(16, 84) != Color.BLUE)
        assertTrue(image.getPixel(81, 19) != Color.BLUE)
        assertEquals(Color.BLUE, image.getPixel(50, 50))
        assertEquals(Color.BLUE, image.getPixel(16, 70))
        assertEquals(Color.BLUE, image.getPixel(81, 2))
    }

    @Test
    fun `downloaded icon stays white on the accent background`() {
        val bitmap = widgetIcon(context, "downloaded", Color.BLUE)
        assertEquals(Color.BLUE, bitmap.getPixel(0, 0))
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue(pixels.any { it == Color.WHITE })
    }
}
