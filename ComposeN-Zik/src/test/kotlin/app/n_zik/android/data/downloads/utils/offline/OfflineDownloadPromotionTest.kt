package app.n_zik.android.data.downloads.utils.offline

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

import app.n_zik.android.data.downloads.utils.cache.DownloadQuotaCache
import app.n_zik.android.data.downloads.utils.metadata.encodeDownloadDisplayName
import app.n_zik.android.data.downloads.utils.submission.DownloadAttemptIndex
import app.n_zik.android.data.downloads.utils.submission.OFFLINE_DOWNLOAD_RETIRED_KEY
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.data.downloads.utils.submission.downloadAttemptCacheKey
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.download.selectPromotionSource
import app.n_zik.android.playback.services.streaming.PlaybackRendition
import app.n_zik.android.playback.services.streaming.formatFromRepresentation
import app.n_zik.android.playback.services.streaming.storeStreamingRendition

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
        val failedRequest = request(token = FAILED_TOKEN)
        val failedBytes = byteArrayOf(9, 8)
        withCache(streamingDir, provider) { streaming ->
            seed(streaming, "HIGH", AUDIO)
            withCache(downloadsDir, provider) { downloads ->
                val index = index(provider, downloads)
                write(downloads, failedRequest.cacheKey, failedBytes)
                index.putDownload(failed(failedRequest))
                StreamingCacheReaders.pinUntilRetirement(downloads, failedRequest.cacheKey).use {
                    assertTrue(promote(streaming, downloads, index, publishedRequest))
                    assertNull(StreamingCacheReaders.reserveRetiredIdle(downloads, failedRequest.cacheKey))
                    assertArrayEquals(failedBytes, bytes(downloads, failedRequest.cacheKey))
                }
                assertEquals(1L, downloads.getContentMetadata(failedRequest.cacheKey).get(OFFLINE_DOWNLOAD_RETIRED_KEY, 0L))
                assertFalse(promote(streaming, downloads, index, abandoned))
                assertEquals((AUDIO.size + failedBytes.size).toLong(), downloads.cacheSpace)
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
                for (key in listOf(publishedRequest.cacheKey, abandoned.cacheKey, failedRequest.cacheKey)) {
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
                assertTrue(downloads.getCachedSpans(failedRequest.cacheKey).isEmpty())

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
                val failed = request(token = FAILED_TOKEN)
                val partial = AUDIO.copyOf(2)
                write(downloads, failed.cacheKey, partial)
                index.putDownload(failed(failed))
                val request = request()
                var paused = false
                assertFalse(promote(streaming, downloads, index, request, isOwnerCurrent = { !paused }) {
                    // The preliminary owner read passed. Pause wins before the transaction commits.
                    paused = true
                    assertNull(StreamingCacheReaders.reserveIdle(streaming, setOf(SONG_ID)))
                    !paused
                })
                assertEquals(Download.STATE_FAILED, index.getDownload(SONG_ID)?.state)
                assertArrayEquals(partial, bytes(downloads, failed.cacheKey))

                val quota = DownloadQuotaCache(downloads, AUDIO.size.toLong(), root)
                val failure = runCatching { promote(streaming, quota, index, request) }.exceptionOrNull()
                assertTrue(failure is Cache.CacheException)
                assertEquals(failed, index.getDownload(SONG_ID)?.request)
                assertTrue(downloads.getCachedSpans(request.cacheKey).isEmpty())
                assertArrayEquals(AUDIO, bytes(streaming, SONG_ID))
                assertArrayEquals(partial, bytes(downloads, failed.cacheKey))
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
                val previous = listOf(low, high, partial).associate { it.id to request(token = FAILED_TOKEN, songId = it.id) }
                for (row in previous.values) {
                    write(downloads, row.cacheKey, partialBytes)
                    index.putDownload(failed(row))
                }
                val copied = listOf(low, high, partial).filter { promote(streaming, downloads, index, it) }

                assertEquals(listOf(high), copied)
                assertEquals(Download.STATE_COMPLETED, index.getDownload(high.id)?.state)
                for (untouched in listOf(low, partial)) {
                    val previousRequest = previous.getValue(untouched.id)
                    assertEquals(Download.STATE_FAILED, index.getDownload(untouched.id)?.state)
                    assertEquals(previousRequest, index.getDownload(untouched.id)?.request)
                    assertArrayEquals(partialBytes, bytes(downloads, previousRequest.cacheKey))
                }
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
        val previousFailure = index.getDownload(request.id)?.takeIf { it.state == Download.STATE_FAILED }
        var rendition: PlaybackRendition? = null
        val source = selectPromotionSource(streaming, request.id, "HIGH", onOpened = { rendition = it }) { true }
            ?: return false
        try {
            source.open(DataSpec.Builder().setUri(Uri.EMPTY).build())
            return copyOfflineDownload(downloads, request, source, checkNotNull(rendition), { true }, { true }) {
                    download, onPublished ->
                if (index.publishOfflineCopy(download, isOwnerCurrent, previousFailure, claim)) onPublished()
            }
        } finally {
            source.close()
        }
    }

    private fun failed(request: DownloadRequest): Download =
        Download(request, Download.STATE_FAILED, 1L, 2L, AUDIO.size.toLong(), Download.STOP_REASON_NONE, Download.FAILURE_REASON_UNKNOWN)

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
        const val FAILED_TOKEN = "87654321-4321-4321-4321-123456789abd"
        val AUDIO = byteArrayOf(1, 2, 3, 4)
    }
}
