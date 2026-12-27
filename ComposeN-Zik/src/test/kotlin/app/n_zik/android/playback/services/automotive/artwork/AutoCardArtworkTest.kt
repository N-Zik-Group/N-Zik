package app.n_zik.android.playback.services.automotive.artwork

import android.app.Application
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.spyk
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.R
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.hideMediaKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.customThemeDark_accentKey
import app.n_zik.android.data.settings.customThemeLight_accentKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.mapping.AutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.integration.widgets.playlist.PlaylistWidgetManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AutoCardArtworkTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val profile get() = getActiveProfile(app)

    @After fun cleanup() {
        app.preferences.edit().remove(hideMediaKey).commit()
        MediaVisibility.bind(app)
        unmockkAll()
    }

    private fun decorate(rows: List<MediaItem>) =
        AutoCardArtwork.decorate(app, profile, AutoSessionConstants.ID_QUICK_PICKS, rows)

    @Test fun hiddenArtworkKeepsNativeTabsAndStripsUnknownUrisAndInlineData() {
        val tab = AutoSessionConstants.shuffleItem(app, "tab")
        val photo = Uri.parse("content://example.test/cover")
        val original = tab.buildUpon().setMediaMetadata(tab.mediaMetadata.buildUpon()
            .setArtworkData(byteArrayOf(1, 2), MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            .setExtras(android.os.Bundle().apply { putString("thumbnailUrl", photo.toString()) })
            .setArtworkUri(photo).build()).build()
        val rows = listOf(tab, original)
        assertSame(rows, AutoCardArtwork.browserRows(app, profile, rows))
        app.preferences.edit().putBoolean(hideMediaKey, true).commit()
        MediaVisibility.bind(app)
        val native = AutoCardArtwork.browserRows(app, profile, rows, nativeIcons = true)
        assertEquals(tab.mediaMetadata.artworkUri, native.first().mediaMetadata.artworkUri)
        assertNull(native.last().mediaMetadata.artworkUri)
        assertNull(native.last().mediaMetadata.artworkData)
        assertNull(native.last().mediaMetadata.extras?.getString("thumbnailUrl"))
        assertEquals(photo, original.mediaMetadata.artworkUri)
        assertEquals(2, original.mediaMetadata.artworkData?.size)
    }

    @Test fun hiddenArtworkOnlyServesRegisteredSymbolsForTheCurrentProfile() {
        val provider = spyk(ArtworkContentProvider().also { it.attachInfo(app, null) })
        every { provider.callingPackage } returns app.packageName
        val photo = Uri.parse("content://${ArtworkContentProvider.AUTHORITY}/remote/photo")
        val examples = mapOf(
            MediaMetadata.MEDIA_TYPE_ARTIST to "artist",
            MediaMetadata.MEDIA_TYPE_ALBUM to "album",
            MediaMetadata.MEDIA_TYPE_PLAYLIST to "playlist",
            MediaMetadata.MEDIA_TYPE_MUSIC to "musical_notes",
        )
        val action = decorate(listOf(AutoSessionConstants.playAllItem(app, "play"))).single()
        app.preferences.edit().putBoolean(hideMediaKey, true).commit()
        MediaVisibility.bind(app)
        assertNull(provider.openFile(photo, "r"))
        val visible = AutoCardArtwork.browserItem(app, profile, action)
        assertEquals(action.mediaMetadata.artworkUri, visible.mediaMetadata.artworkUri)
        for ((type, icon) in examples) {
            val item = AutoMediaItemMapper.browsableMediaItem("row", "row", null, photo, type)
            val projected = AutoCardArtwork.browserItem(app, profile, item)
            val uri = requireNotNull(projected.mediaMetadata.artworkUri)
            assertEquals(icon, uri.pathSegments[1])
            assertNull(AutoCardArtwork.png(app, "another-profile", uri))
            assertNull(provider.openFile(Uri.withAppendedPath(uri, "extra"), "r"))
            assertNull(provider.openFile(uri, "w"))
            requireNotNull(provider.openFile(uri, "r")).use { assertTrue(it.statSize > 0) }
            val unknown = uri.buildUpon().path("/auto-card/$icon/not-registered").build()
            assertNull(provider.openFile(unknown, "r"))
        }
    }

    @Test fun actionsAndFavoritesUseSeekableThemedPngWithContrastingIcons() {
        val rows = listOf(
            AutoSessionConstants.playAllItem(app, "play"),
            AutoSessionConstants.shuffleItem(app, "shuffle"),
            AutoMediaItemMapper.browsableMediaItem("fav", "Favorites", null,
                AutoMediaItemMapper.drawableUri(app, R.drawable.heart), MediaMetadata.MEDIA_TYPE_PLAYLIST),
        )
        val decorated = decorate(rows)
        val accent = DefaultDarkColorPalette.accent.toArgb()
        val provider = spyk(ArtworkContentProvider().also { it.attachInfo(app, null) })
        every { provider.callingPackage } returns app.packageName
        assertEquals(rows.map { it.mediaId }, decorated.map { it.mediaId })
        assertEquals(3, decorated.map { it.mediaMetadata.artworkUri }.distinct().size)
        decorated.forEachIndexed { index, item ->
            val uri = requireNotNull(item.mediaMetadata.artworkUri)
            assertEquals("android.resource", rows[index].mediaMetadata.artworkUri?.scheme)
            assertEquals("image/png", provider.getType(uri))
            assertNull(item.mediaMetadata.artworkData)
            assertNull(AutoCardArtwork.png(app, "another-profile", uri))
            val descriptor = requireNotNull(provider.openFile(uri, "r"))
            assertTrue(descriptor.statSize > 0)
            val bitmap = ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { requireNotNull(BitmapFactory.decodeStream(it)) }
            try {
                assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
                assertEquals(accent, bitmap.getPixel(bitmap.width / 2, 8))
                val hasIcon = (48..208 step 4).any { x ->
                    (48..208 step 4).any { y -> ColorUtils.calculateContrast(bitmap.getPixel(x, y), accent) >= 3.0 }
                }
                assertTrue(item.mediaId, hasIcon)
            } finally {
                bitmap.recycle()
            }
        }
        every { provider.callingPackage } returns "untrusted.reader"
        assertNull(provider.openFile(requireNotNull(decorated.first().mediaMetadata.artworkUri), "r"))
    }

    @Test fun rootCommandsAndRealCoversStayUnchanged() {
        val action = AutoSessionConstants.shuffleItem(app, "shuffle")
        val root = listOf(action)
        assertSame(root, AutoCardArtwork.decorate(app, profile, PlayerServiceModern.ROOT, root))
        assertEquals("android.resource", AutoSessionConstants.removeContainerDislikeButton(app).iconUri?.scheme)
        val covers = listOf(
            MediaMetadata.Builder().setArtworkUri(Uri.parse("https://example.test/cover.jpg")).build(),
            MediaMetadata.Builder().setArtworkUri(Uri.parse("content://example.test/album")).build(),
            MediaMetadata.Builder().setArtworkData(byteArrayOf(1, 2), MediaMetadata.PICTURE_TYPE_FRONT_COVER).build(),
        ).map { action.buildUpon().setMediaMetadata(it).build() }
        decorate(covers).forEachIndexed { i, row -> assertSame(covers[i], row) }
    }

    @Test fun `system night mode changes the tile accent while track changes keep it stable`() {
        app.preferences.edit()
            .putEnum(colorPaletteNameKey, ColorPaletteName.Customized)
            .putEnum(colorPaletteModeKey, ColorPaletteMode.System)
            .putInt(customThemeLight_accentKey, Color.RED)
            .putInt(customThemeDark_accentKey, Color.BLUE)
            .apply()
        fun render(mode: Int, row: MediaItem): MediaItem {
            val config = Configuration(app.resources.configuration).apply { uiMode = mode }
            return AutoCardArtwork.decorate(
                app.createConfigurationContext(config), profile, AutoSessionConstants.ID_QUICK_PICKS, listOf(row),
            ).single()
        }
        val day = render(Configuration.UI_MODE_NIGHT_NO, MediaItem.Builder().setMediaId("one").build())
        val next = render(Configuration.UI_MODE_NIGHT_NO, MediaItem.Builder().setMediaId("two").build())
        assertEquals(day.mediaMetadata.artworkUri, next.mediaMetadata.artworkUri)
        val night = render(Configuration.UI_MODE_NIGHT_YES, next)
        assertNotEquals(day.mediaMetadata.artworkUri, night.mediaMetadata.artworkUri)
        assertEquals(day.mediaMetadata.artworkUri, render(Configuration.UI_MODE_NIGHT_NO, night).mediaMetadata.artworkUri)
    }

    @Test fun missingArtworkFollowsPaletteChangesAndReusesStableUris() {
        mockkObject(PlaylistWidgetManager)
        val row = MediaItem.Builder().setMediaId("blank").build()
        val initial = decorate(listOf(row))
        val first = requireNotNull(initial.single().mediaMetadata.artworkUri)
        assertTrue(AutoCardArtwork.handles(first))
        assertEquals(first, decorate(initial).single().mediaMetadata.artworkUri)
        verify(exactly = 0) { PlaylistWidgetManager.currentPlayer(any(), any()) }
        app.preferences.edit()
            .putEnum(colorPaletteNameKey, ColorPaletteName.Customized)
            .putInt(customThemeDark_accentKey, Color.WHITE)
            .apply()
        val next = requireNotNull(decorate(initial).single().mediaMetadata.artworkUri)
        assertNotEquals(first, next)
        val bytes = requireNotNull(AutoCardArtwork.png(app, profile, next))
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        try {
            assertEquals(Color.WHITE, bitmap.getPixel(bitmap.width / 2, 8))
            assertTrue((48..208 step 4).any { x -> (48..208 step 4).any { y ->
                ColorUtils.calculateContrast(bitmap.getPixel(x, y), Color.WHITE) >= 3.0
            } })
        } finally {
            bitmap.recycle()
        }
    }
}
