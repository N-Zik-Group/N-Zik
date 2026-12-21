package app.n_zik.android.data.database.queries

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.app.navigation.graph.onlinePlaylistRoute
import app.n_zik.android.feature.home.screen.library.HomeLibraryPlaylistScope
import app.n_zik.android.feature.home.screen.library.LibraryPlaylistRow
import app.n_zik.android.feature.home.screen.library.YouTubeLibraryFilter
import app.n_zik.android.feature.home.screen.library.historyRows
import app.n_zik.android.feature.home.screen.library.storedPreviews
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.feature.library.options.PlaylistsType
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Event
import app.n_zik.android.models.Song
import app.n_zik.android.core.database.DatabaseInitializer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeAlbumArtistHistoryQueryTest {
    private val history = HomeLibraryPlaylistScope(
        PlaylistsType.History, YouTubeLibraryFilter.All, "", true, true, RewindPlaylists.Filter.All,
    )

    // Room operations must complete before JUnit closes the test database.
    @Test
    fun `history resolves the full catalog before filtering and restores remote art after deletion`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), DatabaseInitializer::class.java,
        ).build()
        try {
            db.songTable.upsert(Song.makePlaceholder("track"))
            val local = Playlist(1, "Local")
            val linked = Playlist(2, "Renamed", browseId = "VLPL123")
            db.playlistTable.insert(local)
            db.playlistTable.insert(linked)
            suspend fun listen(type: String?, id: String?, at: Long, name: String? = null, art: String? = null) {
                db.eventTable.insertIgnore(Event(
                    songId = "track", timestamp = at, playTime = 5000, sourceType = type,
                    sourceId = id, sourceTitle = name, sourceThumbnail = art,
                ))
            }
            suspend fun rows(query: String = "", order: SortOrder = SortOrder.Descending) =
                history.copy(query = query).historyRows(
                    db.playlistTable.allAsPreview().first(), db.eventTable.historyPlaylistSources().first(),
                    PlaylistSortBy.LastPlayed, order,
                )
            val art = "https://example.org/cover.jpg"
            listen("youtubePlaylist", "PL123", 1, "Original", art)
            listen("playlist", "2", 2)
            listen("playlist", "1", 3)
            listen("youtubePlaylist", "VLPL123", 4, "New title")
            listen("youtubePlaylist", "PL123", 5)
            listen("podcast", "MPSPPL123", 6)
            listen("youtubePlaylist", "MPSPPL123", 7)
            listen("youtubePlaylist", " ", 8)
            listen("youtubePlaylist", "1", 9)
            listen("playlist", "PL456", 10)
            listen("addition", "PL789", 11)
            listen(null, null, 12)
            assertEquals(listOf(linked, local), rows().storedPreviews().map { it.playlist })
            assertEquals(emptyList<LibraryPlaylistRow>(), rows("New title"))
            val favorite = Playlist(3, "Favorite", browseId = "PL123", isYoutubePlaylist = true)
            db.playlistTable.insert(favorite)
            assertEquals(listOf(favorite, local), rows().storedPreviews().map { it.playlist })
            listen("playlist", "1", 13)
            assertEquals(listOf(1L, 3L), rows().map { it.key })
            listen("playlist", "2", 14)
            assertEquals(listOf(3L, 1L), rows().map { it.key })
            db.playlistTable.delete(favorite)
            db.playlistTable.delete(linked)
            listen("youtubePlaylist", "VLPL123", 15)
            val remote = LibraryPlaylistRow.Online("VLPL123", "New title", art)
            assertEquals(listOf(remote), rows("NEW TITLE"))
            assertEquals("playlist/VLPL123", onlinePlaylistRoute(remote.browseId))
            assertEquals(listOf("VLPL123", 1L), rows().map { it.key })
            assertEquals(rows().reversed(), rows(order = SortOrder.Ascending))
            assertEquals(listOf(local), rows().storedPreviews().map { it.playlist })
            assertEquals(listOf(local), db.playlistTable.getAll())
        } finally {
            db.close()
        }
    }

    // JUnit needs a synchronous entry point for the suspend Room DAO calls.
    @Test
    fun `history groups explicit sources separately and follows playback and deletion`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java).build()
        try {
            for (id in listOf("a", "b", "c")) {
                db.songTable.upsert(Song.makePlaceholder(id))
                db.albumTable.upsert(Album(id, title = id))
                db.artistTable.upsert(Artist(id, name = id))
            }
            suspend fun listen(type: String?, id: String?, at: Long, song: String = "a") {
                db.eventTable.insertIgnore(Event(
                    songId = song, timestamp = at, playTime = 5000, sourceType = type, sourceId = id,
                ))
            }
            listen("artist", "c", 1)
            listen("album", "b", 2)
            listen("album", "b", 3)
            listen("artist", "a", 4)
            listen("album", "a", 5, "b")
            listen("artist", "c", 6, "b")
            listen("playlist", "b", 7)
            listen(null, null, 8)
            val local = db.playlistTable.insert(Playlist(name = "Local"))
            val remote = db.playlistTable.insert(Playlist(name = "Remote", browseId = "PLabc", isYoutubePlaylist = true))
            listen("playlist", local.toString(), 9)
            listen("youtubePlaylist", "VLPLabc", 10)
            listen("artist", local.toString(), 11)
            suspend fun historyIds() = history.historyRows(
                db.playlistTable.allAsPreview().first(), db.eventTable.historyPlaylistSources().first(),
                PlaylistSortBy.LastPlayed, SortOrder.Descending,
            ).storedPreviews().map { it.playlist.id }
            assertEquals(listOf(remote, local), historyIds())
            listen("rewindPlaylist", local.toString(), 12)
            assertEquals(listOf(local, remote), historyIds())
            assertEquals(listOf("a", "b"), db.eventTable.songsByLastPlayed().first().map(Song::id))
            val albums = db.albumTable.sortHistory(AlbumSortBy.LastPlayed, SortOrder.Descending)
            val artists = db.artistTable.sortHistory(ArtistSortBy.LastPlayed, SortOrder.Descending)
            assertEquals(listOf("a", "b"), albums.first().map(Album::id))
            assertEquals(listOf("c", "a"), artists.first().map(Artist::id))
            assertEquals(listOf("b", "a"), db.albumTable.sortHistory(
                AlbumSortBy.PlayCount, SortOrder.Descending,
            ).first().map(Album::id))
            assertEquals(listOf("a", "c"), db.artistTable.sortHistory(
                ArtistSortBy.ListeningTime, SortOrder.Ascending,
            ).first().map(Artist::id))
            db.eventTable.insertIgnore(Event(
                songId = "b", timestamp = 20, playTime = 5000, sourceType = "album",
                sourceId = "remote", sourceTitle = "Remote album",
            ))
            assertEquals("Remote album", albums.first().first().title)
            assertEquals(null, albums.first().first().bookmarkedAt)
            db.eventTable.deleteBySongIds(listOf("b"))
            assertEquals(listOf("b"), albums.first().map(Album::id))
            assertEquals(listOf("a", "c"), artists.first().map(Artist::id))
        } finally {
            db.close()
        }
    }
}
