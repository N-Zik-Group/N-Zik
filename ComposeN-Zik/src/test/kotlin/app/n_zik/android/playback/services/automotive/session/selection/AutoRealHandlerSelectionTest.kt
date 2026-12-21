package app.n_zik.android.playback.services.automotive.session.selection

import java.nio.file.Files
import java.util.concurrent.TimeUnit
import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.database.MatrixCursor
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.feature.settings.dialog.home.buildSectionDefs
import app.n_zik.android.feature.settings.components.accounts.isYouTubeLoggedIn
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.data.database.mappings.trackBrowseIdOriginKey
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.models.Format
import app.n_zik.android.models.QueuedMediaItem
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.browse.handlers.AlbumDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.ArtistDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.BrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.PlaylistDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.QuickPicksBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.SongsBrowseHandler
import app.n_zik.android.playback.services.automotive.models.selection.AutoSearchState
import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.recommendations.QuickPicksRepository
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.maxSongsInQueueAndroidAutoKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.persistentQueueKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.catalogue.AlbumPage
import app.n_zik.innertube.requests.artist.ArtistPage
import app.n_zik.innertube.requests.artist.ArtistSection
import app.n_zik.innertube.requests.discovery.relatedPage

/** Runs real browse mapping and eligibility through tree capture and the public playback callback. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class AutoRealHandlerSelectionTest {
    private lateinit var context: Context
    private lateinit var callback: AutoSessionCallback
    private lateinit var tree: AutoBrowseTree

    @Before
    fun setUp() {
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        val app = ApplicationProvider.getApplicationContext<TestApplication>()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns app
        Dependencies.init(application)
        context = app
        context.preferences.edit().clear().commit()
        clearDatabase()
        callback = AutoSessionCallback(context, Database, mockk<MyDownloadHelper>(relaxed = true))
        tree = AutoSessionCallback::class.java.getDeclaredField("autoBrowseTree").apply {
            isAccessible = true
        }.get(callback) as AutoBrowseTree
    }

    @After
    fun tearDown() {
        unmockkAll()
        QuickPicksRepository.clearSnapshotForTests()
        tree.clearCache()
        context.preferences.edit().clear().commit()
        clearDatabase()
    }

    private fun clearDatabase() {
        // Synchronous JUnit lifecycle must dispatch Room work away from its main thread.
        runBlocking { withContext(NzikDispatchers.DATA) { DatabaseInitializer.Instance.clearAllTables() } }
    }

    private fun browse(handler: BrowseHandler, parent: String, binder: PlayerServiceModern.Binder? = null): List<MediaItem> {
        AutoBrowseTree::class.java.getDeclaredField("handlers").apply { isAccessible = true }.set(tree, listOf(handler))
        // Synchronous JUnit methods bridge the suspend browse API and Room work here.
        return runBlocking { withContext(NzikDispatchers.DATA) { tree.getChildren(parent, -1, binder) } }
    }

    private fun assertSelection(rows: List<MediaItem>, expected: List<String>, index: Int = 1) {
        val songs = rows.filter { AutoMediaIdContract.isScopedSelection(it.mediaId) }
        assertEquals(expected, songs.map {
            requireNotNull(tree.selectionStore.resolve(it.mediaId)).let { selection -> selection.items[selection.startIndex].mediaId }
        })
        val result = callback.onSetMediaItems(
            mockk<MediaSession>(), mockk<MediaSession.ControllerInfo>(), mutableListOf(songs[index]), 0, 789L
        ).get(15, TimeUnit.SECONDS)
        assertEquals(expected, result.mediaItems.map { it.mediaId })
        assertEquals(index, result.startIndex)
        assertEquals(expected[index], result.mediaItems[result.startIndex].mediaId)
    }

    @Test
    fun `remote album excludes manually moved and locally marked tracks from browsing and clean selections`() {
        val album = Album("source-album")
        val parent = "album/${album.id}"
        val ids = listOf("clean-a", "marked", "moved", "clean-b", "source-explicit")
        val source = Innertube.Info("Source", NavigationEndpoint.Endpoint.Browse(browseId = album.id))
        val tracks = ids.map { id ->
            Innertube.SongItem(
                info = Innertube.Info(id, NavigationEndpoint.Endpoint.Watch(videoId = id)), authors = emptyList(),
                album = source, durationText = null, thumbnail = null, explicit = id == "source-explicit",
            )
        }
        val page = AlbumPage(Innertube.AlbumItem(source, emptyList(), null, thumbnail = null),
            tracks, emptyList(), null, null, songsComplete = true)
        mockkObject(YtMusic)
        coEvery { YtMusic.getAlbum(album.id, true, null, any()) } returns Result.success(page)
        val replacement = Album("modified:other-edition")
        context.preferences.edit().putString(trackBrowseIdOriginKey("moved", replacement.id), album.id).commit()
        // The synchronous JUnit entry uses the real Room store off the main thread.
        runBlocking { withContext(NzikDispatchers.DATA) {
            Database.mapIgnore(replacement, Song.makePlaceholder("moved"), 0)
        } }
        val rows = browse(AlbumDetailHandler(), parent).filter { AutoMediaIdContract.isScopedSelection(it.mediaId) }
        assertEquals(listOf("clean-a", "marked", "clean-b", "source-explicit"), rows.map { it.localConfiguration?.customCacheKey })
        // The edit lands after Auto captured the original titles.
        runBlocking { Database.awaitWriteBatch {
            songTable.updateTitle("marked", "modified:e:Marked on phone")
            songTable.updateTitle("source-explicit", "modified:Clean local title")
        } }
        context.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
        fun select(row: MediaItem) = callback.onSetMediaItems(
            mockk<MediaSession>(), mockk<MediaSession.ControllerInfo>(), mutableListOf(row), 0, 789L,
        ).get(15, TimeUnit.SECONDS)
        assertTrue(select(rows[1]).mediaItems.isEmpty())
        assertTrue(select(rows[3]).mediaItems.isEmpty())
        val clean = select(rows[2])
        assertEquals(listOf("clean-a", "clean-b"), clean.mediaItems.map { it.mediaId })
        assertEquals(1, clean.startIndex)
        assertEquals(789L, clean.startPositionMs)
        val fresh = browse(AlbumDetailHandler(), parent)
        assertSelection(fresh, listOf("clean-a", "clean-b"))
        // Drain the handler's write before the fixture clears its database.
        runBlocking { Database.awaitWriteBatch { } }
    }

    @Test
    fun `resumption keeps selected duplicate and offset after stored explicit edits`() {
        context.preferences.edit().putBoolean(parentalControlEnabledKey, true)
            .putBoolean(persistentQueueKey, true).commit()
        val clean = Song.makePlaceholder("clean").copy(title = "Clean")
        val marked = Song.makePlaceholder("marked").copy(title = "Saved as clean")
        val saved = listOf(clean, marked, clean).map { it.asMediaItem }
        // Synchronous JUnit uses Room off the main thread for the queue and current identity.
        runBlocking { withContext(NzikDispatchers.DATA) {
            Database.songTable.upsert(marked.copy(title = "modified:e:Marked later"))
        } }
        fun resume(index: Int): MediaSession.MediaItemsWithStartPosition {
            Database.saveQueueSnapshot {
                saved.mapIndexed { position, item ->
                    QueuedMediaItem(mediaItem = item, position = 1357L.takeIf { position == index })
                }
            }
            return callback.onPlaybackResumption(mockk<MediaSession>(), mockk(), false).get(15, TimeUnit.SECONDS)
        }
        val resumed = resume(2)
        assertEquals(listOf("clean", "clean"), resumed.mediaItems.map { it.mediaId })
        assertEquals(1, resumed.startIndex)
        assertEquals(1357L, resumed.startPositionMs)
        assertTrue(resume(1).mediaItems.isEmpty())
    }

    @Test
    fun `the Android Auto resume limit keeps the selected song and its position`() {
        context.preferences.edit().putBoolean(persistentQueueKey, true)
            .putString(maxSongsInQueueAndroidAutoKey, "50").commit()
        val saved = (0 until 60).map { Song.makePlaceholder("track-$it").asMediaItem }
        Database.saveQueueSnapshot {
            saved.mapIndexed { position, item ->
                QueuedMediaItem(mediaItem = item, position = 1357L.takeIf { position == 57 })
            }
        }
        val session = mockk<MediaSession>()
        val controller = mockk<MediaSession.ControllerInfo>()
        every { session.isAutoCompanionController(controller) } returns true
        val car = callback.onPlaybackResumption(session, controller, false).get(15, TimeUnit.SECONDS)
        assertEquals(saved.drop(10).map(MediaItem::mediaId), car.mediaItems.map(MediaItem::mediaId))
        assertEquals(47, car.startIndex)
        assertEquals(1357L, car.startPositionMs)

        every { session.isAutoCompanionController(controller) } returns false
        val phone = callback.onPlaybackResumption(session, controller, false).get(15, TimeUnit.SECONDS)
        assertEquals(60, phone.mediaItems.size)
        assertEquals(57, phone.startIndex)
    }

    @Test
    fun `resumption rejects a missing local file and preserves the selected duplicate and offset`() {
        context.preferences.edit().putBoolean(persistentQueueKey, true).commit()
        val mediaResolver = mockk<ContentResolver>(relaxed = true)
        every {
            mediaResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, any(), any(), any(), null)
        } answers {
            MatrixCursor(arrayOf(MediaStore.Audio.Media._ID)).apply { addRow(arrayOf(102L)) }
        }
        val localContext = object : ContextWrapper(context) {
            override fun getContentResolver(): ContentResolver = mediaResolver
        }
        val localCallback = AutoSessionCallback(localContext, Database, mockk<MyDownloadHelper>(relaxed = true))
        try {
            val saved = listOf("local:102", "local:101", "local:102").map { Song.makePlaceholder(it).asMediaItem }
            fun resume(index: Int): MediaSession.MediaItemsWithStartPosition {
                Database.saveQueueSnapshot {
                    saved.mapIndexed { position, item ->
                        QueuedMediaItem(mediaItem = item, position = 1357L.takeIf { position == index })
                    }
                }
                return localCallback.onPlaybackResumption(mockk<MediaSession>(), mockk(), false).get(15, TimeUnit.SECONDS)
            }

            val resumed = resume(2)
            assertEquals(listOf("local:102", "local:102"), resumed.mediaItems.map { it.mediaId })
            assertEquals(1, resumed.startIndex)
            assertEquals(1357L, resumed.startPositionMs)
            assertTrue(resume(1).mediaItems.isEmpty())
        } finally {
            localCallback.release()
        }
    }

    private fun video(id: String) = Innertube.VideoItem(
        info = Innertube.Info(name = "Video $id", endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)),
        authors = emptyList(), viewsText = null, durationText = "3:00", thumbnail = null
    )

    @Test
    fun `empty history quick picks load default seed and selected related song plays its displayed queue`() {
        QuickPicksRepository.clearSnapshotForTests()
        context.preferences.edit().apply {
            buildSectionDefs().values.forEach { putBoolean(it.preferenceKey, it.id == "tips") }
        }.commit()
        mockkStatic("app.n_zik.android.feature.settings.components.accounts.AccountsSettingsKt")
        every { isYouTubeLoggedIn() } returns false
        mockkStatic("app.n_zik.innertube.requests.discovery.RelatedPageKt")
        val ids = listOf("related-c", "related-a", "related-b")
        val related = Innertube.RelatedPage(songs = ids.map { id ->
            Innertube.SongItem(
                info = Innertube.Info(name = id, endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)),
                authors = emptyList(), album = null, durationText = null, thumbnail = null
            )
        })
        // Nullable Result suspend mocking needs the same extra Result layer as QuickPicksBrowseHandlerTest.
        @Suppress("UNCHECKED_CAST")
        val response = Result.success(Result.success(related)) as Result<Innertube.RelatedPage?>?
        coEvery { Innertube.relatedPage(any(), any()) } returns response
        val rows = browse(QuickPicksBrowseHandler(), AutoSessionConstants.ID_QUICK_PICKS)
        val displayed = rows.filter { AutoMediaIdContract.isScopedSelection(it.mediaId) }.map {
            requireNotNull(tree.selectionStore.resolve(it.mediaId)).let { selection -> selection.items[selection.startIndex].mediaId }
        }
        assertEquals(ids.toSet(), displayed.toSet())
        assertEquals(QuickPicksRepository.currentSongs(true).map(Song::id), displayed)
        assertEquals(3, displayed.size)
        coVerify(exactly = 1) { Innertube.relatedPage(videoId = "4NRXx6U8ABQ", setLogin = false) }
        assertSelection(rows, displayed)
    }

    @Test
    fun `artist Videos section maps videos without borrowing songs from previous search`() {
        mockkObject(YtMusic)
        AutoSearchState.searchedSongs = listOf(Song.makePlaceholder("previous-search-song"))
        AutoSearchState.searchedVideos = listOf(video("previous-search-video"))
        val ids = listOf("video-c", "video-a", "video-b")
        val page = ArtistPage(
            artist = mockk(relaxed = true), sections = listOf(ArtistSection("Videos", ids.map(::video), null)),
            description = null, subscribers = null, listeners = null, shuffleEndpoint = null, radioEndpoint = null
        )
        coEvery { YtMusic.getArtistPage("UC_artist", any()) } returns Result.success(page)
        val rows = browse(ArtistDetailHandler(), "artist/UC_artist/Videos")
        assertSelection(rows, ids)
        coVerify(exactly = 1) { YtMusic.getArtistPage("UC_artist", any()) }
    }

    @Test
    fun `album parental control hides explicit tracks and rejects stale selections without changing the clean track identity`() {
        val albumId = "LOCAL_ALBUM_parental"
        val parent = "album/$albumId"
        val songs = listOf(
            Song.makePlaceholder("explicit").copy(title = "modified:e:Explicit"),
            Song.makePlaceholder("clean-a").copy(title = "Clean A"),
            Song.makePlaceholder("clean-b").copy(title = "Clean B"),
        )
        // Synchronous JUnit setup must dispatch Room writes off its main thread.
        runBlocking { withContext(NzikDispatchers.DATA) {
            Database.albumTable.insertIgnore(Album(id = albumId))
            songs.forEachIndexed { index, song ->
                Database.songTable.upsert(song)
                Database.songAlbumMapTable.map(song.id, albumId, index)
            }
        } }

        val stale = browse(AlbumDetailHandler(), parent).filter { AutoMediaIdContract.isScopedSelection(it.mediaId) }
        assertEquals(listOf(1, 2, 3), stale.map { it.mediaMetadata.trackNumber })
        context.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()

        val session = mockk<MediaSession>()
        val controller = mockk<MediaSession.ControllerInfo>()
        val getExplicit = callback.onGetItem(mockk<MediaLibrarySession>(), controller, stale[0].mediaId)
            .get(15, TimeUnit.SECONDS)
        assertEquals(null, getExplicit.value)
        val rejected = callback.onSetMediaItems(session, controller, mutableListOf(stale[0]), 0, 789L)
            .get(15, TimeUnit.SECONDS)
        assertTrue(rejected.mediaItems.isEmpty())
        val clean = callback.onSetMediaItems(session, controller, mutableListOf(stale[2]), 0, 789L)
            .get(15, TimeUnit.SECONDS)
        assertEquals(listOf("clean-a", "clean-b"), clean.mediaItems.map { it.mediaId })
        assertEquals(1, clean.startIndex)
        assertEquals(789L, clean.startPositionMs)

        val legacy = callback.onSetMediaItems(
            session, controller,
            mutableListOf(
                MediaItem.Builder().setMediaId("$parent/clean-a").build(),
                MediaItem.Builder().setMediaId("$parent/explicit").build(),
            ),
            1, 789L,
        ).get(15, TimeUnit.SECONDS)
        assertTrue(legacy.mediaItems.isEmpty())

        val fresh = browse(AlbumDetailHandler(), parent)
        assertEquals(listOf(2, 3), fresh.filter { AutoMediaIdContract.isScopedSelection(it.mediaId) }
            .map { it.mediaMetadata.trackNumber })
        assertSelection(fresh, listOf("clean-a", "clean-b"))
    }

    @Test
    fun `artist song section hides provider explicit tracks and plays the visible order`() {
        mockkObject(YtMusic)
        AutoSearchState.searchedSongs = emptyList()
        context.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
        val items = listOf("clean-a", "explicit", "clean-b").map { id ->
            Innertube.SongItem(
                info = Innertube.Info(name = id, endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)),
                authors = emptyList(), album = null, durationText = null, thumbnail = null,
                explicit = id == "explicit",
            )
        }
        val page = ArtistPage(
            artist = mockk(relaxed = true), sections = listOf(ArtistSection("Songs", items, null)),
            description = null, subscribers = null, listeners = null, shuffleEndpoint = null, radioEndpoint = null
        )
        coEvery { YtMusic.getArtistPage("UC_artist", any()) } returns Result.success(page)

        val rows = browse(ArtistDetailHandler(), "artist/UC_artist/Songs")

        assertEquals(listOf("clean-a", "clean-b"), AutoSearchState.searchedSongs.map { it.id })
        assertSelection(rows, listOf("clean-a", "clean-b"))
    }

    @Test
    fun `legacy lucky shuffle filters both the Quick Picks cache and the local fallback`() {
        mockkObject(QuickPicksRepository)
        val explicit = Song.makePlaceholder("explicit-pick").copy(title = "e:Explicit")
        val clean = Song.makePlaceholder("clean-pick").copy(title = "Clean")
        val unresolved = Song.makePlaceholder("spotify:track:unmatched").copy(totalPlayTimeMs = 1L)
        val trending = MutableStateFlow(listOf(explicit, unresolved, clean))
        every { QuickPicksRepository.currentSongs(any()) } answers { trending.value }
        context.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
        // Synchronous JUnit setup must dispatch Room writes off its main thread.
        runBlocking { withContext(NzikDispatchers.DATA) {
            Database.songTable.upsert(unresolved)
            Database.songTable.upsert(Song.makePlaceholder("explicit-library").copy(title = "e:Explicit", totalPlayTimeMs = 1000L))
            Database.songTable.upsert(Song.makePlaceholder("clean-library").copy(title = "Clean", totalPlayTimeMs = 1000L))
        } }
        fun luckyQueue(): List<String> = callback.onSetMediaItems(
            mockk<MediaSession>(), mockk<MediaSession.ControllerInfo>(),
            mutableListOf(MediaItem.Builder().setMediaId(AutoSessionConstants.ID_LUCKY_SHUFFLE).build()), 0, 0L,
        ).get(15, TimeUnit.SECONDS).mediaItems.map { it.mediaId }

        assertEquals(listOf("clean-pick"), luckyQueue())
        trending.value = listOf(explicit, unresolved)
        assertEquals(listOf("clean-library"), luckyQueue())
    }

    // The test waits synchronously for the browse tree and its captured playback queue.
    @UnstableApi
    @Test
    fun `cached never played songs retain physical membership and title order across car browse paths`() = runBlocking<Unit> {
        context.preferences.edit()
            .putString(Preference.HOME_SONGS_OFFLINE_SORT_BY.key, SongSortBy.Title.name)
            .putString(Preference.HOME_SONGS_OFFLINE_SORT_ORDER.key, SortOrder.Descending.name)
            .remove(maxSongsInQueueAndroidAutoKey).commit()
        val songs = listOf(
            Song.makePlaceholder("cache-a").copy(title = "Alpha"),
            Song.makePlaceholder("cache-z").copy(title = "Zulu"),
            Song.makePlaceholder("cache-m").copy(title = "Middle"),
            Song.makePlaceholder("not-cached").copy(title = "No cache"),
            Song.makePlaceholder("no-length").copy(title = "No length"),
            Song.makePlaceholder("partial").copy(title = "Partial"),
        )
        assertTrue(songs.all { it.totalPlayTimeMs == 0L })
        withContext(NzikDispatchers.DATA) {
            songs.forEach { Database.songTable.upsert(it) }
            Database.formatTable.upsert(Format(songId = "cache-z", contentLength = 123L))
            Database.formatTable.upsert(Format(songId = "not-cached", contentLength = 4L))
            Database.formatTable.upsert(Format(songId = "no-length", contentLength = 4L))
        }
        val entries = mapOf(
            "cache-a" to AutoCachedBytes(),
            "cache-m" to AutoCachedBytes(),
            "cache-z" to AutoCachedBytes(),
            "no-length" to AutoCachedBytes(contentLength = null),
            "partial" to AutoCachedBytes(bytes = 2),
        )
        withPhysicalAutoCache(context, entries) { cache ->
            val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
            every { binder.cache } returns cache
            callback.binder = binder
            val expected = listOf("cache-z", "cache-m", "cache-a")
            val rows = browse(SongsBrowseHandler(), AutoSessionConstants.ID_SONGS_CACHED, binder)
            assertSelection(rows, expected)
            val parentId = "${PlayerServiceModern.PLAYLIST}/${AutoSessionConstants.ID_CACHED}"
            assertSelection(browse(PlaylistDetailHandler(), parentId, binder), expected)
        }
    }
}

internal data class AutoCachedBytes(val contentLength: Long? = 4L, val bytes: Int = 4)

@UnstableApi
internal fun withPhysicalAutoCache(context: Context, entries: Map<String, AutoCachedBytes>, block: (SimpleCache) -> Unit) {
    val directory = Files.createTempDirectory(context.cacheDir.toPath(), "auto-stream-cache").toFile()
    val provider = StandaloneDatabaseProvider(context)
    val cache = SimpleCache(directory, NoOpCacheEvictor(), provider)
    try {
        for ((key, entry) in entries) {
            entry.contentLength?.let { length ->
                cache.applyContentMetadataMutations(key, ContentMetadataMutations().also {
                    ContentMetadataMutations.setContentLength(it, length)
                })
            }
            val size = entry.bytes.toLong()
            val span = cache.startReadWrite(key, 0L, size)
            try {
                val file = cache.startFile(key, 0L, size)
                file.writeBytes(ByteArray(entry.bytes))
                cache.commitFile(file, size)
            } finally {
                cache.releaseHoleSpan(span)
            }
        }
        block(cache)
    } finally {
        cache.release()
        provider.close()
        directory.deleteRecursively()
    }
}
