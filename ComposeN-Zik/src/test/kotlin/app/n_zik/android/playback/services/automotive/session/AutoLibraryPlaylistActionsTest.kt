package app.n_zik.android.playback.services.automotive.session

import java.util.concurrent.TimeUnit
import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.enums.HistorySortOrder
import app.n_zik.android.enums.PlaylistSongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Event
import app.n_zik.android.utils.maxSongsInQueueAndroidAutoKey
import app.n_zik.android.utils.Preference
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.showMonthlyPlaylistsKey
import app.n_zik.android.utils.showPinnedPlaylistsKey
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.components.ui.screens.home.YOUTUBE_LIBRARY_FILTER_KEY
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.core.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.core.ondevice.scanDeviceLibrary
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.automotive.models.AutoAccessPolicy
import app.n_zik.android.utils.DataStoreUtils
import app.n_zik.android.utils.getActiveProfile
import io.mockk.every
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.playback.services.automotive.session.AutoPlaylistActionTestFixtures.download
import app.n_zik.android.playback.services.automotive.session.AutoPlaylistActionTestFixtures.onDatabase
import app.n_zik.android.playback.services.automotive.session.AutoPlaylistActionTestFixtures.seed
import app.n_zik.android.playback.services.automotive.session.AutoPlaylistActionTestFixtures.song

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AutoLibraryPlaylistActionsTest {
    internal lateinit var context: Context
        private set
    internal lateinit var callback: AutoSessionCallback
    private lateinit var originalDownloads: MutableStateFlow<Map<String, Download>>
    internal var online = true
    private var rewindEnabled = true
    private var monthlyEnabled = true
    private var yearlyEnabled = true

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        context.preferences.edit().clear().commit()
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } answers { online }
        mockkObject(DataStoreUtils)
        every { DataStoreUtils.getBoolean(any(), DataStoreUtils.KEY_REWIND_ENABLED, true) } answers { rewindEnabled }
        every { DataStoreUtils.getBoolean(any(), DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true) } answers { monthlyEnabled }
        every { DataStoreUtils.getBoolean(any(), DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, true) } answers { yearlyEnabled }
        originalDownloads = MyDownloadHelper.downloads
        MyDownloadHelper.downloads = MutableStateFlow(emptyMap())
        onDatabase { DatabaseInitializer.Instance.clearAllTables() }
        callback = AutoSessionCallback(context, Database, MyDownloadHelper)
    }

    @After fun tearDown() {
        callback.release()
        onDatabase { DatabaseInitializer.Instance.clearAllTables() }
        MyDownloadHelper.downloads = originalDownloads
        context.preferences.edit().clear().commit()
        unmockkObject(DataStoreUtils, NetworkQualityHelper)
    }

    @Test fun `category action contract accepts only exact known actions and canonicalizes old YouTube`() {
        val parents = listOf(
            AutoSessionConstants.ID_PLAYLISTS_LOCAL,
            AutoSessionConstants.ID_PLAYLISTS_YT_ALL,
            AutoSessionConstants.ID_PLAYLISTS_YT_PLAYLISTS,
            AutoSessionConstants.ID_PLAYLISTS_YT_PODCASTS,
            AutoSessionConstants.ID_PLAYLISTS_PINNED,
            AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL,
            AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH,
            AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR,
        )
        parents.forEach { parent ->
            listOf("_SHUFFLE", "_PLAY_ALL").forEach { suffix ->
                assertEquals(parent, AutoMediaIdContract.playlistCategoryForAction(parent + suffix))
                assertTrue(AutoAccessPolicy.reappliesExclusions(parent + suffix))
            }
            assertTrue(AutoAccessPolicy.reappliesExclusions(parent))
            assertNull(AutoMediaIdContract.playlistCategoryForAction(parent))
            assertNull(AutoMediaIdContract.playlistCategoryForAction("$parent/other_SHUFFLE"))
        }
        listOf("PLAYLISTS_YT_SHUFFLE", "PLAYLISTS_YT_PLAY_ALL").forEach {
            assertEquals(AutoSessionConstants.ID_PLAYLISTS_YT_ALL, AutoMediaIdContract.playlistCategoryForAction(it))
        }
        assertNull(AutoMediaIdContract.playlistCategoryForAction("PLAYLISTS_YT_UNKNOWN_SHUFFLE"))
        assertNull(AutoMediaIdContract.playlistCategoryForAction("PLAYLIST_SHUFFLE/42"))
    }

    @Test fun `saved and imported podcasts join All and Podcasts independently of bookmark flag`() {
        seed(Playlist(1, "A podcast", "MPSPfirst", isYoutubePlaylist = false), "episode-a", "shared")
        seed(Playlist(2, "B imported podcast", "${MODIFIED_PREFIX}MPSPsecond"), "episode-b", "shared")
        seed(Playlist(3, "C playlist", "VLmusic", isYoutubePlaylist = true), "music")
        seed(Playlist(4, "D local", "provider-marker", isYoutubePlaylist = true), "local-song")
        context.preferences.edit().putString(YOUTUBE_LIBRARY_FILTER_KEY, "Playlists").commit()
        val before = context.preferences.all.toMap()
        val podcastIds = listOf("episode-a", "shared", "episode-b")
        assertEquals(podcastIds, action("PLAYLISTS_YT_PODCASTS_PLAY_ALL"))
        assertEquals(podcastIds.toSet(), action("PLAYLISTS_YT_PODCASTS_SHUFFLE").toSet())
        assertEquals(listOf("music"), action("PLAYLISTS_YT_PLAYLISTS_PLAY_ALL"))
        val all = podcastIds + "music"
        assertEquals(all, action("PLAYLISTS_YT_ALL_PLAY_ALL"))
        assertEquals(all, action("PLAYLISTS_YT_PLAY_ALL"))
        assertEquals(all.toSet(), action("PLAYLISTS_YT_SHUFFLE").toSet())
        assertEquals(before, context.preferences.all)
    }

    @Test fun `album collection actions retain the first edition of a shared track`() {
        val first = Album(id = "MPREfirst", title = "A edition")
        val second = Album(id = "MPREsecond", title = "B edition")
        val sharedTrack = "sharedTrack"
        val secondTrack = "secondTrack"
        onDatabase {
            Database.albumTable.insertIgnore(second)
            Database.albumTable.insertIgnore(first)
            for (id in listOf(sharedTrack, secondTrack)) {
                Database.songTable.upsert(song(id).copy(totalPlayTimeMs = 1L))
            }
            Database.songAlbumMapTable.map(sharedTrack, first.id, 1)
            Database.songAlbumMapTable.map(sharedTrack, second.id, 1)
            Database.songAlbumMapTable.map(secondTrack, second.id, 2)
        }
        val parent = AutoSessionConstants.ID_ALBUMS_LIBRARY
        val expected = mapOf(sharedTrack to first, secondTrack to second)
        for (suffix in listOf("_PLAY_ALL", "_SHUFFLE")) {
            val items = actionItems(parent + suffix)
            assertEquals(expected.size, items.size)
            assertEquals(expected.keys, items.map { it.mediaId }.toSet())
            if (suffix == "_PLAY_ALL") assertEquals(expected.keys.toList(), items.map { it.mediaId })
            for (item in items) {
                val album = expected.getValue(item.mediaId)
                assertEquals(album.id, item.mediaMetadata.extras?.getString("albumId"))
                assertEquals(album.title, item.mediaMetadata.albumTitle)
            }
        }
    }

    @Test fun `on device album play all uses track positions when scan order differs`() {
        val album = Album(id = "LOCAL_ALBUM_DEVICE_order", title = "Album")
        onDatabase {
            Database.albumTable.insertIgnore(album)
            listOf("local:101", "local:102", "local:103").forEachIndexed { index, id ->
                Database.songTable.upsert(song(id))
                Database.songAlbumMapTable.map(id, album.id, index + 1)
            }
        }
        val scanned = linkedSetOf("local:103", "local:101")
        val snapshot = DeviceLibrarySnapshot(songIds = scanned, albumSongIds = mapOf(album.id to scanned))
        val deviceLibrary = "app.n_zik.android.core.ondevice.DeviceLibraryKt"
        mockkStatic(deviceLibrary)
        try {
            every { any<Context>().isDeviceLibraryEnabled(any()) } returns true
            coEvery { any<Context>().scanDeviceLibrary(false) } returns snapshot
            val children = callback.onGetChildren(
                mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
                AutoSessionConstants.ID_ALBUMS_ONDEVICE, 0, 200, null,
            ).get(15, TimeUnit.SECONDS).value.orEmpty()
            val shuffle = children.single { AutoMediaIdContract.isShuffle(it.mediaId) }
            val playAll = children.single { AutoMediaIdContract.isQueueAction(it.mediaId) && !AutoMediaIdContract.isShuffle(it.mediaId) }
            assertEquals(listOf("local:101", "local:103"), action(playAll.mediaId))
            assertEquals(scanned, action(shuffle.mediaId).toSet())
        } finally {
            unmockkStatic(deviceLibrary)
        }
    }

    @Test fun `aggregate playback follows library order and detail keeps its own sort`() {
        seed(Playlist(1, "Z podcast", "MPSPz"), "z-last", "z-first")
        seed(Playlist(2, "A podcast", "MPSPa"), "a-first", "a-last")
        context.preferences.edit()
            .putString("PlaylistSongsSortBy_2", PlaylistSongSortBy.Title.name)
            .putString("PlaylistSongsSortOrder_2", SortOrder.Descending.name)
            .commit()
        val before = context.preferences.all.toMap()
        assertEquals(listOf("a-first", "a-last", "z-last", "z-first"), action("PLAYLISTS_YT_PODCASTS_PLAY_ALL"))
        assertEquals(listOf("a-last", "a-first"), action("PLAYLIST_PLAY_ALL/2"))
        assertEquals(before, context.preferences.all)
    }

    @Test fun `playlist shuffle excludes disliked songs while direct selection remains possible`() {
        seed(Playlist(1, "Mixed tastes"), "liked", "disliked")
        onDatabase { Database.songTable.upsert(song("disliked").copy(likedAt = -1L)) }
        val children = callback.onGetChildren(
            mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
            "${PlayerServiceModern.PLAYLIST}/1", 0, 200, null,
        ).get(15, TimeUnit.SECONDS).value.orEmpty()
        val shuffle = children.single { AutoMediaIdContract.isShuffle(it.mediaId) }
        assertEquals(listOf("liked"), action(shuffle.mediaId))
        assertEquals(listOf("liked"), action("PLAYLIST_SHUFFLE/1"))
        val direct = children.single { it.mediaMetadata.title == "disliked" }
        assertTrue("disliked" in action(direct.mediaId))
    }

    @Test fun `first Auto browse and playback keep imported order until a sort is chosen`() {
        seed(Playlist(1, "Linked import", "VLimported"), "z-linked-01", "a-linked")
        seed(Playlist(2, "Provider import", "SPOTIFY_IMPORT_HOMESONGS"), "z-provider", "spotify:track:unmatched", "a-provider")
        seed(Playlist(3, "Manual"), "z-manual", "a-manual")
        seed(Playlist(4, "Empty"))
        onDatabase {
            Database.songTable.upsert(song("z-linked-01").copy(totalPlayTimeMs = 1L))
            Database.songTable.upsert(song("spotify:track:unmatched").copy(totalPlayTimeMs = 1L))
        }

        fun tracks(id: Long): List<MediaItem> = callback.onGetChildren(
            mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
            "${PlayerServiceModern.PLAYLIST}/$id", 0, 200, null,
        ).get(15, TimeUnit.SECONDS).value.orEmpty().filter { AutoMediaIdContract.isScopedSelection(it.mediaId) }

        val before = context.preferences.all.toMap()
        mapOf(
            1L to listOf("z-linked-01", "a-linked"),
            2L to listOf("z-provider", "a-provider"),
            3L to listOf("a-manual", "z-manual"),
        ).forEach { (id, expected) ->
            val rows = tracks(id)
            assertEquals(expected, rows.map { it.mediaMetadata.title.toString() })
            assertEquals(expected, action(rows.first().mediaId))
        }
        assertTrue(tracks(4).isEmpty())
        assertEquals(before, context.preferences.all)

        context.preferences.edit().putString("PlaylistSongsSortBy_1", PlaylistSongSortBy.Title.name).commit()
        val explicitlySorted = tracks(1)
        assertEquals(listOf("a-linked", "z-linked-01"), explicitlySorted.map { it.mediaMetadata.title.toString() })
        assertEquals(listOf("a-linked", "z-linked-01"), action(explicitlySorted.first().mediaId))
        assertEquals(PlaylistSongSortBy.Title.name, context.preferences.getString("PlaylistSongsSortBy_1", null))
    }

    @Test fun `empty or fully disliked podcast groups return an empty queue`() = runBlocking<Unit> {
        assertTrue(action("PLAYLISTS_YT_PODCASTS_PLAY_ALL").isEmpty())
        seed(Playlist(1, "Podcast", "MPSPfirst"), "blocked")
        onDatabase { Database.songTable.upsert(song("blocked").copy(likedAt = -1L)) }
        assertTrue(action("PLAYLISTS_YT_PODCASTS_SHUFFLE").isEmpty())
        assertTrue(action("PLAYLISTS_YT_PLAY_ALL").isEmpty())
    }

    @Test fun `Downloaded detail sort groups completed downloads and aggregate keeps library order`() {
        seed(Playlist(1, "A local"), "d-completed", "c-queued", "b-completed", "a-missing")
        seed(Playlist(2, "B local"), "z-next-playlist")
        MyDownloadHelper.downloads.value = mapOf(
            "b-completed" to download("b-completed"),
            "d-completed" to download("d-completed"),
            "c-queued" to download("c-queued", Download.STATE_QUEUED),
        )
        listOf(
            SortOrder.Ascending to listOf("b-completed", "d-completed", "a-missing", "c-queued"),
            SortOrder.Descending to listOf("a-missing", "c-queued", "b-completed", "d-completed"),
        ).forEach { (order, expected) ->
            context.preferences.edit()
                .putString("PlaylistSongsSortBy_1", PlaylistSongSortBy.Downloaded.name)
                .putString("PlaylistSongsSortOrder_1", order.name).commit()
            val before = context.preferences.all.toMap()
            assertEquals(order.name, expected, action("PLAYLIST_PLAY_ALL/1"))
            assertEquals(
                order.name, listOf("d-completed", "c-queued", "b-completed", "a-missing", "z-next-playlist"),
                action("PLAYLISTS_LOCAL_PLAY_ALL"),
            )
            assertEquals(order.name, expected.toSet(), action("PLAYLIST_SHUFFLE/1").toSet())
            assertEquals(order.name, (expected + "z-next-playlist").toSet(), action("PLAYLISTS_LOCAL_SHUFFLE").toSet())
            assertEquals(before, context.preferences.all)
        }
    }

    @Test fun `queue caps apply after Downloaded detail order or library aggregate order`() {
        val ids = (0 until 55).map { "song-%02d".format(it) }
        seed(Playlist(1, "A local"), *ids.reversed().toTypedArray())
        seed(Playlist(2, "B local"), "next-playlist")
        MyDownloadHelper.downloads.value = ids.takeLast(3).associateWith { download(it) }
        context.preferences.edit()
            .putString(maxSongsInQueueAndroidAutoKey, "50")
            .putString("PlaylistSongsSortBy_1", PlaylistSongSortBy.Downloaded.name).commit()
        listOf(
            SortOrder.Ascending to (ids.takeLast(3) + ids.dropLast(3)),
            SortOrder.Descending to ids,
        ).forEach { (order, expected) ->
            context.preferences.edit().putString("PlaylistSongsSortOrder_1", order.name).commit()
            assertEquals(order.name, expected.take(50), action("PLAYLIST_PLAY_ALL/1"))
            assertEquals(order.name, ids.reversed().take(50), action("PLAYLISTS_LOCAL_PLAY_ALL"))
        }
    }

    @Test fun `offline play all retains later downloaded episodes when first episode is unavailable`() = runBlocking<Unit> {
        seed(Playlist(1, "Podcast", "MPSPfirst"), "a-unavailable", "b-downloaded", "c-disliked")
        onDatabase { Database.songTable.upsert(song("c-disliked").copy(likedAt = -1L)) }
        fun download(id: String) = Download(
            DownloadRequest.Builder(id, Uri.parse("https://example.test/$id")).build(),
            Download.STATE_COMPLETED, 0L, 0L, 0L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
        )
        MyDownloadHelper.downloads = MutableStateFlow(mapOf(
            "b-downloaded" to download("b-downloaded"), "c-disliked" to download("c-disliked"),
        ))
        online = false
        val rows = callback.onGetChildren(
            mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
            AutoSessionConstants.ID_PLAYLISTS_YT_PODCASTS, 0, 200, null,
        ).get(15, TimeUnit.SECONDS).value.orEmpty()
        val actions = rows.filter { AutoMediaIdContract.isQueueAction(it.mediaId) }.map { it.mediaId }
        assertEquals(setOf("PLAYLISTS_YT_PODCASTS_PLAY_ALL", "PLAYLISTS_YT_PODCASTS_SHUFFLE"), actions.toSet())
        actions.forEach { assertEquals(listOf("b-downloaded"), action(it)) }
    }

    @Test fun `empty saved playlist category offers no shuffle and stream only rows keep their folder offline`() {
        val category = AutoSessionConstants.ID_PLAYLISTS_LOCAL
        fun rows(): List<MediaItem> = callback.onGetChildren(
            mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(), category, 0, 200, null,
        ).get(15, TimeUnit.SECONDS).value.orEmpty()

        seed(Playlist(1, "Empty"))
        assertEquals(listOf("${PlayerServiceModern.PLAYLIST}/1"), rows().map { it.mediaId })
        seed(Playlist(2, "Stream only"), "stream")
        assertTrue(rows().any { AutoMediaIdContract.isShuffle(it.mediaId) })
        online = false
        assertEquals(2, rows().count { it.mediaMetadata.isBrowsable == true })
        assertFalse(rows().any { AutoMediaIdContract.isQueueAction(it.mediaId) })
    }

    @Test fun `saved playlist without custom cover carries its track artwork URI`() {
        seed(Playlist(31, "Mix"), "cover")
        val artwork = "https://example.test/cover.jpg"
        onDatabase { Database.songTable.upsert(song("cover").copy(thumbnailUrl = artwork)) }
        val item = callback.onGetChildren(
            mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
            AutoSessionConstants.ID_PLAYLISTS_LOCAL, 0, 200, null,
        ).get(15, TimeUnit.SECONDS).value.orEmpty().single { it.mediaMetadata.isBrowsable == true }
        assertEquals(artwork, ArtworkContentProvider.retainedRemoteSource(
            checkNotNull(item.mediaMetadata.artworkUri), getActiveProfile(context),
        ))
    }

    @Test fun `listening history shows latest play first and opens its displayed queue`() {
        onDatabase {
            listOf("older", "latest", "never-played").forEach { Database.songTable.upsert(song(it)) }
            Database.eventTable.insertIgnore(Event(songId = "older", timestamp = 10L, playTime = 100L))
            Database.eventTable.insertIgnore(Event(songId = "latest", timestamp = 20L, playTime = 100L))
        }
        val items = callback.onGetChildren(
            mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
            AutoSessionConstants.ID_SONGS_HISTORY, 0, 200, null,
        ).get(15, TimeUnit.SECONDS).value.orEmpty()
        val first = items.first { AutoMediaIdContract.isScopedSelection(it.mediaId) }
        assertEquals(listOf("latest", "older"), action(first.mediaId))
    }

    @Test fun `history respects both directions and falls back to date with device library disabled`() {
        onDatabase {
            Database.songTable.upsert(song("first").copy(title = "Alpha", artistsText = "Zulu"))
            Database.songTable.upsert(song("second").copy(title = "Zulu", artistsText = "Alpha"))
            Database.eventTable.insertIgnore(Event(songId = "first", timestamp = 10L, playTime = 100L))
            Database.eventTable.insertIgnore(Event(songId = "second", timestamp = 20L, playTime = 100L))
        }
        fun ids(by: HistorySortOrder, order: SortOrder): List<String> {
            context.preferences.edit().putString(Preference.HISTORY_SORT_BY.key, by.name)
                .putString(Preference.HISTORY_SORT_ORDER.key, order.name).commit()
            return callback.onGetChildren(mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
                AutoSessionConstants.ID_SONGS_HISTORY, 0, 200, null).get(15, TimeUnit.SECONDS).value.orEmpty()
                .mapNotNull { AutoMediaIdContract.parseSelection(it.mediaId)?.songId }
        }
        val first = listOf("first", "second")
        for ((by, ascending) in listOf(
            HistorySortOrder.OnDevice to first,
            HistorySortOrder.ALPHABETICAL to first,
            HistorySortOrder.ARTIST to first.reversed(),
        )) {
            assertEquals(ascending, ids(by, SortOrder.Ascending))
            assertEquals(ascending.reversed(), ids(by, SortOrder.Descending))
        }
    }

    @Test fun `offline Songs All exposes remote metadata and excludes an unavailable selection from playback`() {
        online = false
        MyDownloadHelper.downloads.value = mapOf("saved" to download("saved"))
        onDatabase {
            listOf("remote", "saved").forEach { Database.songTable.upsert(song(it).copy(totalPlayTimeMs = 100)) }
        }
        val rows = callback.onGetChildren(mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
            AutoSessionConstants.ID_SONGS_ALL, 0, 200, null).get(15, TimeUnit.SECONDS).value.orEmpty()
        val remote = rows.single { AutoMediaIdContract.parseSelection(it.mediaId)?.songId == "remote" }
        assertEquals(remote.mediaId, callback.onGetItem(mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
            remote.mediaId).get(15, TimeUnit.SECONDS).value?.mediaId)
        assertTrue(action(remote.mediaId).isEmpty())
        val playAll = rows.single { AutoMediaIdContract.parseScopedAction(it.mediaId)?.shuffle == false }
        assertEquals(listOf("saved"), action(playAll.mediaId))
    }

    @Test fun `Rewind actions reread generation toggles and All retains pinned rows`() {
        seed(Playlist(1, "rewind-monthly:202601"), "month")
        seed(Playlist(2, "rewind-yearly:2026"), "year")
        seed(Playlist(3, "rewind-alltime"), "all-time")
        seed(Playlist(4, "pinned:Mix"), "pinned")
        seed(Playlist(5, "Plain"), "plain")
        assertEquals(setOf("month", "year", "all-time"), action("PLAYLISTS_REWIND_ALL_PLAY_ALL").toSet())
        yearlyEnabled = false
        assertEquals(listOf("month"), action("PLAYLISTS_REWIND_ALL_PLAY_ALL"))
        monthlyEnabled = false
        assertTrue(action("PLAYLISTS_REWIND_ALL_SHUFFLE").isEmpty())
        yearlyEnabled = true
        assertEquals(listOf("year"), action("PLAYLISTS_REWIND_ALL_PLAY_ALL"))
        context.preferences.edit().putBoolean(showMonthlyPlaylistsKey, false).putBoolean(showPinnedPlaylistsKey, false).commit()
        assertEquals(listOf("pinned", "plain", "year"), action("PLAYLISTS_LOCAL_PLAY_ALL"))
        assertTrue(action("PLAYLISTS_PINNED_PLAY_ALL").isEmpty())
        assertTrue(action("PLAYLISTS_REWIND_ALL_PLAY_ALL").isEmpty())
    }

    @Test fun `captured All and On device song rows drop a removed file at playback`() = capturedRowsDropMissingFiles()

    @Test fun `mixed album and playlist details keep the exact selected track when a local file disappears`() =
        mixedDetailsKeepSelectedTrack()

    @Test fun `suggested playlist only plays captured tracks that still belong and are available`() = suggestionsRecheckMembership()

    @Test fun `On device browse counts and playback use one scoped device selection`() = deviceBrowseMatchesPlayback()

    @Test fun `offline All retains permitted playlist members while device browse and playback stay filtered`() =
        offlinePlaylistEligibility()

    @Test fun `disabled Rewind hides its library folders and aggregate queue without changing playlist choices`() {
        seed(Playlist(1, "rewind-monthly:202601"), "month")
        seed(Playlist(2, "rewind-yearly:2026"), "year")
        seed(Playlist(3, "Plain"), "plain")
        yearlyEnabled = false

        val rewindFolder = AutoSessionConstants.ID_PLAYLISTS_REWIND
        val rewindAll = AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL
        val playlistsRoot = PlayerServiceModern.PLAYLIST
        fun children(parent: String): List<String> = callback.onGetChildren(
            mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
            parent, 0, 200, null,
        ).get(15, TimeUnit.SECONDS).value.orEmpty().map { it.mediaId }

        assertTrue(rewindFolder in children(playlistsRoot))
        assertEquals(listOf("month"), action("PLAYLISTS_REWIND_ALL_PLAY_ALL"))
        rewindEnabled = false
        assertTrue(rewindFolder !in children(playlistsRoot))
        assertTrue(children(rewindFolder).isEmpty())
        assertTrue(children(rewindAll).isEmpty())
        assertTrue(action("PLAYLISTS_REWIND_ALL_PLAY_ALL").isEmpty())
        assertEquals(listOf("plain"), action("PLAYLISTS_LOCAL_PLAY_ALL"))

        rewindEnabled = true
        assertTrue(rewindFolder in children(playlistsRoot))
        assertEquals(listOf("month"), action("PLAYLISTS_REWIND_ALL_PLAY_ALL"))
    }

    @Test fun `podcast aggregate keeps the configured queue cap`() {
        val ids = (0 until 55).map { "episode-%02d".format(it) }
        seed(Playlist(1, "Podcast", "MPSPfirst"), *ids.toTypedArray())
        context.preferences.edit().putString(maxSongsInQueueAndroidAutoKey, "50").commit()
        assertEquals(ids.take(50), action("PLAYLISTS_YT_PODCASTS_PLAY_ALL"))
    }

    @Test fun `append skips tracks removed from a saved playlist after browsing`() = appendDropsRemovedTracks()

    internal fun action(id: String): List<String> = actionItems(id).map { it.mediaId }

    internal fun actionItems(id: String): List<MediaItem> = resolveAction(id).mediaItems

    internal fun resolveAction(id: String) = callback.onSetMediaItems(
        mockk<MediaSession>(), mockk<MediaSession.ControllerInfo>(),
        mutableListOf(MediaItem.Builder().setMediaId(id).build()), 0, 0L,
    ).get(15, TimeUnit.SECONDS)
}
