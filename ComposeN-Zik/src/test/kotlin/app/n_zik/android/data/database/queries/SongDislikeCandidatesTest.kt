package app.n_zik.android.data.database.queries

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongAlbumMap
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.playback.utils.DISLIKE_CANDIDATE_LIMIT

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SongDislikeCandidatesTest {
    @Test
    fun scopedQueriesReturnOnlyMatchingCandidatesOnceAtTheBindLimit() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            DatabaseInitializer::class.java,
        ).allowMainThreadQueries().build()
        try {
            val table = db.songTable
            for (id in listOf("good", "direct", "byArtist", "byAlbum", "outside")) {
                table.upsert(
                    Song(
                        id = id,
                        title = id,
                        durationText = null,
                        thumbnailUrl = null,
                        likedAt = if (id == "direct" || id == "outside") -1L else null,
                    )
                )
            }
            for (value in listOf("one", "two", "neutral")) {
                val rejected = value != "neutral"
                val timestamp = if (rejected) 42L else null
                db.artistTable.upsert(Artist(id = value, name = value, dislikedAt = timestamp))
                db.albumTable.upsert(Album(id = value, title = value, dislikedAt = timestamp))
                for (id in if (rejected) listOf("outside", "byArtist") else listOf("good")) {
                    db.songArtistMapTable.insertIgnore(SongArtistMap(id, value))
                }
                val tracks = if (rejected) listOf("outside", "byAlbum") else listOf("good")
                db.songAlbumMapTable.upsert(tracks.mapIndexed { i, id -> SongAlbumMap(id, value, i) })
            }

            val selected = listOf("good", "direct", "byArtist", "byAlbum", "byArtist")
            val ids = selected + List(DISLIKE_CANDIDATE_LIMIT - selected.size) { "missing-$it" }
            assertEquals(listOf("direct"), table.dislikedSongIdsAmong(ids))
            assertEquals(listOf("byArtist"), table.songIdsByDislikedArtistsAmong(ids))
            assertEquals(listOf("byAlbum"), table.songIdsByDislikedAlbumsAmong(ids))
            assertEquals(setOf("outside", "direct"), table.getAllDislikedIds().toSet())
            assertEquals(setOf("outside", "byArtist"), table.getSongsByDislikedArtists().toSet())
            assertEquals(setOf("outside", "byAlbum"), table.getSongsByDislikedAlbums().toSet())
        } finally {
            db.close()
        }
    }
}
