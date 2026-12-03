package app.n_zik.android.download.utils

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.enums.DownloadQualityFormat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DownloadAttemptIndexTest {
    @Rule
    @JvmField
    val temp = TemporaryFolder()

    private lateinit var cache: SimpleCache
    private lateinit var index: DownloadAttemptIndex
    private var failRetirement = false
    private val id = "ABXtWqmArUU"
    private val uri = Uri.parse("https://example.test/track")
    private val old = DownloadRequest.Builder(id, uri).setCustomCacheKey(id).build()
    private val stage = DownloadRequest.Builder(id, uri)
        .setData(encodeDownloadDisplayName("Track", "12345678-1234-1234-1234-123456789abc", DownloadQualityFormat.High))
        .build().stageReplacement()

    @Before
    fun initialize() {
        val provider = StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext<Context>())
        cache = SimpleCache(temp.root, NoOpCacheEvictor(), provider)
        val wrappedCache = object : Cache by cache {
            override fun applyContentMetadataMutations(key: String, mutations: ContentMetadataMutations) {
                if (failRetirement && key == old.cacheKey) throw Cache.CacheException("Storage write failed")
                cache.applyContentMetadataMutations(key, mutations)
            }
        }
        index = DownloadAttemptIndex(DefaultDownloadIndex(provider), provider, wrappedCache)
        write(old.cacheKey, 8)
        index.putDownload(completed(old, 8))
        index.admit(stage, old) { true }
    }

    @After
    fun release() {
        if (::cache.isInitialized) cache.release()
    }

    @Test
    fun `incomplete High keeps Low playable and indexed`() {
        write(stage.cacheKey, 7)
        index.putDownload(completed(stage, 12))

        assertNull(index.finish(stage.id))
        assertEquals(Download.STATE_FAILED, index.getDownload(stage.id)?.state)
        assertEquals(old, index.getDownload(id)?.request)
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
        assertFalse(DownloadValidator.hasValidDownload(cache, stage.cacheKey, 12))
    }

    @Test
    fun `a verified High is published under the original ID before Low is retired`() {
        write(stage.cacheKey, 12)
        index.putDownload(completed(stage, 12))

        val published = checkNotNull(index.getDownload(id))
        assertEquals(id, published.request.id)
        assertEquals(stage.cacheKey, published.request.cacheKey)
        assertEquals(DownloadQualityFormat.High, downloadRequestQuality(published.request.data))
        assertEquals(12L, published.contentLength)
        assertNull(index.getDownload(stage.id))
        assertEquals(old.cacheKey, index.finish(stage.id)?.previousCacheKey)
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
        assertTrue(DownloadValidator.hasValidDownload(cache, published.request.cacheKey, 12))
    }

    @Test
    fun `a failed retirement write keeps the completed copy and rejects the stage`() {
        write(stage.cacheKey, 12)
        failRetirement = true

        index.putDownload(completed(stage, 12))

        assertNull(index.finish(stage.id))
        assertEquals(Download.STATE_FAILED, index.getDownload(stage.id)?.state)
        assertEquals(old, index.getDownload(id)?.request)
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
    }

    @Test
    fun `completion of a canceled stage keeps the logical copy`() {
        write(stage.cacheKey, 12)
        assertEquals(listOf(stage.id), index.cancelStagesFor(id))

        index.putDownload(completed(stage, 12))

        assertNull(index.finish(stage.id))
        assertEquals(Download.STATE_FAILED, index.getDownload(stage.id)?.state)
        assertEquals(old, index.getDownload(id)?.request)
    }

    @Test
    fun `both queued and stopped replacement stages are discarded by startup cleanup`() {
        val stopped = DownloadRequest.Builder("another-track", uri).setData(stage.data).build().stageReplacement()
        val manager = mockk<DownloadManager>(relaxed = true)
        every { manager.currentDownloads } returns listOf(
            Download(stage, Download.STATE_QUEUED, 0L, 0L, 12L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE),
            Download(stopped, Download.STATE_STOPPED, 0L, 0L, 12L, 1, Download.FAILURE_REASON_NONE),
        )

        MyDownloadHelper.wipeStuckDownloadsOnStart(manager)

        verify(exactly = 1) { manager.removeDownload(stage.id) }
        verify(exactly = 1) { manager.removeDownload(stopped.id) }
        verify(exactly = 0) { manager.removeDownload(id) }
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
    }

    private fun completed(request: DownloadRequest, length: Long) = Download(
        request, Download.STATE_COMPLETED, 0L, 0L, length, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
    )

    private fun write(key: String, size: Int) {
        val hole = cache.startReadWrite(key, 0, size.toLong())
        try {
            val file = cache.startFile(key, 0, size.toLong())
            file.writeBytes(ByteArray(size))
            cache.commitFile(file, size.toLong())
        } finally {
            cache.releaseHoleSpan(hole)
        }
    }
}
