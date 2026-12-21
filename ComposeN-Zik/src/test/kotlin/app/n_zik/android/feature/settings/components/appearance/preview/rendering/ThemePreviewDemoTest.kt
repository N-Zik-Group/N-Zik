package app.n_zik.android.feature.settings.components.appearance.preview.rendering

import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.feature.library.songs.components.isArtistIdForSong
import app.n_zik.android.data.settings.saveLyricsStateKey
import app.n_zik.android.data.settings.showLyricsStateKey
import app.n_zik.android.components.settings.appearance.preview.archive.defaultThemeAppearanceDocument
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory
import app.n_zik.android.feature.settings.components.appearance.preview.format.encodeThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.parseThemeAppearance
import app.n_zik.android.components.settings.appearance.preview.submissions.optionalAutomaticPreviews
import app.n_zik.android.components.settings.appearance.preview.submissions.previewSlotsForMode
import app.n_zik.android.components.settings.appearance.preview.submissions.requiredPreviews

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class ThemePreviewDemoTest {
    @Test
    fun previewSeedsTheRememberedLyricsStateFromTheScene() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val appearance = mapOf(showLyricsStateKey to true)

        val lyrics = ThemePreviewContext.create(app, appearance, ThemePreviewScene.LYRICS).previewPreferences
        assertTrue(lyrics.getBoolean(showLyricsStateKey, false))
        assertTrue(lyrics.getBoolean(saveLyricsStateKey, false))

        val player = ThemePreviewContext.create(app, appearance, ThemePreviewScene.PLAYER).previewPreferences
        assertTrue(player.getBoolean(showLyricsStateKey, false))
        assertFalse(player.getBoolean(saveLyricsStateKey, true))
    }

    @Test
    fun onlySystemThemesReceiveBothBrightnessPreviews() {
        assertTrue(themePreviewFollowsSystem(defaultThemeAppearanceDocument()))
        val fixedMode = encodeThemeAppearance(
            mapOf(colorPaletteModeKey to ColorPaletteMode.Dark.name),
            emptyMap<String, Any>(),
        )
        assertFalse(themePreviewFollowsSystem(fixedMode))
        val blackPalette = encodeThemeAppearance(
            mapOf(colorPaletteNameKey to ColorPaletteName.PureBlack.name),
            emptyMap<String, Any>(),
        )
        assertFalse(themePreviewFollowsSystem(blackPalette))
        assertEquals("Dark", parseThemeAppearance(blackPalette).getValue(ThemeCategory.COLORS).plain[
            colorPaletteModeKey
        ])
        assertEquals(64, previewSlotsForMode(requiredPreviews + optionalAutomaticPreviews, followsSystem = true).size)
    }

    @Test
    fun galleryScenesHaveStableUniqueNames() {
        assertEquals(
            listOf("player", "queue", "navigation", "home", "search", "search-albums", "search-artists",
                "album", "lyrics", "artist", "playlist", "local-playlist", "player-playing", "miniplayer-playing",
                "menu", "dialog"),
            ThemePreviewScene.entries.map { it.fileName },
        )
    }

    @Test
    fun demoLibraryUsesItsOwnArtistsPlaylistsAndCovers() {
        val albums = ThemePreviewDemo.albums
        assertEquals(albums.map { ThemePreviewDemo.artistId(it.id) }, ThemePreviewDemo.artists.map { it.id })
        assertEquals(albums.map { it.authorsText }, ThemePreviewDemo.artists.map { it.name })
        for (artist in ThemePreviewDemo.artists) {
            assertTrue(isArtistIdForSong(artist.id, local = false))
            val page = requireNotNull(themePreviewArtistPage(artist.id))
            assertEquals(artist.id, page.artist.info?.endpoint?.browseId)
            assertEquals(artist.name, page.artist.title)
        }
        val app = ApplicationProvider.getApplicationContext<Application>()
        ThemePreviewDemo.useAssets(app)
        for (item in ThemePreviewDemo.mediaItems) {
            val extras = requireNotNull(item.mediaMetadata.extras)
            val albumId = requireNotNull(extras.getString("albumId"))
            assertEquals(listOf(ThemePreviewDemo.artistId(albumId)), extras.getStringArrayList("artistIds"))
        }
        assertEquals(albums.map { ThemePreviewDemo.songsForAlbum(it.id).size },
            ThemePreviewDemo.playlists.map { it.songCount })
        assertTrue(ThemePreviewDemo.playlists.all { it.playlist.id < 0 })
        assertEquals(albums.map { it.thumbnailUrl },
            ThemePreviewDemo.playlists.map { ThemePreviewDemo.playlistCover(it.playlist.id) })
    }

    @Test
    fun queueAndSearchOnlyUseBundledSongs() {
        val tracks = ThemePreviewDemo.albums.flatMap { ThemePreviewDemo.songsForAlbum(it.id) }
        assertEquals(tracks.size, tracks.distinctBy { it.id }.size)
        assertTrue(ThemePreviewDemo.queue.all { it in tracks })
        assertTrue(tracks.count { it.title.contains(ThemePreviewDemo.searchQuery, ignoreCase = true) } >= 3)
        assertEquals("Maps of Morning", ThemePreviewDemo.queue.first().title)
        assertTrue(ThemePreviewDemo.positionMs in 1 until ThemePreviewDemo.durationMs)
    }
}
