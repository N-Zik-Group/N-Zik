package app.n_zik.android.playback.services

import android.app.Application
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class StreamingCacheChangesOffMainTest {
    @get:Rule val temporary = TemporaryFolder()

    // The synchronous Robolectric test waits for real cache work on the data dispatcher.
    @Test
    fun `real spans update bytes off main and an eviction invalidates membership at the same size`() = runBlocking {
        val database = StandaloneDatabaseProvider(RuntimeEnvironment.getApplication())
        val changes = StreamingCacheChanges()
        val cache = SimpleCache(temporary.newFolder(), changes.evictor(LeastRecentlyUsedCacheEvictor(10)), database)
        val cacheWithThreadCheck = object : Cache by cache {
            override fun getCacheSpace(): Long {
                assertTrue(Thread.currentThread().name.startsWith("DefaultDispatcher-worker-"))
                return cache.cacheSpace
            }
        }
        try {
            changes.observe(cacheWithThreadCheck, this)
            val initial = withTimeout(5_000) { changes.state.filterNotNull().first() }
            assertEquals(0L, initial.bytes)

            cache.applyContentMetadataMutations("song", ContentMetadataMutations().also {
                ContentMetadataMutations.setContentLength(it, 10)
            })
            addSpan(cache, "song", position = 0)
            val partial = withTimeout(5_000) { changes.state.filterNotNull().first { it.revision > initial.revision } }
            assertEquals(5L, partial.bytes)
            assertFalse(cache.hasCachedStream("song", 10))

            addSpan(cache, "song", position = 5)
            val complete = withTimeout(5_000) { changes.state.filterNotNull().first { it.revision > partial.revision } }
            assertEquals(10L, complete.bytes)
            assertTrue(cache.hasCachedStream("song", 10))

            synchronized(cache) { addSpan(cache, "next", position = 0) }
            val evicted = withTimeout(5_000) { changes.state.filterNotNull().first { it.revision > complete.revision } }
            assertEquals(complete.bytes, evicted.bytes)
            assertFalse(cache.hasCachedStream("song", 10))

            cache.removeResource("song")
            cache.removeResource("next")
            val cleared = withTimeout(5_000) { changes.state.filterNotNull().first { it.revision > evicted.revision } }
            assertEquals(0L, cleared.bytes)
        } finally {
            synchronized(cacheWithThreadCheck) { changes.close() }
            cache.release()
            database.close()
        }
        assertNull(changes.state.value)
    }

    private fun addSpan(cache: SimpleCache, key: String, position: Long) {
        val hole = cache.startReadWrite(key, position, 5)
        try {
            val file = cache.startFile(key, position, 5)
            file.writeText("audio")
            cache.commitFile(file, 5)
        } finally {
            cache.releaseHoleSpan(hole)
        }
    }
}
