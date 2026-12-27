package app.n_zik.android.data.downloads.manager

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
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.request.ArtworkPreloadResult
import app.n_zik.android.core.media.artistTextOrDb
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.metadata.chooseBookmarkedPlaylistTracks
import app.n_zik.android.data.downloads.metadata.encodeDownloadDisplayName
import app.n_zik.android.data.downloads.metadata.selectBookmarkedPlaylistTracks
import app.n_zik.android.data.downloads.progress.BatchDownloadProgress
import app.n_zik.android.data.downloads.services.DOWNLOAD_REMOVE_TOKEN_EXTRA
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.submission.preloadDownloadMetadata
import app.n_zik.android.data.downloads.validation.submitQualityRefresh
import app.n_zik.android.data.downloads.network.downloadNetworkBlocked
import app.n_zik.android.data.settings.allowMobileDownloadsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.feature.library.playlists.actions.loadPlaylistSource
import app.n_zik.android.feature.player.components.lyrics.download.downloadSyncedLyrics

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MyDownloadHelperCommandOrderTest {
    @Test
    fun `remove waits for its track to be scheduled without blocking another track`() {
        checkRemovalOrder(duringLyrics = false)
    }

    @Test
    fun `remove proceeds while lyrics are already loading`() {
        checkRemovalOrder(duringLyrics = true)
    }

    private fun checkRemovalOrder(duringLyrics: Boolean) {
        val commands = Channel<Pair<String, String>>(Channel.UNLIMITED)
        var addRequest: DownloadRequest? = null
        var removalToken: String? = null
        val metadataStarted = CompletableDeferred<Unit>()
        val releaseMetadata = CompletableDeferred<Unit>()
        val lyricsStarted = CompletableDeferred<Unit>()
        val releaseLyrics = CompletableDeferred<Unit>()
        val context = object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
            override fun startService(service: Intent): ComponentName? {
                service.getStringExtra(DOWNLOAD_REMOVE_TOKEN_EXTRA)?.let { removalToken = it }
                commands.trySend(checkNotNull(service.action) to checkNotNull(service.getStringExtra(DownloadService.KEY_CONTENT_ID)))
                return service.component
            }
        }
        val pending = MediaItem.Builder().setMediaId("pending-track-$duringLyrics")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").build())
            .build()
        val other = MediaItem.Builder().setMediaId("other-track").build()
        val prefs = context.preferences
        val previousMobile = prefs.all[allowMobileDownloadsKey] as? Boolean

        mockkObject(Database)
        mockkStatic("app.n_zik.android.feature.player.components.lyrics.download.SyncedLyricsDownloadKt", "app.n_zik.android.core.media.MediaItemUtilsKt")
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
            coEvery { downloadSyncedLyrics(any(), any()) } coAnswers {
                lyricsStarted.complete(Unit)
                releaseLyrics.await()
            }
            MyDownloadHelper.scheduleDownloadRequest = { _, _, request ->
                addRequest = request
                commands.trySend(DownloadService.ACTION_ADD_DOWNLOAD to request.id)
                Result.success(Unit)
            }

            // JUnit 4 requires a synchronous test entry point for the suspended assertions.
            runBlocking {
                withTimeout(5_000) {
                    MyDownloadHelper.addDownload(context, pending)
                    metadataStarted.await()
                    if (!duringLyrics) MyDownloadHelper.removeDownload(context, pending)
                    MyDownloadHelper.removeDownload(context, other)

                    assertEquals(DownloadService.ACTION_REMOVE_DOWNLOAD to other.mediaId, commands.receive())
                    assertNull(withTimeoutOrNull(100) { commands.receive() })
                    releaseMetadata.complete(Unit)

                    assertEquals(DownloadService.ACTION_ADD_DOWNLOAD to pending.mediaId, commands.receive())
                    if (duringLyrics) {
                        lyricsStarted.await()
                        MyDownloadHelper.removeDownload(context, pending)
                    }
                    assertEquals(DownloadService.ACTION_REMOVE_DOWNLOAD to pending.mediaId, commands.receive())
                }
            }
        } finally {
            releaseMetadata.complete(Unit)
            addRequest?.let(MyDownloadHelper::releaseDownloadAdd)
            removalToken?.let { MyDownloadHelper.releaseDownloadRemoval(pending.mediaId, it) }
            releaseLyrics.complete(Unit)
            prefs.edit().apply {
                if (previousMobile == null) remove(allowMobileDownloadsKey)
                else putBoolean(allowMobileDownloadsKey, previousMobile)
            }.commit()
            MyDownloadHelper.scheduleDownloadRequest = originalSchedule
            unmockkStatic("app.n_zik.android.feature.player.components.lyrics.download.SyncedLyricsDownloadKt", "app.n_zik.android.core.media.MediaItemUtilsKt")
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
        mockkStatic("app.n_zik.android.feature.player.components.lyrics.download.SyncedLyricsDownloadKt", "app.n_zik.android.core.media.MediaItemUtilsKt")
        try {
            coEvery { item.artistTextOrDb() } returns "Artist"
            coEvery { downloadSyncedLyrics(any(), any()) } just Runs
            coEvery { ImageCacheFactory.preloadImage(any(), any(), any()) } returns ArtworkPreloadResult.FINISHED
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
            unmockkStatic("app.n_zik.android.feature.player.components.lyrics.download.SyncedLyricsDownloadKt", "app.n_zik.android.core.media.MediaItemUtilsKt")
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
        val submitted = DownloadRequest.Builder("submitted", Uri.parse("https://example.test/track")).build()
        val refresh = MyDownloadHelper.QualityRefresh(owner, quality, listOf(submitted.id, "not-submitted"))
        val attempted = mutableListOf<String>()
        var online = true

        mockkObject(ProfileDownloadCommands.Companion)
        mockkStatic(::isNetworkConnected, ::preloadDownloadMetadata, ::downloadNetworkBlocked)
        try {
            every { ProfileDownloadCommands.capture(context) } returns owner
            every { owner.isPaused(context) } returns false
            val progress = BatchDownloadProgress()
            every { helper.batchProgress } returns progress
            every { helper.startBatchDownload(2) } answers { progress.startBatchDownload(2) }
            every { helper.downloadQualityFormat } returns quality
            every { isNetworkConnected(context) } answers { online }
            every { downloadNetworkBlocked(context) } returns false
            coEvery { preloadDownloadMetadata(context, any(), any()) } just Runs

            val result = helper.submitQualityRefresh(context, refresh, scope = this) { songId ->
                attempted += songId
                online = false
                submitted
            }
            testScheduler.runCurrent()

            assertEquals(1, result)
            assertEquals(listOf(submitted.id), attempted)
            verify(exactly = 1) { helper.startBatchDownload(2) }
            assertEquals(1, progress.batchCompleted)
            verify(exactly = 0) { helper.resetBatch() }
            coVerify(exactly = 1) { preloadDownloadMetadata(context, any(), any()) }
            coVerify(exactly = 1) { preloadDownloadMetadata(context, submitted, owner) }
        } finally {
            unmockkStatic(::isNetworkConnected, ::preloadDownloadMetadata, ::downloadNetworkBlocked)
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
