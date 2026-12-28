package app.n_zik.android.design.image

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.core.coroutines.NzikDispatchers

class ProfilePhotoWriteQueueTest {
    // A real dispatcher and blocking write reproduce completion after cancellation.
    @Test
    fun `removal waits for cancelled blocking save and cannot be undone by its completion`() = runBlocking {
        val file = Files.createTempFile("profile-photo", ".jpg").toFile()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val writer = launch(NzikDispatchers.DATA) {
            ProfilePhotoWriteQueue().save({ true }) {
                entered.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                file.writeText("late write")
                true
            }
        }
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val events = mutableListOf<String>()
            val removal = ProfilePhotoWriteQueue().remove(
                scope = this,
                previous = writer,
                invalidate = { events += "invalidate" },
                delete = { file.delete() },
                onRemoved = { events += "removed" },
            )
            assertTrue(writer.isCancelled)
            assertEquals(listOf("invalidate"), events)
            assertFalse(removal.isCompleted)
            release.countDown()
            removal.join()
            assertEquals(listOf("invalidate", "removed"), events)
            assertFalse(file.exists())
        } finally {
            release.countDown()
            writer.cancelAndJoin()
            file.delete()
        }
    }

    // Run the suspending queue with the same dispatcher contract as removal.
    @Test
    fun `superseded request cannot start a replacement`() = runBlocking {
        assertFalse(ProfilePhotoWriteQueue().save({ false }) { error("stale save") })
    }
}
