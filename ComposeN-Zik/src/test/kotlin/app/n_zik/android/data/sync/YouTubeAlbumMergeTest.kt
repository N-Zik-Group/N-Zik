package app.n_zik.android.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.models.Album
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.Thumbnail

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class YouTubeAlbumMergeTest {
    // JUnit 4 needs a synchronous entry point to await Room writes.
    @Test
    fun `both album imports read live edits inside the write transaction`() =
        runBlocking<Unit> {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val transactionalReads = mutableListOf<Boolean>()
            lateinit var db: DatabaseInitializer
            db =
                Room
                    .inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
                    .setQueryCallback({ sql, _ ->
                        if (sql.startsWith("SELECT * FROM Album WHERE id IN")) transactionalReads.add(db.inTransaction())
                    }, { it.run() })
                    .build()
            mockkObject(DatabaseInitializer.Companion)
            try {
                every { DatabaseInitializer.Instance } returns db
                val remote =
                    Innertube.AlbumItem(
                        info = Innertube.Info("Remote", NavigationEndpoint.Endpoint.Browse(browseId = "album")),
                        authors = null,
                        year = null,
                        thumbnail = Thumbnail("https://example.org/cover", null, null),
                    )
                for (liked in listOf(false, true)) {
                    val live = Album(id = "album", title = "modified:Mine", thumbnailUrl = "modified:local")
                    db.albumTable.upsert(live)
                    mergeYouTubeAlbums(listOf(remote), liked)
                    val result = checkNotNull(db.albumTable.findByIdDirect(live.id))
                    assertEquals(live.title, result.title)
                    assertEquals(live.thumbnailUrl, result.thumbnailUrl)
                    assertEquals(liked, result.bookmarkedAt != null)
                    assertTrue(result.isYoutubeAlbum)
                }
                assertEquals(listOf(true, true), transactionalReads)
            } finally {
                unmockkObject(DatabaseInitializer.Companion)
                db.close()
            }
        }
}
