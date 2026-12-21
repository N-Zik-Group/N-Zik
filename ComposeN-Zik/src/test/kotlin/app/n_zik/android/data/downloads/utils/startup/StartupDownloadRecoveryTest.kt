package app.n_zik.android.data.downloads.utils.startup

import app.n_zik.android.data.downloads.utils.progress.BatchDownloadProgress
import app.n_zik.android.data.downloads.utils.progress.DownloadProgressTracker
import app.n_zik.android.data.downloads.utils.submission.DownloadCommandLedger
import app.n_zik.android.data.downloads.utils.submission.unavailableBatchDownloadIds

import java.security.MessageDigest

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadProgress
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.maintenance.MaintenanceStateStore
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.sabr.SabrIntegrity
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.streaming.playbackDownloadLength
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.manager.DownloadManagerBinding
import app.n_zik.android.data.downloads.utils.manager.download
import app.n_zik.android.data.downloads.utils.manager.removeDownload
import app.n_zik.android.data.downloads.utils.validation.DownloadCorruptionRecovery
import app.n_zik.android.data.downloads.utils.validation.DownloadRevalidationFixture
import app.n_zik.android.data.downloads.utils.validation.DownloadValidator

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StartupDownloadRecoveryTest : DownloadRevalidationFixture() {
    private fun completeSpan(id: String) = Download(
        download(id, Download.STATE_COMPLETED).request, Download.STATE_COMPLETED, 0L, 0L, 1000L, 0, 0,
    )

    @Test
    fun `ready tracks bypass readers and later removals resume independently`() = runTest {
        val ledger = DownloadCommandLedger(MyDownloadHelper, this)
        val blocked = listOf("ABXtWqmArUY", "na47wMFfQCo").map { download(it, Download.STATE_COMPLETED) }
        val ids = blocked.map { it.request.id }
        MyDownloadHelper.downloads.value = blocked.associateBy { it.request.id }
        blocked.forEach { assertTrue(ledger.beginCheck(it)) }
        val offered = mutableListOf<String>()
        val batch = launch { ledger.forEachReady(ids + "ready", { it }) { offered.add(it) } }
        testScheduler.runCurrent()
        assertEquals(listOf("ready"), offered)
        ledger.holdCorruptRemoval(blocked.last()) {}
        MyDownloadHelper.downloads.value = MyDownloadHelper.downloads.value - ids.last()
        ledger.finishCheck(blocked.last(), retired = true)
        testScheduler.runCurrent()
        assertEquals(listOf("ready"), offered)
        ledger.releaseRestartReservation(blocked.last(), removed = true)
        testScheduler.runCurrent()
        assertEquals(listOf("ready", ids.last()), offered)
        ledger.finishCheck(blocked.first(), retired = false)
        batch.join()
        assertEquals(listOf("ready", ids.last()), offered)
    }

    @Test
    fun `notification cancellation prevents deferred submissions after a reader exits`() = runTest {
        val ledger = DownloadCommandLedger(MyDownloadHelper, this)
        val attempt = download("ABXtWqmArUY", Download.STATE_COMPLETED)
        val id = attempt.request.id
        MyDownloadHelper.downloads.value = mapOf(id to attempt)
        assertTrue(ledger.beginCheck(attempt))
        val progress = BatchDownloadProgress()
        val owner = mockk<ProfileDownloadCommands>()
        val batch = launch { ledger.forEachReady(listOf(id), { it }) { error("cancelled submission") } }
        progress.register(batch, owner, online = true)
        testScheduler.runCurrent()
        progress.cancel(owner)
        batch.join()
        assertTrue(batch.isCancelled)
        ledger.finishCheck(attempt, retired = true)
    }

    @Test
    fun `old skips and resets and offline finishes cannot change replacement progress`() {
        val progress = BatchDownloadProgress()
        val owner = mockk<ProfileDownloadCommands>()
        for (accepted in listOf(0, 1)) {
            val old = Job()
            progress.startBatchDownload(3)
            progress.register(old, owner, online = true)
            progress.startBatchDownload(5)
            progress.incrementBatchCompleted()
            progress.finish(old, accepted)
            val offline = Job()
            progress.register(offline, owner, online = false)
            progress.finish(offline, 0)
            assertEquals(5, progress.batchTotal)
            assertEquals(1, progress.batchCompleted)
            old.complete()
            offline.complete()
        }
    }

    @Test
    fun `a busy reader delays neither healthy metadata nor accounting for other removals`() = runTest {
        val busy = "ABXtWqmArUY"
        val missing = "ABXtWqmArUU"
        val healthy = "na47wMFfQCo"
        setupCacheWithSpan(busy).writeBytes(ByteArray(2))
        commitSpan(healthy)
        val helper = MyDownloadHelper
        helper.downloadCache = cache
        indexed = listOf(busy, missing, healthy).associateWith(::completeSpan)
        helper.downloads.value = indexed
        val manager = mockk<DownloadManager>(relaxed = true)
        every { manager.downloadIndex.getDownload(any()) } answers { indexed[firstArg<String>()] }
        val ledger = DownloadCommandLedger(helper, this)
        val binding = DownloadManagerBinding(helper, this, ledger, DownloadProgressTracker())
        try {
            StreamingCacheReaders.acquire(cache, busy).use {
                val scan = async { binding.revalidateCompletedDownloads(context, manager) { true } }
                testScheduler.runCurrent()
                assertTrue(scan.isCompleted)
                assertEquals(mapOf(indexed.getValue(healthy) to 1000L), scan.await())
                assertEquals(1, helper.pendingStaleStartupCount.value)
                assertEquals(missing, MaintenanceStateStore.readDownloadRevalidation(context)?.removedTracks?.single()?.mediaId)
                helper.pendingStaleStartupCount.value = 0
            }
            testScheduler.runCurrent()
            assertEquals(1, helper.pendingStaleStartupCount.value)
            assertEquals(2, MaintenanceStateStore.readDownloadRevalidation(context)?.removed)
        } finally {
            ledger.releaseCorruptRemovals()
        }
    }

    @Test
    fun `startup counts a concurrent observer retirement once after the reader exits`() = runTest {
        val id = "ABXtWqmArUY"
        setupCacheWithSpan(id).writeBytes(ByteArray(2))
        val helper = MyDownloadHelper
        helper.downloadCache = cache
        val attempt = download(id, Download.STATE_COMPLETED)
        helper.downloads.value = mapOf(id to attempt)
        val manager = mockk<DownloadManager>(relaxed = true)
        every { manager.downloadIndex.getDownload(id) } returns attempt
        val ledger = DownloadCommandLedger(helper, this)
        val binding = DownloadManagerBinding(helper, this, ledger, DownloadProgressTracker())
        DownloadCorruptionRecovery(helper, ledger).observe(cache, this, MutableStateFlow(manager)) { true }
        StreamingCacheReaders.acquire(cache, id).use {
            SabrIntegrity.reportMissingDownload(cache, id)
            testScheduler.runCurrent()
            assertEquals(attempt, ledger.recovering.value[id])
            binding.revalidateCompletedDownloads(context, manager) { true }
            assertEquals(0, helper.pendingStaleStartupCount.value)
        }
        testScheduler.runCurrent()
        verify(exactly = 1) { manager.removeDownload(id) }
        assertEquals(1, helper.pendingStaleStartupCount.value)
        assertEquals(id, MaintenanceStateStore.readDownloadRevalidation(context)?.removedTracks?.single()?.mediaId)
    }

    @Test
    fun `a legacy byte count corrected during a read prevents stale retirement`() = runTest {
        val id = "ABXtWqmArUY"
        setupCacheWithSpan(id)
        val request = download(id, Download.STATE_COMPLETED).request
        fun row(bytes: Long) = Download(
            request, Download.STATE_COMPLETED, 0L, 0L, -1L, 0, 0,
            DownloadProgress().apply { bytesDownloaded = bytes },
        )
        val attempt = row(1500L)
        val helper = MyDownloadHelper
        helper.downloadCache = cache
        helper.downloads.value = mapOf(id to attempt)
        val manager = mockk<DownloadManager>(relaxed = true)
        var current = attempt
        every { manager.downloadIndex.getDownload(id) } answers { current }
        val ledger = DownloadCommandLedger(helper, this)
        val binding = DownloadManagerBinding(helper, this, ledger, DownloadProgressTracker())
        StreamingCacheReaders.acquire(cache, id).use {
            binding.revalidateCompletedDownloads(context, manager) { true }
            assertEquals(attempt, ledger.recovering.value[id])
            current = row(1000L)
        }
        testScheduler.runCurrent()
        verify(exactly = 0) { manager.removeDownload(any()) }
        assertEquals(0, helper.pendingStaleStartupCount.value)
        assertEquals(attempt, helper.downloads.value[id])
    }

    @Test
    fun `unknown lengths use downloaded bytes only for a matching legacy key`() {
        val id = "ABXtWqmArUY"
        setupCacheWithSpan(id)
        val request = download(id, Download.STATE_COMPLETED).request
        val other = DownloadRequest.Builder("ABXtWqmArUU", request.uri).setCustomCacheKey(id).build()
        fun attempt(source: DownloadRequest) = Download(
            source, Download.STATE_COMPLETED, 0L, 0L, -1L, 0, 0,
            DownloadProgress().apply { bytesDownloaded = 1500L },
        )
        val legacy = attempt(request)
        val custom = attempt(other)
        val report = requireNotNull(DownloadValidator.verifyCompletedDownloads(cache, listOf(legacy, custom)) { true })
        assertEquals(setOf(legacy), report.damaged.keys)
        assertTrue(report.verified.isEmpty())
        assertEquals(listOf(custom), report.uncertain)
        assertNull(cache.playbackDownloadLength(custom))
    }

    @Test
    fun `batch waits outside the command lock and skips repaired or replaced attempts`() = runTest {
        val id = "ABXtWqmArUY"
        val file = setupCacheWithSpan(id)
        val helper = MyDownloadHelper
        helper.downloadCache = cache
        val attempt = download(id, Download.STATE_COMPLETED)
        helper.downloads.value = mapOf(id to attempt)
        val manager = mockk<DownloadManager>(relaxed = true)
        var current = attempt
        every { manager.downloadIndex.getDownload(id) } answers { current }
        val ledger = DownloadCommandLedger(helper, this)
        val binding = DownloadManagerBinding(helper, this, ledger, DownloadProgressTracker())
        for (mode in listOf("repair", "replaced", "retired")) {
            file.writeBytes(ByteArray(2))
            val reader = StreamingCacheReaders.acquire(cache, id)
            val scan = async { binding.revalidateCompletedDownloads(context, manager) { true } }
            testScheduler.runCurrent()
            assertFalse(id in helper.downloads.value.unavailableBatchDownloadIds(ledger.recovering.value))
            val retry = async { ledger.awaitBatchRecovery(id) }
            val cancelled = async { ledger.awaitBatchRecovery(id) }
            testScheduler.runCurrent()
            assertFalse(retry.isCompleted)
            cancelled.cancel()
            if (mode == "repair") file.writeBytes(ByteArray(1000))
            if (mode == "replaced") current = download(id, Download.STATE_COMPLETED, "different")
            reader.close()
            scan.await()
            testScheduler.runCurrent()
            if (mode == "retired") {
                assertFalse(retry.isCompleted)
                binding.syncDownloads(attempt, null, removed = true)
                assertTrue(retry.await())
                assertEquals(1, helper.pendingStaleStartupCount.value)
            } else {
                assertFalse(retry.await())
                assertTrue(id in helper.downloads.value.unavailableBatchDownloadIds(ledger.recovering.value))
                verify(exactly = 0) { manager.removeDownload(any()) }
            }
            current = attempt
        }
        verify(exactly = 1) { manager.removeDownload(id) }
    }

    @Test
    fun `inaccessible spans are never counted as startup damage`() = runTest {
        val id = "ABXtWqmArUY"
        setupCacheWithSpan(id)
        val attempt = download(id, Download.STATE_COMPLETED)
        val denied = object : Cache by cache {
            override fun getCachedSpans(key: String) = cache.getCachedSpans(key).also { throw SecurityException() }
        }
        val report = requireNotNull(DownloadValidator.verifyCompletedDownloads(denied, listOf(attempt)) { true })
        assertTrue(report.verified.isEmpty())
        assertTrue(report.damaged.isEmpty())
    }

    @Test
    fun `a completed entry with intact files survives the re-validation`() = runTest {
        setupCacheWithSpan("na47wMFfQCo")
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = mapOf(
            "na47wMFfQCo" to completeSpan("na47wMFfQCo")
        )
        val manager = mockk<DownloadManager>(relaxed = true)
        indexed = MyDownloadHelper.downloads.value
        every { manager.downloadIndex.getDownload(any()) } answers { indexed[firstArg<String>()] }

        MyDownloadHelper.revalidateCompletedDownloads(context, manager)

        verify(exactly = 0) { manager.removeDownload(any()) }
        assertEquals(0, MyDownloadHelper.pendingStaleStartupCount.value)
        assertEquals(1, MyDownloadHelper.downloads.value.size)
        val state = MaintenanceStateStore.readDownloadRevalidation(context)
        assertNotNull("the clean run must persist its state", state)
        assertEquals(0, requireNotNull(state).removed)
        assertTrue(requireNotNull(state).removedTracks.isEmpty())
        val selfHeal = MaintenanceStateStore.readDownloadSelfHeal(context)
        assertNotNull("the clean run must persist the self-heal state", selfHeal)
        assertTrue(requireNotNull(selfHeal).mediaId.isEmpty())
    }

    @Test
    fun `startup revalidation does not remove a replacement admitted during the file check`() = runTest {
        val id = "ABXtWqmArUY"
        assertTrue(setupCacheWithSpan(id).delete())
        val original = download(id, Download.STATE_COMPLETED, "Old")
        val replacement = download(id, Download.STATE_DOWNLOADING, "New")
        MyDownloadHelper.downloads.value = mapOf(id to original)
        MyDownloadHelper.downloadCache = object : Cache by cache {
            override fun getCachedSpans(key: String) = cache.getCachedSpans(key).also {
                MyDownloadHelper.downloads.value = mapOf(id to replacement)
            }
        }
        val manager = mockk<DownloadManager>(relaxed = true)
        indexed = MyDownloadHelper.downloads.value
        every { manager.downloadIndex.getDownload(any()) } answers { indexed[firstArg<String>()] }

        MyDownloadHelper.revalidateCompletedDownloads(context, manager)

        assertEquals(replacement, MyDownloadHelper.downloads.value[id])
        verify(exactly = 0) { manager.removeDownload(any()) }
    }

    @Test
    fun `a same length corrupt SABR copy leaves the completed downloads`() = runTest {
        val id = "ABXtWqmArUY"
        val file = setupCacheWithSpan(id)
        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toHexString()
        cache.applyContentMetadataMutations(id, ContentMetadataMutations()
            .set(DOWNLOAD_REPRESENTATION_KEY, "251|audio/webm|1000|sabr:123:$digest"))
        file.writeBytes(ByteArray(1000) { 1 })
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = mapOf(id to completeSpan(id))
        val manager = mockk<DownloadManager>(relaxed = true)
        indexed = MyDownloadHelper.downloads.value
        every { manager.downloadIndex.getDownload(any()) } answers { indexed[firstArg<String>()] }

        MyDownloadHelper.revalidateCompletedDownloads(context, manager)

        verify(exactly = 1) { manager.removeDownload(id) }
        assertFalse(MyDownloadHelper.downloads.value.containsKey(id))
    }

    @Test
    fun `startup interruption during SABR verification preserves the completed entry`() = runTest {
        val id = "na47wMFfQCo"
        val file = setupCacheWithSpan(id)
        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toHexString()
        cache.applyContentMetadataMutations(id, ContentMetadataMutations()
            .set(DOWNLOAD_REPRESENTATION_KEY, "251|audio/webm|1000|sabr:123:$digest"))
        val entry = completeSpan(id)
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = mapOf(id to entry)
        val manager = mockk<DownloadManager>(relaxed = true)
        indexed = MyDownloadHelper.downloads.value
        every { manager.downloadIndex.getDownload(any()) } answers { indexed[firstArg<String>()] }

        Thread.currentThread().interrupt()
        try {
            MyDownloadHelper.revalidateCompletedDownloads(context, manager)
        } finally {
            Thread.interrupted()
        }

        verify(exactly = 0) { manager.removeDownload(any()) }
        assertEquals(entry, MyDownloadHelper.downloads.value[id])
    }

    @Test
    fun `a completed entry whose files were wiped is removed`() = runTest {
        val file = setupCacheWithSpan("ABXtWqmArUU")
        assertTrue(file.delete())
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = mapOf(
            "ABXtWqmArUU" to download("ABXtWqmArUU", Download.STATE_COMPLETED, "Artist X - Song A"),
        )
        val manager = mockk<DownloadManager>(relaxed = true)
        indexed = MyDownloadHelper.downloads.value
        every { manager.downloadIndex.getDownload(any()) } answers { indexed[firstArg<String>()] }

        MyDownloadHelper.revalidateCompletedDownloads(context, manager)

        verify(exactly = 1) { manager.removeDownload("ABXtWqmArUU") }
        assertEquals(1, MyDownloadHelper.pendingStaleStartupCount.value)
        assertFalse(MyDownloadHelper.downloads.value.containsKey("ABXtWqmArUU"))
        val state = MaintenanceStateStore.readDownloadRevalidation(context)
        assertNotNull("the removing run must persist its state", state)
        assertEquals(1, requireNotNull(state).removed)
        val track = requireNotNull(state).removedTracks.single()
        assertEquals("ABXtWqmArUU", track.mediaId)
        assertEquals("Artist X - Song A", track.title)
        val selfHeal = MaintenanceStateStore.readDownloadSelfHeal(context)
        assertNotNull("the removing run must persist the self-heal state", selfHeal)
        assertTrue(requireNotNull(selfHeal).mediaId.isEmpty())
    }

    @Test
    fun `only the stale completed entries are removed, the intact and non-terminal ones stay`() = runTest {
        val staleFile = setupCacheWithSpan("ABXtWqmArUU")
        commitSpan("na47wMFfQCo")
        assertTrue(staleFile.delete())
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = mapOf(
            "ABXtWqmArUU" to download("ABXtWqmArUU", Download.STATE_COMPLETED),
            "na47wMFfQCo" to completeSpan("na47wMFfQCo"),
            "inProgress1" to download("inProgress1", Download.STATE_DOWNLOADING),
        )
        val manager = mockk<DownloadManager>(relaxed = true)
        indexed = MyDownloadHelper.downloads.value
        every { manager.downloadIndex.getDownload(any()) } answers { indexed[firstArg<String>()] }

        val ledger = DownloadCommandLedger(MyDownloadHelper, this)
        val binding = DownloadManagerBinding(MyDownloadHelper, this, ledger, DownloadProgressTracker())
        try {
            binding.revalidateCompletedDownloads(context, manager) { true }
        } finally {
            ledger.releaseCorruptRemovals()
        }

        verify(exactly = 1) { manager.removeDownload("ABXtWqmArUU") }
        verify(exactly = 0) { manager.removeDownload("na47wMFfQCo") }
        verify(exactly = 0) { manager.removeDownload("inProgress1") }
        assertEquals(1, MyDownloadHelper.pendingStaleStartupCount.value)
        assertEquals(setOf("na47wMFfQCo", "inProgress1"), MyDownloadHelper.downloads.value.keys)
    }

    @Test
    fun `an empty download library returns early without any removal`() = runTest {
        cache = SimpleCache(
            tempFolder.root,
            NoOpCacheEvictor(),
            StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext<Context>())
        )
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = emptyMap()
        val manager = mockk<DownloadManager>(relaxed = true)
        indexed = MyDownloadHelper.downloads.value
        every { manager.downloadIndex.getDownload(any()) } answers { indexed[firstArg<String>()] }

        MyDownloadHelper.revalidateCompletedDownloads(context, manager)

        verify(exactly = 0) { manager.removeDownload(any()) }
        assertEquals(0, MyDownloadHelper.pendingStaleStartupCount.value)
        val state = MaintenanceStateStore.readDownloadRevalidation(context)
        assertNotNull("the empty run must persist its state", state)
        assertEquals(0, requireNotNull(state).removed)
    }

    @Test
    fun `a failed state write never breaks the cleanup`() = runTest {
        val file = setupCacheWithSpan("ABXtWqmArUU")
        assertTrue(file.delete())
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = mapOf(
            "ABXtWqmArUU" to download("ABXtWqmArUU", Download.STATE_COMPLETED, "Artist X - Song A"),
        )
        val manager = mockk<DownloadManager>(relaxed = true)
        indexed = MyDownloadHelper.downloads.value
        every { manager.downloadIndex.getDownload(any()) } answers { indexed[firstArg<String>()] }
        mockkObject(DataStoreUtils)
        try {
            every { DataStoreUtils.saveString(any(), any(), any()) } throws RuntimeException("prefs write down")

            MyDownloadHelper.revalidateCompletedDownloads(context, manager)
        } finally {
            unmockkObject(DataStoreUtils)
        }

        verify(exactly = 1) { manager.removeDownload("ABXtWqmArUU") }
        assertFalse(MyDownloadHelper.downloads.value.containsKey("ABXtWqmArUU"))
        assertEquals(1, MyDownloadHelper.pendingStaleStartupCount.value)
        assertNull(MaintenanceStateStore.readDownloadRevalidation(context))
        assertNull(MaintenanceStateStore.readDownloadSelfHeal(context))
    }
}
