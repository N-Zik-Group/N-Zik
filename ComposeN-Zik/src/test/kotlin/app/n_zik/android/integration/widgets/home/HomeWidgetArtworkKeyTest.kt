package app.n_zik.android.integration.widgets.home

import java.time.Duration

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.SystemClock
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.coVerify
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.hideMediaKey
import app.n_zik.android.integration.widgets.appearance.WidgetAppearance
import app.n_zik.android.integration.widgets.appearance.WidgetBadges
import app.n_zik.android.integration.widgets.appearance.widgetArtworkPalette
import app.n_zik.android.integration.widgets.appearance.widgetBadges
import app.n_zik.android.R
import app.n_zik.android.data.recommendations.HomeAccountIdentity
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.feature.home.screen.shortcuts.WidgetShortcutSnapshot
import app.n_zik.android.feature.home.screen.shortcuts.invalidateWidgetSelection
import app.n_zik.android.feature.home.screen.shortcuts.widgetShortcutSnapshot
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.models.Song
import app.n_zik.android.data.recommendations.QuickPicksRepository
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.integration.widgets.HomeWidgetArtworkKey
import app.n_zik.android.integration.widgets.HomeWidgetScope
import app.n_zik.android.integration.widgets.HomeWidgetShelf
import app.n_zik.android.integration.widgets.QuickAccessWidgetReceiver
import app.n_zik.android.integration.widgets.QuickPicksWidgetReceiver
import app.n_zik.android.integration.widgets.publishHomeWidgets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeWidgetArtworkKeyTest {
    @Test
    fun `only matching playback updates reuse the shelf and changed accents repaint fallbacks`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = HomeWidgetScope(
            HomeAccountIdentity(null, false, null, null), 1L,
            QuickPicksRepository.Source(PlayEventsType.MostPlayed, 6, false), false,
        )
        val key = HomeWidgetArtworkKey("a", 1, Color.RED, scope)
        val shelf = HomeWidgetShelf(key, emptyList(), emptyList(), selectionTimestamp = null)
        val access = shelf.copy(selectionTimestamp = 500L)
        assertSame(access, access.reuseFor(true, key, now = 60_499L))
        assertNull(access.reuseFor(true, key, now = 60_500L))
        assertNull(access.reuseFor(true, key, now = 499L))
        assertSame(shelf, shelf.reuseFor(true, key, now = 60_500L))
        assertSame(shelf, shelf.reuseFor(true, key.copy()))
        val online = key.copy(online = true, picks = listOf(Song.makePlaceholder("online")))
        val picks = shelf.copy(key = online)
        assertSame(picks, picks.reuseFor(true, online))
        assertNull(picks.reuseFor(true, online.copy(online = false)))
        assertNull(picks.reuseFor(true, online.copy(picks = emptyList())))
        assertNull(shelf.reuseFor(false, key))
        assertNull(shelf.reuseFor(true, key.copy(profile = "b")))
        assertNull(shelf.reuseFor(true, key.copy(heart = 2)))
        for (changed in listOf(
            scope.copy(account = HomeAccountIdentity(null, false, "other", null)),
            scope.copy(generation = 2L),
            scope.copy(source = scope.source.copy(parentalControl = true)),
            scope.copy(source = scope.source.copy(type = PlayEventsType.LastPlayed)),
            scope.copy(historyPaused = true),
        )) assertNull(shelf.reuseFor(true, key.copy(scope = changed)))
        val next = key.copy(accent = Color.BLUE)
        assertNull(shelf.reuseFor(true, next))
        for (type in listOf("favorites", "downloaded")) {
            assertEquals(Color.RED, widgetIcon(context, type, key.accent).getPixel(0, 0))
            assertEquals(Color.BLUE, widgetIcon(context, type, next.accent).getPixel(0, 0))
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    // Wait for the host to receive each selection before inspecting the rendered rows.
    fun `playback refresh drops unavailable picks`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = mockk<AppWidgetManager>()
        val component = ComponentName(context, QuickPicksWidgetReceiver::class.java)
        val publications = mutableListOf<RemoteViews>()
        every { manager.getAppWidgetIds(any()) } returns intArrayOf()
        every { manager.getAppWidgetIds(component) } returns intArrayOf(42)
        every { manager.getAppWidgetOptions(42) } returns Bundle()
        every { manager.updateAppWidget(42, capture(publications)) } returns Unit
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            mockkObject(QuickPicksRepository)
            mockkStatic(::widgetBadges, ::widgetArtworkPalette)
            every { widgetArtworkPalette(context, any()) } returns DefaultDarkColorPalette
            coEvery { widgetBadges(context, any()) } coAnswers {
                secondArg<List<HomeShortcut>>().map { WidgetBadges(null, false) }
            }
            val remote = Song.makePlaceholder("remote").copy(title = "Remote")
            every { QuickPicksRepository.widgetOnline(context) } returns true
            coEvery { QuickPicksRepository.widgetSongs(context) } returns listOf(remote)
            fun rowCount() = publications.last().apply(context, FrameLayout(context))
                .findViewById<LinearLayout>(R.id.widget_home_rows).childCount
            assertTrue(publishHomeWidgets(context, manager, playbackUpdate = true))
            assertTrue(rowCount() > 0)
            coEvery { QuickPicksRepository.widgetSongs(context) } returns emptyList()
            assertTrue(publishHomeWidgets(context, manager, playbackUpdate = true))
            assertEquals(0, rowCount())
            var online = true
            every { QuickPicksRepository.widgetOnline(context) } answers { online }
            every { manager.updateAppWidget(42, capture(publications)) } answers { online = false }
            assertFalse(publishHomeWidgets(context, manager))
            assertTrue(publishHomeWidgets(context, manager, playbackUpdate = true))
            assertEquals(0, rowCount())
            coVerify(exactly = 4) { QuickPicksRepository.widgetSongs(context) }
        } finally {
            every { manager.getAppWidgetIds(component) } returns intArrayOf()
            publishHomeWidgets(context, manager, playbackUpdate = true)
            unmockkObject(QuickPicksRepository)
            unmockkStatic(::widgetBadges, ::widgetArtworkPalette)
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    // Join the refresh after invalidating the pending reload inside the host callback.
    fun `failed redaction retries a skipped reload only while the widget remains installed`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = mockk<AppWidgetManager>()
        val access = ComponentName(context, QuickAccessWidgetReceiver::class.java)
        var installed = true
        var remove = false
        every { manager.getAppWidgetIds(any()) } returns intArrayOf()
        every { manager.getAppWidgetIds(access) } answers { if (installed) intArrayOf(41) else intArrayOf() }
        every { manager.getAppWidgetOptions(41) } returns Bundle()
        every { manager.updateAppWidget(41, any<RemoteViews>()) } answers {
            invalidateWidgetSelection()
            if (remove) installed = false
            throw IllegalStateException("Host unavailable")
        }
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            mockkStatic(::widgetArtworkPalette)
            every { widgetArtworkPalette(context, any()) } returns DefaultDarkColorPalette
            assertFalse(publishHomeWidgets(context, manager))
            remove = true
            assertTrue(publishHomeWidgets(context, manager))
            assertFalse(installed)
        } finally {
            unmockkStatic(::widgetArtworkPalette)
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    // Wait for each publication before checking the Android host calls.
    fun `a failed first id does not suppress later updates or get hidden by success`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = mockk<AppWidgetManager>()
        val access = ComponentName(context, QuickAccessWidgetReceiver::class.java)
        val published = mutableListOf<Int>()
        every { manager.getAppWidgetIds(any()) } returns intArrayOf()
        every { manager.getAppWidgetIds(access) } returns intArrayOf(41, 42)
        every { manager.getAppWidgetOptions(any()) } returns Bundle()
        var failing = true
        every { manager.updateAppWidget(any<Int>(), any<RemoteViews>()) } answers {
            val id = firstArg<Int>()
            if (id == 41 && failing) throw IllegalStateException("Host unavailable")
            published.add(id)
            Unit
        }
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            mockkStatic(::widgetShortcutSnapshot, ::widgetBadges, ::widgetArtworkPalette)
            every { widgetArtworkPalette(context, any()) } returns DefaultDarkColorPalette
            coEvery { widgetBadges(context, emptyList()) } returns emptyList()
            coEvery { widgetShortcutSnapshot(context, false) } returns WidgetShortcutSnapshot(emptyList(), 0L)
            assertFalse(publishHomeWidgets(context, manager))
            assertEquals(listOf(42, 42), published)
            published.clear()
            failing = false
            assertTrue(publishHomeWidgets(context, manager))
            assertEquals(listOf(41, 42), published)
        } finally {
            every { manager.getAppWidgetIds(access) } returns intArrayOf()
            publishHomeWidgets(context, manager)
            unmockkStatic(::widgetShortcutSnapshot, ::widgetBadges, ::widgetArtworkPalette)
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    // Inspect both widget publications synchronously on the Robolectric thread.
    fun `both Home widgets are redacted before the first refill on a parental change`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = mockk<AppWidgetManager>()
        val access = ComponentName(context, QuickAccessWidgetReceiver::class.java)
        val picks = ComponentName(context, QuickPicksWidgetReceiver::class.java)
        val publications = mutableListOf<Pair<Int, RemoteViews>>()
        every { manager.getAppWidgetIds(access) } returns intArrayOf(41)
        every { manager.getAppWidgetIds(picks) } returns intArrayOf(42)
        every { manager.getAppWidgetOptions(any()) } returns Bundle()
        every { manager.updateAppWidget(any<Int>(), any<RemoteViews>()) } answers {
            publications.add(firstArg<Int>() to secondArg<RemoteViews>())
            Unit
        }
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val preferences = context.preferences
        val initial = preferences.getBoolean(parentalControlEnabledKey, false)
        try {
            mockkStatic(::widgetShortcutSnapshot, ::widgetBadges, ::widgetArtworkPalette)
            mockkObject(QuickPicksRepository)
            every { widgetArtworkPalette(context, any()) } returns DefaultDarkColorPalette
            coEvery { widgetBadges(context, emptyList()) } returns emptyList()
            coEvery { QuickPicksRepository.widgetSongs(context) } returns emptyList()
            coEvery { widgetShortcutSnapshot(context, false) } coAnswers {
                assertEquals(listOf(41, 42), publications.map { it.first })
                WidgetShortcutSnapshot(emptyList(), 0L)
            }
            publishHomeWidgets(context, manager, playbackUpdate = true)
            publications.clear()
            preferences.edit().putBoolean(parentalControlEnabledKey, !initial).commit()
            publishHomeWidgets(context, manager, playbackUpdate = true)
            coVerify(exactly = 2) { widgetShortcutSnapshot(context, false) }
            coVerify(exactly = 2) { QuickPicksRepository.widgetSongs(context) }
            assertEquals(listOf(41, 42, 41, 42), publications.map { it.first })
            for ((_, views) in publications.take(2)) {
                val root = views.apply(context, FrameLayout(context))
                assertEquals(0, root.findViewById<LinearLayout>(R.id.widget_home_rows).childCount)
            }
        } finally {
            preferences.edit().putBoolean(parentalControlEnabledKey, initial).commit()
            every { manager.getAppWidgetIds(any()) } returns intArrayOf()
            publishHomeWidgets(context, manager, playbackUpdate = true)
            unmockkObject(QuickPicksRepository)
            unmockkStatic(::widgetShortcutSnapshot, ::widgetBadges, ::widgetArtworkPalette)
            Dispatchers.resetMain()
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
            mockkStatic(::widgetShortcutSnapshot, ::widgetBadges, ::widgetArtworkPalette)
            mockkObject(ImageCacheFactory)
            val sourceTime = SystemClock.elapsedRealtime()
            coEvery { widgetShortcutSnapshot(context, false) } returns WidgetShortcutSnapshot(shortcuts, sourceTime)
            coEvery { widgetBadges(context, shortcuts) } returns List(shortcuts.size) { WidgetBadges(null, false) }
            coEvery { ImageCacheFactory.loadBitmap(source, requestSize = any(), profile = any()) } returns cover

            for ((index, accent) in listOf(Color.RED, Color.BLUE).withIndex()) {
                if (index == 1) ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
                every { widgetArtworkPalette(context, any()) } returns DefaultDarkColorPalette.copy(accent = ComposeColor(accent))
                publishHomeWidgets(context, manager, playbackUpdate = true)
                assertEquals(index + 2, publications.size)
                if (index == 0) {
                    val redacted = publications.first().apply(context, FrameLayout(context))
                    assertEquals(0, redacted.findViewById<LinearLayout>(R.id.widget_home_rows).childCount)
                }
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
            publishHomeWidgets(context, manager, playbackUpdate = true)
            coVerify(exactly = 2) { widgetShortcutSnapshot(context, false) }
            ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
            publishHomeWidgets(context, manager, playbackUpdate = true)
            coVerify(exactly = 3) { widgetShortcutSnapshot(context, false) }
        } finally {
            every { manager.getAppWidgetIds(any()) } returns intArrayOf()
            publishHomeWidgets(context, manager, playbackUpdate = true)
            unmockkObject(ImageCacheFactory)
            unmockkStatic(::widgetShortcutSnapshot, ::widgetBadges, ::widgetArtworkPalette)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `visibility changes invalidate the shelf and prevent a retained bitmap from being drawn`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        MediaVisibility.bind(context)
        val scope = HomeWidgetScope(
            HomeAccountIdentity(null, false, null, null), 1L,
            QuickPicksRepository.Source(PlayEventsType.MostPlayed, 6, false), false,
        )
        fun key() = HomeWidgetArtworkKey("a", 1, Color.RED, scope)
        val shelf = HomeWidgetShelf(key(), emptyList(), emptyList(), selectionTimestamp = null)
        val decoded = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        fun render(image: Bitmap?) = WidgetAppearance.artworkBitmap(context, image, 32, 32, 0f)
        try {
            assertSame(shelf, shelf.reuseFor(true, key()))
            assertEquals(Color.MAGENTA, render(decoded).getPixel(16, 16))
            context.preferences.edit().putBoolean(hideMediaKey, true).commit()
            assertNull(shelf.reuseFor(true, key()))
            assertTrue(render(null).sameAs(render(decoded)))
            context.preferences.edit().putBoolean(hideMediaKey, false).commit()
            assertNull(shelf.reuseFor(true, key()))
            assertEquals(Color.MAGENTA, render(decoded).getPixel(16, 16))
        } finally {
            context.preferences.edit().remove(hideMediaKey).commit()
        }
    }

}
