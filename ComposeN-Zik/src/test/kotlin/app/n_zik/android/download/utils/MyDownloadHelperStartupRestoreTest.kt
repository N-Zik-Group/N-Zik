package app.n_zik.android.download.utils

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.DefaultContentMetadata
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadProgress
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.Downloader
import androidx.media3.exoplayer.scheduler.Requirements
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.enums.DownloadQualityFormat
import com.metrolist.innertubex.extraction.AudioQuality
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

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
    fun `a different owner leaves the storage untouched by startup admission`() {
        disk.putDownload(download(active, Download.STATE_DOWNLOADING))
        val startup = DownloadAttemptIndex(disk, provider, mockk<Cache>()) { false }

        startup.setDownloadingStatesToQueued()

        assertEquals(Download.STATE_DOWNLOADING, disk.getDownload(active.id)?.state)
    }

    private fun startupIndex(): DownloadAttemptIndex {
        val cache = mockk<Cache>()
        every { cache.getContentMetadata(any()) } returns DefaultContentMetadata.EMPTY
        return DownloadAttemptIndex(disk, provider, cache) { true }
    }

    private fun request(id: String) = DownloadRequest.Builder(id, Uri.parse("https://example.com/track"))
        .setCustomCacheKey(downloadAttemptCacheKey(id, token))
        .setData(encodeDownloadDisplayName("Track", token, DownloadQualityFormat.High, AudioQuality.HIGH))
        .build()

    private fun download(request: DownloadRequest, state: Int, reason: Int = Download.STOP_REASON_NONE) =
        Download(request, state, 10L, 20L, 4_000_000L, reason, Download.FAILURE_REASON_NONE,
            DownloadProgress().apply { bytesDownloaded = 1_392_640L })
}
