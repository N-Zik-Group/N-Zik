package app.n_zik.android.core.migration

import androidx.room.Room
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.core.database.DatabaseInitializer
import io.mockk.every
import kotlinx.coroutines.runBlocking
import app.n_zik.android.core.migration.ArtistDedupTestDoubles.FakeSongTruthResolver

internal class ArtistDedupTestRows(private val db: DatabaseInitializer) {
    // JUnit scenarios await every Room fixture write before running deduplication.
    fun insertSong(id: String) = runBlocking<Unit> {
        db.songTable.upsert(Song.makePlaceholder(id))
    }

    // Seed existing rows synchronously before testing a merge.
    fun insertArtist(
        id: String,
        name: String,
        thumbnail: String? = null,
        bookmarkedAt: Long? = null,
        dislikedAt: Long? = null,
    ) = runBlocking<Unit> {
        db.artistTable.upsert(
            Artist(
                id = id,
                name = name,
                thumbnailUrl = thumbnail,
                bookmarkedAt = bookmarkedAt,
                dislikedAt = dislikedAt,
                isYoutubeArtist = true,
            )
        )
    }

    // Commit the source links before deduplication reads them.
    fun insertLink(songId: String, artistId: String) = runBlocking<Unit> {
        db.songArtistMapTable.insertIgnore(SongArtistMap(songId, artistId))
    }

    // Read the committed links before returning to JUnit.
    fun linksOf(artistId: String): List<SongArtistMap> =
        runBlocking { db.songArtistMapTable.allPairsDirect().filter { it.artistId == artistId } }

    suspend fun run(
        resolver: ArtistSearchResolver,
        songTruthResolver: SongTruthResolver = FakeSongTruthResolver(emptyMap()),
        online: Boolean = true,
        skipStore: SkipStore? = null,
    ): DedupResult = SameNameArtistDedup.runDedup(
        artistTable = db.artistTable,
        mapTable = db.songArtistMapTable,
        resolver = resolver,
        songTruthResolver = songTruthResolver,
        skipStore = skipStore,
        online = online,
    )
}
