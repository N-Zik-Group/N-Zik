package app.n_zik.android.data.database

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
import app.n_zik.android.models.Artist

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BatchReadsTest {
    // JUnit 4 needs a synchronous entry point for Room.
    @Test
    fun `large inputs skip empty batches and preserve SQLite name and identity precedence`() =
        runBlocking<Unit> {
            val db =
                Room
                    .inMemoryDatabaseBuilder(
                        ApplicationProvider.getApplicationContext<Context>(),
                        DatabaseInitializer::class.java,
                    ).build()
            try {
                val table = db.artistTable
                val artists = List(1001) { Artist("id-$it", "artist-$it") }
                table.insertIgnore(artists)
                val ids = artists.map(Artist::id).reversed() + "id-7"
                val sizes = mutableListOf<Int>()

                suspend fun load(batch: List<String>): List<Artist> {
                    sizes.add(batch.size)
                    return table.findByIdsDirect(batch)
                }
                assertEquals(emptyList<Artist>(), emptyList<String>().readInBatches(::load))
                val rows = ids.readInBatches(::load).associateBy(Artist::id)
                assertEquals(listOf(500, 500, 1), sizes)
                assertEquals(artists.reversed() + artists[7], ids.map(rows::getValue))

                val variants = listOf(Artist("z", "Band"), Artist("a", "BAND"), Artist("x", "\u00c9cho"))
                table.insertIgnore(variants)
                val names = listOf("band", "\u00e9cho")
                assertEquals(names.flatMap { table.allByNameIgnoreCase(it) }, table.findByNamesDirect(names))
            } finally {
                db.close()
            }
        }
}
