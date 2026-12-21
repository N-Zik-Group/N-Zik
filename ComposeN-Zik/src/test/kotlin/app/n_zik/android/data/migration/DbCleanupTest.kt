package app.n_zik.android.data.migration

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import timber.log.Timber
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.tables.SongArtistMapTable
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.core.maintenance.DbCleanupLinkRecord
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongArtistMap

class DbCleanupTest {
    private val songTable = mockk<SongTable>(relaxed = true)
    private val artistTable = mockk<ArtistTable>(relaxed = true)
    private val mapTable = mockk<SongArtistMapTable>(relaxed = true)

    private fun song(id: String, artistsText: String?) =
        Song(id = id, title = "Song $id", artistsText = artistsText, durationText = null, thumbnailUrl = null)

    @Test
    fun emptyDatabaseRemovesNothing() = runBlocking {
        coEvery { mapTable.allPairsDirect() } returns emptyList()

        val result = DbCleanup.runClean(songTable, artistTable, mapTable)

        assertEquals(0, result.removed)
        assertTrue(result.removedLinks.isEmpty())
        verify(exactly = 0) { songTable.all() }
        coVerify(exactly = 0) { mapTable.deletePairDirect(any(), any()) }
    }

    @Test
    fun cleanDatabaseRemovesNothing() = runBlocking {
        coEvery { mapTable.allPairsDirect() } returns listOf(
            SongArtistMap("s1", "UC_T"), SongArtistMap("s1", "UC_S")
        )
        every { songTable.all() } returns flowOf(listOf(song("s1", "Tanchiky, siromaru")))
        coEvery { artistTable.findByIdDirect("UC_T") } returns Artist(id = "UC_T", name = "Tanchiky")
        coEvery { artistTable.findByIdDirect("UC_S") } returns Artist(id = "UC_S", name = "siromaru")

        val result = DbCleanup.runClean(songTable, artistTable, mapTable)

        assertEquals(0, result.removed)
        assertTrue(result.removedLinks.isEmpty())
        coVerify(exactly = 0) { mapTable.deletePairDirect(any(), any()) }
    }

    @Test
    fun staleLinkIsRemovedWhileRealOnesAreKept() = runBlocking {
        coEvery { mapTable.allPairsDirect() } returns listOf(
            SongArtistMap("s1", "UC_T"), SongArtistMap("s1", "UC_ET")
        )
        every { songTable.all() } returns flowOf(listOf(song("s1", "Tanchiky, siromaru")))
        coEvery { artistTable.findByIdDirect("UC_T") } returns Artist(id = "UC_T", name = "Tanchiky")
        coEvery { artistTable.findByIdDirect("UC_ET") } returns Artist(id = "UC_ET", name = "E.T")

        val result = DbCleanup.runClean(songTable, artistTable, mapTable)

        assertEquals(1, result.removed)
        // The per-link record carries the song title + the removed artist name (the
        // sheet lists it in the expanded "Artist link cleanup" row)
        assertEquals(listOf(DbCleanupLinkRecord("Song s1", "E.T")), result.removedLinks)
        coVerify(exactly = 1) { mapTable.deletePairDirect("s1", "UC_ET") }
        coVerify(exactly = 0) { mapTable.deletePairDirect("s1", "UC_T") }
    }

    @Test
    fun linkOfSongMissingFromSongTableIsKept() = runBlocking {
        coEvery { mapTable.allPairsDirect() } returns listOf(SongArtistMap("s2", "UC_X"))
        every { songTable.all() } returns flowOf(listOf(song("s1", "Tanchiky")))

        val result = DbCleanup.runClean(songTable, artistTable, mapTable)

        assertEquals(0, result.removed)
        coVerify(exactly = 0) { mapTable.deletePairDirect(any(), any()) }
    }

    private class DbCleanupCaptureTree(val captured: MutableList<String>) : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            if (tag == "DbCleanup") captured += message
        }
    }

    @Test
    fun removedStaleLinkLogsPerPairDetail() {
        val captured = mutableListOf<String>()
        val captureTree = DbCleanupCaptureTree(captured)
        Timber.plant(captureTree)
        try {
            runBlocking {
                coEvery { mapTable.allPairsDirect() } returns listOf(
                    SongArtistMap("s1", "UC_T"), SongArtistMap("s1", "UC_ET")
                )
                every { songTable.all() } returns flowOf(listOf(song("s1", "Tanchiky, siromaru")))
                coEvery { artistTable.findByIdDirect("UC_T") } returns Artist(id = "UC_T", name = "Tanchiky")
                coEvery { artistTable.findByIdDirect("UC_ET") } returns Artist(id = "UC_ET", name = "E.T")

                val result = DbCleanup.runClean(songTable, artistTable, mapTable)

                assertEquals(1, result.removed)
                // per-pair detail: song id + title, removed artist name, stored artistsText
                assertTrue(
                    "expected per-pair detail log, got: $captured",
                    captured.any {
                        it.startsWith("stale link removed: song=s1") &&
                            it.contains("\"Song s1\"") &&
                            it.contains("artist=\"E.T\"") &&
                            it.contains("artistsText=\"Tanchiky, siromaru\"")
                    }
                )
                // existing summary line still present
                assertTrue(captured.any { it == "Artist link cleanup: removed 1 stale link(s)" })
            }
        } finally {
            Timber.uproot(captureTree)
        }
    }

    @Test
    fun cleanDatabaseLogsSummaryOnlyWithoutPerPairLines() {
        val captured = mutableListOf<String>()
        val captureTree = DbCleanupCaptureTree(captured)
        Timber.plant(captureTree)
        try {
            runBlocking {
                coEvery { mapTable.allPairsDirect() } returns listOf(
                    SongArtistMap("s1", "UC_T"), SongArtistMap("s1", "UC_S")
                )
                every { songTable.all() } returns flowOf(listOf(song("s1", "Tanchiky, siromaru")))
                coEvery { artistTable.findByIdDirect("UC_T") } returns Artist(id = "UC_T", name = "Tanchiky")
                coEvery { artistTable.findByIdDirect("UC_S") } returns Artist(id = "UC_S", name = "siromaru")

                val result = DbCleanup.runClean(songTable, artistTable, mapTable)

                assertEquals(0, result.removed)
                assertTrue(captured.none { it.startsWith("stale link removed:") })
                assertTrue(captured.any { it == "Artist link cleanup: removed 0 stale link(s)" })
            }
        } finally {
            Timber.uproot(captureTree)
        }
    }
}
