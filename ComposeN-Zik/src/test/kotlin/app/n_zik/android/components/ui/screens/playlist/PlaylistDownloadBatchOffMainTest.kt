package app.n_zik.android.components.ui.screens.playlist

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import app.n_zik.android.R
import app.n_zik.android.components.dialog.media.runAdmittedDownloadBatch
import app.n_zik.android.ui.screens.playlist.processPlaylistBatch
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.FormatTable
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.utils.coroutines.NzikDispatchers
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.NavigationEndpoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** Covers playlist download commands and their streaming-cache effects in the queued batch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaylistDownloadBatchOffMainTest {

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

    private fun binderWithCache(cache: Cache): PlayerServiceModern.Binder {
        val binder = mockk<PlayerServiceModern.Binder>()
        every { binder.cache } returns cache
        return binder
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
        val binder = binderWithCache(cache)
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
            processPlaylistBatch(songs(3), binder, context, downloadState = true)
        }

        assertEquals(listOf("remove:id_1", "remove:id_3"), steps)
        assertEquals(2, threads.size)
        threads.forEach { assertNotEquals(callerThread, it) }
        coVerify(exactly = 2) { MyDownloadHelper.requestDownloadRemoval(context, any(), owner) }
        verify(exactly = 1) { Toaster.s(R.string.library_cleanup_download_removal_requested) }
        verify(exactly = 0) { cache.removeResource(any()) }
    }

    @Test
    fun `online playlist skips completed and in-flight downloads and only evicts cache after admission`() = runBlocking {
        val cache = mockk<Cache>()
        every { cache.removeResource(any()) } just Runs
        val binder = binderWithCache(cache)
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
        coEvery { MyDownloadHelper.addDownloadInBatch(context, any(), owner, any()) } coAnswers {
            threads += Thread.currentThread()
            val id = secondArg<MediaItem>().mediaId
            requested += id
            if (id == "id_2") false else {
                arg<suspend () -> Unit>(3).invoke()
                true
            }
        }
        stubWriteBatch()
        val formats = mockk<FormatTable>(relaxed = true)
        every { Database.formatTable } returns formats
        coEvery { Database.awaitWriteBatch<Unit>(3, any()) } coAnswers {
            secondArg<suspend Database.() -> Unit>().invoke(Database)
        }

        withContext(NzikDispatchers.DATA) {
            processPlaylistBatch(songs(8), binder, context, downloadState = false)
        }

        assertEquals(listOf("id_1", "id_2", "id_4"), requested)
        verify(exactly = 1) { MyDownloadHelper.startBatchDownload(3) }
        verify(exactly = 1) { MyDownloadHelper.skipBatchCompleted(1) }
        assertEquals(3, threads.size)
        threads.forEach { assertNotEquals(callerThread, it) }
        verify(exactly = 1) { cache.removeResource("id_1") }
        verify(exactly = 0) { cache.removeResource("id_2") }
        verify(exactly = 0) { cache.removeResource("id_3") }
        verify(exactly = 1) { cache.removeResource("id_4") }
        coVerify(exactly = 1) { formats.deleteBySongId("id_1") }
        coVerify(exactly = 0) { formats.deleteBySongId("id_2") }
    }

    @Test
    fun `an offline download preserves the streaming cache`() = runBlocking {
        val cache = mockk<Cache>()
        val binder = binderWithCache(cache)
        val context = mockk<Context>(relaxed = true)
        mockkObject(NetworkQualityHelper, MyDownloadHelper, Toaster)
        every { MyDownloadHelper.downloads } returns MutableStateFlow(emptyMap())
        every { NetworkQualityHelper.isNetworkConnected(context) } returns false
        every { Toaster.noInternet() } just Runs
        stubWriteBatch()

        withContext(NzikDispatchers.DATA) {
            processPlaylistBatch(songs(2), binder, context, downloadState = false)
        }

        verify(exactly = 0) { cache.removeResource(any()) }
        coVerify(exactly = 0) { MyDownloadHelper.addDownloadInBatch(any(), any(), any(), any()) }
        verify(exactly = 0) { MyDownloadHelper.startBatchDownload(any()) }
        verify(exactly = 1) { Toaster.noInternet() }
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
        val profile = ProfileStorageIdentity("profile", "generation")
        val owner = ProfileDownloadCommands(profile, profile)
        coEvery { MyDownloadHelper.addDownloadInBatch(context, any(), owner, any()) } coAnswers {
            if (secondArg<MediaItem>().mediaId != "id_1") false else {
                arg<suspend () -> Unit>(3).invoke()
                true
            }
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
            runAdmittedDownloadBatch(context, tracks, cache, owner)
        }

        verify(exactly = 1) { cache.removeResource("id_1") }
        verify(exactly = 0) { cache.removeResource("id_2") }
        coVerify(exactly = 1) { formats.deleteBySongId("id_1") }
        coVerify(exactly = 0) { formats.deleteBySongId("id_2") }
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
            processPlaylistBatch(songs(4) + songs(1), binder = null, context, downloadState = true)
        }

        assertEquals(listOf("id_1", "id_2", "id_3"), requested)
        verify(exactly = 1) { Toaster.w(R.string.downloads_removal_requests_partial, 2, 3) }
        verify(exactly = 0) { Toaster.s(R.string.library_cleanup_download_removal_requested) }
    }

    @Test
    fun `an empty batch is a no-op`() = runBlocking {
        val cache = mockk<Cache>()
        val binder = binderWithCache(cache)
        val context = mockk<Context>(relaxed = true)
        mockkObject(MyDownloadHelper)
        stubWriteBatch()

        withContext(NzikDispatchers.DATA) {
            processPlaylistBatch(emptyList(), binder, context, downloadState = true)
        }

        coVerify(exactly = 0) { MyDownloadHelper.requestDownloadRemoval(any(), any(), any()) }
        verify(exactly = 0) { cache.removeResource(any()) }
        coVerify(exactly = 0) { Database.awaitWriteBatch<Unit>(1, any()) }
    }
}
