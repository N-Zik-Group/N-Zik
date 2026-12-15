package app.n_zik.android.download.utils

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.components.player.lyrics.LyricsPreloadInterrupted
import app.n_zik.android.core.coil.ArtworkPreloadResult
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.utils.downloadSyncedLyrics

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DownloadMetadataResumeTest {
    @Test
    fun `old callbacks cannot remove or resume a newer retry or staged replacement`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val item = MediaItem.Builder().setMediaId("retry").build()
        fun attempt(token: String?) = DownloadRequest.Builder(item.mediaId, Uri.parse("https://example.test/track"))
            .setData(encodeDownloadDisplayName("Track", token)).build()
        val legacy = attempt(null)
        val old = attempt("00000000-0000-4000-8000-000000000001")
        val retry = attempt("00000000-0000-4000-8000-000000000002")
        mockkStatic(::downloadNetworkBlocked)
        try {
            every { downloadNetworkBlocked(context, false) } returns true
            assertTrue(prepareDownloadMetadataResume(owner, legacy, restored = true))
            forgetDownloadMetadata(owner, old)
            assertTrue(prepareDownloadMetadataResume(owner, legacy, restored = false))
            forgetDownloadMetadata(owner, legacy)
            assertFalse(prepareDownloadMetadataResume(owner, legacy, restored = false))
            for (active in listOf(retry, retry.stageReplacement())) {
                registerDownloadMetadata(owner, item, retry)
                for (stale in listOf(legacy, old, old.stageReplacement())) {
                    forgetDownloadMetadata(owner, stale)
                    assertFalse(prepareDownloadMetadataResume(owner, stale, restored = true))
                    resumeDownloadMetadata(context, owner, stale)
                }
                assertTrue(prepareDownloadMetadataResume(owner, active, restored = false))
                forgetDownloadMetadata(owner, active)
                assertFalse(prepareDownloadMetadataResume(owner, retry, restored = false))
            }
            verify(exactly = 0) { downloadNetworkBlocked(context, false) }
        } finally {
            forgetDownloadMetadata(owner, retry)
            forgetDownloadMetadata(owner, legacy)
            unmockkStatic(::downloadNetworkBlocked)
        }
    }

    @Test
    fun `service release drops only the rejected normal or replacement attempt before reconnect`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val helper = mockk<MyDownloadHelper>()
        val ledger = DownloadCommandLedger(helper, this)
        val item = MediaItem.Builder().setMediaId("rejected").build()
        val oldToken = "00000000-0000-4000-8000-000000000001"
        val token = "00000000-0000-4000-8000-000000000002"
        fun request(addToken: String) = DownloadRequest.Builder(item.mediaId, Uri.parse("https://example.test/track"))
            .setData(encodeDownloadDisplayName("Track", addToken)).build()
        val old = request(oldToken)
        val active = request(token)
        every { helper.isSongDownloaded(item.mediaId) } returns true
        mockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics)
        try {
            every { downloadNetworkBlocked(context, false) } returns true
            for (replacement in listOf(false, true)) {
                if (replacement) assertTrue(ledger.reserveQualityReplacement(owner, active))
                else assertTrue(ledger.reserveDownloadAdd(owner, item.mediaId, token, skipExisting = false))
                registerDownloadMetadata(owner, item, active)
                resumeDownloadMetadata(context, owner, active)
                ledger.releaseDownloadAdd(old)
                assertFalse(ledger.releaseRejectedQualityReplacement(old))
                assertTrue(prepareDownloadMetadataResume(owner, active, restored = false))
                if (replacement) assertTrue(ledger.releaseRejectedQualityReplacement(active))
                else ledger.releaseDownloadAdd(active)
                assertFalse(prepareDownloadMetadataResume(owner, active, restored = false))
            }
            every { downloadNetworkBlocked(context, false) } returns false
            onMetadataPolicyChanged(context, owner, current = true)
            coVerify(exactly = 0) { downloadSyncedLyrics(any(), any()) }
        } finally {
            forgetDownloadMetadata(owner, active)
            unmockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics)
        }
    }

    @Test
    fun `transfer retries interrupted lyrics for the same owner without repeating completed lyrics`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val item = MediaItem.Builder().setMediaId("waiting-song")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").setArtworkUri(Uri.parse("https://example.com/art")).build())
            .build()
        var blocked = true
        val request = DownloadRequest.Builder(item.mediaId, Uri.parse("https://example.test/track")).build()
        mockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics)
        mockkObject(ImageCacheFactory)
        try {
            every { downloadNetworkBlocked(context, false) } answers { blocked }
            var interrupted = false
            coEvery { downloadSyncedLyrics(any(), any()) } coAnswers {
                val eligible = secondArg<() -> Boolean>()
                assertTrue(eligible())
                blocked = true
                assertTrue(!eligible())
                if (!interrupted) {
                    interrupted = true
                    throw LyricsPreloadInterrupted()
                }
            }
            coEvery { ImageCacheFactory.preloadImage(any(), any(), any()) } returns ArtworkPreloadResult.FINISHED
            registerDownloadMetadata(owner, item, request)
            preloadDownloadMetadata(context, request, owner)
            coVerify(exactly = 0) { downloadSyncedLyrics(any(), any()) }
            blocked = false
            resumeDownloadMetadata(context, owner.copy(consumer = owner.consumer.copy(generation = "other")), request)
            coVerify(exactly = 0) { downloadSyncedLyrics(any(), any()) }
            resumeDownloadMetadata(context, owner, request)
            coVerify(exactly = 0) { ImageCacheFactory.preloadImage(any(), any(), any()) }
            blocked = false
            resumeDownloadMetadata(context, owner, request)
            coVerify(exactly = 0) { ImageCacheFactory.preloadImage(any(), any(), any()) }
            blocked = false
            repeat(2) { resumeDownloadMetadata(context, owner, request) }
            coVerify(exactly = 2) { downloadSyncedLyrics(any(), any()) }
            coVerify(exactly = 1) { ImageCacheFactory.preloadImage("https://example.com/art", any(), any()) }
        } finally {
            forgetDownloadMetadata(owner, request)
            unmockkObject(ImageCacheFactory)
            unmockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics)
        }
    }

    @Test
    fun `a restored transfer loads local library metadata once and only when allowed`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val item = MediaItem.Builder().setMediaId("restored-song")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").setArtworkUri(Uri.parse("https://example.com/art")).build())
            .build()
        var blocked = true
        val request = DownloadRequest.Builder(item.mediaId, Uri.parse("https://example.test/track")).build()
        mockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics, ::qualityRefreshMediaItem)
        mockkObject(ImageCacheFactory)
        try {
            every { downloadNetworkBlocked(context, false) } answers { blocked }
            coEvery { qualityRefreshMediaItem(item.mediaId) } returns item
            coEvery { downloadSyncedLyrics(any(), any()) } just Runs
            coEvery { ImageCacheFactory.preloadImage(any(), any(), any()) } returns ArtworkPreloadResult.FINISHED
            assertTrue(prepareDownloadMetadataResume(owner, request, restored = true))
            resumeDownloadMetadata(context, owner, request)
            coVerify(exactly = 0) { qualityRefreshMediaItem(any()) }
            blocked = false
            repeat(2) { resumeDownloadMetadata(context, owner, request) }
            coVerify(exactly = 1) { qualityRefreshMediaItem(item.mediaId) }
            coVerify(exactly = 1) { downloadSyncedLyrics(any(), any()) }
            coVerify(exactly = 1) { ImageCacheFactory.preloadImage("https://example.com/art", any(), any()) }
        } finally {
            forgetDownloadMetadata(owner, request)
            unmockkObject(ImageCacheFactory)
            unmockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics, ::qualityRefreshMediaItem)
        }
    }

    @Test
    fun `completion before transfer dispatch or during lyrics preserves the artwork exactly once`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val item = MediaItem.Builder().setMediaId("fast-song")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").setArtworkUri(Uri.parse("https://example.com/art")).build())
            .build()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val request = DownloadRequest.Builder(item.mediaId, Uri.parse("https://example.test/track")).build()
        mockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics, ::qualityRefreshMediaItem)
        mockkObject(ImageCacheFactory)
        try {
            every { downloadNetworkBlocked(context, false) } returns false
            coEvery { qualityRefreshMediaItem(item.mediaId) } returns item
            coEvery { downloadSyncedLyrics(any(), any()) } coAnswers {
                started.complete(Unit)
                release.await()
            }
            coEvery { ImageCacheFactory.preloadImage(any(), any(), any()) } returns ArtworkPreloadResult.FINISHED
            assertTrue(prepareDownloadMetadataResume(owner, request, restored = true))
            val transfer = launch { resumeDownloadMetadata(context, owner, request) }
            started.await()
            val completion = launch { resumeDownloadMetadata(context, owner, request) }
            yield()
            release.complete(Unit)
            transfer.join()
            completion.join()
            coVerify(exactly = 1) { ImageCacheFactory.preloadImage("https://example.com/art", any(), any()) }
            assertTrue(prepareDownloadMetadataResume(owner, request, restored = true))
            resumeDownloadMetadata(context, owner, request)
            resumeDownloadMetadata(context, owner, request)
            coVerify(exactly = 2) { downloadSyncedLyrics(any(), any()) }
            coVerify(exactly = 2) { ImageCacheFactory.preloadImage("https://example.com/art", any(), any()) }
            assertTrue(!prepareDownloadMetadataResume(owner, request, restored = false))
        } finally {
            release.complete(Unit)
            forgetDownloadMetadata(owner, request)
            unmockkObject(ImageCacheFactory)
            unmockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics, ::qualityRefreshMediaItem)
        }
    }

    @Test
    fun `completion during an interrupted fetch retries only live work when wifi returns`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val item = MediaItem.Builder().setMediaId("interrupted")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").build()).build()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var blocked = false
        val request = DownloadRequest.Builder(item.mediaId, Uri.parse("https://example.test/track")).build()
        mockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics)
        mockkObject(ImageCacheFactory)
        try {
            every { downloadNetworkBlocked(context, false) } answers { blocked }
            coEvery { downloadSyncedLyrics(any(), any()) } coAnswers {
                if (started.complete(Unit)) {
                    release.await()
                    if (!secondArg<() -> Boolean>()()) throw LyricsPreloadInterrupted()
                }
            }
            coEvery { ImageCacheFactory.preloadImage(any(), any(), any()) } returns ArtworkPreloadResult.FINISHED
            registerDownloadMetadata(owner, item, request)
            val transfer = launch { resumeDownloadMetadata(context, owner, request) }
            started.await()
            blocked = true
            val completion = launch { resumeDownloadMetadata(context, owner, request) }
            yield()
            release.complete(Unit)
            transfer.join()
            completion.join()
            onMetadataPolicyChanged(context, owner, current = true)
            coVerify(exactly = 1) { downloadSyncedLyrics(any(), any()) }
            coVerify(exactly = 0) { ImageCacheFactory.preloadImage(any(), any(), any()) }
            blocked = false
            repeat(2) { onMetadataPolicyChanged(context, owner, current = true) }
            coVerify(exactly = 2) { downloadSyncedLyrics(any(), any()) }
            coVerify(exactly = 1) { ImageCacheFactory.preloadImage(any(), any(), any()) }

            blocked = true
            registerDownloadMetadata(owner, item, request)
            resumeDownloadMetadata(context, owner, request)
            onMetadataPolicyChanged(context, owner, current = false)
            assertTrue(!prepareDownloadMetadataResume(owner, request, restored = false))
            registerDownloadMetadata(owner, item, request)
            forgetDownloadMetadata(owner, request)
            blocked = false
            preloadDownloadMetadata(context, request, owner)
            onMetadataPolicyChanged(context, owner, current = true)
            coVerify(exactly = 2) { downloadSyncedLyrics(any(), any()) }
        } finally {
            release.complete(Unit)
            forgetDownloadMetadata(owner, request)
            unmockkObject(ImageCacheFactory)
            unmockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics)
        }
    }

    @Test
    fun `completed audio recovers artwork only after wifi returns and discards stale checkpoints`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val journal = DownloadMetadataJournal(context, owner)
        val token = "00000000-0000-4000-8000-000000000001"
        val id = "ABXtWqmArUU"
        val cancelled = "ABXtWqmArUV"
        val item = MediaItem.Builder().setMediaId(id)
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").setArtworkUri(Uri.parse("https://example.test/art")).build())
            .build()
        fun request(song: String) = DownloadRequest.Builder(song, Uri.parse("https://example.test/track"))
            .setCustomCacheKey(downloadAttemptCacheKey(song, token))
            .setData(encodeDownloadDisplayName("Track", token)).build()
        val active = request(id)
        val provider = StandaloneDatabaseProvider(context)
        val disk = DefaultDownloadIndex(provider)
        var blocked = false
        mockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics, ::qualityRefreshMediaItem)
        mockkObject(ImageCacheFactory)
        try {
            every { downloadNetworkBlocked(context, false) } answers { blocked }
            coEvery { qualityRefreshMediaItem(id) } returns item
            coEvery { downloadSyncedLyrics(any(), any()) } just Runs
            var attempts = 0
            coEvery { ImageCacheFactory.preloadImage(any(), any(), any()) } coAnswers {
                if (++attempts == 1) {
                    blocked = true
                    ArtworkPreloadResult.RETRY
                } else ArtworkPreloadResult.FINISHED
            }
            registerDownloadMetadata(owner, item, active, journal)
            resumeDownloadMetadata(context, owner, active)
            disk.putDownload(Download(active, Download.STATE_COMPLETED, 1, 2, 8, 0, 0))
            disk.putDownload(Download(request(cancelled), Download.STATE_STOPPED, 1, 2, 8, DOWNLOAD_NOTIFICATION_CANCEL, 0))
            journal.checkpoint(cancelled, token, DownloadMetadataStage.ARTWORK)
            journal.checkpoint("removed0000", token, DownloadMetadataStage.LYRICS)
            journal.checkpoint(id, token.dropLast(1) + "2", DownloadMetadataStage.LYRICS)

            // Drop process state while retaining only the persisted Media3 index and checkpoints.
            onMetadataPolicyChanged(context, owner, current = false)
            assertFalse(prepareDownloadMetadataResume(owner, active, restored = false))
            val other = owner.copy(consumer = owner.consumer.copy(generation = "other"))
            restoreDownloadMetadata(context, other, listOf(active)) { true }
            assertFalse(prepareDownloadMetadataResume(other, active, restored = false))
            val restarted = DownloadAttemptIndex(disk, provider, mockk(), restoreMetadata = { requests ->
                restoreDownloadMetadata(context, owner, requests) { disk.getDownload(it.id)?.request == it }
            }) { true }
            restarted.setDownloadingStatesToQueued()
            assertTrue(prepareDownloadMetadataResume(owner, active, restored = false))
            assertFalse(prepareDownloadMetadataResume(owner, request(cancelled), restored = false))
            resumeDownloadMetadata(context, owner, active)
            coVerify(exactly = 0) { qualityRefreshMediaItem(any()) }
            blocked = false
            repeat(2) { onMetadataPolicyChanged(context, owner, current = true) }
            assertEquals(2, attempts)
            coVerify(exactly = 1) { downloadSyncedLyrics(any(), any()) }
            coVerify(exactly = 1) { qualityRefreshMediaItem(id) }
            assertFalse(prepareDownloadMetadataResume(owner, active, restored = false))
            val prefs = context.getSharedPreferences("download_metadata_${owner.consumer.id}", Context.MODE_PRIVATE)
            assertTrue(prefs.all.isEmpty())
        } finally {
            forgetDownloadMetadata(owner, active)
            forgetDownloadMetadata(owner, request(cancelled))
            provider.close()
            unmockkObject(ImageCacheFactory)
            unmockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics, ::qualityRefreshMediaItem)
        }
    }

    @Test
    fun `transfer bursts preserve the artwork retry until an eligible policy change`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val item = MediaItem.Builder().setMediaId("burst")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").build()).build()
        val request = DownloadRequest.Builder(item.mediaId, Uri.parse("https://example.test/track")).build()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var current = true
        var blocked = false
        var attempts = 0
        mockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics)
        mockkObject(ImageCacheFactory)
        try {
            every { downloadNetworkBlocked(context, false) } answers { blocked }
            coEvery { downloadSyncedLyrics(any(), any()) } just Runs
            coEvery { ImageCacheFactory.preloadImage(any(), any(), any()) } coAnswers {
                attempts++
                started.complete(Unit)
                release.await()
                ArtworkPreloadResult.RETRY
            }
            registerDownloadMetadata(owner, item, request) { current }
            val dispatch = launch { resumeDownloadMetadata(context, owner, request) }
            started.await()
            val downloading = launch { resumeDownloadMetadata(context, owner, request) }
            val completed = launch { resumeDownloadMetadata(context, owner, request) }
            yield()
            release.complete(Unit)
            dispatch.join()
            downloading.join()
            completed.join()
            resumeDownloadMetadata(context, owner, request)
            assertEquals(1, attempts)
            blocked = true
            onMetadataPolicyChanged(context, owner, current = true)
            blocked = false
            val cancelled = launch { onMetadataPolicyChanged(context, owner, current = true) }
            testScheduler.advanceTimeBy(999)
            assertEquals(1, attempts)
            cancelled.cancelAndJoin()
            val reconnect = launch { onMetadataPolicyChanged(context, owner, current = true) }
            val duplicate = launch { onMetadataPolicyChanged(context, owner, current = true) }
            testScheduler.advanceTimeBy(999)
            assertEquals(1, attempts)
            reconnect.join()
            duplicate.join()
            assertEquals(2, attempts)
            val last = launch { onMetadataPolicyChanged(context, owner, current = true) }
            testScheduler.advanceTimeBy(1_999)
            assertEquals(2, attempts)
            current = false
            last.join()
            assertEquals(2, attempts)
            assertFalse(prepareDownloadMetadataResume(owner, request, restored = false))
            coVerify(exactly = 1) { downloadSyncedLyrics(any(), any()) }
        } finally {
            release.complete(Unit)
            forgetDownloadMetadata(owner, request)
            unmockkObject(ImageCacheFactory)
            unmockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics)
        }
    }

    @Test
    fun `reconnect during the first artwork fetch schedules one delayed retry`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val item = MediaItem.Builder().setMediaId("reconnect")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").build()).build()
        val request = DownloadRequest.Builder(item.mediaId, Uri.parse("https://example.test/track")).build()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var attempts = 0
        mockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics)
        mockkObject(ImageCacheFactory)
        try {
            every { downloadNetworkBlocked(context, false) } returns false
            coEvery { downloadSyncedLyrics(any(), any()) } just Runs
            coEvery { ImageCacheFactory.preloadImage(any(), any(), any()) } coAnswers {
                attempts++
                started.complete(Unit)
                release.await()
                ArtworkPreloadResult.RETRY
            }
            registerDownloadMetadata(owner, item, request)
            val dispatch = launch { resumeDownloadMetadata(context, owner, request) }
            started.await()
            val reconnect = launch { onMetadataPolicyChanged(context, owner, current = true) }
            val duplicate = launch { onMetadataPolicyChanged(context, owner, current = true) }
            yield()
            release.complete(Unit)
            dispatch.join()
            testScheduler.advanceTimeBy(999)
            assertEquals(1, attempts)
            reconnect.join()
            duplicate.join()
            assertEquals(2, attempts)
            assertTrue(prepareDownloadMetadataResume(owner, request, restored = false))
            coVerify(exactly = 1) { downloadSyncedLyrics(any(), any()) }
        } finally {
            release.complete(Unit)
            forgetDownloadMetadata(owner, request)
            unmockkObject(ImageCacheFactory)
            unmockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics)
        }
    }

    @Test
    fun `repeated artwork transport failures stop after three attempts without repeating lyrics`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val item = MediaItem.Builder().setMediaId("bounded")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").build()).build()
        val request = DownloadRequest.Builder(item.mediaId, Uri.parse("https://example.test/track")).build()
        mockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics)
        mockkObject(ImageCacheFactory)
        try {
            every { downloadNetworkBlocked(context, false) } returns false
            coEvery { downloadSyncedLyrics(any(), any()) } just Runs
            coEvery { ImageCacheFactory.preloadImage(any(), any(), any()) } returns ArtworkPreloadResult.RETRY
            registerDownloadMetadata(owner, item, request)
            resumeDownloadMetadata(context, owner, request)
            repeat(6) { onMetadataPolicyChanged(context, owner, current = true) }
            coVerify(exactly = 1) { downloadSyncedLyrics(any(), any()) }
            coVerify(exactly = 3) { ImageCacheFactory.preloadImage(any(), any(), any()) }
            assertFalse(prepareDownloadMetadataResume(owner, request, restored = false))
        } finally {
            forgetDownloadMetadata(owner, request)
            unmockkObject(ImageCacheFactory)
            unmockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics)
        }
    }
}
