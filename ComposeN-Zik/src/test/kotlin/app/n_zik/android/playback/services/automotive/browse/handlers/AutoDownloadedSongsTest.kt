package app.n_zik.android.playback.services.automotive.browse.handlers

import java.util.concurrent.CopyOnWriteArrayList

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.models.Song

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AutoDownloadedSongsTest {
    @Test
    fun `download batches preserve library ties and skip empty and hidden rows`() = runBlocking {
        // JUnit waits synchronously for real Room queries on its own executors.
        val reads = CopyOnWriteArrayList<Int>()
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), DatabaseInitializer::class.java,
        ).setQueryCallback({ sql, args ->
            if (sql.trimStart().startsWith("SELECT", ignoreCase = true) && "FROM Song" in sql) reads.add(args.size)
        }, { it.run() }).build()
        try {
            val table = db.songTable
            val library = List(2_000) { index ->
                Song(
                    id = "s$index",
                    title = "Song " + index % 17,
                    artistsText = "Artist " + index % 5,
                    durationText = "1:30",
                    thumbnailUrl = null,
                    totalPlayTimeMs = (index % 10).toLong(),
                    position = if (index % 2 == 0) -1 else index % 7,
                )
            }
            table.upsert(library + Song.makePlaceholder("hidden").copy(totalPlayTimeMs = -1))
            val ids = library.take(1_000).asReversed().mapTo(linkedSetOf("absent", "hidden"), Song::id)
            reads.clear()
            assertTrue(table.autoDownloadedSongs(emptySet(), SongSortBy.Title, SortOrder.Ascending).isEmpty())
            assertTrue(reads.isEmpty())
            val result = table.autoDownloadedSongs(ids, SongSortBy.Title, SortOrder.Ascending)
            assertEquals(listOf(900, 102), reads.toList())
            assertEquals(1_000, result.size)
            for (sort in SongSortBy.entries) {
                for (order in SortOrder.entries) {
                    val expected = table.sortAll(sort, order).first().filter { it.id in ids }
                    assertEquals("$sort $order", expected, table.autoDownloadedSongs(ids, sort, order))
                }
            }
        } finally {
            db.close()
        }
    }
}
