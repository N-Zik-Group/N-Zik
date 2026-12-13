package app.n_zik.android.core.database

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

import app.n_zik.android.enums.AlbumSortBy
import app.n_zik.android.enums.ArtistSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Event
import app.n_zik.android.models.Song

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeAlbumArtistHistoryQueryTest {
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
            assertEquals(listOf(remote, local), db.eventTable.historyPlaylistIds().first())
            listen("rewindPlaylist", local.toString(), 12)
            assertEquals(listOf(local, remote), db.eventTable.historyPlaylistIds().first())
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
