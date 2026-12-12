package app.n_zik.android.playback.services.automotive.browse

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.components.settings.accounts.isYouTubeSyncEnabled
import app.n_zik.android.PINNED_PREFIX
import app.n_zik.android.enums.DislikeMode
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.utils.excludeDislikedAlbumsKey
import app.n_zik.android.utils.excludeDislikedArtistsKey
import app.n_zik.android.utils.excludeDislikedSongsKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.defaultFolderKey
import app.n_zik.android.utils.showFoldersOnDeviceKey
import app.n_zik.android.utils.showMonthlyPlaylistsKey
import app.n_zik.android.utils.showYtPlaylistsKey
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.ondevice.DEVICE_LIBRARY_ENABLED_KEY
import app.n_zik.android.core.profiles.profileDataPrefs
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.rewind.RewindPlaylists
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.handlers.AlbumDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.AlbumsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.ArtistDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.ArtistsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.PlaylistsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.SongsBrowseHandler
import app.n_zik.android.playback.services.automotive.session.AutoSessionConstants
import app.n_zik.android.core.utils.getLocalSongs
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.playback.services.automotive.browse.AutoRewindDislikedBrowseTestFixtures.onDatabase
import app.n_zik.android.playback.services.automotive.browse.AutoRewindDislikedBrowseTestFixtures.seedDislikeContainers
import app.n_zik.android.playback.services.automotive.browse.AutoRewindDislikedBrowseTestFixtures.seedRewindPlaylists
import app.n_zik.android.playback.services.automotive.browse.AutoRewindDislikedBrowseTestFixtures.seedSongs

/** Emitter-side pin of the Android Auto Rewind section and Disliked category: the playlists root exposes a "Rewind" folder (gated on showMonthlyPlaylistsKey, count = generated rewind-* playlists) whose sub-groups follow the phone REWIND_PLAYLISTS_FILTER_KEY read-only, each listing only its own type with the localized display name; the songs root exposes a "Disliked" folder whose list is exactly likedAt == -1L, and the other song categories never list a disliked song. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class AutoBrowseRewindDislikedSectionsTest {

    private val scenarios
        get() = AutoDislikedCollectionsScenarios(context, downloadHelper, albumsHandler, artistsHandler, albumDetailHandler, artistDetailHandler)

    private var originalDeviceLibraryEnabled: Boolean? = null
    private lateinit var context: Context
    // MyDownloadHelper is a Kotlin object with a `var downloads` property and an
    // explicit `fun getDownloads()` — under a mockkObject spy, ByteBuddy matches

    // the property getter to the explicit method (same name/params) and calls it,
    // which needs the real DownloadManager. So the object is used as-is: its

    // `downloads` flow is empty by default, and the DownloadManager is
    // pre-initialized once below (real Robolectric init, no download traffic).
    private val downloadHelper: MyDownloadHelper = MyDownloadHelper
    private val playlistsHandler = PlaylistsBrowseHandler()
    private val songsHandler = SongsBrowseHandler()
    private val albumsHandler = AlbumsBrowseHandler()
    private val artistsHandler = ArtistsBrowseHandler()
    private val albumDetailHandler = AlbumDetailHandler()
    private val artistDetailHandler = ArtistDetailHandler()

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<TestApplication>()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns app
        Dependencies.init(mainApplication)
        context = app
        mockkStatic("app.n_zik.android.components.settings.accounts.AccountsSettingsKt")
        every { isYouTubeSyncEnabled() } returns false
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        val devicePrefs = profileDataPrefs(context, getActiveProfile(context))
        originalDeviceLibraryEnabled = if (devicePrefs.contains(DEVICE_LIBRARY_ENABLED_KEY))
            devicePrefs.getBoolean(DEVICE_LIBRARY_ENABLED_KEY, false) else null
        devicePrefs.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, true).commit()
        // Pre-initialize the real DownloadManager (StandaloneDatabaseProvider +
        // SimpleCache under Robolectric) so the songs-root counts can call

        // getDownloadManager without first-time init mid-test.
        downloadHelper.getDownloadManager(context)
        // Start from a clean chip value: the default order must apply.
        context.preferences.edit().remove(RewindPlaylists.REWIND_PLAYLISTS_FILTER_KEY).apply()
        runBlocking { onDatabase { DatabaseInitializer.Instance.clearAllTables() } }
    }

    @After
    fun tearDown() {
        unmockkObject(NetworkQualityHelper)
        unmockkStatic("app.n_zik.android.components.settings.accounts.AccountsSettingsKt")
        profileDataPrefs(context, getActiveProfile(context)).edit().apply {
            originalDeviceLibraryEnabled?.let { putBoolean(DEVICE_LIBRARY_ENABLED_KEY, it) }
                ?: remove(DEVICE_LIBRARY_ENABLED_KEY)
        }.commit()
        runBlocking { onDatabase { DatabaseInitializer.Instance.clearAllTables() } }
    }

    private suspend fun playlistsRoot(): List<androidx.media3.common.MediaItem> =
        onDatabase { playlistsHandler.getChildren(PlayerServiceModern.PLAYLIST, context, Database, downloadHelper, null) }

    private suspend fun songsRoot(): List<androidx.media3.common.MediaItem> =
        onDatabase { songsHandler.getChildren(PlayerServiceModern.SONG, context, Database, downloadHelper, null) }

    // ---------- Rewind: root folder ----------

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

    // ---------- Rewind: sub-group order follows the phone filter key ----------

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

    // ---------- Rewind: sub-group content ----------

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
    fun `empty rewind sub-group lists only its shuffle item without crashing`() {
        // No generated playlist at all: every sub-group is its bare shuffle item.
        val month = runBlocking {
            onDatabase { playlistsHandler.getChildren(AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH, context, Database, downloadHelper, null) }
        }
        assertEquals(listOf(AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH_SHUFFLE), month.map { it.mediaId })
    }

    // ---------- Disliked: root folder + list ----------

    @Test
    fun `disliked folder follows the phone default order in the songs root with its count and phone icon`() {
        runBlocking { seedSongs() }
        val items = runBlocking { songsRoot() }
        val ids = items.map { it.mediaId }
        val disliked = items.first { it.mediaId == AutoSessionConstants.ID_SONGS_DISLIKED }
        assertEquals("2", disliked.mediaMetadata.subtitle)
        // Phone parity: the Disliked folder uses the phone's Disliked playlist icon.
        assertTrue(disliked.mediaMetadata.artworkUri?.toString()?.contains("heart_dislike") == true)
        // The order follows the in-app songs settings (songsDefaultOrder): all,
        // favorites, disliked, cached, downloaded, top, on_device — so by default

        // Disliked sits before Top and OnDevice (there is no fixed "after Top" spot).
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
        // The on-device root counter queries the DB for `local:` ids — the rows are
        // needed there; the list itself comes from getLocalSongs (a real MediaStore

        // query), which is stubbed below so no query actually runs. Local song ids
        // must carry a numeric MediaStore row id (asMediaItem parses it).
        val songOk = Song(id = "local:5", title = "Local OK", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000)
        val songDis = Song(id = "local:6", title = "Local DIS", durationText = null, thumbnailUrl = null, likedAt = -1L, totalPlayTimeMs = 1000)
        runBlocking { onDatabase { Database.songTable.upsert(songOk) } }
        runBlocking { onDatabase { Database.songTable.upsert(songDis) } }
        mockkStatic("app.n_zik.android.core.utils.OnDeviceMediaKt")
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
            unmockkStatic("app.n_zik.android.core.utils.OnDeviceMediaKt")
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
        // live sync — the folder follows the showYtPlaylists setting alone).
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
        // The root "All" (Library) counter includes every playlist — YT, pinned, rewind
        // and ordinary (the phone toggles for pinned/rewind default on).
        val all = runBlocking { playlistsRoot() }.first { it.mediaId == AutoSessionConstants.ID_PLAYLISTS_LOCAL }
        assertEquals("4", all.mediaMetadata.subtitle)

        // And the "All" folder lists every playlist — YT included (not only local).
        val ids = runBlocking {
            onDatabase { playlistsHandler.getChildren(AutoSessionConstants.ID_PLAYLISTS_LOCAL, context, Database, downloadHelper, null) }.map { it.mediaId }
        }
        assertTrue(ids.any { it.endsWith("/1") })
        assertTrue(ids.any { it.endsWith("/2") })
        assertTrue(ids.any { it.endsWith("/3") })
        assertTrue(ids.any { it.endsWith("/4") })
    }

    // ---------- Disliked: corrupt DislikeMode value ----------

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
