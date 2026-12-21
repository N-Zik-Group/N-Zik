package app.n_zik.android.data.downloads.utils.progress

import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadProgress
import androidx.media3.exoplayer.offline.DownloadRequest
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import app.n_zik.android.data.downloads.utils.manager.download
import app.n_zik.android.data.downloads.utils.metadata.encodeDownloadDisplayName
import app.n_zik.android.data.downloads.utils.submission.stageReplacement
import app.n_zik.android.core.media.options.DownloadQualityFormat

@OptIn(ExperimentalCoroutinesApi::class)
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DownloadProgressTrackerTest {
    @Test
    fun `samples ordinary downloads and keeps other entries when a download is removed`() = runTest {
        val tracker = DownloadProgressTracker()
        val ticker = DownloadProgressTicker()
        val replacement = request("known")
            .setData(encodeDownloadDisplayName("Track", "12345678-1234-1234-1234-123456789abc", DownloadQualityFormat.High))
            .build()
            .stageReplacement()

        backgroundScope.launch {
            tracker.track(ticker) {
                listOf(
                    download(request("known").build(), length = 100L, bytes = 25L),
                    download(request("zero").build(), length = 0L, bytes = 10L),
                    download(request("unknown").build(), length = C.LENGTH_UNSET.toLong(), bytes = 10L),
                    download(replacement, length = 100L, bytes = 75L),
                )
            }
        }
        runCurrent()

        assertEquals(mapOf("known" to 0.25f, "zero" to 0f, "unknown" to 0f), tracker.progresses.value)
        tracker.remove("zero")
        assertEquals(mapOf("known" to 0.25f, "unknown" to 0f), tracker.progresses.value)
    }

    @Test
    fun `a failed read retains the last progress and waits on the idle interval`() = runTest {
        val tracker = DownloadProgressTracker()
        val ticker = DownloadProgressTicker()
        val request = request("track").build()
        var sampleNumber = 0

        backgroundScope.launch {
            tracker.track(ticker) {
                when (++sampleNumber) {
                    1 -> listOf(download(request, length = 100L, bytes = 25L))
                    2 -> error("The current downloads could not be read")
                    else -> listOf(download(request, length = 100L, bytes = 50L))
                }
            }
        }
        runCurrent()

        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(2, sampleNumber)
        assertEquals(mapOf("track" to 0.25f), tracker.progresses.value)

        advanceTimeBy(5_000L)
        assertEquals(2, sampleNumber)
        runCurrent()
        assertEquals(3, sampleNumber)
        assertEquals(mapOf("track" to 0.5f), tracker.progresses.value)
    }

    @Test
    fun `the manager looper publishes a sample before processing removal`() = runTest {
        val thread = HandlerThread("download-manager-test").apply { start() }
        val looper = thread.looper
        val tracker = DownloadProgressTracker()
        val manager = mockk<DownloadManager>()
        val download = download(request("track").build(), length = 100L, bytes = 25L)
        var sampleBeforeRemoval: Map<String, Float>? = null
        every { manager.applicationLooper } returns looper
        every { manager.currentDownloads } answers {
            assertEquals(looper, Looper.myLooper())
            listOf(download)
        }

        val job = backgroundScope.launch { tracker.track(manager, DownloadProgressTicker()) }
        try {
            runCurrent()
            Handler(looper).post {
                sampleBeforeRemoval = tracker.progresses.value
                tracker.remove("track")
            }
            shadowOf(looper).idle()

            assertEquals(mapOf("track" to 0.25f), sampleBeforeRemoval)
            assertEquals(emptyMap<String, Float>(), tracker.progresses.value)
        } finally {
            job.cancel()
            shadowOf(looper).idle()
            thread.quitSafely()
            thread.join()
        }
    }

    private fun request(id: String) = DownloadRequest.Builder(id, Uri.parse("https://example.test/track"))

    private fun download(request: DownloadRequest, length: Long, bytes: Long) = Download(
        request,
        Download.STATE_DOWNLOADING,
        0L,
        0L,
        length,
        Download.STOP_REASON_NONE,
        Download.FAILURE_REASON_NONE,
        DownloadProgress().apply { bytesDownloaded = bytes },
    )
}
