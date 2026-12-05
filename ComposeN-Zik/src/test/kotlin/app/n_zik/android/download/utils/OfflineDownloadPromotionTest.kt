package app.n_zik.android.download.utils

import java.io.File

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import com.metrolist.innertubex.extraction.AudioQuality
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.enums.DownloadQualityFormat
import app.n_zik.android.playback.services.PlaybackRendition
import app.n_zik.android.playback.services.StreamingCacheReaders
import app.n_zik.android.playback.services.formatFromRepresentation
import app.n_zik.android.playback.services.selectPromotionSource
import app.n_zik.android.playback.services.storeStreamingRendition

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OfflineDownloadPromotionTest {
    @Rule @JvmField val folder = TemporaryFolder()

    @Test
    fun `persisted completion survives a leftover stage marker and removes only its owned download`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val provider = StandaloneDatabaseProvider(context)
        val streamingDir = folder.newFolder("streaming")
        val downloadsDir = folder.newFolder("downloads")
        val publishedRequest = request()
        val abandoned = request(token = OTHER_TOKEN)
        withCache(streamingDir, provider) { streaming ->
            seed(streaming, "HIGH", AUDIO)
            withCache(downloadsDir, provider) { downloads ->
                val index = index(provider, downloads)
                assertTrue(promote(streaming, downloads, index, publishedRequest))
                assertFalse(promote(streaming, downloads, index, abandoned))
                assertEquals(AUDIO.size.toLong(), downloads.cacheSpace)
                val metadata = downloads.getContentMetadata(publishedRequest.cacheKey)
                assertEquals(0L, metadata.get(OFFLINE_DOWNLOAD_STAGE_KEY, 0L))
                assertEquals(1L, metadata.get(DOWNLOAD_CACHED_CLEANUP_KEY, 0L))
                // Simulate process exit after the index commit and before the marker was cleared.
                for (key in listOf(publishedRequest.cacheKey, abandoned.cacheKey)) {
                    downloads.applyContentMetadataMutations(key, ContentMetadataMutations().set(OFFLINE_DOWNLOAD_STAGE_KEY, 1L))
                }
                write(downloads, abandoned.cacheKey, AUDIO)
            }
        }

        withCache(streamingDir, provider) { streaming ->
            withCache(downloadsDir, provider) { downloads ->
                val index = index(provider, downloads)
                index.setDownloadingStatesToQueued()
                for (key in listOf(publishedRequest.cacheKey, abandoned.cacheKey)) {
                    checkNotNull(StreamingCacheReaders.reserveRetiredIdle(downloads, key)).use {
                        downloads.removeUnreferencedDownloadKey(index, key) { true }
                    }
                }
                val published = checkNotNull(index.getDownload(SONG_ID))
                assertEquals(Download.STATE_COMPLETED, published.state)
                assertEquals(publishedRequest, published.request)
                assertEquals(100f, published.percentDownloaded, 0f)
                assertArrayEquals(AUDIO, bytes(downloads, publishedRequest.cacheKey))
                assertTrue(downloads.getCachedSpans(abandoned.cacheKey).isEmpty())

                DefaultDownloaderFactory(CacheDataSource.Factory().setCache(downloads), Runnable::run)
                    .createDownloader(published.request).remove()
                index.removeDownload(SONG_ID)
                assertEquals(0L, downloads.cacheSpace)
                assertArrayEquals(AUDIO, bytes(streaming, SONG_ID))
            }
        }
    }

    @Test
    fun `Low Cached bytes cannot satisfy a High download and partial matches cannot publish`() = runTest {
        val provider = StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext<Context>())
        withCache(folder.newFolder("streaming"), provider) { streaming ->
            withCache(folder.newFolder("downloads"), provider) { downloads ->
                val index = index(provider, downloads)
                assertFalse(promote(streaming, downloads, index, request()))
                seed(streaming, "LOW", AUDIO)
                assertFalse(promote(streaming, downloads, index, request()))
                assertArrayEquals(AUDIO, bytes(streaming, SONG_ID))
                assertNull(index.getDownload(SONG_ID))

                streaming.removeResource(SONG_ID)
                val partial = AUDIO.copyOf(2)
                seed(streaming, "HIGH", partial)
                assertFalse(promote(streaming, downloads, index, request()))
                assertArrayEquals(partial, bytes(streaming, SONG_ID))
                assertNull(index.getDownload(SONG_ID))
                assertEquals(0L, downloads.cacheSpace)
            }
        }
    }

    @Test
    fun `a pause at the terminal claim and a full quota remove the destination and preserve the pinned source`() = runTest {
        val provider = StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext<Context>())
        val root = folder.newFolder("downloads").canonicalFile
        withCache(folder.newFolder("streaming"), provider) { streaming ->
            withCache(root, provider) { downloads ->
                seed(streaming, "HIGH", AUDIO)
                val index = index(provider, downloads)
                // The helper reads the canonical row before it stages a local copy.
                assertNull(index.getDownload(SONG_ID))
                val request = request()
                var paused = false
                assertFalse(promote(streaming, downloads, index, request, isOwnerCurrent = { !paused }) {
                    // The preliminary owner read passed. Pause wins before the transaction commits.
                    paused = true
                    assertNull(StreamingCacheReaders.reserveIdle(streaming, setOf(SONG_ID)))
                    !paused
                })
                assertNull(index.getDownload(SONG_ID))
                assertEquals(0L, downloads.cacheSpace)
                write(downloads, "existing", AUDIO)

                val quota = DownloadQuotaCache(downloads, AUDIO.size.toLong(), root)
                val failure = runCatching { promote(streaming, quota, index, request) }.exceptionOrNull()
                assertTrue(failure is Cache.CacheException)
                assertNull(index.getDownload(SONG_ID))
                assertTrue(downloads.getCachedSpans(request.cacheKey).isEmpty())
                assertArrayEquals(AUDIO, bytes(streaming, SONG_ID))
                assertArrayEquals(AUDIO, bytes(downloads, "existing"))
            }
        }
    }

    @Test
    fun `a mixed collection only publishes its complete High rendition`() = runTest {
        val provider = StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext<Context>())
        val high = request()
        val low = request(songId = "lmnopqrstuv")
        val partial = request(songId = "wxyz0123456")
        val partialBytes = AUDIO.copyOf(2)
        withCache(folder.newFolder("streaming"), provider) { streaming ->
            seed(streaming, "HIGH", AUDIO, high.id)
            seed(streaming, "LOW", AUDIO, low.id)
            seed(streaming, "HIGH", partialBytes, partial.id)
            withCache(folder.newFolder("downloads"), provider) { downloads ->
                val index = index(provider, downloads)
                val copied = listOf(low, high, partial).filter { promote(streaming, downloads, index, it) }

                assertEquals(listOf(high), copied)
                assertEquals(Download.STATE_COMPLETED, index.getDownload(high.id)?.state)
                assertNull(index.getDownload(low.id))
                assertNull(index.getDownload(partial.id))
                assertEquals(AUDIO.size.toLong(), downloads.cacheSpace)
                assertArrayEquals(AUDIO, bytes(downloads, high.cacheKey))
                assertArrayEquals(AUDIO, bytes(streaming, low.id))
                assertArrayEquals(partialBytes, bytes(streaming, partial.id))
            }
        }
    }

    private suspend fun promote(
        streaming: Cache,
        downloads: Cache,
        index: DownloadAttemptIndex,
        request: DownloadRequest,
        isOwnerCurrent: () -> Boolean = { true },
        claim: () -> Boolean = { true },
    ): Boolean {
        var rendition: PlaybackRendition? = null
        val source = selectPromotionSource(streaming, request.id, "HIGH", onOpened = { rendition = it }) { true }
            ?: return false
        try {
            source.open(DataSpec.Builder().setUri(Uri.EMPTY).build())
            return copyOfflineDownload(downloads, request, source, checkNotNull(rendition), { true }, { true }) {
                    download, onPublished ->
                if (index.publishOfflineCopy(download, isOwnerCurrent, claim)) onPublished()
            }
        } finally {
            source.close()
        }
    }

    private fun seed(cache: Cache, quality: String, audio: ByteArray, songId: String = SONG_ID) {
        write(cache, songId, audio)
        val identity = "251|audio/webm|${AUDIO.size}|444"
        cache.storeStreamingRendition(songId, PlaybackRendition(identity, quality, checkNotNull(formatFromRepresentation(songId, identity))))
    }

    private fun write(cache: Cache, key: String, audio: ByteArray) {
        val length = audio.size.toLong()
        val hole = cache.startReadWrite(key, 0L, length)
        try {
            val span = cache.startFile(key, 0L, length)
            span.writeBytes(audio)
            cache.commitFile(span, length)
        } finally {
            cache.releaseHoleSpan(hole)
        }
    }

    private fun bytes(cache: Cache, key: String): ByteArray =
        checkNotNull(cache.getCachedSpans(key).single().file).readBytes()

    private fun index(provider: StandaloneDatabaseProvider, cache: Cache): DownloadAttemptIndex =
        DownloadAttemptIndex(DefaultDownloadIndex(provider), provider, cache) { true }

    private fun request(token: String = TOKEN, songId: String = SONG_ID): DownloadRequest =
        DownloadRequest.Builder(songId, Uri.parse("https://example.test/unused"))
            .setCustomCacheKey(downloadAttemptCacheKey(songId, token))
            .setData(encodeDownloadDisplayName("Track", token, DownloadQualityFormat.High, AudioQuality.HIGH))
            .build()

    private inline fun withCache(root: File, provider: StandaloneDatabaseProvider, test: (Cache) -> Unit) {
        val cache = SimpleCache(root, NoOpCacheEvictor(), provider)
        try {
            test(cache)
        } finally {
            cache.release()
        }
    }

    private companion object {
        const val SONG_ID = "abcdefghijk"
        const val TOKEN = "12345678-1234-1234-1234-123456789abc"
        const val OTHER_TOKEN = "87654321-4321-4321-4321-123456789abc"
        val AUDIO = byteArrayOf(1, 2, 3, 4)
    }
}
