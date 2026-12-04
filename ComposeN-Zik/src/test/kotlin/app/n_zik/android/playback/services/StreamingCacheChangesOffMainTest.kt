package app.n_zik.android.playback.services

import android.app.Application
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.core.net.toUri
import app.n_zik.android.enums.AudioQualityFormat
import java.io.IOException
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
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
            assertFalse(cache.hasCompleteStreamingEntry("song"))

            addSpan(cache, "song", position = 5)
            val complete = withTimeout(5_000) { changes.state.filterNotNull().first { it.revision > partial.revision } }
            assertEquals(10L, complete.bytes)
            assertTrue(cache.hasCompleteStreamingEntry("song"))

            synchronized(cache) { addSpan(cache, "next", position = 0) }
            val evicted = withTimeout(5_000) { changes.state.filterNotNull().first { it.revision > complete.revision } }
            assertEquals(complete.bytes, evicted.bytes)
            assertFalse(cache.hasCompleteStreamingEntry("song"))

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

    @Test
    fun `missing gapped truncated and unknown length files do not qualify`() {
        withCache { cache ->
            addSpan(cache, "unknown", position = 0)
            addSpan(cache, "gap", position = 0)
            addSpan(cache, "gap", position = 7)
            setLength(cache, "gap", 12)
            addSpan(cache, "truncated", position = 0)
            setLength(cache, "truncated", 5)
            requireNotNull(cache.getCachedSpans("truncated").first().file).writeText("a")
            addSpan(cache, "missing", position = 0)
            setLength(cache, "missing", 5)
            assertTrue(requireNotNull(cache.getCachedSpans("missing").first().file).delete())
            for (id in listOf("unknown", "gap", "truncated", "missing")) {
                assertFalse(cache.hasCompleteStreamingEntry(id))
            }
            assertEquals(2, cache.getCachedSpans("gap").size)
            assertEquals(1, cache.getCachedSpans("unknown").size)
        }
    }

    @Test
    fun `offline opens real legacy audio and seek rejects a new cached length`() {
        withCache { cache ->
            val key = "legacy"
            setLength(cache, key, 5)
            addSpan(cache, key, position = 0)
            val spec = track(key)
            val source = offlineSource(cache)
            try {
                assertEquals(5L, source.open(spec))
                assertTrue(StreamingCacheReaders.isReading(cache, key))
                val bytes = ByteArray(5)
                assertEquals(bytes.size, source.read(bytes, 0, bytes.size))
                assertArrayEquals("audio".encodeToByteArray(), bytes)
                val format = checkNotNull(playbackAudioSourceInfo(key)?.format)
                assertEquals(5L, format.contentLength)
                assertNull(format.mimeType)
                assertNull(format.codecs)
                source.close()
                assertFalse(StreamingCacheReaders.isReading(cache, key))

                assertEquals(3L, source.open(spec.subrange(2)))
                source.close()
                setLength(cache, key, 10)
                addSpan(cache, key, position = 5)
                assertTrue(cache.hasCompleteStreamingEntry(key))
                assertThrows(IOException::class.java) { source.open(spec.subrange(2)) }
                assertFalse(StreamingCacheReaders.isReading(cache, key))
            } finally {
                source.close()
            }
        }
    }

    @Test
    fun `modern cache keeps its rendition and respects online quality and pinned seeks`() {
        withCache { cache ->
            val key = "modern"
            val high = "251|audio/webm|5|100"
            val low = "250|audio/webm|5|100"
            cache.storeStreamingRendition(key, PlaybackRendition(high, "HIGH", checkNotNull(formatFromRepresentation(key, high))))
            addSpan(cache, key, position = 0)
            assertTrue(cache.hasCompleteStreamingEntry(key))
            val spec = track(key)
            val quality = PlaybackAudioSource.Quality(AudioQualityFormat.Low, false)
            assertNull(selectCompleteStreamingPlayback(cache, spec, key, null, quality, "LOW", false, factory(cache), true))
            val source = offlineSource(cache)
            try {
                assertEquals(5L, source.open(spec))
                assertEquals(251, playbackAudioSourceInfo(key)?.format?.itag)
                source.close()
                cache.storeStreamingRendition(key, PlaybackRendition(low, "LOW", checkNotNull(formatFromRepresentation(key, low))))
                assertThrows(IOException::class.java) { source.open(spec.subrange(2)) }
                assertFalse(StreamingCacheReaders.isReading(cache, key))
            } finally {
                source.close()
            }
        }
    }

    private fun offlineSource(cache: Cache): PlaybackAudioSource {
        val factory = factory(cache)
        val quality = PlaybackAudioSource.Quality(AudioQualityFormat.Low, false)
        return PlaybackAudioSource { spec, pin ->
            selectCompleteStreamingPlayback(cache, spec, checkNotNull(spec.key), pin, quality, "LOW", true, factory, true)
                ?: throw IOException("The pinned cache entry is unavailable")
        }
    }

    private fun factory(cache: Cache) = CacheDataSource.Factory().setCache(cache).setCacheWriteDataSinkFactory(null)

    private fun track(key: String) = DataSpec.Builder().setKey(key).setUri("https://example.test/track".toUri()).build()

    private fun setLength(cache: Cache, key: String, length: Long) {
        cache.applyContentMetadataMutations(key, ContentMetadataMutations().also {
            ContentMetadataMutations.setContentLength(it, length)
        })
    }

    private fun withCache(test: (SimpleCache) -> Unit) {
        StandaloneDatabaseProvider(RuntimeEnvironment.getApplication()).use { database ->
            val cache = SimpleCache(temporary.newFolder(), NoOpCacheEvictor(), database)
            try {
                test(cache)
            } finally {
                cache.release()
            }
        }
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
