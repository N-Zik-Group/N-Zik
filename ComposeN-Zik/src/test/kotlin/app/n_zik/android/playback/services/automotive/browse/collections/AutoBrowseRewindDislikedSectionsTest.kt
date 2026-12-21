package app.n_zik.android.playback.services.automotive.browse.collections

import android.content.Context
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.data.database.Database
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.core.device.getLocalSongs
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.automotive.browse.collections.AutoRewindDislikedBrowseTestFixtures.onDatabase
import app.n_zik.android.playback.services.automotive.browse.collections.AutoRewindDislikedBrowseTestFixtures.seedDislikeContainers
import app.n_zik.android.playback.services.automotive.browse.collections.AutoRewindDislikedBrowseTestFixtures.seedRewindPlaylists
import app.n_zik.android.playback.services.automotive.browse.collections.AutoRewindDislikedBrowseTestFixtures.seedSongs
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.settings.defaultFolderKey
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showFoldersOnDeviceKey
import app.n_zik.android.data.settings.showMonthlyPlaylistsKey
import app.n_zik.android.data.settings.showYtPlaylistsKey
import app.n_zik.android.playback.services.automotive.browse.TestApplication

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
internal class AutoBrowseRewindDislikedSectionsTest : AutoBrowseRewindDislikedSectionsTestBase() {
    @Test
    fun `rewind folder appears in the playlists root between pinned and ytm with its count`() {
        runBlocking { seedRewindPlaylists() }
        val items = runBlocking { playlistsRoot() }
        val ids = items.map { it.mediaId }
        val rewind = items.first { it.mediaId == AutoSessionConstants.ID_PLAYLISTS_REWIND }
        // Only the generated rewind-* playlists count (the ordinary one does not).
        assertEquals("2", rewind.mediaMetadata.subtitle)
        // Sibling folders must exist for the relative-position asserts to mean anything.
        assertTrue(ids.contains(AutoSessionConstants.ID_PLAYLISTS_PINNED))
        assertTrue(ids.contains(AutoSessionConstants.ID_PLAYLISTS_YT))
        assertTrue("Rewind must come after Pinned", ids.indexOf(AutoSessionConstants.ID_PLAYLISTS_REWIND) > ids.indexOf(AutoSessionConstants.ID_PLAYLISTS_PINNED))
        assertTrue("Rewind must come before YTM", ids.indexOf(AutoSessionConstants.ID_PLAYLISTS_REWIND) < ids.indexOf(AutoSessionConstants.ID_PLAYLISTS_YT))
    }

    @Test
    fun `rewind folder is absent when showMonthlyPlaylists is off`() {
        context.preferences.edit().putBoolean(showMonthlyPlaylistsKey, false).apply()
        runBlocking { seedRewindPlaylists() }
        val items = runBlocking { playlistsRoot() }
        assertTrue(items.none { it.mediaId == AutoSessionConstants.ID_PLAYLISTS_REWIND })
    }

    @Test
    fun `rewind sub-groups put the phone filter selection first and default to all`() {
        runBlocking { seedRewindPlaylists() }

        // Default (no chip written): canonical order with All first.
        var ids = runBlocking {
            onDatabase { playlistsHandler.getChildren(AutoSessionConstants.ID_PLAYLISTS_REWIND, context, Database, downloadHelper, null) }.map { it.mediaId }
        }
        assertEquals(
            listOf(AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL, AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH, AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR),
            ids
        )

        // Phone chip = Year: Year first, the other two keep the canonical order.
        context.preferences.edit().putString(RewindPlaylists.REWIND_PLAYLISTS_FILTER_KEY, "Year").apply()
        ids = runBlocking {
            onDatabase { playlistsHandler.getChildren(AutoSessionConstants.ID_PLAYLISTS_REWIND, context, Database, downloadHelper, null) }.map { it.mediaId }
        }
        assertEquals(
            listOf(AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR, AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH, AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL),
            ids
        )

        // Phone chip = All: All first.
        context.preferences.edit().putString(RewindPlaylists.REWIND_PLAYLISTS_FILTER_KEY, "All").apply()
        ids = runBlocking {
            onDatabase { playlistsHandler.getChildren(AutoSessionConstants.ID_PLAYLISTS_REWIND, context, Database, downloadHelper, null) }.map { it.mediaId }
        }
        assertEquals(
            listOf(AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL, AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH, AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR),
            ids
        )

        // Corrupt value: read-only fallback to the default (All first), no crash.
        context.preferences.edit().putString(RewindPlaylists.REWIND_PLAYLISTS_FILTER_KEY, "Bogus").apply()
        ids = runBlocking {
            onDatabase { playlistsHandler.getChildren(AutoSessionConstants.ID_PLAYLISTS_REWIND, context, Database, downloadHelper, null) }.map { it.mediaId }
        }
        assertEquals(
            listOf(AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL, AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH, AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR),
            ids
        )
    }

    @Test
    fun `rewind sub-groups list only their own playlists with localized names`() {
        runBlocking { seedRewindPlaylists() }

        val month = runBlocking {
            onDatabase { playlistsHandler.getChildren(AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH, context, Database, downloadHelper, null) }
        }
        // Shuffle first, then only the monthly playlist, localized.
        assertEquals(AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH_SHUFFLE, month.first().mediaId)
        assertEquals(listOf("Rewind September 2026"), month.drop(1).map { it.mediaMetadata.title })
        assertEquals(listOf("playlist/1"), month.drop(1).map { it.mediaId })

        val year = runBlocking {
            onDatabase { playlistsHandler.getChildren(AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR, context, Database, downloadHelper, null) }
        }
        assertEquals(AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR_SHUFFLE, year.first().mediaId)
        assertEquals(listOf("Rewind 2026"), year.drop(1).map { it.mediaMetadata.title })
        assertEquals(listOf("playlist/2"), year.drop(1).map { it.mediaId })

        val all = runBlocking {
            onDatabase { playlistsHandler.getChildren(AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL, context, Database, downloadHelper, null) }
        }
        assertEquals(AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL_SHUFFLE, all.first().mediaId)
        // Monthly + yearly, but never the ordinary playlist.
        assertEquals(setOf("Rewind September 2026", "Rewind 2026"), all.drop(1).map { it.mediaMetadata.title }.toSet())
        assertEquals(setOf("playlist/1", "playlist/2"), all.drop(1).map { it.mediaId }.toSet())
    }

    @Test
    fun `empty rewind sub-groups have no unusable shuffle action`() = runBlocking<Unit> {
        val groups = listOf(
            AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH,
            AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR,
            AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL,
        )
        for (group in groups) {
            val rows = onDatabase {
                playlistsHandler.getChildren(group, context, Database, downloadHelper, null)
            }
            assertTrue("Unexpected entries for $group", rows.isEmpty())
        }
    }

    @Test
    fun `disliked folder follows the phone default order in the songs root with its count and phone icon`() {
        runBlocking { seedSongs() }
        val items = runBlocking { songsRoot() }
        val ids = items.map { it.mediaId }
        val disliked = items.first { it.mediaId == AutoSessionConstants.ID_SONGS_DISLIKED }
        assertEquals("2", disliked.mediaMetadata.subtitle)
        // Phone parity: the Disliked folder uses the phone's Disliked playlist icon.
        assertTrue(disliked.mediaMetadata.artworkUri?.toString()?.contains("heart_dislike") == true)
        assertTrue(ids.contains(AutoSessionConstants.ID_SONGS_TOP))
        assertTrue(ids.contains(AutoSessionConstants.ID_SONGS_ONDEVICE))
        assertTrue("Disliked must come before Top (phone default order)", ids.indexOf(AutoSessionConstants.ID_SONGS_DISLIKED) < ids.indexOf(AutoSessionConstants.ID_SONGS_TOP))
        assertTrue("Disliked must come before OnDevice", ids.indexOf(AutoSessionConstants.ID_SONGS_DISLIKED) < ids.indexOf(AutoSessionConstants.ID_SONGS_ONDEVICE))
    }

    @Test
    fun `disliked folder lists exactly the disliked songs`() {
        runBlocking { seedSongs() }
        val items = runBlocking {
            onDatabase { songsHandler.getChildren(AutoSessionConstants.ID_SONGS_DISLIKED, context, Database, downloadHelper, null) }
        }
        assertEquals(AutoSessionConstants.ID_SONGS_DISLIKED_SHUFFLE, items.first().mediaId)
        assertEquals(setOf("SONGS_DISLIKED/dis-1", "SONGS_DISLIKED/dis-2"), items.drop(1).map { it.mediaId }.toSet())
    }

    @Test
    fun `all songs list excludes the disliked songs`() {
        runBlocking { seedSongs() }
        val items = runBlocking {
            onDatabase { songsHandler.getChildren(AutoSessionConstants.ID_SONGS_ALL, context, Database, downloadHelper, null) }
        }
        val ids = items.map { it.mediaId }
        assertTrue(ids.none { it.contains("dis-1") || it.contains("dis-2") })
        assertTrue(ids.any { it.contains("ok-1") })
        assertTrue(ids.any { it.contains("ok-2") })
        // The root counter mirrors the filtered list: only ok-1/ok-2 count.
        val all = runBlocking { songsRoot() }.first { it.mediaId == AutoSessionConstants.ID_SONGS_ALL }
        assertEquals("2", all.mediaMetadata.subtitle)
    }

    @Test
    fun `on-device list and root count exclude the disliked songs per phone DislikeMode`() = runBlocking<Unit> {
        val songOk = Song(id = "local:5", title = "Local OK", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000)
        val songDis = Song(id = "local:6", title = "Local DIS", durationText = null, thumbnailUrl = null, likedAt = -1L, totalPlayTimeMs = 1000)
        runBlocking { onDatabase { Database.songTable.upsert(songOk) } }
        runBlocking { onDatabase { Database.songTable.upsert(songDis) } }
        mockkStatic("app.n_zik.android.core.device.OnDeviceMediaKt")
        try {
            every { any<Context>().getLocalSongs(any(), any()) } returns flowOf(mapOf(songOk to "Music/Live", songDis to "Music/Live"))

            // Default phone settings (songs DislikeMode Enabled): the disliked
            // local song is filtered out of both the list and the root counter.
            val items = runBlocking {
                onDatabase { songsHandler.getChildren(AutoSessionConstants.ID_SONGS_ONDEVICE, context, Database, downloadHelper, null) }
            }
            assertEquals(listOf(AutoSessionConstants.ID_SONGS_ONDEVICE_SHUFFLE, AutoSessionConstants.ID_SONGS_DEVICE_FOLDERS, "SONGS_ONDEVICE/local:5"), items.map { it.mediaId })
            val onDevice = runBlocking { songsRoot() }.first { it.mediaId == AutoSessionConstants.ID_SONGS_ONDEVICE }
            assertEquals("1", onDevice.mediaMetadata.subtitle)

            val folders = AutoSessionConstants.ID_SONGS_DEVICE_FOLDERS
            context.preferences.edit().putString(defaultFolderKey, "Music/Live").commit()
            val folderItems = runBlocking {
                onDatabase { songsHandler.getChildren(folders, context, Database, downloadHelper, null) }
            }
            assertTrue(folderItems.any { it.mediaId == "$folders/local:5" })
            assertTrue(folderItems.none { it.mediaId == "$folders/local:6" })
            context.preferences.edit().putBoolean(showFoldersOnDeviceKey, false).commit()
            assertTrue(runBlocking {
                onDatabase { songsHandler.getChildren(folders, context, Database, downloadHelper, null) }
            }.isEmpty())
            context.preferences.edit().remove(showFoldersOnDeviceKey).remove(defaultFolderKey).commit()

            // Phone settings: "exclude disliked" off -> both local songs come
            // back in the list and the counter.
            context.preferences.edit().putString(excludeDislikedSongsKey, DislikeMode.Disabled.name).apply()
            try {
                val items2 = runBlocking {
                    onDatabase { songsHandler.getChildren(AutoSessionConstants.ID_SONGS_ONDEVICE, context, Database, downloadHelper, null) }
                }
                assertEquals(setOf("SONGS_ONDEVICE/local:5", "SONGS_ONDEVICE/local:6"), items2.drop(2).map { it.mediaId }.toSet())
                val onDevice2 = runBlocking { songsRoot() }.first { it.mediaId == AutoSessionConstants.ID_SONGS_ONDEVICE }
                assertEquals("2", onDevice2.mediaMetadata.subtitle)
            } finally {
                context.preferences.edit().remove(excludeDislikedSongsKey).apply()
            }
        } finally {
            unmockkStatic("app.n_zik.android.core.device.OnDeviceMediaKt")
        }
    }

    @Test
    fun `disabling dislike hides the dedicated folder and All still follows the phone list`() {
        runBlocking { seedSongs() }
        // The phone's All screen still excludes rows marked as disliked.
        context.preferences.edit().putString(excludeDislikedSongsKey, DislikeMode.Disabled.name).apply()
        try {
            val items = runBlocking {
                onDatabase { songsHandler.getChildren(AutoSessionConstants.ID_SONGS_ALL, context, Database, downloadHelper, null) }
            }
            val ids = items.map { it.mediaId }
            assertTrue(ids.none { it.contains("dis-1") })
            assertTrue(ids.none { it.contains("dis-2") })
            assertTrue(ids.any { it.contains("ok-1") })

            val root = runBlocking { songsRoot() }
            assertTrue(root.none { it.mediaId == AutoSessionConstants.ID_SONGS_DISLIKED })
            val disliked = runBlocking {
                onDatabase { songsHandler.getChildren(AutoSessionConstants.ID_SONGS_DISLIKED, context, Database, downloadHelper, null) }
            }
            assertTrue(disliked.isEmpty())
        } finally {
            context.preferences.edit().remove(excludeDislikedSongsKey).apply()
        }
    }

    @Test
    fun `all songs list excludes songs of disliked albums and artists`() {
        runBlocking { seedDislikeContainers() }
        val ids = runBlocking {
            onDatabase { songsHandler.getChildren(AutoSessionConstants.ID_SONGS_ALL, context, Database, downloadHelper, null) }.map { it.mediaId }
        }
        // The disliked song, the song of the disliked artist and the song also
        // in a disliked album are all excluded; only s-ok remains.
        assertTrue(ids.none { it.endsWith("/s-dis") || it.endsWith("/s-art") || it.endsWith("/s-alb") })
        assertTrue(ids.any { it.endsWith("/s-ok") })

        // Disabling the albums and artists modes brings those two songs back,
        // while the songs mode still hides the disliked song.
        context.preferences.edit()
            .putString(excludeDislikedAlbumsKey, DislikeMode.Disabled.name)
            .putString(excludeDislikedArtistsKey, DislikeMode.Disabled.name)
            .apply()
        try {
            val ids2 = runBlocking {
                onDatabase { songsHandler.getChildren(AutoSessionConstants.ID_SONGS_ALL, context, Database, downloadHelper, null) }.map { it.mediaId }
            }
            assertTrue(ids2.any { it.endsWith("/s-art") })
            assertTrue(ids2.any { it.endsWith("/s-alb") })
            assertTrue(ids2.none { it.endsWith("/s-dis") })
        } finally {
            context.preferences.edit().remove(excludeDislikedAlbumsKey).remove(excludeDislikedArtistsKey).apply()
        }
    }

    @Test
    fun `disliked collections use the selected phone sort`() = scenarios.phoneSort()

    @Test
    fun `albums root hides disliked albums from library and favorites with matching counts`() = scenarios.libraryAndFavoriteAlbums()

    @Test
    fun `artists root hides disliked artists from library and favorites with matching counts`() = scenarios.libraryAndFavoriteArtists()

    @Test
    fun `album detail list shows every track (no triple filter, phone parity)`() = scenarios.albumDetail()

    @Test
    fun `disliked album detail list still lists its own tracks`() = scenarios.dislikedAlbumDetail()

    @Test
    fun `artist detail list shows every track (no triple filter, phone parity)`() = scenarios.artistDetail()

    @Test
    fun `disliked artist detail list still lists its own tracks`() = scenarios.dislikedArtistDetail()

    @Test
    fun `yt playlists folder is gated by the showYtPlaylists setting`() {
        runBlocking { seedRewindPlaylists() }
        // Default: the YT folder is present (playlists can come from imports, not only
        // live sync - the folder follows the showYtPlaylists setting alone).
        assertTrue(runBlocking { playlistsRoot() }.any { it.mediaId == AutoSessionConstants.ID_PLAYLISTS_YT })

        context.preferences.edit().putBoolean(showYtPlaylistsKey, false).apply()
        try {
            assertFalse(runBlocking { playlistsRoot() }.any { it.mediaId == AutoSessionConstants.ID_PLAYLISTS_YT })
        } finally {
            context.preferences.edit().remove(showYtPlaylistsKey).apply()
        }
    }

    @Test
    fun `all playlists folder includes yt pinned and rewind with matching count`() = runBlocking<Unit> {
        runBlocking {
            onDatabase {
                Database.playlistTable.insertIgnore(Playlist(id = 1, name = "YT One", browseId = "VL1", isYoutubePlaylist = true))
                Database.playlistTable.insertIgnore(Playlist(id = 2, name = "${PINNED_PREFIX}Pin"))
                Database.playlistTable.insertIgnore(Playlist(id = 3, name = "rewind-monthly:202609"))
                Database.playlistTable.insertIgnore(Playlist(id = 4, name = "An ordinary playlist"))
            }
        }
        // The root "All" (Library) counter includes every playlist - YT, pinned, rewind
        // and ordinary (the phone toggles for pinned/rewind default on).
        val all = runBlocking { playlistsRoot() }.first { it.mediaId == AutoSessionConstants.ID_PLAYLISTS_LOCAL }
        assertEquals("4", all.mediaMetadata.subtitle)

        // And the "All" folder lists every playlist - YT included (not only local).
        val ids = runBlocking {
            onDatabase { playlistsHandler.getChildren(AutoSessionConstants.ID_PLAYLISTS_LOCAL, context, Database, downloadHelper, null) }.map { it.mediaId }
        }
        assertTrue(ids.any { it.endsWith("/1") })
        assertTrue(ids.any { it.endsWith("/2") })
        assertTrue(ids.any { it.endsWith("/3") })
        assertTrue(ids.any { it.endsWith("/4") })
    }

    @Test
    fun `corrupt songs DislikeMode value falls back to enabled exclusion`() {
        runBlocking { seedSongs() }
        // "Bogus" is not a DislikeMode: getEnum falls back to the default (Enabled),
        // so the disliked songs stay excluded from the "All" list (no crash).
        context.preferences.edit().putString(excludeDislikedSongsKey, "Bogus").apply()
        try {
            val ids = runBlocking {
                onDatabase { songsHandler.getChildren(AutoSessionConstants.ID_SONGS_ALL, context, Database, downloadHelper, null) }.map { it.mediaId }
            }
            assertTrue(ids.none { it.contains("dis-1") || it.contains("dis-2") })
            assertTrue(ids.any { it.contains("ok-1") })
        } finally {
            context.preferences.edit().remove(excludeDislikedSongsKey).apply()
        }
    }
}
