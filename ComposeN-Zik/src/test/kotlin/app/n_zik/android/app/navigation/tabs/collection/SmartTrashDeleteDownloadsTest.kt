package app.n_zik.android.app.navigation.tabs.collection

import android.content.Context
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.cleanup.ActiveDownloadCleanup
import app.n_zik.android.models.Song
import app.n_zik.android.core.coroutines.NzikDispatchers
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SmartTrashDeleteDownloadsTest {
    private val context = mockk<Context>()
    private val owner = mockk<ProfileDownloadCommands>()

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun song(id: String) = Song(id = id, title = id, durationText = null, thumbnailUrl = null)

    @Test
    fun `waits for the selected download cleanup to finish off the caller thread`() = runBlocking {
        val caller = Thread.currentThread()
        val requested = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<ActiveDownloadCleanup.Outcome>()
        mockkObject(ActiveDownloadCleanup)
        coEvery { ActiveDownloadCleanup.executeSelected(context, owner, setOf("selected"), any()) } coAnswers {
            assertNotEquals(caller, Thread.currentThread())
            requested.complete(Unit)
            finish.await()
        }
        val clean = async(NzikDispatchers.DATA) {
            deleteDownloadsOffMain(listOf(song("selected")), context, owner)
        }

        requested.await()
        assertFalse(clean.isCompleted)
        finish.complete(ActiveDownloadCleanup.Outcome.COMPLETED)
        clean.await()

        coVerify(exactly = 1) { ActiveDownloadCleanup.executeSelected(context, owner, setOf("selected"), any()) }
    }

    @Test
    fun `a rejected removal reports a failure`() = runBlocking {
        mockkObject(ActiveDownloadCleanup)
        coEvery { ActiveDownloadCleanup.executeSelected(context, owner, setOf("selected"), any()) } returns
            ActiveDownloadCleanup.Outcome.SKIPPED

        val result = runCatching { deleteDownloadsOffMain(listOf(song("selected")), context, owner) }

        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun `an empty selection is a no-op`() = runBlocking {
        mockkObject(ActiveDownloadCleanup)

        deleteDownloadsOffMain(emptyList(), context, owner)

        coVerify(exactly = 0) { ActiveDownloadCleanup.executeSelected(any(), any(), any(), any()) }
    }
}
