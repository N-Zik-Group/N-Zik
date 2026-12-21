package app.n_zik.android.feature.library.media.dialog

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.offline.Download
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.FormatTable
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.models.Song
import app.n_zik.android.core.coroutines.NzikDispatchers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MediaDownloadBatchOffMainTest {
    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `each song is offered off main and a rejected song keeps its format`() = runBlocking {
        val caller = Thread.currentThread()
        val context = mockk<Context>()
        val owner = mockk<ProfileDownloadCommands>()
        val formats = mockk<FormatTable>()
        val requests = mutableListOf<String>()
        val songs = listOf("accepted", "rejected").map { id ->
            Song(id = id, title = id, durationText = null, thumbnailUrl = "https://example.com/cover.jpg")
        }
        mockkObject(Database, MyDownloadHelper)
        every { MyDownloadHelper.downloads } returns MutableStateFlow(emptyMap<String, Download>())
        every { Database.formatTable } returns formats
        coEvery { Database.awaitWriteBatch<Unit>(1, any()) } coAnswers {
            secondArg<suspend Database.() -> Unit>().invoke(Database)
        }
        coEvery { MyDownloadHelper.addDownloadInBatch(context, any(), owner) } coAnswers {
            assertNotEquals(caller, Thread.currentThread())
            val id = secondArg<MediaItem>().mediaId
            requests += id
            id == "accepted"
        }

        withContext(NzikDispatchers.DATA) { runAdmittedDownloadBatch(context, songs, owner, online = true) }

        assertEquals(listOf("accepted", "rejected"), requests)
        coVerify(exactly = 0) { formats.deleteBySongId(any()) }
    }

    @Test
    fun `offline media batch copies outside the database writer and Media3 queue`() = runBlocking {
        val caller = Thread.currentThread()
        val context = mockk<Context>()
        val owner = mockk<ProfileDownloadCommands>()
        val songs = listOf("abcdefghijk", "lmnopqrstuv").map { id ->
            Song(id = id, title = id, durationText = null, thumbnailUrl = "https://example.com/cover.jpg")
        }
        mockkObject(Database, MyDownloadHelper)
        coEvery { MyDownloadHelper.copyCachedDownloadBatch(context, any(), owner) } coAnswers {
            assertNotEquals(caller, Thread.currentThread())
            assertTrue(Thread.currentThread().name.startsWith("DefaultDispatcher-worker-"))
        }

        withContext(NzikDispatchers.DATA) { runAdmittedDownloadBatch(context, songs, owner, online = false) }

        coVerify(exactly = 1) {
            MyDownloadHelper.copyCachedDownloadBatch(context, match { items ->
                items.map(MediaItem::mediaId) == songs.map(Song::id)
            }, owner)
        }
        coVerify(exactly = 0) { Database.awaitWriteBatch<Unit>(1, any()) }
        coVerify(exactly = 0) { MyDownloadHelper.addDownloadInBatch(any(), any(), any()) }
    }
}
