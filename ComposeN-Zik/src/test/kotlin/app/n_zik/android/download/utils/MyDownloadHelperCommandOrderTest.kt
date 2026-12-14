package app.n_zik.android.download.utils

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.components.playlist.loadPlaylistSource
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.database.Database
import app.n_zik.android.download.services.DOWNLOAD_REMOVE_TOKEN_EXTRA
import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.enums.DownloadQualityFormat
import app.n_zik.android.utils.allowMobileDownloadsKey
import app.n_zik.android.utils.artistTextOrDb
import app.n_zik.android.utils.downloadSyncedLyrics
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.android.utils.preferences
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MyDownloadHelperCommandOrderTest {
    @Test
    fun `transfer retries blocked metadata once for the same owner without repeating lyrics`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val item = MediaItem.Builder().setMediaId("waiting-song")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").setArtworkUri(Uri.parse("https://example.com/art")).build())
            .build()
        var blocked = true
        mockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics)
        mockkObject(ImageCacheFactory)
        try {
            every { downloadNetworkBlocked(context, false) } answers { blocked }
            coEvery { downloadSyncedLyrics(any()) } coAnswers { blocked = true }
            coEvery { ImageCacheFactory.preloadImage(any(), any()) } just Runs
            preloadDownloadMetadata(context, item, owner)
            coVerify(exactly = 0) { downloadSyncedLyrics(any()) }
            blocked = false
            resumeDownloadMetadata(context, owner.copy(consumer = owner.consumer.copy(generation = "other")), item.mediaId)
            coVerify(exactly = 0) { downloadSyncedLyrics(any()) }
            resumeDownloadMetadata(context, owner, item.mediaId)
            coVerify(exactly = 0) { ImageCacheFactory.preloadImage(any(), any()) }
            blocked = false
            repeat(2) { resumeDownloadMetadata(context, owner, item.mediaId) }
            coVerify(exactly = 1) { downloadSyncedLyrics(any()) }
            coVerify(exactly = 1) { ImageCacheFactory.preloadImage("https://example.com/art", any()) }
        } finally {
            forgetDownloadMetadata(owner, item.mediaId)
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
        mockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics, ::qualityRefreshMediaItem)
        mockkObject(ImageCacheFactory)
        try {
            every { downloadNetworkBlocked(context, false) } answers { blocked }
            coEvery { qualityRefreshMediaItem(item.mediaId) } returns item
            coEvery { downloadSyncedLyrics(any()) } just Runs
            coEvery { ImageCacheFactory.preloadImage(any(), any()) } just Runs
            assertTrue(prepareDownloadMetadataResume(owner, item.mediaId, restored = true))
            resumeDownloadMetadata(context, owner, item.mediaId)
            coVerify(exactly = 0) { qualityRefreshMediaItem(any()) }
            blocked = false
            repeat(2) { resumeDownloadMetadata(context, owner, item.mediaId) }
            coVerify(exactly = 1) { qualityRefreshMediaItem(item.mediaId) }
            coVerify(exactly = 1) { downloadSyncedLyrics(any()) }
            coVerify(exactly = 1) { ImageCacheFactory.preloadImage("https://example.com/art", any()) }
        } finally {
            forgetDownloadMetadata(owner, item.mediaId)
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
        mockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics, ::qualityRefreshMediaItem)
        mockkObject(ImageCacheFactory)
        try {
            every { downloadNetworkBlocked(context, false) } returns false
            coEvery { qualityRefreshMediaItem(item.mediaId) } returns item
            coEvery { downloadSyncedLyrics(any()) } coAnswers {
                started.complete(Unit)
                release.await()
            }
            coEvery { ImageCacheFactory.preloadImage(any(), any()) } just Runs
            assertTrue(prepareDownloadMetadataResume(owner, item.mediaId, restored = true))
            val transfer = launch { resumeDownloadMetadata(context, owner, item.mediaId) }
            started.await()
            val completion = launch { resumeDownloadMetadata(context, owner, item.mediaId, completed = true) }
            kotlinx.coroutines.yield()
            release.complete(Unit)
            transfer.join()
            completion.join()
            coVerify(exactly = 1) { ImageCacheFactory.preloadImage("https://example.com/art", any()) }
            assertTrue(prepareDownloadMetadataResume(owner, item.mediaId, restored = true))
            resumeDownloadMetadata(context, owner, item.mediaId, completed = true)
            resumeDownloadMetadata(context, owner, item.mediaId)
            coVerify(exactly = 2) { downloadSyncedLyrics(any()) }
            coVerify(exactly = 2) { ImageCacheFactory.preloadImage("https://example.com/art", any()) }
            assertTrue(!prepareDownloadMetadataResume(owner, item.mediaId, restored = false))
        } finally {
            release.complete(Unit)
            forgetDownloadMetadata(owner, item.mediaId)
            unmockkObject(ImageCacheFactory)
            unmockkStatic(::downloadNetworkBlocked, ::downloadSyncedLyrics, ::qualityRefreshMediaItem)
        }
    }

    @Test
    fun `remove waits for its track to be scheduled and proceeds while lyrics are loading`() {
        val commands = Channel<Pair<String, String>>(Channel.UNLIMITED)
        val metadataStarted = CompletableDeferred<Unit>()
        val releaseMetadata = CompletableDeferred<Unit>()
        val lyricsStarted = CompletableDeferred<Unit>()
        val releaseLyrics = CompletableDeferred<Unit>()
        val context = object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
            override fun startService(service: Intent): ComponentName? {
                commands.trySend(checkNotNull(service.action) to checkNotNull(service.getStringExtra(DownloadService.KEY_CONTENT_ID)))
                return service.component
            }
        }
        val pending = MediaItem.Builder().setMediaId("pending-track")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").build())
            .build()
        val other = MediaItem.Builder().setMediaId("other-track").build()
        val prefs = context.preferences
        val previousMobile = prefs.all[allowMobileDownloadsKey] as? Boolean

        mockkObject(Database)
        mockkStatic("app.n_zik.android.utils.SyncedLyricsDownloadKt", "app.n_zik.android.utils.MediaItemUtilsKt")
        mockkStatic(::isNetworkConnected)
        val originalSchedule = MyDownloadHelper.scheduleDownloadRequest
        try {
            every { Database.asyncTransaction(any(), any()) } just Runs
            prefs.edit().putBoolean(allowMobileDownloadsKey, true).commit()
            every { isNetworkConnected(context) } returns true
            coEvery { pending.artistTextOrDb() } coAnswers {
                metadataStarted.complete(Unit)
                releaseMetadata.await()
                "Artist"
            }
            coEvery { downloadSyncedLyrics(any()) } coAnswers {
                lyricsStarted.complete(Unit)
                releaseLyrics.await()
            }
            MyDownloadHelper.scheduleDownloadRequest = { _, _, request ->
                commands.trySend(DownloadService.ACTION_ADD_DOWNLOAD to request.id)
                Result.success(Unit)
            }

            // JUnit 4 requires a synchronous test entry point for the suspended assertions.
            runBlocking {
                withTimeout(5_000) {
                    MyDownloadHelper.addDownload(context, pending)
                    metadataStarted.await()
                    MyDownloadHelper.removeDownload(context, pending)
                    MyDownloadHelper.removeDownload(context, other)

                    assertEquals(DownloadService.ACTION_REMOVE_DOWNLOAD to other.mediaId, commands.receive())
                    assertNull(withTimeoutOrNull(100) { commands.receive() })
                    releaseMetadata.complete(Unit)

                    assertEquals(DownloadService.ACTION_ADD_DOWNLOAD to pending.mediaId, commands.receive())
                    lyricsStarted.await()
                    assertEquals(DownloadService.ACTION_REMOVE_DOWNLOAD to pending.mediaId, commands.receive())
                }
            }
        } finally {
            releaseMetadata.complete(Unit)
            releaseLyrics.complete(Unit)
            prefs.edit().apply {
                if (previousMobile == null) remove(allowMobileDownloadsKey)
                else putBoolean(allowMobileDownloadsKey, previousMobile)
            }.commit()
            MyDownloadHelper.scheduleDownloadRequest = originalSchedule
            unmockkStatic("app.n_zik.android.utils.SyncedLyricsDownloadKt", "app.n_zik.android.utils.MediaItemUtilsKt")
            unmockkStatic(::isNetworkConnected)
            unmockkObject(Database)
        }
    }

    @Test
    fun `automatic adds skip a track while its scheduled command awaits the manager`() {
        val removals = Channel<Intent>(Channel.UNLIMITED)
        val context = object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
            override fun startService(service: Intent): ComponentName? {
                removals.trySend(service)
                return service.component
            }
        }
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val item = MediaItem.Builder().setMediaId("pending-automatic-track")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").build())
            .build()
        val scheduled = mutableListOf<DownloadRequest>()
        val originalSchedule = MyDownloadHelper.scheduleDownloadRequest
        mockkObject(ImageCacheFactory)
        mockkStatic("app.n_zik.android.utils.SyncedLyricsDownloadKt", "app.n_zik.android.utils.MediaItemUtilsKt")
        try {
            coEvery { item.artistTextOrDb() } returns "Artist"
            coEvery { downloadSyncedLyrics(any()) } just Runs
            coEvery { ImageCacheFactory.preloadImage(any(), any()) } just Runs
            MyDownloadHelper.scheduleDownloadRequest = { _, _, request ->
                scheduled += request
                Result.success(Unit)
            }

            // JUnit 4 requires a synchronous entry point for the suspended download queue.
            runBlocking {
                MyDownloadHelper.addDownloadInternal(context, item, owner, skipExisting = true)
                MyDownloadHelper.addDownloadInternal(context, item, owner, skipExisting = true)
                assertEquals(1, scheduled.size)

                val original = scheduled.single()
                MyDownloadHelper.syncDownloads(
                    Download(original, Download.STATE_COMPLETED, 0L, 0L, 0L,
                        Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE),
                    owner,
                )
                MyDownloadHelper.removeDownload(context, item)
                val rejectedRemoval = withTimeout(5_000) { removals.receive() }
                val token = checkNotNull(rejectedRemoval.getStringExtra(DOWNLOAD_REMOVE_TOKEN_EXTRA))
                MyDownloadHelper.releaseDownloadRemoval(item.mediaId, token)
                MyDownloadHelper.addDownloadInternal(context, item, owner, skipExisting = true)
                assertEquals(1, scheduled.size)

                MyDownloadHelper.removeDownload(context, item)
                MyDownloadHelper.addDownloadInternal(context, item, owner, skipExisting = true)
                assertEquals(2, scheduled.size)

                MyDownloadHelper.releaseDownloadAdd(original)
                MyDownloadHelper.syncDownloads(
                    Download(original, Download.STATE_REMOVING, 0L, 0L, 0L,
                        Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE),
                    owner,
                    removed = true,
                )
                MyDownloadHelper.addDownloadInternal(context, item, owner, skipExisting = true)
                assertEquals(2, scheduled.size)

                MyDownloadHelper.releaseDownloadAdd(scheduled.last())
                MyDownloadHelper.addDownloadInternal(context, item, owner, skipExisting = true)
                assertEquals(3, scheduled.size)
            }
        } finally {
            scheduled.forEach(MyDownloadHelper::releaseDownloadAdd)
            MyDownloadHelper.scheduleDownloadRequest = originalSchedule
            unmockkStatic("app.n_zik.android.utils.SyncedLyricsDownloadKt", "app.n_zik.android.utils.MediaItemUtilsKt")
            unmockkObject(ImageCacheFactory)
        }
    }

    @Test
    fun `logical removal is acknowledged while a different add token stages a quality replacement`() {
        var removal: Intent? = null
        val context = object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
            override fun startService(service: Intent): ComponentName? {
                removal = service
                return service.component
            }
        }
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val item = MediaItem.Builder().setMediaId("remove-with-staged-quality").build()
        val uri = Uri.parse("https://example.test/track")
        val low = DownloadRequest.Builder(item.mediaId, uri)
            .setData(encodeDownloadDisplayName("Track", "12345678-1234-1234-1234-123456789abc", DownloadQualityFormat.Low))
            .build()
        val high = DownloadRequest.Builder(item.mediaId, uri)
            .setData(encodeDownloadDisplayName("Track", "87654321-4321-4321-4321-123456789abc", DownloadQualityFormat.High))
            .build()
        val completed = Download(low, Download.STATE_COMPLETED, 0L, 0L, 8L,
            Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)

        try {
            MyDownloadHelper.syncDownloads(completed, owner)
            assertTrue(MyDownloadHelper.reserveQualityReplacement(owner, high))
            assertTrue(MyDownloadHelper.admitQualityReplacement(owner, high))

            // JUnit 4 needs a synchronous entry point to submit the serialized removal.
            runBlocking { MyDownloadHelper.requestDownloadRemoval(context, item, owner) }

            MyDownloadHelper.releaseDownloadAdd(high)
            MyDownloadHelper.syncDownloads(completed, owner, removed = true)
            // A later completed logical row may once again be selected for a quality refresh.
            MyDownloadHelper.syncDownloads(completed, owner)
            assertTrue(MyDownloadHelper.reserveQualityReplacement(owner, high))
        } finally {
            MyDownloadHelper.releaseRejectedQualityReplacement(high)
            MyDownloadHelper.releaseDownloadAdd(high)
            removal?.getStringExtra(DOWNLOAD_REMOVE_TOKEN_EXTRA)?.let { token ->
                MyDownloadHelper.releaseDownloadRemoval(item.mediaId, token)
            }
            MyDownloadHelper.syncDownloads(completed, owner, removed = true)
        }
    }

    @Test
    fun `losing the network after a replacement counts and preloads only the submitted title`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = mockk<MyDownloadHelper>(relaxed = true)
        val owner = mockk<ProfileDownloadCommands>()
        val quality = DownloadQualityFormat.High
        val submitted = MediaItem.Builder().setMediaId("submitted").build()
        val refresh = MyDownloadHelper.QualityRefresh(owner, quality, listOf(submitted.mediaId, "not-submitted"))
        val attempted = mutableListOf<String>()
        var online = true

        mockkObject(ProfileDownloadCommands.Companion)
        mockkStatic(::isNetworkConnected, ::preloadDownloadMetadata)
        try {
            every { ProfileDownloadCommands.capture(context) } returns owner
            every { owner.isPaused(context) } returns false
            every { helper.downloadQualityFormat } returns quality
            every { isNetworkConnected(context) } answers { online }
            coEvery { preloadDownloadMetadata(context, any(), any()) } just Runs

            val result = helper.submitQualityRefresh(context, refresh, scope = this) { songId ->
                attempted += songId
                online = false
                submitted
            }
            testScheduler.runCurrent()

            assertEquals(1, result)
            assertEquals(listOf(submitted.mediaId), attempted)
            verify(exactly = 1) { helper.startBatchDownload(2) }
            verify(exactly = 1) { helper.skipBatchCompleted(1) }
            verify(exactly = 0) { helper.resetBatch() }
            coVerify(exactly = 1) { preloadDownloadMetadata(context, any(), any()) }
            coVerify(exactly = 1) { preloadDownloadMetadata(context, submitted, owner) }
        } finally {
            unmockkStatic(::isNetworkConnected, ::preloadDownloadMetadata)
            unmockkObject(ProfileDownloadCommands.Companion)
        }
    }

    @Test
    fun `a failed continuation reports incomplete scheduling and keeps playable saved tracks`() {
        val remote = MediaItem.Builder().setMediaId("online").build()
        val local = MediaItem.Builder().setMediaId("local:12").build()
        var incomplete = 0

        assertEquals(listOf(remote), chooseBookmarkedPlaylistTracks(null, listOf(local, remote)) { incomplete++ })
        assertEquals(1, incomplete)
        assertEquals(emptyList<MediaItem>(), chooseBookmarkedPlaylistTracks(emptyList(), listOf(remote)) { incomplete++ })
        assertEquals(1, incomplete)
    }

    @Test
    fun `known complete tracks keep first occurrences and skip remote loading`() {
        val first = MediaItem.Builder().setMediaId("first").build()
        val second = MediaItem.Builder().setMediaId("second").build()
        val duplicate = first.buildUpon()
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Duplicate").build())
            .build()
        val browseId = "PLsource"

        mockkStatic(::loadPlaylistSource)
        try {
            coEvery { loadPlaylistSource(browseId) } returns emptyList()

            // JUnit 4 needs a synchronous entry point to exercise source selection.
            val selected = runBlocking {
                selectBookmarkedPlaylistTracks(browseId, null, listOf(first, second, duplicate)) {
                    error("Complete tracks do not require a post-load owner check")
                }
            }

            assertEquals(listOf("first", "second"), selected?.map(MediaItem::mediaId))
            assertSame(first, selected?.first())
            coVerify(exactly = 0) { loadPlaylistSource(browseId) }
        } finally {
            unmockkStatic(::loadPlaylistSource)
        }
    }

    @Test
    fun `playlist source is discarded when ownership changes during the remote load`() {
        val browseId = "PLsource"
        var isCurrentOwner = true
        mockkStatic(::loadPlaylistSource)
        try {
            coEvery { loadPlaylistSource(browseId) } coAnswers {
                isCurrentOwner = false
                emptyList()
            }

            // JUnit 4 needs a synchronous entry point to exercise source selection.
            val selected = runBlocking {
                selectBookmarkedPlaylistTracks(browseId, null, null) { isCurrentOwner }
            }

            assertNull(selected)
            coVerify(exactly = 1) { loadPlaylistSource(browseId) }
        } finally {
            unmockkStatic(::loadPlaylistSource)
        }
    }
}
