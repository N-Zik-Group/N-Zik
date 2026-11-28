package app.n_zik.android.components.dialog.tab

import app.n_zik.android.models.Song
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertThrows
import kotlinx.coroutines.CancellationException
import org.junit.jupiter.api.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

class DeleteSongFilesTest {

    private fun song(id: String) = Song(id = id, title = "t", durationText = null, thumbnailUrl = null)

    @Test
    fun `cache eviction is best effort but cancellation propagates`() {
        evictSongCache { throw IOException("cache busy") }
        assertThrows(CancellationException::class.java) {
            evictSongCache { throw CancellationException() }
        }
    }

    @Test
    fun `a removed MediaStore row alone does not confirm physical deletion`() {
        assertThrows(LocalSongDeletionException::class.java) {
            confirmLocalSongDeletion(deleteMediaRow = { 1 }, isFileAbsent = { false })
        }
    }

    @Test
    fun `an absent file alone does not confirm the requested MediaStore deletion`() {
        assertThrows(LocalSongDeletionException::class.java) {
            confirmLocalSongDeletion(deleteMediaRow = { 0 }, isFileAbsent = { true })
        }
    }

    @Test
    fun `confirmed media deletion requires one removed row and an absent file`() {
        confirmLocalSongDeletion(deleteMediaRow = { 1 }, isFileAbsent = { true })
    }

    @Test
    fun `MediaStore permission denial propagates to the caller`() {
        assertThrows(SecurityException::class.java) {
            confirmLocalSongDeletion(deleteMediaRow = { throw SecurityException() }, isFileAbsent = { true })
        }
    }

    @Test
    fun `local song file deletion runs off the calling thread`() = runBlocking {
        val callerThread = Thread.currentThread()
        val deleteThreads = CopyOnWriteArrayList<Thread>()

        deleteSongFiles(song("local:42")) { deleteThreads += Thread.currentThread() }

        assertEquals(1, deleteThreads.size, "delete must be called exactly once")
        assertNotEquals(callerThread, deleteThreads.single(), "delete must not run on the caller (Main) thread")
    }

    @Test
    fun `non local song never touches files`() = runBlocking {
        val calls = CopyOnWriteArrayList<Song>()

        deleteSongFiles(song("dQw4w9WgXcQ")) { calls += it }

        assertTrue(calls.isEmpty(), "delete must not be called for a non local song")
    }
}
