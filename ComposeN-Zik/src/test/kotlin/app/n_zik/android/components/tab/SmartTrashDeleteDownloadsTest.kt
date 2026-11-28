package app.n_zik.android.components.tab

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.datasource.cache.Cache
import app.n_zik.android.models.Song
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.FormatTable
import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.utils.coroutines.NzikDispatchers
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SmartTrashDeleteDownloadsTest {

    private val callerThread = Thread.currentThread()
    private val owner = mockk<ProfileDownloadCommands>()

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun songs(count: Int) = (1..count).map {
        Song(id = "id_$it", title = "Song $it", durationText = null, thumbnailUrl = "https://img.example.com/a.jpg")
    }

    @Test
    fun `deleteDownloadsOffMain evicts both caches and removes the download off the caller thread`() = runBlocking {
        val cache = mockk<Cache>()
        val downloadCache = mockk<Cache>()
        val order = CopyOnWriteArrayList<String>()
        every { cache.removeResource(any()) } answers { order += "cache:${firstArg<String>()}" }
        every { downloadCache.removeResource(any()) } answers { order += "downloadCache:${firstArg<String>()}" }
        val context = mockk<Context>(relaxed = true)

        val formats = mockk<FormatTable>()
        coEvery { formats.deleteBySongId(any()) } coAnswers {
            order += "format:${firstArg<String>()}"
            1
        }
        val threads = CopyOnWriteArrayList<Thread>()
        mockkObject(MyDownloadHelper)
        coEvery { MyDownloadHelper.requestDownloadRemoval(any(), any(), owner) } coAnswers {
            order += "remove:${secondArg<MediaItem>().mediaId}"
            threads += Thread.currentThread()
        }
        mockkObject(Database)
        every { Database.formatTable } returns formats
        coEvery { Database.awaitWriteBatch<Unit>(any(), any()) } coAnswers {
            val ownsBatch = firstArg<Int>() == 1
            if (ownsBatch) order += "begin"
            secondArg<suspend Database.() -> Unit>().invoke(Database)
            if (ownsBatch) order += "end"
        }

        withContext(NzikDispatchers.DATA) {
            deleteDownloadsOffMain(songs(3), cache, downloadCache, context, owner)
        }

        assertEquals(
            listOf("begin") + songs(3).flatMap {
                listOf(
                    "cache:${it.id}", "downloadCache:${it.id}", "format:${it.id}", "remove:${it.id}",
                )
            } + "end",
            order,
        )
        assertEquals(3, threads.size)
        threads.forEach { assertNotEquals(callerThread, it) }
        verify(exactly = 3) { cache.removeResource(any()) }
        verify(exactly = 3) { downloadCache.removeResource(any()) }
        coVerify(exactly = 3) { MyDownloadHelper.requestDownloadRemoval(any(), any(), owner) }
    }

    @Test
    fun `an empty selection is a no-op`() = runBlocking {
        val cache = mockk<Cache>()
        val downloadCache = mockk<Cache>()
        val context = mockk<Context>(relaxed = true)
        mockkObject(MyDownloadHelper)
        mockkObject(Database)
        coEvery { Database.awaitWriteBatch<Unit>(any(), any()) } just Runs

        withContext(NzikDispatchers.DATA) {
            deleteDownloadsOffMain(emptyList(), cache, downloadCache, context, owner)
        }

        verify(exactly = 0) { cache.removeResource(any()) }
        verify(exactly = 0) { downloadCache.removeResource(any()) }
        coVerify(exactly = 0) { MyDownloadHelper.requestDownloadRemoval(any(), any(), owner) }
    }
}
