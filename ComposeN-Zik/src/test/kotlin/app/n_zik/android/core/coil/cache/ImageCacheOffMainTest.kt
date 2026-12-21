package app.n_zik.android.core.coil.cache

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import app.n_zik.android.feature.settings.components.data.cleanup.runStorageCleanupOffMain
import app.n_zik.android.core.coil.artwork.size

class ImageCacheOffMainTest {

    // Bridge the suspend operation to the synchronous JUnit test.
    @Test
    fun `runStorageCleanupOffMain runs the purge exactly once off the caller thread`() = runBlocking {
        val callerThread = Thread.currentThread()
        val threads = mutableListOf<Thread>()

        runStorageCleanupOffMain { threads += Thread.currentThread() }

        assertEquals(1, threads.size)
        assertNotEquals(callerThread, threads.single())
    }

    // Bridge the suspend operation to the synchronous JUnit test.
    @Test
    fun `runStorageCleanupOffMain returns only after the purge has finished`() = runBlocking {
        var finished = false

        runStorageCleanupOffMain {
            delay(10)
            finished = true
        }

        assertEquals(true, finished)
    }
}
