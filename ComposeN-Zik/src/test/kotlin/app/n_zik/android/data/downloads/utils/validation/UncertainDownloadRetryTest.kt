package app.n_zik.android.data.downloads.utils.validation

import app.n_zik.android.data.downloads.utils.cache.UncertainDownloadCopies
import app.n_zik.android.data.downloads.utils.cache.recoverAbandonedDownloads
import app.n_zik.android.data.downloads.utils.cache.uncertainOwner
import app.n_zik.android.data.downloads.utils.progress.DownloadProgressTracker
import app.n_zik.android.data.downloads.utils.startup.hasOwnedAttemptKey
import app.n_zik.android.data.downloads.utils.submission.DOWNLOAD_UNCERTAIN_LENGTH
import app.n_zik.android.data.downloads.utils.submission.DownloadAttemptIndex
import app.n_zik.android.data.downloads.utils.submission.DownloadCommandLedger
import app.n_zik.android.data.downloads.utils.submission.UNCERTAIN_DOWNLOAD_OWNER
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.data.downloads.utils.submission.canAutoDownloadInState
import app.n_zik.android.data.downloads.utils.submission.retryUncertainDownload
import app.n_zik.android.data.downloads.utils.submission.unavailableBatchDownloadIds
import app.n_zik.android.data.downloads.utils.submission.withCacheKey

import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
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

import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.streaming.playbackDownloadLength
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.manager.DownloadManagerBinding
import app.n_zik.android.data.downloads.utils.manager.download
import app.n_zik.android.data.downloads.utils.manager.removeDownload

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UncertainDownloadRetryTest : DownloadRevalidationFixture() {
    @Test
    fun `missing marker forgets only the explicitly cleared storage owner`() = runTest {
        val owner = requireNotNull(ProfileDownloadCommands.capture(context))
        val id = "shared"
        setupCacheWithSpan(id)
        val copies = UncertainDownloadCopies()
        copies.track(owner.owner, id, id)
        copies.track(ProfileStorageIdentity("other", "1"), id, id)
        cache.applyContentMetadataMutations(id, ContentMetadataMutations().set(UNCERTAIN_DOWNLOAD_OWNER, id))
        cache.removeResource(id)
        cache.applyContentMetadataMutations(id, ContentMetadataMutations().remove(UNCERTAIN_DOWNLOAD_OWNER))
        assertNull(cache.uncertainOwner(id))
        copies.checkReplacement(context, owner, mockk(), cache, this, id) { false }
        testScheduler.runCurrent()
        assertEquals(1, copies.pendingTrackCount)
        copies.track(owner.owner, id, id)
        assertEquals(2, copies.pendingTrackCount)
    }

    @Test
    fun `superseded retry reads index outside caller and monitor then releases both keys`() = runTest {
        val id = "ABXtWqmArUY"
        val key = "attempt:$id"
        val file = setupCacheWithSpan(key)
        val helper = MyDownloadHelper
        helper.downloadCache = cache
        val request = download(id, Download.STATE_COMPLETED).request.withCacheKey(key)
        val original = Download(request, Download.STATE_COMPLETED, 0L, 0L, -1L, 0, 0)
        val retry = Download(request, Download.STATE_STOPPED, 0L, 0L, -1L, DOWNLOAD_UNCERTAIN_LENGTH, 0)
        helper.downloads.value = mapOf(id to retry)
        val manager = mockk<DownloadManager>(relaxed = true)
        val caller = Thread.currentThread()
        val owner = requireNotNull(ProfileDownloadCommands.capture(context))
        val ledger = DownloadCommandLedger(helper, this)
        var reads = 0
        every { manager.downloadIndex.getDownload(id) } answers {
            assertFalse(Thread.currentThread() === caller)
            assertTrue(Thread.currentThread().name.startsWith("DefaultDispatcher-worker"))
            assertFalse(Thread.holdsLock(helper))
            assertTrue(StreamingCacheReaders.isReserved(cache, key))
            if (++reads == 1) assertTrue(ledger.reserveDownloadAdd(owner, id, "newer", false))
            original
        }
        assertNull(request.retryUncertainDownload(helper, retry, manager, cache) {
            !ledger.hasActiveCommand(id)
        })
        assertTrue(reads > 0)
        assertFalse(cache.getContentMetadata(key).contains(UNCERTAIN_DOWNLOAD_OWNER))
        assertTrue(ledger.hasActiveCommand(id))
        assertFalse(StreamingCacheReaders.isReserved(cache, key))
        assertFalse(StreamingCacheReaders.isReserved(cache, id))
        assertEquals(retry, helper.downloads.value[id])
        assertTrue(file.exists())
        verify(exactly = 0) { manager.removeDownload(any()) }
    }

    @Test
    fun `oversize is manual only and failed replacement survives until verified publication after restart`() = runTest {
        val id = "ABXtWqmArUY"
        val file = setupCacheWithSpan(id)
        val helper = MyDownloadHelper
        helper.downloadCache = cache
        val request = download(id, Download.STATE_COMPLETED).request.withCacheKey(id)
        val original = Download(request, Download.STATE_COMPLETED, 0L, 0L, 999L, 0, 0)
        val provider = StandaloneDatabaseProvider(context)
        val index = DownloadAttemptIndex(DefaultDownloadIndex(provider), provider, cache)
        index.putDownload(original)
        helper.downloads.value = mapOf(id to original)
        val manager = mockk<DownloadManager>(relaxed = true)
        every { manager.downloadIndex } returns index
        val ledger = DownloadCommandLedger(helper, this)
        val binding = DownloadManagerBinding(helper, this, ledger, DownloadProgressTracker())
        assertNull(cache.playbackDownloadLength(original))
        assertTrue(binding.revalidateCompletedDownloads(context, manager) { true }.isEmpty())
        val stopped = helper.downloads.value.getValue(id)
        assertEquals(DOWNLOAD_UNCERTAIN_LENGTH, stopped.stopReason)
        assertFalse(canAutoDownloadInState(stopped.state))
        val next = requireNotNull(request.retryUncertainDownload(helper, stopped, manager, cache) { true })
        val owner = requireNotNull(ProfileDownloadCommands.capture(context))
        index.putDownload(Download(next, Download.STATE_FAILED, 1L, 2L, 1000L, 0, Download.FAILURE_REASON_UNKNOWN))
        val restored = UncertainDownloadCopies()
        val reopened = DefaultDownloadIndex(provider)
        recoverAbandonedDownloads(context, owner, reopened, cache, this, { false }, restored)
        testScheduler.runCurrent()
        assertTrue(file.exists())
        index.putDownload(Download(next, Download.STATE_COMPLETED, 1L, 3L, 1000L, 0, 0))
        restored.checkReplacement(context, owner, reopened, cache, this, id) { false }
        testScheduler.runCurrent()
        assertTrue(file.exists())
        val replacement = commitSpan(next.cacheKey)
        val unmarked = commitSpan("historical")
        fun representation(value: String) {
            cache.applyContentMetadataMutations(next.cacheKey, ContentMetadataMutations().set(DOWNLOAD_REPRESENTATION_KEY, value))
        }
        for (invalid in listOf("251|audio/webm|999|123", "malformed")) {
            representation(invalid)
            restored.checkReplacement(context, owner, reopened, cache, this, id) { false }
            testScheduler.runCurrent()
            assertTrue(file.exists())
        }
        representation("251|audio/webm|1000|123")
        restored.checkReplacement(context, owner.copy(owner = owner.owner.copy(generation = "stale")), reopened, cache, this, id) { false }
        testScheduler.runCurrent()
        assertTrue(file.exists())
        val other = request.copyWithId("other")
        index.putDownload(Download(other, Download.STATE_COMPLETED, 1L, 3L, 1000L, 0, 0))
        restored.checkReplacement(context, owner, reopened, cache, this, id) { false }
        testScheduler.runCurrent()
        assertTrue(file.exists())
        index.removeDownload(other.id)
        val recovered = UncertainDownloadCopies()
        StreamingCacheReaders.pinUntilRetirement(cache, id).use {
            StreamingCacheReaders.acquire(cache, id).use {
                recoverAbandonedDownloads(context, owner, reopened, cache, this, { false }, recovered)
                assertEquals(1, recovered.pendingTrackCount)
                testScheduler.runCurrent()
                assertTrue(file.exists())
            }
            testScheduler.advanceTimeBy(1100L)
            assertTrue(file.exists())
        }
        testScheduler.advanceUntilIdle()
        assertEquals(0, recovered.pendingTrackCount)
        assertFalse(file.exists())
        assertTrue(replacement.exists())
        assertTrue(unmarked.exists())
        verify(exactly = 0) { manager.removeDownload(any()) }
    }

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
        suspend fun prepare() = request.retryUncertainDownload(helper, retry, manager, cache) { owner }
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
