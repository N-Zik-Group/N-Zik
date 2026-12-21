package app.n_zik.android.playback.services.cache

import android.app.Application
import androidx.media3.common.C
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.core.net.toUri
import app.n_zik.android.playback.services.streaming.PlaybackAudioSource
import app.n_zik.android.playback.services.streaming.PlaybackAudioSourceInfo
import app.n_zik.android.playback.services.streaming.PlaybackRendition
import app.n_zik.android.playback.services.streaming.PlaybackSourceType
import app.n_zik.android.playback.services.streaming.formatFromRepresentation
import app.n_zik.android.playback.services.streaming.prepareSupersededSlotRetirement
import app.n_zik.android.playback.services.streaming.selectCompleteStreamingPlayback
import app.n_zik.android.playback.services.streaming.storeStreamingRendition
import app.n_zik.android.playback.services.streaming.streamingRendition
import app.n_zik.android.core.media.options.AudioQualityFormat
import java.io.IOException
import io.mockk.every
import io.mockk.mockk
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
            var opened: PlaybackAudioSourceInfo? = null
            val source = offlineSource(cache) { opened = it }
            try {
                assertEquals(5L, source.open(spec))
                assertTrue(StreamingCacheReaders.isReading(cache, key))
                val bytes = ByteArray(5)
                assertEquals(bytes.size, source.read(bytes, 0, bytes.size))
                assertArrayEquals("audio".encodeToByteArray(), bytes)
                val format = checkNotNull(opened?.format)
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
            assertNull(selectCompleteStreamingPlayback(cache, spec, key, null, quality, "LOW", false, factory(cache)))
            var opened: PlaybackAudioSourceInfo? = null
            val source = offlineSource(cache) { opened = it }
            try {
                assertEquals(5L, source.open(spec))
                assertEquals(PlaybackSourceType.Cached, opened?.type)
                assertEquals(251, opened?.format?.itag)
                source.close()
                cache.storeStreamingRendition(key, PlaybackRendition(low, "LOW", checkNotNull(formatFromRepresentation(key, low))))
                assertThrows(IOException::class.java) { source.open(spec.subrange(2)) }
                assertFalse(StreamingCacheReaders.isReading(cache, key))
            } finally {
                source.close()
            }
        }
    }

    @Test
    fun `technical cache fields survive a metadata refresh only for the same rendition`() {
        withCache { cache ->
            val key = "measured"
            val first = "251|audio/webm|5|100"
            val next = "140|audio/mp4|5|101"
            val known = checkNotNull(formatFromRepresentation(key, first)).copy(
                loudnessDb = -3f, perceptualLoudnessDb = -8f, audioChannels = 2,
            )
            cache.storeStreamingRendition(key, PlaybackRendition(first, "HIGH", known))
            cache.storeStreamingRendition(
                key, PlaybackRendition(first, "HIGH", checkNotNull(formatFromRepresentation(key, first))),
            )
            assertEquals(known, cache.streamingRendition(key)?.format)

            val replacement = checkNotNull(formatFromRepresentation(key, next))
            cache.storeStreamingRendition(key, PlaybackRendition(next, "HIGH", replacement))
            assertEquals(replacement, cache.streamingRendition(key)?.format)
        }
    }

    @Test
    fun `rejected initial open reads a complete cached copy of another quality through its own lease`() {
        withCache { cache ->
            val spec = track("other-quality")
            val key = checkNotNull(spec.key)
            val high = "251|audio/webm|5|100"
            cache.storeStreamingRendition(key, PlaybackRendition(high, "HIGH", checkNotNull(formatFromRepresentation(key, high))))
            addSpan(cache, key, position = 0)
            val quality = PlaybackAudioSource.Quality(AudioQualityFormat.Low, false)
            val rejected = mockk<DataSource>(relaxed = true) {
                every { open(any()) } throws HttpDataSource.InvalidResponseCodeException(
                    404, null, null, emptyMap(), spec, ByteArray(0),
                )
            }
            var opened: PlaybackAudioSourceInfo? = null
            val source = PlaybackAudioSource({ opened = it }) { request, pin ->
                val complete = selectCompleteStreamingPlayback(cache, request, key, pin, quality, "LOW", false, factory(cache))
                complete ?: PlaybackAudioSource.Selection(
                    rejected, request, key, "new", quality = quality,
                    completeCacheFallback = {
                        selectCompleteStreamingPlayback(cache, request, key, pin, quality, "LOW", true, factory(cache))
                    },
                )
            }
            try {
                assertEquals(5L, source.open(spec))
                assertTrue(StreamingCacheReaders.isReading(cache, key))
                val bytes = ByteArray(5)
                assertEquals(bytes.size, source.read(bytes, 0, bytes.size))
                assertArrayEquals("audio".encodeToByteArray(), bytes)
                assertEquals(PlaybackSourceType.Cached, opened?.type)
                assertEquals(251, opened?.format?.itag)
            } finally {
                source.close()
            }
            assertFalse(StreamingCacheReaders.isReading(cache, key))
            assertTrue(cache.hasCompleteStreamingEntry(key))
        }
    }

    @Test
    fun `legacy partial spans survive a rejected or short read and retire after a complete replacement`() {
        withCache { cache ->
            val spec = track("legacy-partial")
            val key = checkNotNull(spec.key)
            setLength(cache, key, 10)
            addSpan(cache, key, position = 0)
            val replacement = "251|audio/webm|6|100"
            val newRendition = PlaybackRendition(replacement, "HIGH", checkNotNull(formatFromRepresentation(key, replacement)))
            val failed = mockk<DataSource>(relaxed = true) {
                every { open(any()) } throws HttpDataSource.InvalidResponseCodeException(
                    410, null, null, emptyMap(), spec, ByteArray(0),
                )
            }
            val sources = listOf(failed, ByteArrayDataSource(ByteArray(5)), ByteArrayDataSource(ByteArray(6)))
            for ((index, upstream) in sources.withIndex()) {
                val source = PlaybackAudioSource { request, _ ->
                    PlaybackAudioSource.Selection(
                        upstream, request, key, replacement,
                        onFullRenditionRead = prepareSupersededSlotRetirement(cache, key, newRendition),
                        renditionLength = 6L,
                    )
                }
                try {
                    if (index == 0) {
                        assertThrows(IOException::class.java) { source.open(spec) }
                    } else {
                        source.open(spec)
                        val bytes = ByteArray(6)
                        assertEquals(index + 4, source.read(bytes, 0, bytes.size))
                        assertEquals(C.RESULT_END_OF_INPUT, source.read(bytes, 0, bytes.size))
                    }
                } finally {
                    source.close()
                }
                if (index < 2) {
                    assertEquals(5L, cache.getCachedBytes(key, 0L, 10L))
                    assertNull(cache.streamingRendition(key))
                }
            }
            assertEquals(0L, cache.getCachedBytes(key, 0L, 10L))
            assertEquals(replacement, cache.streamingRendition(key)?.identity)
        }
    }

    private fun offlineSource(cache: Cache, onOpened: (PlaybackAudioSourceInfo) -> Unit): PlaybackAudioSource {
        val factory = factory(cache)
        val quality = PlaybackAudioSource.Quality(AudioQualityFormat.Low, false)
        return PlaybackAudioSource(onOpened) { spec, pin ->
            selectCompleteStreamingPlayback(cache, spec, checkNotNull(spec.key), pin, quality, "LOW", true, factory)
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
