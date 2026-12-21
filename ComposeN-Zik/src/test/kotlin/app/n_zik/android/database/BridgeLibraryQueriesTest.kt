package app.n_zik.android.database

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.integration.bridge.library.DatabaseLibraryProvider
import app.n_zik.android.integration.bridge.library.LibraryMapping
import app.n_zik.android.integration.bridge.library.SongFilter
import app.n_zik.android.integration.bridge.library.SongSort
import app.n_zik.android.integration.bridge.library.TrackSupport
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.feature.home.screen.songs.homeSongsFlow
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.data.database.tables.PlaylistSongRef
import app.n_zik.android.data.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Event
import app.n_zik.android.models.Format
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.cache.hasCompleteStreamingEntry

/**
 * Read-only queries added for the PC bridge library routes (story 6b), run on an in-memory
 * Room database. Orphan map rows (song missing) are inserted with foreign keys off, as an
 * old or damaged database may hold them: none of these queries may count or return them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BridgeLibraryQueriesTest {

    @get:Rule val temporary = TemporaryFolder()

    private lateinit var db: DatabaseInitializer
    private lateinit var sql: SupportSQLiteDatabase

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries()
            .build()
        sql = db.openHelper.writableDatabase
    }

    @After
    fun closeDb() {
        db.close()
    }

    private fun insertSong(id: String, thumbnailUrl: String? = null) = runBlocking<Unit> {
        db.songTable.upsert(Song(id = id, title = "T $id", durationText = null, thumbnailUrl = thumbnailUrl))
    }

    private fun withoutForeignKeys(block: () -> Unit) {
        sql.execSQL("PRAGMA foreign_keys = OFF")
        try {
            block()
        } finally {
            sql.execSQL("PRAGMA foreign_keys = ON")
        }
    }

    @Test
    fun `album song counts ignore orphan map rows`() = runBlocking<Unit> {
        insertSong("s1")
        insertSong("s2")
        sql.execSQL("INSERT INTO Album (id) VALUES ('al1'), ('al2'), ('al3')")
        sql.execSQL("INSERT INTO SongAlbumMap (songId, albumId, position) VALUES ('s1', 'al1', 0), ('s2', 'al1', 1), ('s2', 'al2', 0)")
        withoutForeignKeys {
            sql.execSQL("INSERT INTO SongAlbumMap (songId, albumId, position) VALUES ('ghost', 'al1', 2), ('ghost', 'al3', 0)")
        }

        val counts = db.songAlbumMapTable.songCountsDirect().associate { it.id to it.count }

        assertEquals(mapOf("al1" to 2, "al2" to 1), counts)
    }

    @Test
    fun `artist song counts ignore orphan map rows`() = runBlocking<Unit> {
        insertSong("s1")
        insertSong("s2")
        insertSong("s3")
        sql.execSQL("INSERT INTO Artist (id) VALUES ('ar1'), ('ar2')")
        sql.execSQL("INSERT INTO SongArtistMap (songId, artistId) VALUES ('s1', 'ar1'), ('s2', 'ar1'), ('s3', 'ar1'), ('s3', 'ar2')")
        withoutForeignKeys {
            sql.execSQL("INSERT INTO SongArtistMap (songId, artistId) VALUES ('ghost', 'ar2')")
        }

        val counts = db.songArtistMapTable.songCountsDirect().associate { it.id to it.count }

        assertEquals(mapOf("ar1" to 3, "ar2" to 1), counts)
    }

    @Test
    fun `playlist songs come in playlist order without orphans`() = runBlocking<Unit> {
        insertSong("a")
        insertSong("b")
        insertSong("c")
        sql.execSQL("INSERT INTO Playlist (id, name, isEditable) VALUES (1, 'P1', 1), (2, 'P2', 1)")
        sql.execSQL("INSERT INTO SongPlaylistMap (songId, playlistId, position) VALUES ('c', 1, 0), ('a', 1, 2), ('b', 2, 0)")
        withoutForeignKeys {
            sql.execSQL("INSERT INTO SongPlaylistMap (songId, playlistId, position) VALUES ('ghost', 1, 1)")
        }

        assertEquals(listOf("c", "a"), db.songPlaylistMapTable.songsByPositionDirect(1L).map { it.id })
        assertEquals(emptyList<String>(), db.songPlaylistMapTable.songsByPositionDirect(99L).map { it.id })
    }

    // This synchronous Room fixture waits for DAO flows to publish without Android UI.
    @Test
    fun `cached candidates include songs without formats and retain custom positions and legacy order`() = runBlocking<Unit> {
        listOf("no-format-first", "older-song", "newer-song", "positioned", "no-format-last", "hidden")
            .forEach { insertSong(it) }
        db.formatTable.upsert(Format("newer-song", contentLength = 100L))
        db.formatTable.upsert(Format("older-song", contentLength = 10L))
        sql.execSQL("UPDATE Song SET position = 1, totalPlayTimeMs = 7 WHERE id = 'positioned'")
        sql.execSQL("UPDATE Song SET totalPlayTimeMs = -1 WHERE id = 'hidden'")

        val candidates = db.songTable.cachedCandidates(SongSortBy.Custom, SortOrder.Ascending).first()
        assertEquals(listOf("positioned", "newer-song", "older-song", "no-format-first", "no-format-last"), candidates.map(Song::id))
        assertEquals(candidates.map(Song::id).reversed(),
            db.songTable.cachedCandidates(SongSortBy.Custom, SortOrder.Descending).first().map(Song::id))
        assertEquals(listOf("positioned"),
            db.songTable.cachedCandidates(SongSortBy.Title, SortOrder.Ascending, excludeHidden = true).first().map(Song::id))
    }

    // This synchronous fixture waits for DAO results and uses Media3's physical cache index.
    @UnstableApi
    @Test
    fun `cached rows without formats reach the Bridge while parental control still filters them`() = runBlocking<Unit> {
        val plain = "plain-complete"
        val explicit = "explicit-complete"
        val partial = "plain-partial"
        listOf(plain, explicit, partial).forEach { insertSong(it) }
        sql.execSQL("UPDATE Song SET title = 'modified:e:Explicit' WHERE id = ?", arrayOf(explicit))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val provider = StandaloneDatabaseProvider(context)
        val cache = SimpleCache(temporary.newFolder(), NoOpCacheEvictor(), provider)
        try {
            addCachedBytes(cache, plain, bytes = 4)
            addCachedBytes(cache, explicit, bytes = 4)
            addCachedBytes(cache, partial, bytes = 2)
            assertNull(db.formatTable.findBySongIdDirect(plain))
            val candidates = db.songTable.cachedCandidates(SongSortBy.Title, SortOrder.Ascending).first()
                .filter { cache.hasCompleteStreamingEntry(it.id) }
            val support = TrackSupport(cached = candidates.mapTo(mutableSetOf(), Song::id))
            fun cachedRows(parentalControl: Boolean) = LibraryMapping.librarySongs(
                SongFilter.OFFLINE,
                LibraryMapping.homeTabSongs(candidates, SongFilter.OFFLINE, false, DurationInMinutes.Disabled, parentalControl),
                support,
            )

            val withControl = cachedRows(parentalControl = true)
            assertEquals(listOf(plain), withControl.map { it.id })
            assertTrue(withControl.single().isCached)
            val withoutControl = cachedRows(parentalControl = false)
            assertEquals(setOf(plain, explicit), withoutControl.map { it.id }.toSet())
            assertTrue(withoutControl.single { it.id == explicit }.isExplicit)
        } finally {
            cache.release()
            provider.close()
        }
    }

    @UnstableApi
    private fun addCachedBytes(cache: SimpleCache, id: String, bytes: Int) {
        cache.applyContentMetadataMutations(id, ContentMetadataMutations().also {
            ContentMetadataMutations.setContentLength(it, 4L)
        })
        val span = cache.startReadWrite(id, 0L, bytes.toLong())
        try {
            val file = cache.startFile(id, 0L, bytes.toLong())
            file.writeBytes(ByteArray(bytes))
            cache.commitFile(file, bytes.toLong())
        } finally {
            cache.releaseHoleSpan(span)
        }
    }

    @Test
    fun `songs with a thumbnail come per playlist in position order`() = runBlocking<Unit> {
        insertSong("noThumb")
        insertSong("t1", thumbnailUrl = "https://x/1")
        insertSong("t2", thumbnailUrl = "https://x/2")
        sql.execSQL("INSERT INTO Playlist (id, name, isEditable) VALUES (1, 'P1', 1), (2, 'P2', 1), (3, 'P3', 1)")
        sql.execSQL(
            "INSERT INTO SongPlaylistMap (songId, playlistId, position) VALUES " +
                "('noThumb', 1, 0), ('t2', 1, 1), ('t1', 1, 2), ('t1', 2, 5), ('t2', 2, 3), ('noThumb', 3, 0)"
        )

        val rows = db.songPlaylistMapTable.songsWithThumbnailDirect()

        assertEquals(
            listOf(PlaylistSongRef(1L, "t2"), PlaylistSongRef(1L, "t1"), PlaylistSongRef(2L, "t2"), PlaylistSongRef(2L, "t1")),
            rows,
        )
    }

    @Test
    fun `disliked title ordering precedes paging and rescan removes stale local rows`() = runBlocking<Unit> {
        for (id in listOf("B", "A", "C", "local:1", "local:2")) {
            db.songTable.upsert(Song(id = id, title = id, durationText = null, thumbnailUrl = null, likedAt = -1L))
        }
        val rows = db.songTable.sortAll(SongSortBy.Title, SortOrder.Descending, dislikedOnly = true).first()
        fun visible(filter: SongFilter, ids: Set<String>) = LibraryMapping.homeTabSongs(
            rows, filter, true, DurationInMinutes.Disabled, false, ids,
        ).map(Song::id)
        assertEquals(listOf("C", "B"), visible(SongFilter.DISLIKED, emptySet()).take(2))
        assertEquals(listOf("A"), visible(SongFilter.DISLIKED, emptySet()).drop(2))
        assertEquals(listOf("local:1"), visible(SongFilter.LOCAL, setOf("local:1")))
        assertTrue(visible(SongFilter.LOCAL, emptySet()).isEmpty())
        assertEquals(listOf("C", "B", "A"), LibraryMapping.detailSongs(rows, false).map(Song::id))
        assertEquals(listOf("C", "B", "A"), visible(SongFilter.LIKED, emptySet()))
    }

    @Test
    fun `Bridge songs applies descending title and rescans before mapping the response`() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>().applicationContext
        for (id in listOf("B", "A", "C", "local:1", "local:2")) {
            db.songTable.upsert(Song(
                id = id, title = id, durationText = null, thumbnailUrl = null,
                likedAt = if (id.startsWith("local:")) null else -1L, totalPlayTimeMs = 100L,
            ))
        }
        var snapshot = DeviceLibrarySnapshot(songIds = setOf("local:1"))
        mockkObject(Database, MyDownloadHelper)
        mockkStatic("app.n_zik.android.data.ondevice.DeviceLibraryKt")
        try {
            every { Database.songTable } returns db.songTable
            every { Database.songPlaylistMapTable } returns db.songPlaylistMapTable
            every { MyDownloadHelper.getDownloadManager(any()) } returns mockk(relaxed = true)
            coEvery { context.scanDeviceLibrary(false) } answers { snapshot }
            val provider = DatabaseLibraryProvider(context)
            suspend fun rows(filter: SongFilter) = provider.songs(filter, SongSort.TITLE, true, null).map { it.id }
            assertEquals(listOf("local:1"), rows(SongFilter.LOCAL))
            snapshot = DeviceLibrarySnapshot()
            assertTrue(rows(SongFilter.LOCAL).isEmpty())
            assertEquals(listOf("C", "B", "A"), rows(SongFilter.DISLIKED))
        } finally {
            unmockkStatic("app.n_zik.android.data.ondevice.DeviceLibraryKt")
            unmockkObject(Database, MyDownloadHelper)
        }
    }

    @Test
    fun `phone flow and Bridge fill Top after excluding local leaders and invalid imports`() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sort = mockk<Sort<SongSortBy>>()
        every { sort.sortBy } returns SongSortBy.Title
        val remote = (1..11).map { Song("remote-$it", "Track $it", null, null, null, totalPlayTimeMs = 100L) }
        val candidates = listOf(
            remote.first().copy(id = "local:1"),
            remote.first().copy(id = "local:2"),
            remote.first().copy(id = "import", totalPlayTimeMs = 1L),
            remote.first().copy(id = "blank", title = " "),
        ) + remote
        val timestamp = System.currentTimeMillis() - 1000L
        candidates.forEachIndexed { index, song ->
            db.songTable.upsert(song)
            db.eventTable.insertIgnore(Event(
                songId = song.id,
                timestamp = timestamp,
                playTime = (candidates.size - index) * 1000L,
            ))
        }
        mockkObject(Database, MyDownloadHelper)
        mockkStatic("app.n_zik.android.data.ondevice.DeviceLibraryKt")
        try {
            every { Database.eventTable } returns db.eventTable
            every { Database.songPlaylistMapTable } returns db.songPlaylistMapTable
            every { MyDownloadHelper.getDownloadManager(any()) } returns mockk(relaxed = true)
            coEvery { context.scanDeviceLibrary(false) } returns DeviceLibrarySnapshot()
            val phone = homeSongsFlow(
                context, BuiltInPlaylist.Top, sort, SortOrder.Ascending,
                excludeHidden = true, includeDeviceSongs = false, groupByDevice = false, binder = null,
                downloadedIds = emptySet(), completedDownloads = { emptySet() },
                topFrom = { 0L }, topLimit = 10, parentalControl = false,
                excludeSongWithDurationLimit = DurationInMinutes.Disabled, sourceFilter = FilterBy.All,
            ).first()
            assertEquals(remote.take(10), phone)
            val bridge = DatabaseLibraryProvider(context).songs(SongFilter.TOP, SongSort.TITLE, false, null)
            assertEquals(phone.map(Song::id), bridge.map { it.id })
        } finally {
            unmockkStatic("app.n_zik.android.data.ondevice.DeviceLibraryKt")
            unmockkObject(Database, MyDownloadHelper)
        }
    }
}
