package app.n_zik.android.core.database

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.LOCAL_KEY_PREFIX
import app.n_zik.android.enums.PlaylistSongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.setActiveProfile
import app.n_zik.android.utils.writeProfileEntries
import app.n_zik.android.appContext
import app.n_zik.android.components.tab.ImportSongsFromCSV
import app.n_zik.android.core.utils.csv.SongCSV
import app.n_zik.android.renamedSongTitle
import app.n_zik.android.components.tab.ImportSongsFromServices
import app.n_zik.android.components.menu.playlist.importOnlinePlaylist
import app.n_zik.android.core.sync.FavoriteAction
import app.n_zik.android.core.sync.YouTubeSync
import app.n_zik.android.core.rewind.RewindPlaylists
import app.n_zik.android.models.Event
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.playlist.PlaylistInsertionPosition
import app.n_zik.android.utils.playlist.PlaylistInsertionPreferences
import app.n_zik.android.utils.playlist.supportsInsertionPosition
import app.n_zik.android.utils.playlist.importSongsToPlaylist
import app.n_zik.android.utils.playlist.importServiceSongsToPlaylist
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaylistInsertionTest {
    private lateinit var db: DatabaseInitializer
    private lateinit var context: Context
    private lateinit var preferences: PlaylistInsertionPreferences
    private val playlist = Playlist(id = 901, name = "Isolated playlist")

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        assertTrue(context.writeProfileEntries(listOf("insertion-test" to "", "insertion-other" to "")))
        setActiveProfile("insertion-test", context)
        context.preferences.edit().clear().commit()
        preferences = PlaylistInsertionPreferences(context)
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries().build()
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns db
        mockkStatic(::appContext)
        every { appContext() } returns context
    }

    @After
    fun cleanup() {
        unmockkStatic(::appContext)
        unmockkObject(DatabaseInitializer.Companion)
        db.close()
        setActiveProfile("default", context)
    }

    private fun add(vararg ids: String) = runBlocking<Unit> {
        Database.mapIgnore(playlist, *ids.map { Song.makePlaceholder(it) }.toTypedArray())
    }

    private fun begin() = preferences.set(playlist.id, PlaylistInsertionPosition.Beginning)
    private fun ids() = runBlocking { db.songPlaylistMapTable.songsByPositionDirect(playlist.id).map { it.id } }
    private fun positions() = runBlocking { ids().map { db.songPlaylistMapTable.findPositionOf(it, playlist.id) } }

    @Test fun `online import commits songs and playlist in source order`() = runBlocking<Unit> {
        val source = Playlist(name = "Online import", browseId = "VLPLfixture")
        val songs = listOf("A", "B", "A").map { Song.makePlaceholder(it) }
        Database.importOnlinePlaylist(source, songs)
        val stored = db.playlistTable.getAll().single { it.name == source.name }
        assertEquals(listOf("A", "B"), db.songPlaylistMapTable.songsByPositionDirect(stored.id).map { it.id })
    }

    @UnstableApi
    @Test fun `favorite menu row inserts a track absent from the library`() = runBlocking<Unit> {
        setActiveProfile("default", context)
        val track = Song.makePlaceholder("missing-favorite-track")
        assertEquals(null, db.songTable.findByIdDirect(track.id))

        YouTubeSync.launchFavoriteUpdate(context, listOf(track.asMediaItem), FavoriteAction.Add)

        withTimeout(10_000) { db.songTable.likeState(track.id).first { it == true } }
        assertTrue(db.songTable.isLikedDirect(track.id))
    }

    @Test fun `missing preference appends after max including gaps`() = runBlocking<Unit> {
        add("A", "B")
        db.songPlaylistMapTable.updatePosition(playlist.id, "B", 9)
        add("C", "D")
        assertEquals(listOf("A", "B", "C", "D"), ids())
        assertEquals(listOf(0, 9, 10, 11), positions())
    }

    @Test fun `invalid and wrong typed preference resolve to end`() {
        val key = preferences.key(playlist.id)
        context.preferences.edit().putString(key, "unknown").commit()
        assertEquals(PlaylistInsertionPosition.End, preferences.get(playlist.id))
        context.preferences.edit().putInt(key, 42).commit()
        add("A", "B")
        add("C")
        assertEquals(listOf("A", "B", "C"), ids())
    }

    @Test fun `beginning keeps incoming order and existing gaps`() = runBlocking<Unit> {
        add("A", "B")
        db.songPlaylistMapTable.updatePosition(playlist.id, "B", 9)
        begin()
        add("C", "D")
        assertEquals(listOf("C", "D", "A", "B"), ids())
        assertEquals(listOf(0, 1, 2, 11), positions())
    }

    @Test fun `duplicates count only new unique songs`() {
        add("A", "B")
        begin()
        add("A", "C", "C", "D")
        assertEquals(listOf("C", "D", "A", "B"), ids())
        assertEquals(listOf(0, 1, 2, 3), positions())
    }

    @Test fun `empty and duplicate only batches do not shift`() {
        add("A", "B")
        begin()
        add()
        add("B", "A", "A")
        assertEquals(listOf("A", "B"), ids())
        assertEquals(listOf(0, 1), positions())
    }

    @Test fun `empty target preserves source order`() {
        begin()
        add("C", "D", "C")
        assertEquals(listOf("C", "D"), ids())
    }

    @Test fun `single addition prepends`() {
        add("A", "B")
        begin()
        add("C")
        assertEquals(listOf("C", "A", "B"), ids())
    }

    @Test fun `preference change leaves contents positions and sort preference untouched`() {
        add("A", "B")
        context.preferences.edit().putString("playlist_sort_order", "Descending").commit()
        begin()
        assertEquals(listOf("A", "B"), ids())
        assertEquals(listOf(0, 1), positions())
        assertEquals("Descending", context.preferences.getString("playlist_sort_order", null))
    }

    @Test fun `preferences are isolated by playlist and active profile`() {
        begin()
        assertEquals(PlaylistInsertionPosition.End, preferences.get(902))
        setActiveProfile("insertion-other", context)
        context.preferences.edit().clear().commit()
        assertEquals(PlaylistInsertionPosition.End, preferences.get(playlist.id))
        preferences.set(902, PlaylistInsertionPosition.Beginning)
        setActiveProfile("insertion-test", context)
        assertEquals(PlaylistInsertionPosition.Beginning, preferences.get(playlist.id))
        assertEquals(PlaylistInsertionPosition.End, preferences.get(902))
    }

    @Test fun `failure after shift rolls back membership songs and positions`() {
        add("A", "B")
        begin()
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_new_song BEFORE INSERT ON SongPlaylistMap " +
                "WHEN NEW.songId = 'D' BEGIN SELECT RAISE(ABORT, 'fixture failure'); END"
        )
        assertTrue(runCatching { add("C", "D") }.isFailure)
        assertEquals(listOf("A", "B"), ids())
        assertEquals(listOf(0, 1), positions())
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM Song WHERE id = 'C'").use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
    }

    @Test fun `custom ascending exposes canonical insertion order`() {
        // JUnit's synchronous test method must await Room's Flow result.
        runBlocking {
            add("A", "B")
            begin()
            add("C", "D")
            val sorted = db.songPlaylistMapTable.sortSongs(
                playlist.id, PlaylistSongSortBy.Custom, SortOrder.Ascending
            ).first()
            assertEquals(listOf("C", "D", "A", "B"), sorted.map { it.id })
        }
    }

    @Test fun `explicit mapping keeps requested position despite preference`() = runBlocking<Unit> {
        add("A")
        begin()
        db.songTable.insertIgnore(Song.makePlaceholder("C"))
        db.songPlaylistMapTable.mapAtPosition("C", playlist.id, 7)
        assertEquals(listOf("A", "C"), ids())
        assertEquals(listOf(0, 7), positions())
    }

    @Test fun `remote playlists suppress option and always append`() = runBlocking<Unit> {
        begin()
        val remote = playlist.copy(browseId = "VLremote", isYoutubePlaylist = true)
        assertFalse(remote.supportsInsertionPosition())
        assertFalse(playlist.copy(browseId = "remote").supportsInsertionPosition())
        assertFalse(playlist.copy(isEditable = false).supportsInsertionPosition())
        assertTrue(playlist.supportsInsertionPosition())
        Database.mapIgnore(remote, Song.makePlaceholder("A"))
        Database.mapIgnore(remote, Song.makePlaceholder("B"))
        assertEquals(listOf("A", "B"), ids())
    }

    // JUnit is synchronous, while Room membership writes require a coroutine.
    @Test fun `membership result confirms new mappings and distinguishes duplicates`() = runBlocking<Unit> {
        db.playlistTable.insert(playlist)
        val first = Song.makePlaceholder("A")
        val second = Song.makePlaceholder("B")

        assertEquals(PlaylistAddResult.Added, Database.addTracksToStoredPlaylist(playlist.id, listOf(first, first, second)))
        assertEquals(PlaylistAddResult.AlreadyPresent, Database.addTracksToStoredPlaylist(playlist.id, listOf(first, second)))
        assertEquals(PlaylistAddResult.Empty, Database.addTracksToStoredPlaylist(playlist.id, emptyList()))
        assertEquals(listOf("A", "B"), ids())
    }

    // JUnit is synchronous, while Room membership writes require a coroutine.
    @Test fun `device tracks cannot be added to a stored YouTube destination`() = runBlocking<Unit> {
        val remote = playlist.copy(browseId = "VLPLremote", isYoutubePlaylist = true)
        db.playlistTable.insert(remote)
        val device = Song.makePlaceholder("${LOCAL_KEY_PREFIX}track")
        val online = Song.makePlaceholder("A")

        assertEquals(PlaylistAddResult.Unavailable, Database.addTracksToStoredPlaylist(remote.id, listOf(device)))
        assertEquals(emptyList<String>(), ids())
        assertEquals(PlaylistAddResult.Unavailable, Database.addTracksToStoredPlaylist(remote.id, listOf(device, online)))
        assertEquals(emptyList<String>(), ids())
        assertEquals(PlaylistAddResult.Added, Database.addTracksToStoredPlaylist(remote.id, listOf(online)))
        assertEquals(listOf("A"), ids())
        assertEquals(PlaylistAddResult.Unavailable, Database.addTracksToStoredPlaylist(remote.id, listOf(online), localDestinationsOnly = true))
    }

    // JUnit is synchronous, while the CSV import awaits its Room write batch.
    @Test fun `CSV rejects device tracks atomically for the stored YouTube destination`() = runBlocking<Unit> {
        db.playlistTable.insert(playlist.copy(browseId = "VLPLremote"))
        val deviceId = "${LOCAL_KEY_PREFIX}123"
        val onlineId = "dQw4w9WgXcQ"
        suspend fun importCsv(vararg ids: String) {
            val csv = buildString {
                appendLine("PlaylistBrowseId,PlaylistName,MediaId,Title,Artists,Duration,ThumbnailUrl")
                ids.forEach { appendLine(",Local CSV,$it,Track Title,Artist,100,") }
            }
            csv.byteInputStream().use { ImportSongsFromCSV.importFile(it, targetPlaylistId = playlist.id) }
        }

        assertTrue(runCatching { importCsv(deviceId) }.isFailure)
        assertTrue(runCatching { importCsv(onlineId, deviceId) }.isFailure)
        assertEquals(emptyList<String>(), ids())
        assertEquals(emptyList<Song>(), db.songTable.findByIdsDirect(listOf(deviceId, onlineId)))

        importCsv(onlineId)
        assertEquals(listOf(onlineId), ids())

        db.playlistTable.update(playlist)
        importCsv(onlineId, deviceId)
        assertEquals(listOf(onlineId, deviceId), ids())
    }

    @Test fun `generated playlist id supports normal default insertion`() = runBlocking<Unit> {
        Database.mapIgnore(Playlist(name = "New"), Song.makePlaceholder("C"), Song.makePlaceholder("D"))
        db.openHelper.readableDatabase.query("SELECT songId FROM SongPlaylistMap ORDER BY position").use {
            val result = mutableListOf<String>()
            while (it.moveToNext()) result += it.getString(0)
            assertEquals(listOf("C", "D"), result)
        }
    }

    @Test fun `native CSV without usable tracks does not import a playlist`() = runBlocking<Unit> {
        val csv = "PlaylistBrowseId,PlaylistName,MediaId,Title,Artists,Duration,ThumbnailUrl\n" +
            ",Empty playlist,,Track Title,Artist,100,\n"
        val imported = csv.byteInputStream().use { ImportSongsFromCSV.importFile(it) }
        assertFalse(imported)
        assertTrue(db.playlistTable.getAll().isEmpty())
    }

    // JUnit is synchronous, while the CSV import awaits its Room write batch.
    @Test fun `Favorites CSV replaces a dislike without creating a remote linked home playlist`() = runBlocking<Unit> {
        db.songTable.upsert(Song.makePlaceholder("disliked").copy(likedAt = -1L))
        db.songTable.upsert(Song.makePlaceholder("favorite").copy(likedAt = 47L))
        val csv = "PlaylistBrowseId,PlaylistName,MediaId,Title,Artists,Duration,ThumbnailUrl\n" +
            "VLPL123,Favorites,disliked,Track,Artist,100,\n" +
            "VLPL123,Favorites,favorite,Track,Artist,100,\n"

        assertTrue(csv.byteInputStream().use {
            ImportSongsFromCSV.importFile(it, sourceSuffix = HOME_SONGS_CSV_SUFFIX, likeImported = true)
        })

        assertTrue(db.songTable.isLikedDirect("disliked"))
        assertEquals(47L, db.songTable.getLikedAt("favorite"))
        assertFalse(canRefreshPlaylist(db.playlistTable.getAll().single()))
    }

    // JUnit is synchronous, while the CSV import awaits its Room write batch.
    @Test fun `a named playlist CSV exports its visible title and cannot import a clearance marker`() = runBlocking<Unit> {
        val cleared = Song.makePlaceholder("abcdefghijk")
            .copy(title = renamedSongTitle("e:Provider title", "Visible title", explicitChoice = false))
        val shared = SongCSV(cleared, playlistName = "Named playlist")
        assertEquals("Named playlist", shared.playlistName)
        assertEquals("Visible title", shared.title)

        val reserved = renamedSongTitle("e:Provider title", "Literal title", explicitChoice = false)
        val csv = "PlaylistBrowseId,PlaylistName,MediaId,Title,Artists,Duration,ThumbnailUrl\n" +
            ",Named playlist,abcdefghijk,$reserved,Artist,100,\n"
        assertTrue(csv.byteInputStream().use { ImportSongsFromCSV.importFile(it) })
        assertEquals("explicit-clear:Literal title", db.songTable.findByIdDirect(cleared.id)?.title)
    }

    @Test fun `native CSV retains podcast links independently of the containing playlist`() = runBlocking<Unit> {
        db.songTable.upsert(Song.makePlaceholder("episode").copy(totalPlayTimeMs = 8000))
        val csv = "PlaylistBrowseId,PlaylistName,MediaId,Title,Artists,Duration,ThumbnailUrl,PodcastBrowseId\n" +
            ",Ordinary mix,episode,Episode,Host,100,,MPSPshow\n" +
            ",Ordinary mix,track,Track,Artist,100,,VLPLnotapodcast\n"

        assertTrue(csv.byteInputStream().use { ImportSongsFromCSV.importFile(it) })

        val imported = db.playlistTable.getAll().single()
        val songs = db.songPlaylistMapTable.songsByPositionDirect(imported.id)
        assertEquals(listOf("MPSPshow", null), songs.map { it.podcastBrowseId })
        assertEquals(8000L, songs.first().totalPlayTimeMs)
    }

    @Test fun `an older exported Rewind CSV imports as an ordinary editable copy`() = runBlocking<Unit> {
        val name = RewindPlaylists.yearlyName(2025)
        val source = RewindPlaylists.generatedSourceId(name)
        val csv = "PlaylistBrowseId,PlaylistName,MediaId,Title,Artists,Duration,ThumbnailUrl\n" +
            "$source,$name,track,Title,Artist,100,\n"
        assertTrue(csv.byteInputStream().use { ImportSongsFromCSV.importFile(it) })
        val imported = db.playlistTable.getAll().single()
        assertTrue(canEditPlaylistMembership(imported))
        assertFalse(RewindPlaylists.isGeneratedSourceId(imported.browseId))
        assertEquals(listOf("track"), db.songPlaylistMapTable.songsByPositionDirect(imported.id).map { it.id })
    }

    // JUnit is synchronous, while the CSV import awaits its Room write batch.
    @Test fun `native CSV uses source order for a new playlist of previously played tracks`() = runBlocking<Unit> {
        db.songTable.upsert(Song.makePlaceholder("z-track").copy(title = "Z", totalPlayTimeMs = 8000))
        db.songTable.upsert(Song.makePlaceholder("a-track").copy(title = "A", totalPlayTimeMs = 9000))
        val csv = "PlaylistBrowseId,PlaylistName,MediaId,Title,Artists,Duration,ThumbnailUrl\n" +
            ",Import,z-track,Z,Artist,100,\n" +
            ",Import,a-track,A,Artist,100,\n"

        assertTrue(csv.byteInputStream().use { ImportSongsFromCSV.importFile(it) })

        val imported = db.playlistTable.getAll().single()
        assertEquals(PlaylistSongSortBy.Custom.name, context.preferences.getString("PlaylistSongsSortBy_${imported.id}", null))
        val songs = db.songPlaylistMapTable.songsByPositionDirect(imported.id)
        assertEquals(listOf("z-track", "a-track"), songs.map { it.id })
        assertEquals(listOf(8000L, 9000L), songs.map { it.totalPlayTimeMs })
    }

    @Test
    // JUnit waits for the Room writes and both sorted reads.
    fun `artist and album sort prioritizes artist and breaks ties by album`() = runBlocking<Unit> {
        val lateAlbum = Song.makePlaceholder("late-album").copy(artistsText = "Artist A")
        val earlyAlbum = Song.makePlaceholder("early-album").copy(artistsText = "Artist A")
        val lateArtist = Song.makePlaceholder("late-artist").copy(artistsText = "Artist Z")
        Database.mapIgnore(playlist, lateAlbum, lateArtist, earlyAlbum)
        val alpha = Album(id = "alpha", title = "Album A")
        Database.mapIgnore(alpha, earlyAlbum)
        Database.mapIgnore(alpha, lateArtist)
        Database.mapIgnore(Album(id = "zulu", title = "Album Z"), lateAlbum)

        val expected = listOf(earlyAlbum.id, lateAlbum.id, lateArtist.id)
        for (order in SortOrder.entries) {
            val sorted = db.songPlaylistMapTable.sortSongs(playlist.id, PlaylistSongSortBy.ArtistAndAlbum, order).first()
            assertEquals(order.applyTo(expected), sorted.map(Song::id))
        }
    }

    @Test fun `playlist listening sorts use the same recorded events as the badges`() = runBlocking<Unit> {
        val second = Playlist(id = 902, name = "Second")
        Database.mapIgnore(playlist, Song.makePlaceholder("cumulative").copy(totalPlayTimeMs = 400_000))
        Database.mapIgnore(second, Song.makePlaceholder("recorded").copy(totalPlayTimeMs = 30_000))
        db.eventTable.insertIgnore(Event(songId = "recorded", timestamp = 1, playTime = 30_000))

        assertEquals(listOf(playlist.id, second.id), db.playlistTable.sortPreviewsByListeningTime().first().map { it.playlist.id })
        assertEquals(listOf(playlist.id, second.id), db.playlistTable.sortPreviewsByPlayCount().first().map { it.playlist.id })
        assertEquals(1, db.eventTable.getPlaylistListeningTotals().first().single().playCount)
    }

    @Test
    // JUnit waits for the Room query and its fixture writes before checking the result.
    fun `date played sorts each playlist track by its most recent listen`() = runBlocking<Unit> {
        add("A", "B", "unplayed")
        db.eventTable.insertIgnore(Event(songId = "A", timestamp = 1, playTime = 30_000))
        db.eventTable.insertIgnore(Event(songId = "B", timestamp = 2, playTime = 30_000))
        db.eventTable.insertIgnore(Event(songId = "A", timestamp = 3, playTime = 30_000))

        val songs = db.songPlaylistMapTable.sortSongsByDatePlayed(playlist.id).first()
        assertEquals(listOf("unplayed", "B", "A"), songs.map { it.id })
    }

    @Test fun `YouTube and CSV import batch prepends in order and still upserts existing metadata`() = runBlocking<Unit> {
        add("A", "B")
        begin()
        val updated = Song.makePlaceholder("A").copy(title = "Imported metadata", totalPlayTimeMs = 1L)
        importSongsToPlaylist(playlist, listOf(updated, Song.makePlaceholder("C"), Song.makePlaceholder("D"), Song.makePlaceholder("C")))
        assertEquals(listOf("C", "D", "A", "B"), ids())
        assertEquals("Imported metadata", db.songTable.findByIdDirect("A")?.title)
        assertEquals(1L, db.songTable.findByIdDirect("A")?.totalPlayTimeMs)
    }

    @Test fun `service import records actual positions and later prepends move pending matches together`() = runBlocking<Unit> {
        add("A", "B")
        begin()
        val observedPositions = mutableListOf<Int>()
        importServiceSongsToPlaylist(playlist.id, listOf(Song.makePlaceholder("C"), Song.makePlaceholder("D"), Song.makePlaceholder("A"))) { _, position ->
            observedPositions += position
        }
        assertEquals(listOf("C", "D", "A", "B"), ids())
        assertEquals(listOf(0, 1, 2), observedPositions)
        assertEquals(0, db.importSongTable.getPosition("C", playlist.id))
        add("E", "E", "A")
        assertEquals(listOf("E", "C", "D", "A", "B"), ids())
        assertEquals(1, db.importSongTable.getPosition("C", playlist.id))
        assertEquals(2, db.importSongTable.getPosition("D", playlist.id))
        assertEquals(3, db.importSongTable.getPosition("A", playlist.id))
        add("C", "A")
        assertEquals(1, db.importSongTable.getPosition("C", playlist.id))
        assertEquals(listOf("E", "C", "D", "A", "B"), ids())
    }

    @Test fun `import failure rolls back metadata and shifted pending matches`() = runBlocking<Unit> {
        add("A", "B")
        db.importSongTable.insert(ImportSong(originalId = "A", position = 0, playlistId = playlist.id))
        begin()
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_import BEFORE INSERT ON SongPlaylistMap " +
                "WHEN NEW.songId = 'D' BEGIN SELECT RAISE(ABORT, 'fixture failure'); END"
        )
        val originalTitle = db.songTable.findByIdDirect("A")?.title
        assertTrue(runCatching {
            importSongsToPlaylist(playlist, listOf(Song.makePlaceholder("A").copy(title = "Changed"), Song.makePlaceholder("C"), Song.makePlaceholder("D")))
        }.isFailure)
        assertEquals(listOf("A", "B"), ids())
        assertEquals(originalTitle, db.songTable.findByIdDirect("A")?.title)
        assertEquals(0, db.importSongTable.getPosition("A", playlist.id))
    }

    @Test fun `service CSV parser completes one ordered batch before reporting success`() = runBlocking<Unit> {
        add("A", "B")
        begin()
        val csv = File.createTempFile("service-import", ".csv", context.cacheDir)
        csv.writeText("Track URI,Track Name,Artist Name(s),Duration (ms)\nC,First,Artist,1000\nD,Second,Artist,2000\nC,Duplicate,Artist,1000\n")
        val callbacks = mutableListOf<Int>()
        var completedOrder = emptyList<String>()
        try {
            assertTrue(ImportSongsFromServices.openFile(
                Uri.fromFile(csv), targetPlaylistId = playlist.id,
                afterTransaction = { position, _, _, _ -> callbacks += position },
                onImportComplete = { completedOrder = ids() },
            ))
            assertEquals(listOf("C", "D", "A", "B"), completedOrder)
            assertEquals(listOf(0, 1, 0), callbacks)
            assertEquals(0, db.importSongTable.getPosition("C", playlist.id))
            assertEquals(1, db.importSongTable.getPosition("D", playlist.id))
            assertEquals("First", db.songTable.findByIdDirect("C")?.title)
        } finally {
            csv.delete()
        }
    }

    @Test fun `service CSV filenames cannot turn imported playlists into Rewind playlists`() = runBlocking<Unit> {
        val folder = Files.createTempDirectory(context.cacheDir.toPath(), "service-rewind").toFile()
        val csv = File(folder, "${RewindPlaylists.ALLTIME_NAME}.csv")
        try {
            val inputs = mapOf(
                "SPOTIFY_IMPORT" to "Track URI,Track Name,Artist Name(s),Duration (ms)\nspotify:track:C,First,Artist,1000\n",
                "RIPLAY_IMPORT" to "MediaId,Title,AlbumId\nD,Second,album\n",
            )
            for ((source, body) in inputs) {
                csv.writeText(body)
                assertTrue(ImportSongsFromServices.openFile(Uri.fromFile(csv), source = source))
            }
            val playlists = db.playlistTable.getAll()
            assertEquals(inputs.keys, playlists.map { it.browseId }.toSet())
            assertTrue(playlists.all { !RewindPlaylists.isReservedName(it.name) })
            assertTrue(playlists.all { db.songPlaylistMapTable.songsByPositionDirect(it.id).size == 1 })
        } finally {
            csv.delete()
            folder.delete()
        }
    }

    @Test fun `service CSV Favorites imports promote existing songs and preserve library metadata`() = runBlocking<Unit> {
        val csv = File.createTempFile("service-favorites", ".csv", context.cacheDir)
        try {
            val imports = mapOf(
                "SPOTIFY_IMPORT_HOMESONGS" to "Track URI,Track Name\n",
                "RIPLAY_IMPORT_HOMESONGS" to "MediaId,Title,AlbumId\n",
            )
            for ((source, header) in imports) {
                val songs = listOf(null, -1L, 357L).mapIndexed { index, likedAt ->
                    Song.makePlaceholder("$source-$index").copy(
                        title = "Stored $index", likedAt = likedAt, totalPlayTimeMs = 789L,
                    ).apply { playCount = 4 }
                }
                db.songTable.upsert(songs)
                csv.writeText(header + songs.joinToString("\n") {
                    if (source.startsWith("RIPLAY")) "${it.id},Imported,album" else "${it.id},Imported"
                })

                assertTrue(ImportSongsFromServices.openFile(Uri.fromFile(csv), source = source, likeImported = true))

                for (original in songs) {
                    val stored = requireNotNull(db.songTable.findByIdDirect(original.id))
                    assertTrue((stored.likedAt ?: 0L) > 0L)
                    if (original.likedAt == 357L) assertEquals(original.likedAt, stored.likedAt)
                    assertEquals(original.title, stored.title)
                    assertEquals(original.totalPlayTimeMs, stored.totalPlayTimeMs)
                    assertEquals(original.playCount, stored.playCount)
                }
                val importedPlaylist = db.playlistTable.getAll().single { it.browseId == source }
                assertEquals(songs.map(Song::id), db.songPlaylistMapTable.songsByPositionDirect(importedPlaylist.id).map(Song::id))
            }
        } finally {
            csv.delete()
        }
    }

    @Test fun `Exportify retains rows with unknown duration in their original order`() = runBlocking<Unit> {
        val csv = File.createTempFile("exportify-duration", ".csv", context.cacheDir)
        try {
            csv.writeText(
                "Track URI,Track Name,Duration (ms)\n" +
                    "A,Known,68000\nB,Unavailable,N/A\nC,Blank,\nD,,1000\n",
            )
            assertTrue(ImportSongsFromServices.openFile(Uri.fromFile(csv), source = "SPOTIFY_IMPORT"))
            val importedPlaylist = db.playlistTable.getAll().single()
            val songs = db.songPlaylistMapTable.songsByPositionDirect(importedPlaylist.id)
            assertEquals(listOf("A", "B", "C"), songs.map(Song::id))
            assertEquals(listOf("1:08", null, null), songs.map(Song::durationText))
        } finally {
            csv.delete()
        }
    }

    @Test fun `empty service CSV input neither creates a playlist nor reports completion`() = runBlocking<Unit> {
        val csv = File.createTempFile("empty-service-import", ".csv", context.cacheDir)
        try {
            val inputs = listOf(
                "Bad,Header\nFoo,Bar\n",
                "Track URI,Track Name\n,Missing URI\n",
                "MediaId,Title,AlbumId,ArtistIds\n,Missing ID,album,artist\n",
            )
            inputs.forEach { input ->
                csv.writeText(input)
                val imported = ImportSongsFromServices.openFile(
                    Uri.fromFile(csv),
                    onImportComplete = { error("Empty CSV must not complete") },
                )
                assertFalse(imported)
                assertTrue(db.playlistTable.getAll().isEmpty())
                assertEquals(null, db.songTable.findByIdDirect(""))
            }
        } finally {
            csv.delete()
        }
    }

    @Test fun `explicit service import rejects a native CSV before mutating the library`() = runBlocking<Unit> {
        val csv = File.createTempFile("nzik-native-import", ".csv", context.cacheDir)
        try {
            csv.writeText("PlaylistName,MediaId,Title,Artists\nExported,track,Title,Artist\n")
            for (source in listOf("SPOTIFY_IMPORT", "RIPLAY_IMPORT_HOMESONGS")) {
                val result = runCatching { ImportSongsFromServices.openFile(Uri.fromFile(csv), source = source) }
                assertTrue(result.isFailure)
            }
            assertTrue(db.playlistTable.getAll().isEmpty())
            assertEquals(null, db.songTable.findByIdDirect("track"))
        } finally {
            csv.delete()
        }
    }

    @Test fun `RiPlay CSV rejects mixed tracks atomically for a stored YouTube destination`() = runBlocking<Unit> {
        db.playlistTable.insert(playlist.copy(browseId = "VLPLremote"))
        val onlineId = "dQw4w9WgXcQ"
        val deviceId = "${LOCAL_KEY_PREFIX}123"
        val csv = File.createTempFile("riplay-import", ".csv", context.cacheDir)
        try {
            csv.writeText("MediaId,Title,AlbumId\n$onlineId,Remote,album\n$deviceId,Device,album\n")
            val result = runCatching {
                ImportSongsFromServices.openFile(
                    Uri.fromFile(csv), targetPlaylistId = playlist.id,
                    onImportComplete = { error("Rejected CSV must not complete") },
                )
            }
            assertTrue(result.isFailure)
            assertTrue(ids().isEmpty())
            assertTrue(db.songTable.findByIdsDirect(listOf(onlineId, deviceId)).isEmpty())
            assertEquals(null, db.importSongTable.getPosition(deviceId, playlist.id))

            db.playlistTable.update(playlist)
            assertTrue(ImportSongsFromServices.openFile(Uri.fromFile(csv), targetPlaylistId = playlist.id))
            assertEquals(listOf(onlineId, deviceId), ids())
        } finally {
            csv.delete()
        }
    }
}
