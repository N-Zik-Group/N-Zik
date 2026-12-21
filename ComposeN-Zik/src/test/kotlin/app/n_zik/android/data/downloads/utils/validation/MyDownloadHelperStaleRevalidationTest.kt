package app.n_zik.android.data.downloads.utils.validation

import app.n_zik.android.data.downloads.utils.progress.DownloadProgressTracker
import app.n_zik.android.data.downloads.utils.submission.DownloadCommandLedger
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.data.downloads.utils.submission.canStartManualDownload
import app.n_zik.android.data.downloads.utils.submission.downloadAttemptCacheKey
import app.n_zik.android.data.downloads.utils.submission.unavailableBatchDownloadIds
import app.n_zik.android.data.downloads.utils.submission.withCacheKey

import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.security.MessageDigest
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.design.swipe.toggleSwipeDownload
import app.n_zik.android.core.maintenance.MaintenanceStateStore
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.sabr.downloadAvailable
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.manager.DownloadManagerBinding
import app.n_zik.android.data.downloads.utils.manager.download
import app.n_zik.android.data.downloads.utils.manager.removeDownload
import app.n_zik.android.data.downloads.utils.manager.withDownloadBinding
import app.n_zik.android.data.downloads.utils.metadata.encodeDownloadDisplayName
import app.n_zik.android.data.downloads.utils.notifications.DownloadNotificationCancellation

@UnstableApi
abstract class DownloadRevalidationFixture {
    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    protected lateinit var cache: SimpleCache

    protected val context: Context
        get() = ApplicationProvider.getApplicationContext()

    // Keep the process-wide helper bound to a live cache between tests.
    private var resetCache: SimpleCache? = null

    @After
    fun resetHelperState() {
        MyDownloadHelper.pendingStaleStartupCount.value = 0
        for (entry in indexed.values) MyDownloadHelper.syncDownloads(entry, removed = true)
        indexed = emptyMap()
        MyDownloadHelper.downloads.value = emptyMap()
        // Keep persisted startup results out of the next test.
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit()
            .remove(MaintenanceStateStore.KEY_DOWNLOAD_REVALIDATION)
            .remove(MaintenanceStateStore.KEY_DOWNLOAD_SELF_HEAL)
            .apply()
        if (!::cache.isInitialized) return
        MyDownloadHelper.downloadCache = resetCache ?: createResetCache()
        cache.release()
    }

    private fun createResetCache(): SimpleCache {
        val cache = SimpleCache(
            tempFolder.newFolder("reset-cache"),
            NoOpCacheEvictor(),
            StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext<Context>())
        )
        resetCache = cache
        return cache
    }

    protected fun download(id: String, state: Int, data: String = ""): Download {
        val builder = DownloadRequest.Builder(id, Uri.parse("https://music.example.com/stream/$id"))
        if (data.isNotEmpty()) builder.setData(data.encodeToByteArray())
        return Download(builder.build(), state, 0L, 0L, 0L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
    }

    /** Creates the cache and commits one complete span under [id]; returns the span file. */
    protected fun setupCacheWithSpan(id: String): File {
        cache = SimpleCache(
            tempFolder.root,
            NoOpCacheEvictor(),
            StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext<Context>())
        )
        return commitSpan(id)
    }

    protected fun commitSpan(id: String): File {
        cache.startReadWriteNonBlocking(id, 0L, 1000L)
        val file = cache.startFile(id, 0L, 1000L)
        file.writeBytes(ByteArray(1000))
        cache.commitFile(file, 1000L)
        return file
    }

    protected var indexed = emptyMap<String, Download>()
}

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MyDownloadHelperStaleRevalidationTest : DownloadRevalidationFixture() {
    @Test
    fun `only the current corrupt attempt releases manual and batch admission during use`() = runTest {
        val id = "ABXtWqmArUY"
        val token = "d1f938de-801c-4c33-9bc5-50ec7f69a306"
        val key = downloadAttemptCacheKey(id, token)
        val file = setupCacheWithSpan(key)
        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toHexString()
        val identity = "251|audio/webm|1000|sabr:123:$digest"
        cache.applyContentMetadataMutations(key, ContentMetadataMutations().set(DOWNLOAD_REPRESENTATION_KEY, identity))
        val request = DownloadRequest.Builder(id, Uri.parse("https://music.example.com/stream/$id"))
            .setCustomCacheKey(key).setData(encodeDownloadDisplayName("Track", token)).build()
        val attempt = Download(request, Download.STATE_COMPLETED, 1L, 2L, 1000L, 0, 0)
        val helper = MyDownloadHelper
        helper.downloadCache = cache
        helper.downloads.value = mapOf(id to attempt)
        val manager = mockk<DownloadManager>(relaxed = true)
        val replacement = download(id, Download.STATE_COMPLETED)
        var indexed = replacement
        every { manager.downloadIndex.getDownload(id) } answers { indexed }
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val other = owner.copy(owner = ProfileStorageIdentity("other", "1"))
        val ledger = DownloadCommandLedger(helper, this)
        val recovery = DownloadCorruptionRecovery(helper, ledger)
        val startup = MutableStateFlow<DownloadManager?>(manager)
        val job = SupervisorJob()
        val scope = CoroutineScope(coroutineContext + job)
        fun observe(profile: ProfileDownloadCommands, target: DownloadCorruptionRecovery = recovery) {
            val current = DownloadNotificationCancellation.forOwner(context, profile, protected = false).isOwnerCurrent
            target.observe(cache, scope, startup, current)
        }
        fun checkCorruption() {
            assertFalse(cache.downloadAvailable(attempt))
            testScheduler.runCurrent()
        }
        try {
            file.writeBytes(ByteArray(1000) { 1 })
            observe(owner)
            checkCorruption()
            indexed = attempt
            observe(other)
            checkCorruption()
            val pending = DownloadCommandLedger(helper, this)
            assertTrue(pending.reserveDownloadAdd(owner, id, "pending", skipExisting = false))
            observe(owner, DownloadCorruptionRecovery(helper, pending))
            checkCorruption()
            observe(owner)
            assertFalse(cache.downloadAvailable(attempt))
            helper.downloads.value = mapOf(id to replacement)
            testScheduler.runCurrent()
            helper.downloads.value = mapOf(id to attempt)
            assertFalse(cache.downloadAvailable(attempt))
            file.writeBytes(ByteArray(1000))
            testScheduler.runCurrent()
            file.writeBytes(ByteArray(1000) { 1 })
            Thread.currentThread().interrupt()
            try {
                assertThrows(InterruptedIOException::class.java) { cache.downloadAvailable(attempt) }
            } finally {
                Thread.interrupted()
            }
            StreamingCacheReaders.acquire(cache, key).use {
                checkCorruption()
                assertTrue(helper.isSongDownloaded(id))
                assertTrue(id in helper.downloads.value.unavailableBatchDownloadIds())
                assertFalse(id in helper.downloads.value.unavailableBatchDownloadIds(ledger.recovering.value))
                verify(exactly = 0) { manager.removeDownload(any()) }
            }
            testScheduler.runCurrent()
            verify(exactly = 1) { manager.removeDownload(id) }
            assertFalse(helper.isSongDownloaded(id))
            assertFalse(id in helper.downloads.value.unavailableBatchDownloadIds())
            assertFalse(ledger.isDownloadAlreadyRequested(owner, id))
            var started = false
            toggleSwipeDownload(context, MediaItem.Builder().setMediaId(id).build(), Download.STATE_STOPPED,
                DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED) { started = true }
            assertTrue(started)
            val binding = DownloadManagerBinding(helper, this, ledger, DownloadProgressTracker())
            val retry = async {
                ledger.withDownloadCommand(owner, id) {
                    assertFalse(StreamingCacheReaders.isReserved(cache, key))
                    withDownloadBinding(owner, cache) {
                        checkNotNull(ledger.prepareManualDownload(owner, replacement.request, manager))
                    }
                }
            }
            testScheduler.runCurrent()
            assertFalse(retry.isCompleted)
            binding.syncDownloads(replacement, owner, removed = true)
            testScheduler.runCurrent()
            assertFalse(retry.isCompleted)
            assertThrows(IOException::class.java) { StreamingCacheReaders.acquire(cache, key).close() }
            binding.syncDownloads(attempt, owner, removed = true)
            val next = retry.await()
            assertTrue(next.cacheKey != key)
            assertFalse(StreamingCacheReaders.isReserved(cache, key))
            assertEquals(0, helper.pendingStaleStartupCount.value)
            val second = Download(next, Download.STATE_COMPLETED, 3L, 4L, 1000L, 0, 0)
            indexed = second
            binding.syncDownloads(second, owner, removed = false)
            commitSpan(next.cacheKey).writeBytes(ByteArray(1000) { 2 })
            cache.applyContentMetadataMutations(next.cacheKey, ContentMetadataMutations().set(DOWNLOAD_REPRESENTATION_KEY, identity))
            assertFalse(cache.downloadAvailable(second))
            testScheduler.runCurrent()
            verify(exactly = 2) { manager.removeDownload(id) }
            assertTrue(StreamingCacheReaders.isReserved(cache, next.cacheKey))
        } finally {
            job.cancel()
        }
        assertFalse(StreamingCacheReaders.isReserved(cache, key))
    }

    @Test
    fun `short or missing file releases admission only after readers finish and repairs are checked`() = runTest {
        val id = "ABXtWqmArUY"
        val file = setupCacheWithSpan(id)
        val attempt = Download(download(id, Download.STATE_COMPLETED).request, Download.STATE_COMPLETED, 1L, 2L, 1000L, 0, 0)
        val helper = MyDownloadHelper
        helper.downloadCache = cache
        val manager = mockk<DownloadManager>(relaxed = true)
        every { manager.downloadIndex.getDownload(id) } returns attempt
        val ledger = DownloadCommandLedger(helper, this)
        val job = SupervisorJob()
        DownloadCorruptionRecovery(helper, ledger).observe(
            cache, CoroutineScope(coroutineContext + job), MutableStateFlow(manager),
        ) { true }
        try {
            helper.downloads.value = mapOf(id to attempt)
            StreamingCacheReaders.acquire(cache, id).use {
                file.writeBytes(ByteArray(10))
                assertFalse(cache.downloadAvailable(attempt))
                testScheduler.runCurrent()
                assertTrue(helper.isSongDownloaded(id))
                file.writeBytes(ByteArray(1000))
            }
            testScheduler.runCurrent()
            verify(exactly = 0) { manager.removeDownload(id) }
            for (missing in listOf(false, true)) {
                helper.downloads.value = mapOf(id to attempt)
                if (missing) assertTrue(file.delete()) else file.writeBytes(ByteArray(10))
                assertFalse(cache.downloadAvailable(attempt))
                testScheduler.runCurrent()
                assertTrue(canStartManualDownload(helper.downloads.value[id]?.state))
                var started = false
                toggleSwipeDownload(context, MediaItem.Builder().setMediaId(id).build(), Download.STATE_STOPPED,
                    DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED) { started = true }
                assertTrue(started)
                assertFalse(id in helper.downloads.value.unavailableBatchDownloadIds())
                ledger.releaseRestartReservation(attempt, removed = true)
            }
            verify(exactly = 2) { manager.removeDownload(id) }
        } finally {
            job.cancel()
        }
    }

    @Test
    fun `missing final span and a missing unknown length attempt release the physical key`() = runTest {
        val id = "ABXtWqmArUY"
        val key = downloadAttemptCacheKey(id, "d1f938de-801c-4c33-9bc5-50ec7f69a306")
        val file = setupCacheWithSpan(key)
        val helper = MyDownloadHelper
        helper.downloadCache = cache
        val request = download(id, Download.STATE_COMPLETED).request.withCacheKey(key)
        val manager = mockk<DownloadManager>(relaxed = true)
        val ledger = DownloadCommandLedger(helper, this)
        val job = SupervisorJob()
        DownloadCorruptionRecovery(helper, ledger).observe(
            cache, CoroutineScope(coroutineContext + job), MutableStateFlow(manager),
        ) { true }
        try {
            val partial = Download(request, Download.STATE_COMPLETED, 1L, 2L, 2000L, 0, 0)
            every { manager.downloadIndex.getDownload(id) } returns partial
            helper.downloads.value = mapOf(id to partial)
            assertFalse(cache.downloadAvailable(partial))
            testScheduler.runCurrent()
            verify(exactly = 1) { manager.removeDownload(id) }
            ledger.releaseRestartReservation(partial, removed = true)
            val unknown = Download(request, Download.STATE_COMPLETED, 3L, 4L, -1L, 0, 0)
            every { manager.downloadIndex.getDownload(id) } returns unknown
            helper.downloads.value = mapOf(id to unknown)
            assertFalse(cache.downloadAvailable(unknown))
            testScheduler.runCurrent()
            assertTrue(helper.isSongDownloaded(id))
            assertTrue(file.delete())
            assertFalse(cache.downloadAvailable(unknown))
            testScheduler.runCurrent()
            verify(exactly = 2) { manager.removeDownload(id) }
            assertFalse(helper.isSongDownloaded(id))
        } finally {
            job.cancel()
        }
    }
}
