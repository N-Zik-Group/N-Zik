package app.n_zik.android.data.database.writes

import java.io.File
import java.nio.file.Files

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

import app.n_zik.android.data.metadata.LOCAL_KEY_PREFIX
import app.n_zik.android.feature.library.playlists.import.importPlaylistService
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.feature.library.playlists.actions.PlaylistInsertionPosition
import app.n_zik.android.feature.library.playlists.actions.PlaylistInsertionPreferences
import app.n_zik.android.feature.library.playlists.actions.importServiceSongsToPlaylist
import app.n_zik.android.feature.library.playlists.actions.importSongsToPlaylist
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.database.ImportSong

internal class PlaylistServiceImportScenarios(
    private val db: DatabaseInitializer,
    private val context: Context,
    private val playlist: Playlist,
    private val preferences: PlaylistInsertionPreferences,
) {
    fun add(vararg ids: String) = PlaylistInsertionTestData.add(playlist, *ids)

    fun begin() = preferences.set(playlist.id, PlaylistInsertionPosition.Beginning)
    fun ids() = PlaylistInsertionTestData.ids(db, playlist)
    fun positions() = PlaylistInsertionTestData.positions(db, playlist)

    // Wait for the suspend import steps before checking the staged Room positions.
    fun pendingImportPositions() = runBlocking<Unit> {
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

    // The synchronous scenario must see the suspend import failure and rollback before inspecting Room.
    fun failedImportRollsBack() = runBlocking<Unit> {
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

    // Wait for the suspend batch import before querying the playlist positions.
    fun orderedCsvBatch() = runBlocking<Unit> {
        add("A", "B")
        begin()
        val csv = File.createTempFile("service-import", ".csv", context.cacheDir)
        csv.writeText("Track URI,Track Name,Artist Name(s),Duration (ms)\nC,First,Artist,1000\nX,,Artist,1500\nD,Second,Artist,2000\nC,Duplicate,Artist,1000\n")
        val inputs = mutableListOf<Triple<Int, String?, String?>>()
        val callbacks = mutableListOf<Int>()
        var completedOrder = emptyList<String>()
        try {
            assertTrue(importPlaylistService(
                Uri.fromFile(csv), targetPlaylistId = playlist.id,
                beforeTransaction = { index, row, file -> inputs += Triple(index, row["Track URI"], file) },
                afterTransaction = { position, _, _, _ -> callbacks += position },
                onImportComplete = { completedOrder = ids() },
            ))
            assertEquals(listOf("C", "D", "A", "B"), completedOrder)
            assertEquals(listOf("C", "X", "D", "C").mapIndexed { i, id -> Triple(i, id, Uri.fromFile(csv).lastPathSegment) }, inputs)
            assertEquals(listOf(0, 1, 0), callbacks)
            assertEquals(0, db.importSongTable.getPosition("C", playlist.id))
            assertEquals(1, db.importSongTable.getPosition("D", playlist.id))
            assertEquals("First", db.songTable.findByIdDirect("C")?.title)
        } finally {
            csv.delete()
        }
    }

    // Wait for the suspend CSV import before checking that it leaves Rewind collections alone.
    fun filenamesDoNotCreateRewind() = runBlocking<Unit> {
        val folder = Files.createTempDirectory(context.cacheDir.toPath(), "service-rewind").toFile()
        val csv = File(folder, "${RewindPlaylists.ALLTIME_NAME}.csv")
        try {
            val inputs = mapOf(
                "SPOTIFY_IMPORT" to "Track URI,Track Name,Artist Name(s),Duration (ms)\nspotify:track:C,First,Artist,1000\n",
                "RIPLAY_IMPORT" to "MediaId,Title,AlbumId\nD,Second,album\n",
            )
            for ((source, body) in inputs) {
                csv.writeText(body)
                assertTrue(importPlaylistService(Uri.fromFile(csv), source = source))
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

    // Wait for the suspend favorites import before reading the persisted track metadata.
    fun favoritesRetainMetadata() = runBlocking<Unit> {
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

                assertTrue(importPlaylistService(Uri.fromFile(csv), source = source, likeImported = true))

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

    // Wait for the suspend CSV import before querying the stored duration fields.
    fun exportifyUnknownDurations() = runBlocking<Unit> {
        val csv = File.createTempFile("exportify-duration", ".csv", context.cacheDir)
        try {
            csv.writeText(
                "Track URI,Track Name,Duration (ms)\n" +
                    "A,Known,68000\nB,Unavailable,N/A\nC,Blank,\nD,,1000\n",
            )
            assertTrue(importPlaylistService(Uri.fromFile(csv), source = "SPOTIFY_IMPORT"))
            val importedPlaylist = db.playlistTable.getAll().single()
            val songs = db.songPlaylistMapTable.songsByPositionDirect(importedPlaylist.id)
            assertEquals(listOf("A", "B", "C"), songs.map(Song::id))
            assertEquals(listOf("1:08", null, null), songs.map(Song::durationText))
        } finally {
            csv.delete()
        }
    }

    // Wait for the suspend import of the empty file before checking its completion state.
    fun emptyCsvDoesNotComplete() = runBlocking<Unit> {
        val csv = File.createTempFile("empty-service-import", ".csv", context.cacheDir)
        try {
            val inputs = listOf(
                "Bad,Header\nFoo,Bar\n",
                "Track URI,Track Name\n,Missing URI\n",
                "MediaId,Title,AlbumId,ArtistIds\n,Missing ID,album,artist\n",
            )
            inputs.forEach { input ->
                csv.writeText(input)
                val imported = importPlaylistService(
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

    // The synchronous scenario observes the suspend parser rejection before checking Room.
    fun explicitParserRejectsNative() = runBlocking<Unit> {
        val csv = File.createTempFile("nzik-native-import", ".csv", context.cacheDir)
        try {
            csv.writeText("PlaylistName,MediaId,Title,Artists\nExported,track,Title,Artist\n")
            for (source in listOf("SPOTIFY_IMPORT", "RIPLAY_IMPORT_HOMESONGS")) {
                val result = runCatching { importPlaylistService(Uri.fromFile(csv), source = source) }
                assertTrue(result.isFailure)
            }
            assertTrue(db.playlistTable.getAll().isEmpty())
            assertEquals(null, db.songTable.findByIdDirect("track"))
        } finally {
            csv.delete()
        }
    }

    // Wait for the suspend import and rollback before comparing the remote playlist's rows.
    fun riPlayMixedTracksRollBack() = runBlocking<Unit> {
        db.playlistTable.insert(playlist.copy(browseId = "VLPLremote"))
        val onlineId = "dQw4w9WgXcQ"
        val deviceId = "${LOCAL_KEY_PREFIX}123"
        val csv = File.createTempFile("riplay-import", ".csv", context.cacheDir)
        try {
            csv.writeText("MediaId,Title,AlbumId\n$onlineId,Remote,album\n$deviceId,Device,album\n")
            val result = runCatching {
                importPlaylistService(
                    Uri.fromFile(csv), targetPlaylistId = playlist.id,
                    onImportComplete = { error("Rejected CSV must not complete") },
                )
            }
            assertTrue(result.isFailure)
            assertTrue(ids().isEmpty())
            assertTrue(db.songTable.findByIdsDirect(listOf(onlineId, deviceId)).isEmpty())
            assertEquals(null, db.importSongTable.getPosition(deviceId, playlist.id))

            db.playlistTable.update(playlist)
            assertTrue(importPlaylistService(Uri.fromFile(csv), targetPlaylistId = playlist.id))
            assertEquals(listOf(onlineId, deviceId), ids())
        } finally {
            csv.delete()
        }
    }
}
