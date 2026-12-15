package app.n_zik.android.download.utils

import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.security.MessageDigest

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.maintenance.MaintenanceStateStore
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.playback.services.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.playback.services.StreamingCacheReaders
import app.n_zik.android.playback.services.downloadAvailable
import app.n_zik.android.ui.components.toggleSwipeDownload
import app.n_zik.android.utils.DataStoreUtils

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MyDownloadHelperStaleRevalidationTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private lateinit var cache: SimpleCache

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    // Keep the process-wide helper bound to a live cache between tests.
    private var resetCache: SimpleCache? = null

    @After
    fun resetHelperState() {
        MyDownloadHelper.pendingStaleStartupCount.value = 0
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

    private fun download(id: String, state: Int, data: String = ""): Download {
        val builder = DownloadRequest.Builder(id, Uri.parse("https://music.example.com/stream/$id"))
        if (data.isNotEmpty()) builder.setData(data.encodeToByteArray())
        return Download(builder.build(), state, 0L, 0L, 0L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
    }

    /** Creates the cache and commits one complete span under [id]; returns the span file. */
    private fun setupCacheWithSpan(id: String): File {
        cache = SimpleCache(
            tempFolder.root,
            NoOpCacheEvictor(),
            StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext<Context>())
        )
        return commitSpan(id)
    }

    private fun commitSpan(id: String): File {
        cache.startReadWriteNonBlocking(id, 0L, 1000L)
        val file = cache.startFile(id, 0L, 1000L)
        file.writeBytes(ByteArray(1000))
        cache.commitFile(file, 1000L)
        return file
    }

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
                    checkNotNull(ledger.prepareManualDownload(owner, replacement.request, manager))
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

    @Test
    fun `a completed entry with intact files survives the re-validation`() {
        setupCacheWithSpan("na47wMFfQCo")
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = mapOf(
            "na47wMFfQCo" to download("na47wMFfQCo", Download.STATE_COMPLETED)
        )
        val manager = mockk<DownloadManager>(relaxed = true)

        MyDownloadHelper.revalidateCompletedDownloads(context, manager)

        verify(exactly = 0) { manager.removeDownload(any()) }
        assertEquals(0, MyDownloadHelper.pendingStaleStartupCount.value)
        // The map is untouched on a clean run
        assertEquals(1, MyDownloadHelper.downloads.value.size)
        // S1 saves on EVERY run: the row answers "Nothing to clean" with its date
        val state = MaintenanceStateStore.readDownloadRevalidation(context)
        assertNotNull("the clean run must persist its state", state)
        assertEquals(0, requireNotNull(state).removed)
        assertTrue(requireNotNull(state).removedTracks.isEmpty())
        // The S2 startup clean state is persisted too (empty mediaId = "nothing to heal")
        val selfHeal = MaintenanceStateStore.readDownloadSelfHeal(context)
        assertNotNull("the clean run must persist the self-heal state", selfHeal)
        assertTrue(requireNotNull(selfHeal).mediaId.isEmpty())
    }

    @Test
    fun `startup revalidation does not remove a replacement admitted during the file check`() {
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

        MyDownloadHelper.revalidateCompletedDownloads(context, manager)

        assertEquals(replacement, MyDownloadHelper.downloads.value[id])
        verify(exactly = 0) { manager.removeDownload(any()) }
    }

    @Test
    fun `a same length corrupt SABR copy leaves the completed downloads`() {
        val id = "ABXtWqmArUY"
        val file = setupCacheWithSpan(id)
        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toHexString()
        cache.applyContentMetadataMutations(id, ContentMetadataMutations()
            .set(DOWNLOAD_REPRESENTATION_KEY, "251|audio/webm|1000|sabr:123:$digest"))
        file.writeBytes(ByteArray(1000) { 1 })
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = mapOf(id to download(id, Download.STATE_COMPLETED))
        val manager = mockk<DownloadManager>(relaxed = true)

        MyDownloadHelper.revalidateCompletedDownloads(context, manager)

        verify(exactly = 1) { manager.removeDownload(id) }
        assertFalse(MyDownloadHelper.downloads.value.containsKey(id))
    }

    @Test
    fun `startup interruption during SABR verification preserves the completed entry`() {
        val id = "na47wMFfQCo"
        val file = setupCacheWithSpan(id)
        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toHexString()
        cache.applyContentMetadataMutations(id, ContentMetadataMutations()
            .set(DOWNLOAD_REPRESENTATION_KEY, "251|audio/webm|1000|sabr:123:$digest"))
        val entry = download(id, Download.STATE_COMPLETED)
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = mapOf(id to entry)
        val manager = mockk<DownloadManager>(relaxed = true)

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
    fun `a completed entry whose files were wiped is removed`() {
        val file = setupCacheWithSpan("ABXtWqmArUU")
        // The OS/OEM wipe: the span file is gone, the index still reports it
        assertTrue(file.delete())
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = mapOf(
            "ABXtWqmArUU" to download("ABXtWqmArUU", Download.STATE_COMPLETED, "Artist X - Song A"),
        )
        val manager = mockk<DownloadManager>(relaxed = true)

        MyDownloadHelper.revalidateCompletedDownloads(context, manager)

        verify(exactly = 1) { manager.removeDownload("ABXtWqmArUU") }
        assertEquals(1, MyDownloadHelper.pendingStaleStartupCount.value)
        // The stale entry is purged from the live map immediately: the Downloads row
        // is clean from startup, without waiting for the async service round-trip
        assertFalse(MyDownloadHelper.downloads.value.containsKey("ABXtWqmArUU"))
        // The run is persisted with the removed track (title from request.data)
        val state = MaintenanceStateStore.readDownloadRevalidation(context)
        assertNotNull("the removing run must persist its state", state)
        assertEquals(1, requireNotNull(state).removed)
        val track = requireNotNull(state).removedTracks.single()
        assertEquals("ABXtWqmArUU", track.mediaId)
        assertEquals("Artist X - Song A", track.title)
        // The S2 startup clean state is persisted on a removing run too
        val selfHeal = MaintenanceStateStore.readDownloadSelfHeal(context)
        assertNotNull("the removing run must persist the self-heal state", selfHeal)
        assertTrue(requireNotNull(selfHeal).mediaId.isEmpty())
    }

    @Test
    fun `only the stale completed entries are removed, the intact and non-terminal ones stay`() {
        val staleFile = setupCacheWithSpan("ABXtWqmArUU")
        assertTrue(staleFile.delete())
        // Intact second span on the same cache (a second SimpleCache on the same
        // folder is rejected by media3 — see commitSpan KDoc).
        commitSpan("na47wMFfQCo")
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = mapOf(
            "ABXtWqmArUU" to download("ABXtWqmArUU", Download.STATE_COMPLETED),
            "na47wMFfQCo" to download("na47wMFfQCo", Download.STATE_COMPLETED),
            "inProgress1" to download("inProgress1", Download.STATE_DOWNLOADING),
        )
        val manager = mockk<DownloadManager>(relaxed = true)

        MyDownloadHelper.revalidateCompletedDownloads(context, manager)

        verify(exactly = 1) { manager.removeDownload("ABXtWqmArUU") }
        verify(exactly = 0) { manager.removeDownload("na47wMFfQCo") }
        verify(exactly = 0) { manager.removeDownload("inProgress1") }
        assertEquals(1, MyDownloadHelper.pendingStaleStartupCount.value)
        // Only the stale entry is purged from the live map (intact + non-terminal stay)
        assertEquals(setOf("na47wMFfQCo", "inProgress1"), MyDownloadHelper.downloads.value.keys)
    }

    @Test
    fun `an empty download library returns early without any removal`() {
        // The most common user case: the cache exists but nothing is completed — the
        // re-validation must be a no-op (no span reads, no removals).
        cache = SimpleCache(
            tempFolder.root,
            NoOpCacheEvictor(),
            StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext<Context>())
        )
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = emptyMap()
        val manager = mockk<DownloadManager>(relaxed = true)

        MyDownloadHelper.revalidateCompletedDownloads(context, manager)

        verify(exactly = 0) { manager.removeDownload(any()) }
        assertEquals(0, MyDownloadHelper.pendingStaleStartupCount.value)
        // The empty run still persists its state (removed = 0)
        val state = MaintenanceStateStore.readDownloadRevalidation(context)
        assertNotNull("the empty run must persist its state", state)
        assertEquals(0, requireNotNull(state).removed)
    }

    @Test
    fun `a failed state write never breaks the cleanup`() {
        // Matrix row "write failure": the SharedPreferences write throws — the stale
        // entry must still be removed and the live map still purged
        val file = setupCacheWithSpan("ABXtWqmArUU")
        assertTrue(file.delete())
        MyDownloadHelper.downloadCache = cache
        MyDownloadHelper.downloads.value = mapOf(
            "ABXtWqmArUU" to download("ABXtWqmArUU", Download.STATE_COMPLETED, "Artist X - Song A"),
        )
        val manager = mockk<DownloadManager>(relaxed = true)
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
        // Both writes are guarded: a failed prefs write leaves neither state behind
        assertNull(MaintenanceStateStore.readDownloadSelfHeal(context))
    }
}
