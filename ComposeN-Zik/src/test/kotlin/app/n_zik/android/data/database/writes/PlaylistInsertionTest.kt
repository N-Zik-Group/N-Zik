package app.n_zik.android.data.database.writes

import java.io.InputStream

import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.feature.library.playlists.menu.online.importOnlinePlaylist
import app.n_zik.android.feature.library.playlists.import.InvalidHeaderException
import app.n_zik.android.feature.library.playlists.import.importPlaylistCsv
import app.n_zik.android.data.metadata.LOCAL_KEY_PREFIX
import app.n_zik.android.data.metadata.renamedSongTitle
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.data.sync.FavoriteAction
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.core.csv.SongCSV
import app.n_zik.android.feature.library.options.PlaylistSongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.models.Event
import app.n_zik.android.models.HistoryAddition
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.feature.history.screen.activity.historyActivities
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.data.settings.pauseListenHistoryKey
import app.n_zik.android.feature.library.playlists.actions.PlaylistInsertionPosition
import app.n_zik.android.feature.library.playlists.actions.importSongsToPlaylist
import app.n_zik.android.feature.library.playlists.actions.supportsInsertionPosition
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.history.recordFavoriteAddition
import app.n_zik.android.data.database.mappings.HOME_SONGS_CSV_SUFFIX
import app.n_zik.android.data.database.mappings.PlaylistAddResult
import app.n_zik.android.data.database.mappings.addTracksToStoredPlaylist
import app.n_zik.android.data.database.mappings.canEditPlaylistMembership
import app.n_zik.android.data.database.mappings.canRefreshPlaylist

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
internal class PlaylistInsertionTest : PlaylistInsertionTestBase() {
    // JUnit 4 waits for the real Room queries and rollback before inspecting the result.
    @Test
    fun `alias lookups distinguish missing single and ambiguous playlist IDs`() = runBlocking<Unit> {
        val table = db.playlistTable
        table.insert(playlist)
        assertTrue(table.findAliasCandidates(listOf(999L)).isEmpty())
        assertEquals(listOf(playlist), table.findAliasCandidates(listOf(playlist.id, playlist.id, 999L)))
        table.insert(playlist.copy(id = 902))
        table.insert(playlist.copy(id = 903))
        assertEquals(2, table.findAliasCandidates(listOf(901L, 902L, 903L)).size)
    }

    @Test
    fun `ranked mappings preserve an existing row and positions across chunk boundaries`() {
        add("original")
        val incoming = List(513) { "new-$it" }
        add(*(incoming + "original" + incoming.first()).toTypedArray())
        assertEquals(listOf("original") + incoming, ids())
        begin()
        add("front")
        assertEquals(listOf("front", "original") + incoming, ids())
    }

    // Wait for a failure in the second Room batch and inspect both tables after rollback.
    @Test
    fun `rejecting a later mapping rolls back earlier chunks and shifted positions`() = runBlocking<Unit> {
        add("kept")
        begin()
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_late BEFORE INSERT ON SongPlaylistMap " +
                "WHEN NEW.songId = 'late-257' BEGIN SELECT RAISE(ABORT, 'late mapping'); END"
        )
        val songs = List(260) { Song.makePlaceholder("late-$it") }
        val error = runCatching {
            Database.transaction {
                insertMissingPlaylistMappings(playlist, songs, PlaylistInsertionPosition.Beginning)
            }
        }.exceptionOrNull()
        assertTrue(generateSequence(error) { it.cause }.any { it.message?.contains("late mapping") == true })
        assertEquals(listOf("kept"), ids())
        assertEquals(listOf(0), positions())
        assertEquals(null, db.songTable.findByIdDirect("late-0"))
    }

    @Test
    fun `paused history retains new memberships without logging additions`() {
        // JUnit awaits the complete transaction before checking the two independent tables.
        runBlocking {
            db.playlistTable.insert(playlist)
            context.preferences.edit().putBoolean(pauseListenHistoryKey, true).commit()
            Database.addTracksToStoredPlaylist(playlist.id, listOf(Song.makePlaceholder("A")))
            db.songTable.likeState("A", true)
            Database.recordFavoriteAddition(context, "A")
            assertEquals(listOf("A"), ids())
            assertTrue(Database.historyAdditions().first().isEmpty())
            context.preferences.edit().putBoolean(pauseListenHistoryKey, false).commit()
            db.songTable.likeState("A", null)
            db.songTable.likeState("A", true)
            Database.recordFavoriteAddition(context, "A")
            val favorite = Database.historyAdditions().first().single().addition
            assertEquals("favorites", favorite.sourceType)
            assertEquals(db.songTable.getLikedAt("A"), favorite.timestamp)
        }
    }

    @Test
    fun `whole playlist and album keep distinct titles across the Home activity limit`() = runBlocking<Unit> {
        val songs = List(107) { Song.makePlaceholder("track-$it") }
        db.songTable.upsert(songs)
        val time = java.time.LocalDate.now().atTime(12, 0).atZone(java.time.ZoneId.systemDefault())
            .toInstant().toEpochMilli()
        suspend fun play(song: Song, offset: Int, type: String) {
            db.eventTable.insertIgnore(Event(songId = song.id, timestamp = time + offset, playTime = 5000,
                sourceType = type, sourceId = if (type == "album") "album" else "playlist"))
        }
        songs.forEachIndexed { index, song -> play(song, index, "playlist") }
        play(songs.first(), 108, "playlist")
        play(songs.first(), 109, "album")
        play(songs.last(), 110, "album")
        play(songs.last(), 111, "album")
        db.eventTable.insertAdditions(songs.map {
            HistoryAddition(songId = it.id, timestamp = time, sourceType = "playlist", sourceId = "playlist")
        })
        val plays = db.eventTable.recentWithSong(2).first()
        val additions = db.eventTable.historyAdditions(1).first()
        val rows = historyActivities(plays, additions)
        assertEquals(111, plays.size)
        assertEquals(3, rows.size)
        assertEquals(107, rows.single { it.added }.songs.size)
        val playlistRow = rows.single { !it.added && it.sourceType == "playlist" }
        assertEquals(songs.map { it.id }.toSet(), playlistRow.songs.map { it.id }.toSet())
        assertEquals(107, playlistRow.songs.size)
        assertEquals(listOf("track-106", "track-0"), rows.single { it.sourceType == "album" }.songs.map { it.id })
    }

    @Test fun `online import commits songs and playlist in source order`() = runBlocking<Unit> {
        val source = Playlist(name = "Online import", browseId = "VLPLfixture")
        val songs = listOf("A", "B", "A").map { Song.makePlaceholder(it) }
        Database.importOnlinePlaylist(source, songs)
        assertTrue(Database.historyAdditions().first().isEmpty())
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
        val additions = Database.historyAdditions().first()
        assertEquals(listOf("B", "A"), additions.map { it.song.id })
        assertTrue(additions.all { it.addition.sourceId == playlist.id.toString() })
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

    // JUnit waits for parsing and any database writes before checking the library.
    @Test fun `native CSV stops when the active profile changes during parsing`() = runBlocking<Unit> {
        val csv = "PlaylistBrowseId,PlaylistName,MediaId,Title,Artists,Duration,ThumbnailUrl\n" +
            ",Private,track,Title,Artist,100,\n"
        val bytes = csv.byteInputStream()
        val input = object : InputStream() {
            override fun read(): Int {
                if (bytes.available() == 1) setActiveProfile("insertion-other", context)
                return bytes.read()
            }
        }
        assertFalse(input.use { importPlaylistCsv(it) })
        assertEquals(0, bytes.available())
        assertTrue(db.playlistTable.getAll().isEmpty())
        assertEquals(null, db.songTable.findByIdDirect("track"))
    }

    // JUnit must await the suspend import even when the header is rejected.
    @Test fun `native CSV rejects incomplete headers without writing tracks`() = runBlocking<Unit> {
        val csv = "MediaId,Title\ntrack,Title\n"
        val failure = runCatching { csv.byteInputStream().use { importPlaylistCsv(it) } }.exceptionOrNull()
        assertTrue(failure is InvalidHeaderException)
        assertTrue(db.playlistTable.getAll().isEmpty())
        assertEquals(null, db.songTable.findByIdDirect("track"))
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
            csv.byteInputStream().use { importPlaylistCsv(it, targetPlaylistId = playlist.id) }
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
        val imported = csv.byteInputStream().use { importPlaylistCsv(it) }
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
            importPlaylistCsv(it, sourceSuffix = HOME_SONGS_CSV_SUFFIX, likeImported = true)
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
        assertTrue(csv.byteInputStream().use { importPlaylistCsv(it) })
        assertEquals("explicit-clear:Literal title", db.songTable.findByIdDirect(cleared.id)?.title)
    }

    @Test fun `native CSV retains podcast links independently of the containing playlist`() = runBlocking<Unit> {
        db.songTable.upsert(Song.makePlaceholder("episode").copy(totalPlayTimeMs = 8000))
        val csv = "PlaylistBrowseId,PlaylistName,MediaId,Title,Artists,Duration,ThumbnailUrl,PodcastBrowseId\n" +
            ",Ordinary mix,episode,Episode,Host,100,,MPSPshow\n" +
            ",Ordinary mix,track,Track,Artist,100,,VLPLnotapodcast\n"

        assertTrue(csv.byteInputStream().use { importPlaylistCsv(it) })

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
        assertTrue(csv.byteInputStream().use { importPlaylistCsv(it) })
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

        assertTrue(csv.byteInputStream().use { importPlaylistCsv(it) })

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

    @Test fun `service import records actual positions and later prepends move pending matches together`() =
        scenarios.pendingImportPositions()

    @Test fun `import failure rolls back metadata and shifted pending matches`() = scenarios.failedImportRollsBack()

    @Test fun `service CSV parser completes one ordered batch before reporting success`() = scenarios.orderedCsvBatch()

    @Test fun `service CSV filenames cannot turn imported playlists into Rewind playlists`() = scenarios.filenamesDoNotCreateRewind()

    @Test fun `service CSV Favorites imports promote existing songs and preserve library metadata`() = scenarios.favoritesRetainMetadata()

    @Test fun `Exportify retains rows with unknown duration in their original order`() = scenarios.exportifyUnknownDurations()

    @Test fun `empty service CSV input neither creates a playlist nor reports completion`() = scenarios.emptyCsvDoesNotComplete()

    @Test fun `explicit service import rejects a native CSV before mutating the library`() = scenarios.explicitParserRejectsNative()

    @Test fun `RiPlay CSV rejects mixed tracks atomically for a stored YouTube destination`() = scenarios.riPlayMixedTracksRollBack()
}
