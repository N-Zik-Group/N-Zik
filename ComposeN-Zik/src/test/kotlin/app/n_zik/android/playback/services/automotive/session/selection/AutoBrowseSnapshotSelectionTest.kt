package app.n_zik.android.playback.services.automotive.session.selection

import java.util.concurrent.TimeUnit

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.data.ondevice.getProfileLocalSongs
import app.n_zik.android.data.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.data.settings.maxSongsInQueueAndroidAutoKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showFoldersOnDeviceKey
import app.n_zik.android.data.sync.isYouTubeSyncEnabled
import app.n_zik.android.feature.library.options.MaxSongs
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.browse.collections.DislikedExclusion
import app.n_zik.android.playback.services.automotive.browse.handlers.BrowseHandler
import app.n_zik.android.playback.services.automotive.selection.AutoSearchState
import app.n_zik.android.playback.services.automotive.selection.AutoSelectionStore
import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.automotive.session.selection.AutoBrowseSnapshotTestFixtures.clearDatabase
import app.n_zik.android.playback.services.automotive.session.selection.AutoBrowseSnapshotTestFixtures.mapped

/** Exercises emitted browse IDs through the public queue callback without a playback history. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class AutoBrowseSnapshotSelectionTest {
    private val downloads = mockk<MyDownloadHelper>(relaxed = true)
    internal lateinit var context: Context
        private set
    internal lateinit var callback: AutoSessionCallback
        private set
    internal lateinit var tree: AutoBrowseTree
        private set

    @Before
    fun setUp() {
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        val app = ApplicationProvider.getApplicationContext<TestApplication>()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns app
        Dependencies.init(application)
        context = app
        context.preferences.edit().remove(maxSongsInQueueAndroidAutoKey).commit()
        clearDatabase()
        AutoSearchState.clear()
        callback = AutoSessionCallback(context, Database, downloads)
        tree = AutoSessionCallback::class.java.getDeclaredField("autoBrowseTree").apply {
            isAccessible = true
        }.get(callback) as AutoBrowseTree
    }

    @After
    fun tearDown() {
        unmockkAll()
        context.preferences.edit().remove(maxSongsInQueueAndroidAutoKey).remove(excludeSongsWithDurationLimitKey).commit()
        tree.clearCache()
        clearDatabase()
    }

    internal fun select(id: String): MediaSession.MediaItemsWithStartPosition = callback.onSetMediaItems(
        mockk<MediaSession>(), mockk<MediaSession.ControllerInfo>(),
        mutableListOf(MediaItem.Builder().setMediaId(id).build()), 0, 1234L
    ).get(15, TimeUnit.SECONDS)

    @Test
    fun `legacy song actions reject invalid and unsupported origins before reads without a capture`() {
        mockkObject(DislikedExclusion)
        mockkStatic("app.n_zik.android.data.ondevice.DeviceLibraryKt")
        every { any<Context>().isDeviceLibraryEnabled(any()) } returns true
        val invalid = listOf("SONGS_ALL_ORIGIN_invalid", "SONGS_ALL_ORIGIN_YoutubeLibrary", "SONGS_DOWNLOADED_ORIGIN_All")
        for (parent in invalid + "SONGS_UNKNOWN") {
            for (action in listOf("${parent}_SHUFFLE", "${parent}_PLAY_ALL")) {
                val result = select(action)
                assertTrue(action, result.mediaItems.isEmpty())
                assertEquals(0, result.startIndex)
                assertEquals(action, 0L, result.startPositionMs)
            }
        }
        coVerify(exactly = 0) { DislikedExclusion.excludedSongIds(any(), any()) }
        coVerify(exactly = 0) { any<Context>().scanDeviceLibrary(any()) }
        verify(exactly = 0) {
            downloads.getDownloadManager(any())
            downloads.boundDownloadCache()
            downloads.downloads
        }
    }

    @Test
    fun `legacy actions keep displayed occurrences and never reload a fully filtered capture`() {
        val parent = AutoSessionConstants.ID_SONGS_ALL
        val ids = listOf("repeat", "blocked", "middle", "repeat")
        tree.selectionStore.capture(parent, mapped(parent, ids))
        mockkObject(DislikedExclusion)
        coEvery { DislikedExclusion.excludedSongIds(context, Database) } returnsMany
            listOf(setOf("blocked"), setOf("blocked"), ids.toSet())
        val playAll = select("${parent}_PLAY_ALL")
        val kept = listOf("repeat", "middle", "repeat")
        assertEquals(kept, playAll.mediaItems.map { it.mediaId })
        assertEquals(0, playAll.startIndex)
        assertEquals(0L, playAll.startPositionMs)
        assertEquals(kept.sorted(), select("${parent}_SHUFFLE").mediaItems.map { it.mediaId }.sorted())
        assertTrue(select("${parent}_PLAY_ALL").mediaItems.isEmpty())
        coVerify(exactly = 3) { DislikedExclusion.excludedSongIds(context, Database) }
    }

    @Test
    fun `empty category skips a second exclusion read while playable songs recheck changed exclusions`() {
        mockkObject(DislikedExclusion)
        mockkStatic("app.n_zik.android.data.ondevice.DeviceLibraryKt", "app.n_zik.android.data.ondevice.ProfileLocalSongsKt")
        every { any<Context>().isDeviceLibraryEnabled(any()) } returns true
        val tracks = listOf("local:1", "local:2").associate { Song(it, "Track", null, null, null) to "Music" }
        every { any<Context>().getProfileLocalSongs(any(), any(), any()) } returns flowOf(tracks)
        coEvery { DislikedExclusion.excludedSongIds(context, Database) } returnsMany
            listOf(setOf("local:1", "local:2"), emptySet(), setOf("local:1"))
        assertTrue(select(AutoSessionConstants.ID_SONGS_ONDEVICE_SHUFFLE).mediaItems.isEmpty())
        coVerify(exactly = 1) { DislikedExclusion.excludedSongIds(context, Database) }
        val playable = select("${AutoSessionConstants.ID_SONGS_ONDEVICE}_PLAY_ALL")
        assertEquals(listOf("local:2"), playable.mediaItems.map { it.mediaId })
        assertEquals(0L, playable.startPositionMs)
        coVerify(exactly = 3) { DislikedExclusion.excludedSongIds(context, Database) }
    }

    @Test
    fun `scoped folder taps and actions reject bad paths and disabled folders before eligibility reads`() {
        val root = AutoSessionConstants.ID_SONGS_DEVICE_FOLDERS
        val table = Database.songTable
        mockkObject(DislikedExclusion, table)
        mockkStatic("app.n_zik.android.data.ondevice.DeviceLibraryKt", "app.n_zik.android.data.ondevice.ProfileLocalSongsKt")
        every { any<Context>().isDeviceLibraryEnabled(any()) } returns true
        val shuffle = AutoSessionConstants.shuffleItem(context, AutoMediaIdContract.playlistShuffle("device-folder"))
        val valid = "$root/Music%2FLive"
        val retained = tree.selectionStore.capture(valid, listOf(shuffle) + mapped(valid, listOf("local:1")))
        val malformed = "$root/Music/Live"
        val invalid = tree.selectionStore.capture(malformed, listOf(shuffle) + mapped(malformed, listOf("local:1")))
        try {
            context.preferences.edit().putBoolean(showFoldersOnDeviceKey, true).commit()
            for (row in invalid) assertTrue(select(row.mediaId).mediaItems.isEmpty())
            tree.selectionStore.capture(root, mapped(root, listOf("local:1")))
            assertEquals(1, tree.selectionStore.itemsForParent(root)?.size)
            context.preferences.edit().putBoolean(showFoldersOnDeviceKey, false).commit()
            for (row in retained) assertTrue(select(row.mediaId).mediaItems.isEmpty())
            for (parent in listOf(root, valid, malformed)) {
                assertTrue(select("${parent}_PLAY_ALL").mediaItems.isEmpty())
                assertTrue(select("${parent}_SHUFFLE").mediaItems.isEmpty())
            }
            coVerify(exactly = 0) { DislikedExclusion.excludedSongIds(any(), any()) }
            verify(exactly = 0) { table.allOnDevice() }
            verify(exactly = 0) { any<Context>().getProfileLocalSongs(any(), any(), any()) }
            coVerify(exactly = 0) { any<Context>().scanDeviceLibrary(any()) }
            context.preferences.edit().putBoolean(showFoldersOnDeviceKey, true).commit()
            assertEquals(listOf("local:1"), select("${root}_PLAY_ALL").mediaItems.map { it.mediaId })
            val track = Song("local:1", "Track", null, null, null)
            every { any<Context>().getProfileLocalSongs(any(), any(), any()) } returns flowOf(mapOf(track to "Music/Live"))
            val restored = select(retained.last().mediaId)
            assertEquals(listOf(track.id), restored.mediaItems.map { it.mediaId })
            assertEquals(1234L, restored.startPositionMs)
        } finally {
            context.preferences.edit().remove(showFoldersOnDeviceKey).commit()
        }
    }

    @Test
    fun `captured browse contexts preserve the selected row and displayed order`() {
        listOf(
            AutoSessionConstants.ID_SEARCH_SONGS,
            AutoSessionConstants.ID_SEARCH_VIDEOS,
            "artist/UC-one/videos",
            AutoSessionConstants.ID_QUICK_PICKS,
            AutoSessionConstants.ID_SONGS_CACHED
        ).forEachIndexed { index, parent ->
            assertQueue(parent, listOf("last-$index", "selected-$index", "first-$index"))
        }
    }

    @Test
    fun `search hides disliked tracks before capture and restores them after exclusion is disabled`() {
        val parent = "${AutoSessionConstants.ID_SEARCH_SONGS}/query"
        val handler = mockk<BrowseHandler>(relaxUnitFun = true)
        every { handler.handles(parent) } returns true
        coEvery { handler.getChildren(parent, any(), Database, any(), null) } returns mapped(parent, listOf("keep", "blocked"))
        AutoBrowseTree::class.java.getDeclaredField("handlers").apply { isAccessible = true }.set(tree, listOf(handler))
        val key = excludeDislikedSongsKey
        val previous = context.preferences.getString(key, null)
        // Real Room write and suspend browse from a synchronous Robolectric test.
        try {
            runBlocking { withContext(NzikDispatchers.DATA) {
                Database.songTable.insertIgnore(Song.makePlaceholder("blocked").copy(likedAt = -1L))
            } }
            fun browse() = runBlocking { tree.getChildren(parent, -1, null) }.map {
                checkNotNull(tree.selectionStore.resolve(it.mediaId)).let { selection -> selection.items[selection.startIndex].mediaId }
            }
            context.preferences.edit().putString(key, "Enabled").commit()
            assertEquals(listOf("keep"), browse())
            context.preferences.edit().putString(key, "Disabled").commit()
            assertEquals(listOf("keep", "blocked"), browse())
        } finally { context.preferences.edit().putString(key, previous).commit() }
    }

    @Test
    fun `favorite local tap and getItem recheck current scan including origin and keep available queue positions`() {
        val parent = "${AutoSessionConstants.ID_SONGS_FAVORITES}_ORIGIN_All"
        val ids = listOf("local:3", "remote", "local:4")
        mockkStatic("app.n_zik.android.data.ondevice.DeviceLibraryKt")
        coEvery { context.scanDeviceLibrary(false) } returns DeviceLibrarySnapshot(songIds = setOf("local:4"))
        val shown = tree.selectionStore.capture(parent, mapped(parent, ids))
        assertTrue(select(shown.first().mediaId).mediaItems.isEmpty())
        val rejected = callback.onGetItem(mockk(), mockk(), shown.first().mediaId).get(15, TimeUnit.SECONDS)
        assertEquals(SessionError.ERROR_BAD_VALUE, rejected.resultCode)
        val allowed = select(shown.last().mediaId)
        assertEquals(listOf("remote", "local:4"), allowed.mediaItems.map { it.mediaId })
        assertEquals(1, allowed.startIndex)
    }

    @Test
    fun `remove dislike commands affect only published album and artist rows and cannot toggle them back`() {
        mockkStatic(::isYouTubeSyncEnabled)
        every { isYouTubeSyncEnabled() } returns true
        val session = mockk<MediaLibrarySession>(relaxed = true)
        val browser = mockk<MediaSession.ControllerInfo>(relaxed = true)
        val otherBrowser = mockk<MediaSession.ControllerInfo>()
        val command = AutoSessionConstants.CommandRemoveContainerDislike
        // Exercise real Room mutations with the synchronous public controller callbacks.
        runBlocking { withContext(NzikDispatchers.DATA) {
            Database.albumTable.upsert(Album(id = "album-one", title = "Album", dislikedAt = 123L))
            Database.artistTable.upsert(Artist(id = "artist-one", name = "Artist", dislikedAt = 123L))
        } }
        fun browse(parent: String) = callback.onGetChildren(session, browser, parent, 0, 200, null)
            .get(15, TimeUnit.SECONDS).value.orEmpty()
        fun remove(browser: MediaSession.ControllerInfo, item: MediaItem): Int {
            val args = Bundle().apply { putString(MediaConstants.EXTRA_KEY_MEDIA_ID, item.mediaId) }
            return callback.onCustomCommand(session, browser, command, args).get(15, TimeUnit.SECONDS).resultCode
        }
        for ((parent, id) in listOf(
            AutoSessionConstants.ID_ALBUMS_DISLIKED to "album/album-one",
            AutoSessionConstants.ID_ARTISTS_DISLIKED to "artist/artist-one",
        )) {
            val rows = browse(parent)
            val actualParent = if (rows.any { it.mediaId == id }) parent else rows.first {
                it.mediaId.startsWith("${parent}_ORIGIN_") && it.mediaId.endsWith("_All")
            }.mediaId
            val target = browse(actualParent).single { it.mediaId == id }
            assertTrue(command.customAction in target.mediaMetadata.supportedCommands)
            assertEquals(SessionError.ERROR_BAD_VALUE, remove(otherBrowser, target))
            assertEquals(SessionResult.RESULT_SUCCESS, remove(browser, target))
            assertEquals(SessionError.ERROR_BAD_VALUE, remove(browser, target))
            assertTrue(browse(actualParent).none { it.mediaId == id })
        }
    }

    @Test
    fun `opening another artist or album does not replace the queue behind an earlier selection`() {
        listOf("artist/A/videos" to "artist/B/videos", "album/A" to "album/B").forEach { (a, b) ->
            val shownA = tree.selectionStore.capture(a, mapped(a, listOf("a-first", "a-selected")))
            tree.selectionStore.capture(b, mapped(b, listOf("b-first", "b-selected")))
            val result = select(shownA[1].mediaId)
            assertEquals(listOf("a-first", "a-selected"), result.mediaItems.map { it.mediaId })
            assertEquals(1, result.startIndex)
        }
    }

    @Test
    fun `browse tree captures the complete ordered list before page slicing`() {
        val parent = AutoSessionConstants.ID_SEARCH_VIDEOS
        val ids = (0 until 205).map { "video-$it" }
        val handler = mockk<BrowseHandler>(relaxUnitFun = true)
        every { handler.handles(parent) } returns true
        coEvery { handler.getChildren(parent, context, Database, any(), null) } returns mapped(parent, ids)
        AutoBrowseTree::class.java.getDeclaredField("handlers").apply {
            isAccessible = true
        }.set(tree, listOf(handler))
        // The browse API is suspend while JUnit test methods are synchronous.
        val secondPage = runBlocking { tree.getChildren(parent, 1, null) }
        val selected = secondPage.first { it.mediaMetadata.isPlayable == true }
        val result = select(selected.mediaId)
        assertEquals(ids, result.mediaItems.map { it.mediaId })
        assertEquals(200, result.startIndex)
    }

    @Test
    fun `queue cap retains selected item beyond the first page and keeps its neighbors ordered`() {
        context.preferences.edit().putString(maxSongsInQueueAndroidAutoKey, MaxSongs.`50`.name).commit()
        val parent = AutoSessionConstants.ID_SEARCH_SONGS
        val ids = (0 until 260).map { "song-$it" }
        val shown = tree.selectionStore.capture(parent, mapped(parent, ids))
        val result = select(shown[240].mediaId)
        assertEquals(50, result.mediaItems.size)
        assertTrue(result.startIndex in result.mediaItems.indices)
        assertEquals("song-240", result.mediaItems[result.startIndex].mediaId)
        val queueStart = ids.indexOf(result.mediaItems.first().mediaId)
        assertEquals(ids.subList(queueStart, queueStart + 50), result.mediaItems.map { it.mediaId })
    }

    @Test
    fun `expired selection does not queue the opaque token as a song`() {
        val shown = tree.selectionStore.capture("album/A", mapped("album/A", listOf("one", "two")))
        tree.selectionStore.clear()
        val result = select(shown[1].mediaId)
        assertTrue(result.mediaItems.isEmpty())
    }

    @Test
    fun `snapshot replacement keeps old rows valid and preserves playback metadata and uri`() {
        val store = AutoSelectionStore(profile = { "one" })
        val original = mapped("album/A", listOf("one", "two"))
        val first = store.capture("album/A", original)
        val second = store.capture("album/A", mapped("album/A", listOf("replacement")))
        assertNotEquals(first.first().mediaId, second.first().mediaId)
        val resolved = requireNotNull(store.resolve(first[1].mediaId))
        assertEquals(listOf("one", "two"), resolved.items.map { it.mediaId })
        assertEquals(1, resolved.startIndex)
        assertEquals(original[1].mediaMetadata, resolved.items[1].mediaMetadata)
        assertEquals(original[1].localConfiguration?.uri, resolved.items[1].localConfiguration?.uri)
        assertEquals(listOf("replacement"), store.itemsForParent("album/A")?.map { it.mediaId })
    }

    @Test
    fun `profile switch hides previous tokens and parent snapshot`() {
        var profile = "first"
        val store = AutoSelectionStore(profile = { profile })
        val shown = store.capture("album/A", mapped("album/A", listOf("private")))
        profile = "second"
        assertNull(store.resolve(shown.single().mediaId))
        assertNull(store.itemsForParent("album/A"))
        store.capture("album/A", mapped("album/A", listOf("other")))
        assertEquals(listOf("other"), store.itemsForParent("album/A")?.map { it.mediaId })
    }

    @Test
    fun `bounded snapshots evict oldest tokens and reject unknown song suffix`() {
        val store = AutoSelectionStore(profile = { "one" }, maxEntries = 2)
        val oldest = store.capture("album/A", mapped("album/A", listOf("one"))).single()
        val retained = store.capture("album/B", mapped("album/B", listOf("two"))).single()
        store.capture("album/C", mapped("album/C", listOf("three")))
        assertNull(store.resolve(oldest.mediaId))
        assertNull(store.itemsForParent("album/A"))
        assertNotNull(store.resolve(retained.mediaId))
        assertNull(store.resolve(retained.mediaId.substringBeforeLast('/') + "/missing"))
        assertNull(store.resolve("AA_SELECT/missing/two"))
    }

    @Test
    fun `snapshot binds playlist actions and leaves navigation outside the queue`() {
        val store = AutoSelectionStore(profile = { "one" })
        val navigation = MediaItem.Builder().setMediaId("album/A").setMediaMetadata(
            MediaMetadata.Builder().setIsBrowsable(true).setIsPlayable(false).build()
        ).build()
        val action = AutoSessionConstants.shuffleItem(context, AutoMediaIdContract.playlistShuffle("42"))
        val song = mapped("playlist/42", listOf("one")).single()
        val shown = store.capture("playlist/42", listOf(action, navigation, song))
        assertTrue(shown[0].mediaId.startsWith("AA_ACTION/"))
        assertEquals(listOf("one"), requireNotNull(store.resolveAction(shown[0].mediaId)).items.map { it.mediaId })
        assertEquals(navigation.mediaId, shown[1].mediaId)
        assertEquals(listOf("one"), requireNotNull(store.resolve(shown[2].mediaId)).items.map { it.mediaId })
    }

    @Test
    fun `new search preserves earlier displayed album selections`() {
        val shown = tree.selectionStore.capture("album/A", mapped("album/A", listOf("first", "selected")))
        callback.onSearch(mockk<MediaLibrarySession>(relaxed = true), mockk<MediaSession.ControllerInfo>(), "new query", null)
            .get(15, TimeUnit.SECONDS)
        val result = select(shown[1].mediaId)
        assertEquals(listOf("first", "selected"), result.mediaItems.map { it.mediaId })
        assertEquals(1, result.startIndex)
    }

    @Test
    fun `non Auto connection preserves displayed scoped rows and playback actions`() {
        val parent = "playlist/42"
        val ids = listOf("displayed-first", "repeated", "displayed-middle", "repeated")
        val handler = mockk<BrowseHandler>(relaxUnitFun = true)
        every { handler.handles(parent) } returns true
        coEvery { handler.getChildren(parent, context, Database, any(), null) } returns
            listOf(AutoSessionConstants.shuffleItem(context, AutoMediaIdContract.playlistShuffle("42"))) + mapped(parent, ids)
        AutoBrowseTree::class.java.getDeclaredField("handlers").apply {
            isAccessible = true
        }.set(tree, listOf(handler))
        // Seed persisted membership for the playback callback's click-time check.
        val displayed = runBlocking {
            withContext(NzikDispatchers.DATA) {
                Database.playlistTable.insertIgnore(Playlist(id = 42, name = "Captured playlist"))
                ids.distinct().forEachIndexed { index, id ->
                    Database.songTable.upsert(Song.makePlaceholder(id))
                    Database.songPlaylistMapTable.mapAtPosition(id, 42, index)
                }
            }
            tree.getChildren(parent, -1, null)
        }
        val rows = displayed.filter { it.mediaMetadata.isPlayable == true && !AutoMediaIdContract.isQueueAction(it.mediaId) }
        val playAll = displayed.first { AutoMediaIdContract.isQueueAction(it.mediaId) && !AutoMediaIdContract.isShuffle(it.mediaId) }
        val shuffle = displayed.first { AutoMediaIdContract.isShuffle(it.mediaId) }
        val session = mockk<MediaLibrarySession>()
        val controller = mockk<MediaSession.ControllerInfo>()
        every { session.isAutoCompanionController(controller) } returns false

        assertTrue(callback.onConnectAsync(session, controller).get().isAccepted)

        listOf(2, 3).forEach { index ->
            val result = select(rows[index].mediaId)
            assertEquals(ids, result.mediaItems.map { it.mediaId })
            assertEquals(index, result.startIndex)
            assertEquals(ids[index], result.mediaItems[result.startIndex].mediaId)
        }
        val completeQueue = select(playAll.mediaId)
        assertEquals(ids, completeQueue.mediaItems.map { it.mediaId })
        assertEquals(0, completeQueue.startIndex)
        val shuffled = select(shuffle.mediaId).mediaItems.map { it.mediaId }
        assertEquals(ids.groupingBy { it }.eachCount(), shuffled.groupingBy { it }.eachCount())
    }

    @Test
    fun `multiitem request starts at the requested later scoped row`() {
        val first = tree.selectionStore.capture("album/A", mapped("album/A", listOf("wrong-first", "wrong-second")))
        val later = tree.selectionStore.capture("album/B", mapped("album/B", listOf("before", "requested", "after")))
        val result = callback.onSetMediaItems(
            mockk<MediaSession>(), mockk<MediaSession.ControllerInfo>(), mutableListOf(first[0], later[1]), 1, 4321L
        ).get(15, TimeUnit.SECONDS)
        assertEquals(listOf("before", "requested", "after"), result.mediaItems.map { it.mediaId })
        assertEquals(1, result.startIndex)
        assertEquals(4321L, result.startPositionMs)
    }

    @Test
    fun `emitted playlist actions keep the full capture after same parent refresh`() = refreshKeepsCapture()

    @Test
    fun `captured song category actions reapply exclusions changed after browse`() = currentCategoryExclusions()

    @Test
    fun `detail shuffles apply current exclusions while direct taps and play all keep displayed rows`() =
        detailShuffleExclusions()

    @Test
    fun `on device playback respects duration dislikes and current device membership`() = currentDeviceMembership()

    @Test
    fun `append reapplies captured category exclusions and preserves negative policies and occurrences`() =
        appendReappliesExclusions()

    @Test
    fun `scoped song search excludes disliked songs artists and albums without moving selected song`() {
        val ids = listOf("allowed-before", "disliked-song", "disliked-artist", "disliked-album", "selected", "allowed-after")
        // Synchronous JUnit fixture setup must dispatch Room writes off its main thread.
        runBlocking { withContext(NzikDispatchers.DATA) {
            ids.forEach { id -> Database.songTable.upsert(Song.makePlaceholder(id).copy(likedAt = if (id == "disliked-song") -1L else null)) }
            Database.artistTable.insertIgnore(Artist(id = "excluded-artist", dislikedAt = 123L))
            Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "disliked-artist", artistId = "excluded-artist"))
            Database.albumTable.insertIgnore(Album(id = "excluded-album", dislikedAt = 123L))
            Database.songAlbumMapTable.map("disliked-album", "excluded-album", 0)
        } }
        val parent = "${AutoSessionConstants.ID_SEARCH_SONGS}/query"
        val shown = tree.selectionStore.capture(parent, mapped(AutoSessionConstants.ID_SEARCH_SONGS, ids))
        val result = select(shown[4].mediaId)
        assertEquals(listOf("allowed-before", "selected", "allowed-after"), result.mediaItems.map { it.mediaId })
        assertEquals(1, result.startIndex)
        assertEquals("selected", result.mediaItems[result.startIndex].mediaId)
    }
    @Test
    fun `same song in two successive search result lists keeps each displayed queue`() {
        val parent = AutoSessionConstants.ID_SEARCH_SONGS
        val firstIds = listOf("first-only", "shared-song", "first-tail")
        val secondIds = listOf("shared-song", "second-only")
        val handler = mockk<BrowseHandler>(relaxUnitFun = true)
        every { handler.handles(parent) } returns true
        coEvery { handler.getChildren(parent, context, Database, any(), null) } returnsMany listOf(
            mapped(parent, firstIds), mapped(parent, secondIds)
        )
        AutoBrowseTree::class.java.getDeclaredField("handlers").apply {
            isAccessible = true
        }.set(tree, listOf(handler))
        // The browse API is suspend while JUnit test methods are synchronous.
        val (first, second) = runBlocking {
            tree.getChildren(parent, -1, null) to tree.getChildren(parent, -1, null)
        }
        assertNotEquals(first[1].mediaId, second[0].mediaId)
        val earlierSelection = select(first[1].mediaId)
        val laterSelection = select(second[0].mediaId)
        assertEquals(firstIds, earlierSelection.mediaItems.map { it.mediaId })
        assertEquals(1, earlierSelection.startIndex)
        assertEquals(secondIds, laterSelection.mediaItems.map { it.mediaId })
        assertEquals(0, laterSelection.startIndex)
    }

    @Test
    fun `get item resolves snapshot metadata without persisted song and rejects expired token`() {
        val original = mapped(AutoSessionConstants.ID_SEARCH_VIDEOS, listOf("not-in-db")).single()
        val shown = tree.selectionStore.capture(AutoSessionConstants.ID_SEARCH_VIDEOS, listOf(original)).single()
        val session = mockk<MediaLibrarySession>()
        val controller = mockk<MediaSession.ControllerInfo>()
        val result = callback.onGetItem(session, controller, shown.mediaId).get(15, TimeUnit.SECONDS)
        assertEquals(0, result.resultCode)
        assertEquals(shown.mediaId, result.value?.mediaId)
        assertEquals(original.mediaMetadata, result.value?.mediaMetadata)
        assertEquals(original.localConfiguration?.uri, result.value?.localConfiguration?.uri)
        tree.selectionStore.clear()
        val expired = callback.onGetItem(session, controller, shown.mediaId).get(15, TimeUnit.SECONDS)
        assertTrue(expired.resultCode != 0)
        assertNull(expired.value)
    }

    @Test
    fun `add media items resolves selected snapshot row and drops expired rows`() {
        val originals = mapped("artist/A/videos", listOf("not-first", "selected-video"))
        val shown = tree.selectionStore.capture("artist/A/videos", originals)
        val session = mockk<MediaSession>()
        val controller = mockk<MediaSession.ControllerInfo>()
        val result = callback.onAddMediaItems(session, controller, mutableListOf(shown[1])).get(15, TimeUnit.SECONDS)
        assertEquals(listOf("selected-video"), result.map { it.mediaId })
        assertEquals(originals[1].mediaMetadata, result.single().mediaMetadata)
        assertEquals(originals[1].localConfiguration?.uri, result.single().localConfiguration?.uri)
        tree.selectionStore.clear()
        val expired = callback.onAddMediaItems(session, controller, mutableListOf(shown[1])).get(15, TimeUnit.SECONDS)
        assertTrue(expired.isEmpty())
    }
}
