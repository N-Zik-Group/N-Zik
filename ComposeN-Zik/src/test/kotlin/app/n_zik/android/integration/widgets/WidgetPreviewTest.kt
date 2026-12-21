package app.n_zik.android.integration.widgets

import java.io.File
import kotlin.math.roundToInt

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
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

import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.feature.home.screen.activity.HomeActivityData
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.QUICK_ACCESS_SIZE
import app.n_zik.android.feature.home.screen.shortcuts.builtInShortcuts
import app.n_zik.android.components.ui.screens.home.shortcuts.decodeShortcuts
import app.n_zik.android.feature.home.screen.shortcuts.selection
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.integration.widgets.playlist.PlaylistWidgetManager.QuickPick
import app.n_zik.android.integration.widgets.appearance.loadWidgetArtworkColors
import app.n_zik.android.integration.widgets.appearance.widgetArtworkPalette
import app.n_zik.android.integration.widgets.home.homeWidgetViews
import app.n_zik.android.integration.widgets.home.prepareHomeWidgetItems
import app.n_zik.android.integration.widgets.home.widgetIcon
import app.n_zik.android.integration.widgets.intents.getOpenAppIntent
import app.n_zik.android.integration.widgets.playback.WidgetPlaybackSnapshot
import app.n_zik.android.integration.widgets.playlist.PlaylistWidgetManager

/** Renders the picker and store examples with the production RemoteViews and Theme Store demo data. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "en-rUS-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetPreviewTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val density get() = context.resources.displayMetrics.density
    private val output = System.getenv("NZIK_WIDGET_PREVIEWS")?.takeIf { it.isNotBlank() }
    private val albums = ThemePreviewDemo.albums
    private val tracks = albums.map { ThemePreviewDemo.songsForAlbum(it.id).first() }
    private val title = tracks.first().title
    private val artist = albums.first().authorsText.orEmpty()
    private val duration = ThemePreviewDemo.durationMs
    private val position = ThemePreviewDemo.positionMs

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun cleanup() { Dispatchers.resetMain() }

    // The JUnit 4 runner must wait for all suspend factories before drawing the views.
    @Test fun `all picker examples render in both palettes`() = runBlocking {
        val intent = getOpenAppIntent(context)
        val covers = albums.map { album ->
            val name = File(java.net.URI(requireNotNull(album.thumbnailUrl))).name
            demoCover(name)
        }
        val art = covers.first()
        val snapshot = loadWidgetArtworkColors(context, null, art)
        val picksOrder = albums.indices.drop(1)
        for (theme in listOf("dark", "light")) {
            if (theme == "light") {
                context.preferences.edit().putEnum(colorPaletteModeKey, ColorPaletteMode.Light).apply()
            }
            val palette = widgetArtworkPalette(context, snapshot)
            val cards = automaticCards(covers, palette.accent.toArgb())
            val music = listOf(80, 226).map { height ->
                val views = NZikWidgetManager.createRemoteViewsForSize(
                    context, options(406, height), title, artist, art, false, true, duration, position, palette, null,
                )
                draw(views, 406, height)
            }
            export(theme, "compact", stack(music))
            val playlist = listOf(236, 360).map { height ->
                val views = PlaylistWidgetManager.createRemoteViews(
                    context, options(406, height), title, artist, art, false, true, duration, position, palette, null,
                    preparedPicks = cards,
                )
                draw(views, 406, height)
            }
            export(theme, "playlist", stack(playlist))
            val record = NZikWidgetManager.createTurntableRemoteViewsForSize(
                context, options(200, 200), art, false, true, 0, 0, palette, null,
            )
            export(theme, "turntable", draw(record, 200, 200))
            val player = PlaylistWidgetManager.WidgetState(
                title, artist, art, true, WidgetPlaybackSnapshot(duration, position, SystemClock.elapsedRealtime(), false),
            )
            val songs = picksOrder.map { QuickPick(tracks[it].title, covers[it], intent) }
            for ((type, selection) in listOf("quick_access" to cards, "quick_picks" to songs)) {
                val picks = type == "quick_picks"
                val artists = if (picks) picksOrder.map { albums[it].authorsText.orEmpty() } else null
                val items = prepareHomeWidgetItems(context, selection, artists)
                val variants = listOf(246, 360).map { height ->
                    val views = homeWidgetViews(context, options(406, height), palette, items, picks, player)
                    draw(views, 406, height)
                }
                assertTrue(variants.last().height > variants.first().height)
                export(theme, type, stack(variants))
            }
        }
    }

    private fun automaticCards(covers: List<Bitmap>, accent: Int): List<QuickPick> {
        val destinations = context.builtInShortcuts()
        val favorites = destinations.single { it.type == "favorites" }
        val activity = HomeActivityData(library = listOf(favorites))
        val suggestions = albums.map { HomeShortcut("album", it.id, it.title.orEmpty(), it.thumbnailUrl) } +
            ThemePreviewDemo.artists.map { HomeShortcut("artist", it.id, it.name.orEmpty(), it.thumbnailUrl) }
        val defaults = decodeShortcuts("")
        val selected = activity.selection(defaults, destinations, suggestions, online = true, parental = false)
        assertEquals(QUICK_ACCESS_SIZE, selected.size)
        assertTrue(selected.none { it.type == "downloaded" })
        val artwork = albums.mapIndexed { i, album -> album.thumbnailUrl to covers[i] }.toMap()
        return selected.map {
            val bitmap = artwork[it.artwork] ?: widgetIcon(context, it.type, accent)
            QuickPick(it.title, bitmap, getOpenAppIntent(context), isArtist = it.type == "artist")
        }
    }

    // Offline tests can run without a sibling checkout. Exports always require the actual demo covers.
    private fun demoCover(name: String): Bitmap {
        val folder = System.getenv("NZIK_THEME_DEMO")
        if (output == null && folder == null) return widgetIcon(context, "quickPick", widgetArtworkPalette(context, null).accent.toArgb())
        val file = File(requireNotNull(folder), name)
        return requireNotNull(BitmapFactory.decodeFile(file.path)) { "Missing Theme Store cover $name" }
    }

    private fun options(width: Int, height: Int) = Bundle().apply {
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
    }

    private fun draw(views: RemoteViews, width: Int, height: Int): Bitmap {
        val root = views.apply(context, FrameLayout(context))
        // Detached single-line labels have no launcher pre-draw to settle their horizontal scroll.
        if (views.layoutId == R.layout.widget_playlist) {
            for (id in listOf(
                R.id.widget_playlist_card_1_title, R.id.widget_playlist_card_2_title,
                R.id.widget_playlist_card_3_title, R.id.widget_playlist_card_4_title,
                R.id.widget_playlist_card_5_title, R.id.widget_playlist_card_6_title,
                R.id.widget_playlist_card_7_title, R.id.widget_playlist_card_8_title,
            )) {
                root.findViewById<TextView>(id).setHorizontallyScrolling(false)
            }
        }
        val widthPx = (width * density).roundToInt()
        val heightPx = (height * density).roundToInt()
        val mode = if (root.layoutParams.height == ViewGroup.LayoutParams.WRAP_CONTENT) {
            View.MeasureSpec.AT_MOST
        } else {
            View.MeasureSpec.EXACTLY
        }
        root.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, mode),
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val card = requireNotNull(root.findViewById<View>(android.R.id.background))
        val heightToDraw = if (views.layoutId == R.layout.widget_home) card.height else root.height
        val image = Bitmap.createBitmap(root.width, heightToDraw, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        if (views.layoutId == R.layout.widget_home) canvas.translate(0f, -card.top.toFloat())
        root.draw(canvas)
        assertEquals(widthPx, image.width)
        assertTrue(image.height in 1..heightPx)
        return image
    }

    private fun stack(variants: List<Bitmap>): Bitmap {
        val gap = (16 * density).roundToInt()
        val height = variants.sumOf { it.height } + gap * (variants.size - 1)
        val image = Bitmap.createBitmap(variants.first().width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        var y = 0f
        for (variant in variants) {
            canvas.drawBitmap(variant, 0f, y, null)
            y += variant.height + gap
        }
        return image
    }

    private fun export(theme: String, name: String, bitmap: Bitmap) {
        assertTrue(Color.alpha(bitmap.getPixel(bitmap.width / 2, bitmap.height / 4)) > 0)
        assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
        val padding = (14 * density).roundToInt()
        val store = Bitmap.createBitmap(bitmap.width + padding * 2, bitmap.height + padding * 2, Bitmap.Config.ARGB_8888)
        val gray = Color.rgb(64, 64, 64)
        store.eraseColor(gray)
        Canvas(store).drawBitmap(bitmap, padding.toFloat(), padding.toFloat(), null)
        store.setHasAlpha(false)
        assertEquals(gray, store.getPixel(0, 0))
        assertEquals(gray, store.getPixel(store.width - 1, store.height - 1))
        val directory = File(output ?: return, theme)
        check(directory.isDirectory || directory.mkdirs())
        File(directory, "widget_${name}_preview.webp").outputStream().use {
            check(store.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, it))
        }
        File(directory, "$name.png").outputStream().use {
            check(store.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
