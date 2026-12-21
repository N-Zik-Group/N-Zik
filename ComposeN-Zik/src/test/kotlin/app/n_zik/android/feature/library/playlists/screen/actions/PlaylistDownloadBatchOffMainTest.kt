package app.n_zik.android.feature.library.playlists.screen.actions

import java.util.concurrent.CopyOnWriteArrayList
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.datasource.cache.Cache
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
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.feature.library.media.dialog.runAdmittedDownloadBatch
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.FormatTable
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.submission.DownloadCommandLedger
import app.n_zik.android.data.downloads.utils.submission.DownloadSubmission
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.models.Song
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint

/** Covers playlist download commands and their streaming-cache effects. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaylistDownloadBatchOffMainTest {
    // runBlocking lets synchronous JUnit methods await suspend calls before checking results.

    private val callerThread = Thread.currentThread()

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun songItem(id: String, title: String) = Innertube.SongItem(
        info = Innertube.Info(
            name = title,
            endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)
        ),
        authors = null,
        album = null,
        durationText = "3:00",
        thumbnail = null,
        explicit = false
    )

    private fun songs(count: Int) = (1..count).map { songItem("id_$it", "Song $it") }

    private fun download(id: String, state: Int): Download {
        val request = DownloadRequest.Builder(id, Uri.parse("https://example.com/$id")).build()
        val failure = if (state == Download.STATE_FAILED) Download.FAILURE_REASON_UNKNOWN else Download.FAILURE_REASON_NONE
        return Download(request, state, 0L, 0L, 0L, Download.STOP_REASON_NONE, failure)
    }

    private fun removalOwner(context: Context): ProfileDownloadCommands {
        val profile = ProfileStorageIdentity("profile", "generation")
        val owner = ProfileDownloadCommands(profile, profile)
        mockkObject(ProfileDownloadCommands.Companion, Toaster)
        every { ProfileDownloadCommands.capture(context) } returns owner
        every { Toaster.s(R.string.library_cleanup_download_removal_requested) } just Runs
        return owner
    }

    private fun stubWriteBatch() {
        mockkObject(Database)
        coEvery { Database.awaitWriteBatch<Unit>(1, any()) } coAnswers {
            secondArg<suspend Database.() -> Unit>().invoke(Database)
        }
    }

    @Test
    fun `removeDownload only removes existing download requests and preserves streaming cache`() = runBlocking {
        val steps = CopyOnWriteArrayList<String>()
        val cache = mockk<Cache>()
        every { cache.removeResource(any()) } answers { steps += "cache" }
        val context = mockk<Context>(relaxed = true)

        val threads = CopyOnWriteArrayList<Thread>()
        mockkObject(MyDownloadHelper)
        every { MyDownloadHelper.downloads } returns MutableStateFlow(
            mapOf("id_1" to mockk<Download>(), "id_3" to mockk<Download>()),
        )
        val owner = removalOwner(context)
        coEvery { MyDownloadHelper.requestDownloadRemoval(context, any(), owner) } coAnswers {
            threads += Thread.currentThread()
            steps += "remove:${secondArg<MediaItem>().mediaId}"
        }

        withContext(NzikDispatchers.DATA) {
            processPlaylistBatch(songs(3), context, downloadState = true)
        }

        assertEquals(listOf("remove:id_1", "remove:id_3"), steps)
        assertEquals(2, threads.size)
        threads.forEach { assertNotEquals(callerThread, it) }
        coVerify(exactly = 2) { MyDownloadHelper.requestDownloadRemoval(context, any(), owner) }
        verify(exactly = 1) { Toaster.s(R.string.library_cleanup_download_removal_requested) }
        verify(exactly = 0) { cache.removeResource(any()) }
    }

    @Test
    fun `online playlist skips completed and in-flight downloads and preserves the streaming cache`() = runBlocking {
        val cache = mockk<Cache>()
        val context = mockk<Context>(relaxed = true)

        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        every { NetworkQualityHelper.isNetworkAvailable(any()) } returns true

        val threads = CopyOnWriteArrayList<Thread>()
        val states = mapOf("id_3" to Download.STATE_COMPLETED, "id_4" to Download.STATE_FAILED,
            "id_5" to Download.STATE_QUEUED, "id_6" to Download.STATE_DOWNLOADING,
            "id_7" to Download.STATE_RESTARTING, "id_8" to Download.STATE_REMOVING)
        val requested = CopyOnWriteArrayList<String>()
        mockkObject(MyDownloadHelper)
        every { MyDownloadHelper.downloads } returns MutableStateFlow(states.mapValues { (id, state) -> download(id, state) })
        val owner = removalOwner(context)
        coEvery { MyDownloadHelper.addDownloadInBatch(context, any(), owner) } coAnswers {
            threads += Thread.currentThread()
            val id = secondArg<MediaItem>().mediaId
            requested += id
            id != "id_2"
        }
        stubWriteBatch()
        val formats = mockk<FormatTable>(relaxed = true)
        every { Database.formatTable } returns formats
        coEvery { Database.awaitWriteBatch<Unit>(3, any()) } coAnswers {
            secondArg<suspend Database.() -> Unit>().invoke(Database)
        }

        withContext(NzikDispatchers.DATA) {
            processPlaylistBatch(songs(8), context, downloadState = false)
        }

        assertEquals(listOf("id_1", "id_2", "id_4"), requested)
        verify(exactly = 1) { MyDownloadHelper.startBatchDownload(3) }
        assertEquals(1, MyDownloadHelper.batchCompleted)
        assertEquals(3, threads.size)
        threads.forEach { assertNotEquals(callerThread, it) }
        verify(exactly = 0) { cache.removeResource(any()) }
        coVerify(exactly = 0) { formats.deleteBySongId(any()) }
    }

    @Test
    fun `ready tracks bypass repairs and only removed attempts resume outside the writer`() = runTest {
        val context = mockk<Context>(relaxed = true)
        val owner = removalOwner(context)
        val removed = download("id_1", Download.STATE_COMPLETED)
        val repaired = download("id_2", Download.STATE_COMPLETED)
        val replaced = download("id_3", Download.STATE_COMPLETED)
        val attempts = listOf(removed, repaired, replaced)
        val transfers = MutableStateFlow(attempts.associateBy { it.request.id })
        val ledger = DownloadCommandLedger(MyDownloadHelper, this)
        mockkObject(MyDownloadHelper, NetworkQualityHelper, Database)
        every { MyDownloadHelper.downloads } returns transfers
        every { MyDownloadHelper.recoveringDownloads } returns ledger.recovering
        every { NetworkQualityHelper.isNetworkConnected(context) } returns true
        coEvery { MyDownloadHelper.forEachReadyMediaItem(any(), any()) } coAnswers {
            ledger.forEachReady(firstArg<List<MediaItem>>(), MediaItem::mediaId, secondArg<suspend (MediaItem) -> Unit>())
        }
        val requested = mutableListOf<String>()
        coEvery { MyDownloadHelper.addDownloadInBatch(context, any(), owner) } coAnswers {
            requested += secondArg<MediaItem>().mediaId
            true
        }
        attempts.forEach { assertTrue(ledger.beginCheck(it)) }
        val batch = launch { processPlaylistBatch(songs(5) + songs(1), context, false) }
        yield()
        assertEquals(listOf("id_4", "id_5"), requested)
        assertTrue(batch.isActive)
        transfers.value = transfers.value - "id_1" + ("id_3" to download("id_3", Download.STATE_COMPLETED))
        ledger.finishCheck(repaired, retired = false)
        ledger.finishCheck(replaced, retired = true)
        ledger.finishCheck(removed, retired = true)
        batch.join()
        assertEquals(listOf("id_4", "id_5", "id_1"), requested)
        verify(exactly = 1) { MyDownloadHelper.startBatchDownload(5) }
        assertEquals(2, MyDownloadHelper.batchCompleted)
        coVerify(exactly = 0) { Database.awaitWriteBatch<Unit>(any(), any()) }
    }

    @Test
    fun `cancel and stale browse suppress late recovery dispatch`() = runTest {
        val context = mockk<Context>(relaxed = true)
        removalOwner(context)
        val attempt = download("id_1", Download.STATE_COMPLETED)
        val transfers = MutableStateFlow(mapOf("id_1" to attempt))
        val ledger = DownloadCommandLedger(MyDownloadHelper, this)
        mockkObject(MyDownloadHelper, NetworkQualityHelper)
        every { MyDownloadHelper.downloads } returns transfers
        every { MyDownloadHelper.recoveringDownloads } returns ledger.recovering
        every { NetworkQualityHelper.isNetworkConnected(context) } returns true
        coEvery { MyDownloadHelper.forEachReadyMediaItem(any(), any()) } coAnswers {
            ledger.forEachReady(firstArg<List<MediaItem>>(), MediaItem::mediaId, secondArg<suspend (MediaItem) -> Unit>())
        }
        assertTrue(ledger.beginCheck(attempt))
        val cancelled = launch { processPlaylistBatch(songs(1), context, false) }
        yield()
        assertTrue(cancelled.isActive)
        cancelled.cancelAndJoin()
        var current = true
        val stale = launch { processPlaylistBatch(songs(1), context, false) { current } }
        yield()
        assertTrue(stale.isActive)
        current = false
        transfers.value = emptyMap()
        ledger.finishCheck(attempt, retired = true)
        stale.join()
        coVerify(exactly = 0) { MyDownloadHelper.addDownloadInBatch(any(), any(), any()) }
    }

    @Test
    fun `loss of network or browse ends the batch without waiting for a blocked track`() = runTest {
        val context = mockk<Context>(relaxed = true)
        removalOwner(context)
        val attempt = download("id_1", Download.STATE_COMPLETED)
        val ledger = DownloadCommandLedger(MyDownloadHelper, this)
        mockkObject(MyDownloadHelper, NetworkQualityHelper)
        every { MyDownloadHelper.downloads } returns MutableStateFlow(mapOf("id_1" to attempt))
        every { MyDownloadHelper.recoveringDownloads } returns ledger.recovering
        every { Toaster.noInternet() } just Runs
        var online = true
        var loseNetwork = true
        var current = true
        every { NetworkQualityHelper.isNetworkConnected(context) } answers { online }
        coEvery { MyDownloadHelper.forEachReadyMediaItem(any(), any()) } coAnswers {
            val submit = secondArg<suspend (MediaItem) -> Unit>()
            ledger.forEachReady(firstArg<List<MediaItem>>(), MediaItem::mediaId) { item ->
                if (loseNetwork) online = false else current = false
                submit(item)
            }
        }
        assertTrue(ledger.beginCheck(attempt))
        val disconnected = launch { processPlaylistBatch(songs(2), context, false) }
        yield()
        assertTrue(disconnected.isCompleted)
        assertFalse(MyDownloadHelper.isBatchActive)
        online = true
        loseNetwork = false
        val stale = launch { processPlaylistBatch(songs(2), context, false) { current } }
        yield()
        assertTrue(stale.isCompleted)
        assertFalse(MyDownloadHelper.isBatchActive)
        ledger.finishCheck(attempt, retired = false)
        verify(exactly = 1) { Toaster.noInternet() }
        coVerify(exactly = 0) { MyDownloadHelper.addDownloadInBatch(any(), any(), any()) }
    }

    @Test
    fun `invalidation after reservation releases the add without dispatch`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = removalOwner(context)
        val ledger = DownloadCommandLedger(MyDownloadHelper, this)
        val submission = DownloadSubmission(MyDownloadHelper, this, ledger, mockk())
        mockkObject(MyDownloadHelper, NetworkQualityHelper, Database)
        every { MyDownloadHelper.downloads } returns MutableStateFlow(emptyMap<String, Download>())
        every { NetworkQualityHelper.isNetworkConnected(context) } returns true
        every { Database.asyncTransaction(any(), any()) } just Runs
        coEvery { MyDownloadHelper.addDownloadInBatch(context, any(), owner) } coAnswers {
            val metadata = MediaMetadata.Builder().setTitle("Track").setArtist("Artist").build()
            val item = secondArg<MediaItem>().buildUpon().setMediaMetadata(metadata).build()
            submission.addDownloadInBatch(context, item, owner)
        }
        var invalidated = false
        processPlaylistBatch(songs(1), context, false) {
            if (ledger.hasActiveCommand("id_1")) invalidated = true
            !invalidated
        }
        assertTrue(invalidated)
        assertFalse(ledger.hasActiveCommand("id_1"))
        assertFalse(MyDownloadHelper.isBatchActive)
        verify(exactly = 0) { MyDownloadHelper.scheduleDownloadRequest }
    }

    @Test
    fun `offline playlist offers each eligible id once outside the database writer and Media3 queue`() = runBlocking {
        val context = mockk<Context>(relaxed = true)
        val owner = removalOwner(context)
        mockkObject(NetworkQualityHelper, MyDownloadHelper, Database)
        val recovering = download("id_1", Download.STATE_COMPLETED)
        every { MyDownloadHelper.recoveringDownloads } returns MutableStateFlow(mapOf("id_1" to recovering))
        every { MyDownloadHelper.downloads } returns MutableStateFlow(mapOf(
            "id_1" to recovering,
            "id_3" to download("id_3", Download.STATE_COMPLETED),
        ))
        every { NetworkQualityHelper.isNetworkConnected(context) } returns false
        coEvery { MyDownloadHelper.copyCachedDownloadBatch(context, any(), owner, any()) } coAnswers {
            assertNotEquals(callerThread, Thread.currentThread())
            assertTrue(Thread.currentThread().name.startsWith("DefaultDispatcher-worker-"))
        }

        withContext(NzikDispatchers.DATA) {
            processPlaylistBatch(songs(3) + songs(1), context, downloadState = false)
        }

        coVerify(exactly = 1) {
            MyDownloadHelper.copyCachedDownloadBatch(context, match { items ->
                items.map(MediaItem::mediaId) == listOf("id_1", "id_2")
            }, owner, any())
        }
        coVerify(exactly = 0) { Database.awaitWriteBatch<Unit>(1, any()) }
        coVerify(exactly = 0) { MyDownloadHelper.addDownloadInBatch(any(), any(), any()) }
        verify(exactly = 0) { MyDownloadHelper.startBatchDownload(any()) }
    }

    @Test
    fun `bulk download dialog preserves cache and format for a refused track`() = runBlocking {
        val cache = mockk<Cache>(relaxed = true)
        val formats = mockk<FormatTable>(relaxed = true)
        val context = mockk<Context>(relaxed = true)
        stubWriteBatch()
        every { Database.formatTable } returns formats
        coEvery { Database.awaitWriteBatch<Unit>(3, any()) } coAnswers {
            secondArg<suspend Database.() -> Unit>().invoke(Database)
        }
        mockkObject(MyDownloadHelper)
        every { MyDownloadHelper.downloads } returns MutableStateFlow(emptyMap<String, Download>())
        val profile = ProfileStorageIdentity("profile", "generation")
        val owner = ProfileDownloadCommands(profile, profile)
        coEvery { MyDownloadHelper.addDownloadInBatch(context, any(), owner) } coAnswers {
            secondArg<MediaItem>().mediaId == "id_1"
        }
        val tracks = (1..2).map {
            Song(
                id = "id_$it",
                title = "Song $it",
                durationText = null,
                thumbnailUrl = "https://example.com/cover_$it.jpg",
            )
        }

        withContext(NzikDispatchers.DATA) {
            runAdmittedDownloadBatch(context, tracks, owner, online = true)
        }
        coVerify(exactly = 2) { MyDownloadHelper.addDownloadInBatch(context, any(), owner) }

        verify(exactly = 0) { cache.removeResource(any()) }
        coVerify(exactly = 0) { formats.deleteBySongId(any()) }
    }

    @Test
    fun `online playlist reports accepted removals and continues after a refusal without a player`() = runBlocking {
        val context = mockk<Context>(relaxed = true)
        val owner = removalOwner(context)
        val requested = mutableListOf<String>()
        mockkObject(MyDownloadHelper)
        every { MyDownloadHelper.downloads } returns MutableStateFlow(
            listOf("id_1", "id_2", "id_3").associateWith { mockk<Download>() },
        )
        coEvery { MyDownloadHelper.requestDownloadRemoval(context, any(), owner) } coAnswers {
            val id = secondArg<MediaItem>().mediaId
            requested += id
            if (id == "id_2") throw IllegalStateException("Command refused")
        }
        every { Toaster.w(R.string.downloads_removal_requests_partial, 2, 3) } just Runs

        withContext(NzikDispatchers.DATA) {
            processPlaylistBatch(songs(4) + songs(1), context, downloadState = true)
        }

        assertEquals(listOf("id_1", "id_2", "id_3"), requested)
        verify(exactly = 1) { Toaster.w(R.string.downloads_removal_requests_partial, 2, 3) }
        verify(exactly = 0) { Toaster.s(R.string.library_cleanup_download_removal_requested) }
    }

    @Test
    fun `an empty batch is a no-op`() = runBlocking {
        val cache = mockk<Cache>()
        val context = mockk<Context>(relaxed = true)
        mockkObject(MyDownloadHelper)
        stubWriteBatch()

        withContext(NzikDispatchers.DATA) {
            processPlaylistBatch(emptyList(), context, downloadState = true)
        }

        coVerify(exactly = 0) { MyDownloadHelper.requestDownloadRemoval(any(), any(), any()) }
        verify(exactly = 0) { cache.removeResource(any()) }
        coVerify(exactly = 0) { Database.awaitWriteBatch<Unit>(1, any()) }
    }
}
