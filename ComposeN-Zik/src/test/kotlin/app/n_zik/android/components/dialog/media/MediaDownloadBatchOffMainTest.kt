package app.n_zik.android.components.dialog.media

import android.content.Context
import androidx.media3.common.MediaItem
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.FormatTable
import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.models.Song
import app.n_zik.android.utils.coroutines.NzikDispatchers
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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

        withContext(NzikDispatchers.DATA) { runAdmittedDownloadBatch(context, songs, owner) }

        assertEquals(listOf("accepted", "rejected"), requests)
        coVerify(exactly = 0) { formats.deleteBySongId(any()) }
    }
}
