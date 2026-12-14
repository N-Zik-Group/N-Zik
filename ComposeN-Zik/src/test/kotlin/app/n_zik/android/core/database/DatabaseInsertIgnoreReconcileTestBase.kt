package app.n_zik.android.core.database

import android.os.Bundle
import androidx.media3.common.MediaItem
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Before

import app.n_zik.android.core.database.InsertIgnoreReconcileTestFixtures.existingSong

internal abstract class DatabaseInsertIgnoreReconcileTestBase {
    protected val songTable = mockk<SongTable>(relaxed = true)
    protected val artistTable = mockk<ArtistTable>(relaxed = true)
    protected val mapTable = mockk<SongArtistMapTable>(relaxed = true)

    protected val extras = mockk<Bundle>(relaxed = true)

    protected fun mediaItemWithAuthors(names: List<String>, ids: List<String>): MediaItem =
        InsertIgnoreReconcileTestFixtures.mediaItemWithAuthors(extras, names, ids)

    protected fun mediaItemWithNamesOnly(names: List<String>): MediaItem =
        InsertIgnoreReconcileTestFixtures.mediaItemWithNamesOnly(extras, names)

    @Before
    fun setup() {
        mockkObject(Database)
        every { Database.songTable } returns songTable
        every { Database.artistTable } returns artistTable
        every { Database.songArtistMapTable } returns mapTable
        coEvery { songTable.findByIdDirect("s1") } returns existingSong()
        coEvery { artistTable.allByNameIgnoreCase(any()) } returns emptyList()
        coEvery { artistTable.findByIdDirect(any()) } returns null
        coEvery { Database.insertIgnore(any(), false) } coAnswers { callOriginal() }
    }

    @After
    fun tearDown() {
        unmockkAll()
    }
}
