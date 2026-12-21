package app.n_zik.android.data.downloads.utils.startup

import java.io.Closeable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.DefaultContentMetadata
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadIndex
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadProgress
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.Downloader
import androidx.media3.exoplayer.offline.WritableDownloadIndex
import androidx.media3.exoplayer.scheduler.Requirements
import androidx.test.core.app.ApplicationProvider
import com.metrolist.innertubex.extraction.AudioQuality
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.settings.allowMobileDownloadsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.offline.OfflineDownloadPause
import app.n_zik.android.data.downloads.utils.submission.DownloadAttemptIndex
import app.n_zik.android.data.downloads.utils.submission.RETIRED_DOWNLOAD_KEY
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.data.downloads.utils.submission.downloadAttemptCacheKey
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.data.downloads.utils.manager.download
import app.n_zik.android.data.downloads.utils.manager.removeDownload
import app.n_zik.android.data.downloads.utils.metadata.downloadRequestEffectiveQuality
import app.n_zik.android.data.downloads.utils.metadata.downloadRequestQuality
import app.n_zik.android.data.downloads.utils.metadata.encodeDownloadDisplayName
import app.n_zik.android.data.downloads.utils.metadata.recoverCompletedDownloadFormat
import app.n_zik.android.data.downloads.utils.notifications.DOWNLOAD_NOTIFICATION_CANCEL
import app.n_zik.android.data.downloads.utils.notifications.DownloadNotificationCancellation
import app.n_zik.android.data.downloads.utils.notifications.hasNotificationCancellation

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MyDownloadHelperStartupRestoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val provider = StandaloneDatabaseProvider(context)
    private val disk = DefaultDownloadIndex(provider)
    private val token = "12345678-1234-1234-1234-123456789abc"
    private val active = request("ABXtWqmArUU")
    private val queued = request("ABXtWqmArUV")
    private val stopped = request("ABXtWqmArUW")

    @Test
    fun `startup holds active and queued requests across repeated process restarts`() {
        disk.putDownload(download(active, Download.STATE_DOWNLOADING))
        disk.putDownload(download(queued, Download.STATE_QUEUED))
        disk.putDownload(download(stopped, Download.STATE_STOPPED, reason = 17))

        repeat(2) {
            val startup = startupIndex()
            startup.setDownloadingStatesToQueued()
            for (request in listOf(active, queued)) {
                val row = checkNotNull(disk.getDownload(request.id))
                assertEquals(request, row.request)
                assertEquals(1_392_640L, row.bytesDownloaded)
                assertEquals(DownloadQualityFormat.High, downloadRequestQuality(row.request.data))
                assertEquals(AudioQuality.HIGH, downloadRequestEffectiveQuality(row.request.data))
                assertTrue(row.isPendingStartupTransfer())
                assertEquals(Download.STATE_QUEUED, row.forDownloadQueue().state)
                assertTrue(startup.wasRestored(request))
            }
            assertEquals(17, disk.getDownload(stopped.id)?.stopReason)
        }
    }

    @Test
    fun `Media3 resume during service creation cannot start a held transfer`() {
        disk.putDownload(download(active, Download.STATE_QUEUED))
        disk.putDownload(download(stopped, Download.STATE_STOPPED, reason = 17))
        val starts = LinkedBlockingQueue<String>()
        val manager = DownloadManager(context, startupIndex()) { request ->
            starts.add(request.id)
            mockk<Downloader>(relaxed = true)
        }
        try {
            manager.requirements = Requirements(0)
            manager.resumeDownloads()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(null, starts.poll(300, TimeUnit.MILLISECONDS))
            assertTrue(checkNotNull(disk.getDownload(active.id)).isPendingStartupTransfer())

            manager.setStopReason(active.id, Download.STOP_REASON_NONE)

            assertEquals(active.id, starts.poll(5, TimeUnit.SECONDS))
            assertEquals(17, disk.getDownload(stopped.id)?.stopReason)
        } finally {
            manager.release()
        }
    }

    @Test
    fun `manual pause survives offline and online changes on the Media3 looper`() = runTest {
        val identity = ProfileStorageIdentity("default", "legacy")
        val owner = ProfileDownloadCommands(identity, identity)
        val manager = DownloadManager(context, startupIndex()) { error("Unexpected download") }
        try {
            awaitCondition(pumpMain = true) { manager.isInitialized }
            manager.resumeDownloads()
            val policy = OfflineDownloadPause(false)
            context.preferences.edit().putBoolean(allowMobileDownloadsKey, true).commit()
            policy.observe(context, manager, owner, { true }, backgroundScope)
            setOffline(manager, true)
            assertTrue(manager.downloadsPaused)
            owner.setPaused(context, true)
            manager.pauseDownloads()
            setOffline(manager, false)
            assertTrue(manager.downloadsPaused)
            assertTrue(owner.isPaused(context))

            owner.setPaused(context, false)
            setOffline(manager, true)
            setOffline(manager, false)
            assertFalse(manager.downloadsPaused)
        } finally {
            owner.setPaused(context, false)
            context.preferences.edit().remove(fullOfflineModeKey).remove(allowMobileDownloadsKey).commit()
            manager.release()
        }
    }

    @Test
    fun `reconnect waits for the last cleanup even when cleanup started offline`() = runTest {
        val identity = ProfileStorageIdentity("default", "legacy")
        val owner = ProfileDownloadCommands(identity, identity)
        val manager = DownloadManager(context, startupIndex()) { error("Unexpected download") }
        try {
            awaitCondition(pumpMain = true) { manager.isInitialized }
            val policy = OfflineDownloadPause(false)
            context.preferences.edit().putBoolean(allowMobileDownloadsKey, true).commit()
            policy.observe(context, manager, owner, { true }, backgroundScope)
            for (alreadyOffline in listOf(false, true)) {
                manager.resumeDownloads()
                if (alreadyOffline) setOffline(manager, true)
                policy.holdForCleanup(manager) { true }.use {
                    if (!alreadyOffline) setOffline(manager, true)
                    policy.holdForCleanup(manager) { true }.use {
                        setOffline(manager, false)
                        assertTrue(manager.downloadsPaused)
                    }
                    assertTrue(manager.downloadsPaused)
                }
                assertFalse(manager.downloadsPaused)
            }
        } finally {
            context.preferences.edit().remove(fullOfflineModeKey).remove(allowMobileDownloadsKey).commit()
            manager.release()
        }
    }

    @Test
    fun `idle manager stays paused when the user pauses after reconnect during cleanup`() = runTest {
        val identity = ProfileStorageIdentity("default", "legacy")
        val owner = ProfileDownloadCommands(identity, identity)
        val manager = DownloadManager(context, startupIndex()) { error("Unexpected download") }
        try {
            awaitCondition(pumpMain = true) { manager.isInitialized }
            manager.resumeDownloads()
            awaitCondition(pumpMain = true) { manager.isIdle }
            val policy = OfflineDownloadPause(false)
            context.preferences.edit().putBoolean(allowMobileDownloadsKey, true).commit()
            policy.observe(context, manager, owner, { true }, backgroundScope)
            policy.holdForCleanup(manager) { !owner.isPaused(context) }.use {
                assertTrue(manager.downloadsPaused)
                setOffline(manager, true)
                setOffline(manager, false)
                assertTrue(manager.downloadsPaused)
                owner.setPaused(context, true)
            }
            assertTrue(manager.downloadsPaused)
        } finally {
            owner.setPaused(context, false)
            context.preferences.edit().remove(fullOfflineModeKey).remove(allowMobileDownloadsKey).commit()
            manager.release()
        }
    }

    @Test
    fun `idle manager resumes after cleanup without a network or user event`() {
        val manager = DownloadManager(context, startupIndex()) { error("Unexpected download") }
        try {
            awaitCondition(pumpMain = true) { manager.isInitialized }
            manager.resumeDownloads()
            awaitCondition(pumpMain = true) { manager.isIdle }
            assertFalse(manager.downloadsPaused)
            OfflineDownloadPause(false).holdForCleanup(manager) { true }.use {
                assertTrue(manager.downloadsPaused)
            }
            assertFalse(manager.downloadsPaused)
        } finally {
            manager.release()
        }
    }

    private fun TestScope.setOffline(manager: DownloadManager, offline: Boolean) {
        testScheduler.runCurrent()
        context.preferences.edit().putBoolean(fullOfflineModeKey, offline).commit()
        shadowOf(manager.applicationLooper).idle()
        testScheduler.runCurrent()
        shadowOf(manager.applicationLooper).idle()
    }

    @Test
    fun `a different owner leaves the storage untouched by startup admission`() {
        disk.putDownload(download(active, Download.STATE_DOWNLOADING))
        val startup = DownloadAttemptIndex(disk, provider, mockk<Cache>()) { false }

        startup.setDownloadingStatesToQueued()

        assertEquals(Download.STATE_DOWNLOADING, disk.getDownload(active.id)?.state)
    }

    @Test
    fun `startup never republishes a completion with a stale owner, replacement, or removed cache key`() = runTest {
        val original = download(active, Download.STATE_COMPLETED)
        val replacement = request(active.id, "12345678-1234-1234-1234-123456789abd")
        val key = original.request.cacheKey
        val descriptor = DefaultContentMetadata.EMPTY.copyWithMutationsApplied(
            ContentMetadataMutations().set(DOWNLOAD_REPRESENTATION_KEY, "251|audio/webm|4000000|123456789"),
        )
        val cache = mockk<Cache>()
        every { cache.getContentMetadata(key) } returns descriptor
        mockkObject(DatabaseInitializer.Companion)
        try {
            disk.putDownload(original)
            recoverCompletedDownloadFormat(cache, disk, original, original.contentLength) { false }

            disk.putDownload(download(replacement, Download.STATE_COMPLETED))
            recoverCompletedDownloadFormat(cache, disk, original, original.contentLength) { true }

            disk.removeDownload(active.id)
            recoverCompletedDownloadFormat(cache, disk, original, original.contentLength) { true }

            disk.putDownload(original)
            every { cache.getContentMetadata(key) } returns descriptor.copyWithMutationsApplied(
                ContentMetadataMutations().set(RETIRED_DOWNLOAD_KEY, 1L),
            )
            recoverCompletedDownloadFormat(cache, disk, original, original.contentLength) { true }

            verify(exactly = 0) { DatabaseInitializer.Instance }
        } finally {
            unmockkObject(DatabaseInitializer.Companion)
        }
    }

    @Test
    fun `worker completion queued before cancellation keeps the row until explicit deletion`() {
        val running = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val removed = LinkedBlockingQueue<DownloadRequest>()
        val cancellation = DownloadNotificationCancellation { true }
        val manager = DownloadManager(context, startupIndex(cancellation)) { request ->
            object : Downloader {
                override fun download(listener: Downloader.ProgressListener?) {
                    running.countDown()
                    check(finish.await(5, TimeUnit.SECONDS))
                    listener?.onProgress(4_000_000L, 4_000_000L, 100f)
                }

                override fun cancel() = Unit
                override fun remove() { removed.add(request) }
            }
        }
        manager.addListener(cancellation)
        try {
            start(manager, running)
            finish.countDown()
            awaitState(disk, active.id, Download.STATE_COMPLETED)
            assertEquals(Download.STATE_DOWNLOADING, manager.currentDownloads.single().state)

            cancellation.cancelOngoing(manager) { Closeable {} }
            awaitCondition(pumpMain = true) { manager.isIdle }

            val saved = checkNotNull(disk.getDownload(active.id))
            assertEquals(active, saved.request)
            assertEquals(Download.STATE_COMPLETED, saved.state)
            assertEquals(Download.STOP_REASON_NONE, saved.stopReason)
            assertEquals(4_000_000L, saved.bytesDownloaded)
            assertNull(removed.poll())
            assertFalse(cancellation.isPending(active.id))

            manager.removeDownload(active.id)
            assertEquals(active, removed.poll(5, TimeUnit.SECONDS))
            awaitCondition(pumpMain = true) { manager.isIdle }
            assertNull(disk.getDownload(active.id))
        } finally {
            finish.countDown()
            manager.release()
        }
    }

    @Test
    fun `worker cancellation recorded before completion removes exactly the stopped request`() {
        val running = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val removed = LinkedBlockingQueue<DownloadRequest>()
        val witness = download(queued, Download.STATE_COMPLETED)
        disk.putDownload(witness)
        val cancellation = DownloadNotificationCancellation { true }
        val manager = DownloadManager(context, startupIndex(cancellation)) { request ->
            object : Downloader {
                override fun download(listener: Downloader.ProgressListener?) {
                    running.countDown()
                    check(finish.await(5, TimeUnit.SECONDS))
                }

                override fun cancel() { finish.countDown() }
                override fun remove() { removed.add(request) }
            }
        }
        manager.addListener(cancellation)
        val cache = mockk<Cache>()
        val keys = setOf(active.id, active.cacheKey)
        val reserve = { _: Download -> StreamingCacheReaders.reserveIdle(cache, keys) }
        try {
            start(manager, running)
            checkNotNull(StreamingCacheReaders.reserveIdle(cache, keys)).use {
                cancellation.cancelOngoing(manager, reserve)
                assertFalse(cancellation.isPending(active.id))
            }
            cancellation.cancelOngoing(manager, reserve)
            awaitState(disk, active.id, Download.STATE_STOPPED)
            assertEquals(DOWNLOAD_NOTIFICATION_CANCEL, disk.getDownload(active.id)?.stopReason)
            assertNull(removed.poll())
            assertTrue(StreamingCacheReaders.isReserved(cache, active.cacheKey))

            awaitCondition(pumpMain = true) { manager.isIdle }
            assertEquals(active, removed.poll())
            assertNull(removed.poll())
            assertNull(disk.getDownload(active.id))
            assertEquals(witness.request, disk.getDownload(queued.id)?.request)
            assertEquals(witness.bytesDownloaded, disk.getDownload(queued.id)?.bytesDownloaded)
            assertFalse(StreamingCacheReaders.isReserved(cache, active.cacheKey))
        } finally {
            finish.countDown()
            manager.release()
        }
    }

    @Test
    fun `a profile switch after the claim keeps cleanup for the next writable startup`() {
        disk.putDownload(download(active, Download.STATE_STOPPED, reason = 17))
        disk.putDownload(download(queued, Download.STATE_COMPLETED))
        val removed = LinkedBlockingQueue<DownloadRequest>()
        fun setup(index: DownloadAttemptIndex) = DownloadManager(context, index) { request ->
            object : Downloader {
                override fun download(listener: Downloader.ProgressListener?) = error("Cancelled request started")
                override fun cancel() = Unit
                override fun remove() { removed.add(request) }
            }
        }
        var ownerCurrent = true
        val manager = setup(startupIndex())
        val cancellation = DownloadNotificationCancellation { ownerCurrent }
        manager.addListener(cancellation)
        try {
            awaitCondition(pumpMain = true) { manager.isInitialized }
            cancellation.cancelOngoing(manager) { Closeable {} }
            awaitCondition { disk.getDownload(active.id)?.stopReason == DOWNLOAD_NOTIFICATION_CANCEL }

            ownerCurrent = false
            awaitCondition(pumpMain = true) { manager.isIdle }

            assertFalse(cancellation.isPending(active.id))
            assertEquals(Download.STATE_STOPPED, disk.getDownload(active.id)?.state)
            assertNull(removed.poll())
        } finally {
            manager.release()
        }

        val restored = setup(startupIndex())
        try {
            assertEquals(active, removed.poll(5, TimeUnit.SECONDS))
            awaitCondition(pumpMain = true) { restored.isIdle }
            assertNull(disk.getDownload(active.id))
            assertEquals(queued, disk.getDownload(queued.id)?.request)
            assertEquals(Download.STATE_COMPLETED, disk.getDownload(queued.id)?.state)
        } finally {
            restored.release()
        }
    }

    @Test
    fun `a different same-ID attempt keeps its stop reason through cancellation and restart`() {
        disk.putDownload(download(active, Download.STATE_STOPPED, reason = 17))
        val replacement = request(active.id, "12345678-1234-1234-1234-123456789abd")
        val removed = LinkedBlockingQueue<DownloadRequest>()
        val cancellation = DownloadNotificationCancellation { true }
        val claimProcessed = CountDownLatch(1)
        val startup = startupIndex(cancellation)
        val observed = object : WritableDownloadIndex by startup {
            override fun putDownload(download: Download) {
                startup.putDownload(download)
                if (download.hasNotificationCancellation()) claimProcessed.countDown()
            }
        }
        val manager = DownloadManager(context, observed) { request ->
            object : Downloader {
                override fun download(listener: Downloader.ProgressListener?) = error("Stopped replacement started")
                override fun cancel() = Unit
                override fun remove() { removed.add(request) }
            }
        }
        manager.addListener(cancellation)
        var closed = false
        try {
            awaitCondition(pumpMain = true) { manager.isInitialized }
            manager.addDownload(replacement, 31)
            awaitCondition { disk.getDownload(active.id)?.request == replacement }
            assertEquals(active, manager.currentDownloads.single().request)

            cancellation.cancelOngoing(manager) { Closeable { closed = true } }
            assertTrue(claimProcessed.await(5, TimeUnit.SECONDS))
            assertEquals(replacement, disk.getDownload(active.id)?.request)
            assertEquals(31, disk.getDownload(active.id)?.stopReason)
            awaitCondition(pumpMain = true) { manager.isIdle }

            assertEquals(replacement, manager.currentDownloads.single().request)
            assertEquals(31, manager.currentDownloads.single().stopReason)
            assertEquals(31, disk.getDownload(active.id)?.stopReason)
            assertNull(removed.poll())
            assertTrue(closed)
        } finally {
            manager.release()
        }

        startupIndex().setDownloadingStatesToQueued()
        assertEquals(replacement, disk.getDownload(active.id)?.request)
        assertEquals(31, disk.getDownload(active.id)?.stopReason)
        assertEquals(Download.STATE_STOPPED, disk.getDownload(active.id)?.state)
    }

    private fun start(manager: DownloadManager, running: CountDownLatch) {
        manager.requirements = Requirements(0)
        manager.resumeDownloads()
        manager.addDownload(active)
        assertTrue(running.await(5, TimeUnit.SECONDS))
        awaitCondition(pumpMain = true) { manager.currentDownloads.singleOrNull()?.state == Download.STATE_DOWNLOADING }
    }

    private fun awaitState(index: DownloadIndex, id: String, state: Int) =
        awaitCondition { index.getDownload(id)?.state == state }

    private fun awaitCondition(pumpMain: Boolean = false, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        do {
            if (pumpMain) shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(5)
        } while (System.nanoTime() < deadline)
        error("Media3 did not reach the expected state")
    }

    private fun startupIndex(cancellation: DownloadNotificationCancellation? = null): DownloadAttemptIndex {
        val cache = mockk<Cache>()
        every { cache.getContentMetadata(any()) } returns DefaultContentMetadata.EMPTY
        return DownloadAttemptIndex(disk, provider, cache, cancellation) { true }
    }

    private fun request(id: String, token: String = this.token) = DownloadRequest.Builder(id, Uri.parse("https://example.com/track"))
        .setCustomCacheKey(downloadAttemptCacheKey(id, token))
        .setData(encodeDownloadDisplayName("Track", token, DownloadQualityFormat.High, AudioQuality.HIGH))
        .build()

    private fun download(request: DownloadRequest, state: Int, reason: Int = Download.STOP_REASON_NONE) =
        Download(request, state, 10L, 20L, 4_000_000L, reason, Download.FAILURE_REASON_NONE,
            DownloadProgress().apply { bytesDownloaded = 1_392_640L })
}
