package app.n_zik.android.core.migration

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Before

import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.migration.ArtistDedupTestDoubles.FakeSongTruthResolver
import app.n_zik.android.models.SongArtistMap

internal abstract class SameNameArtistDedupTestBase {
    protected val scenarios
        get() = ArtistDedupSongFallbackScenarios(db, rows)

    internal lateinit var db: DatabaseInitializer
        private set
    internal lateinit var rows: ArtistDedupTestRows
        private set

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries()
            .build()
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns db
        rows = ArtistDedupTestRows(db)
    }

    @After
    fun closeDb() {
        unmockkAll()
        db.close()
    }

    internal fun insertSong(id: String) = rows.insertSong(id)

    internal fun insertArtist(
        id: String,
        name: String,
        thumbnail: String? = null,
        bookmarkedAt: Long? = null,
        dislikedAt: Long? = null,
    ) = rows.insertArtist(id, name, thumbnail, bookmarkedAt, dislikedAt)

    internal fun insertLink(songId: String, artistId: String) = rows.insertLink(songId, artistId)
    internal fun linksOf(artistId: String): List<SongArtistMap> = rows.linksOf(artistId)

    internal suspend fun run(
        resolver: ArtistSearchResolver,
        songTruthResolver: SongTruthResolver = FakeSongTruthResolver(emptyMap()),
        online: Boolean = true,
        skipStore: SkipStore? = null,
    ): DedupResult = rows.run(resolver, songTruthResolver, online, skipStore)
}
