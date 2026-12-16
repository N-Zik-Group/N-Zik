package app.n_zik.android.download.utils

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.playback.services.StreamingCacheReaders
import app.n_zik.android.playback.services.playbackDownloadLength

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UncertainDownloadRetryTest : DownloadRevalidationFixture() {
    @Test
    fun `unknown custom length offers a fresh manual key only while the attempt is current and idle`() = runTest {
        val id = "ABXtWqmArUY"
        val key = "attempt:$id"
        val file = setupCacheWithSpan(key)
        val helper = MyDownloadHelper
        helper.downloadCache = cache
        val request = download(id, Download.STATE_COMPLETED).request.withCacheKey(key)
        val attempt = Download(request, Download.STATE_COMPLETED, 0L, 0L, -1L, 0, 0)
        helper.downloads.value = mapOf(id to attempt)
        val manager = mockk<DownloadManager>(relaxed = true)
        var current = attempt
        every { manager.downloadIndex.getDownload(id) } answers { current }
        val ledger = DownloadCommandLedger(helper, this)
        val binding = DownloadManagerBinding(helper, this, ledger, DownloadProgressTracker())
        var owner = true
        StreamingCacheReaders.acquire(cache, key).use {
            assertTrue(binding.revalidateCompletedDownloads(context, manager) { owner }.isEmpty())
            owner = false
        }
        testScheduler.runCurrent()
        assertEquals(attempt, helper.downloads.value[id])
        owner = true
        binding.revalidateCompletedDownloads(context, manager) { owner }
        val retry = helper.downloads.value.getValue(id)
        assertEquals(DOWNLOAD_UNCERTAIN_LENGTH, retry.stopReason)
        assertFalse(canAutoDownloadInState(retry.state))
        assertTrue(helper.downloads.value.unavailableBatchDownloadIds().isEmpty())
        fun prepare() = request.retryUncertainDownload(helper, retry, manager, cache) { owner }
        StreamingCacheReaders.acquire(cache, key).use { assertNull(prepare()) }
        current = download(id, Download.STATE_COMPLETED)
        assertNull(prepare())
        current = attempt
        val fresh = requireNotNull(prepare())
        assertTrue(fresh.hasOwnedAttemptKey())
        assertFalse(key == fresh.cacheKey)
        val metadata = ContentMetadataMutations()
        ContentMetadataMutations.setContentLength(metadata, 2000L)
        cache.applyContentMetadataMutations(key, metadata)
        assertTrue(requireNotNull(prepare()).cacheKey != key)
        assertEquals(retry, helper.downloads.value[id])
        ContentMetadataMutations.setContentLength(metadata, 1000L)
        cache.applyContentMetadataMutations(key, metadata)
        assertNull(prepare())
        assertEquals(attempt, helper.downloads.value[id])
        assertEquals(1000L, cache.playbackDownloadLength(attempt))
        verify(exactly = 0) { manager.removeDownload(any()) }
        assertEquals(1000L, file.length())
        assertEquals(0, helper.pendingStaleStartupCount.value)
    }
}
