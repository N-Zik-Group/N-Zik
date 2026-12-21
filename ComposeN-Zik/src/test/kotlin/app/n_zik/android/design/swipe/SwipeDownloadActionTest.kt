package app.n_zik.android.design.swipe

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.offline.Download
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.history.screen.list.historyDownloadState

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SwipeDownloadActionTest {
    private val context = mockk<Context>()
    private val media = MediaItem.Builder().setMediaId("abc123def45").build()
    private val start = mockk<() -> Unit>(relaxed = true)

    private val downloads = MutableStateFlow<Map<String, Download>>(emptyMap())

    private fun publish(state: Int) {
        downloads.value = mapOf(media.mediaId to Download(
            mockk(relaxed = true), state, 0L, 0L, 1L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
        ))
    }

    @Before
    fun mockDownloads() {
        mockkObject(MyDownloadHelper)
        every { MyDownloadHelper.downloads } returns downloads
        every { MyDownloadHelper.removeDownload(context, any()) } returns Unit
    }

    @After
    fun restoreDownloads() {
        unmockkObject(MyDownloadHelper)
    }

    @Test
    fun `active requests and completed downloads are removed through the download helper`() {
        for (state in listOf(Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_RESTARTING)) {
            publish(state)
            toggleSwipeDownload(context, media, state, DownloadedStateMedia.CACHED, start)
        }
        publish(Download.STATE_COMPLETED)
        toggleSwipeDownload(context, media, Download.STATE_COMPLETED, DownloadedStateMedia.DOWNLOADED, start)
        toggleSwipeDownload(context, media, Download.STATE_COMPLETED, DownloadedStateMedia.CACHED_AND_DOWNLOADED, start)

        verify(exactly = 5) { MyDownloadHelper.removeDownload(context, media) }
        verify(exactly = 0) { start() }
    }

    @Test
    fun `online only completion shows removal while stale and contradictory actions do nothing`() {
        val completed = Download.STATE_COMPLETED
        val shown = historyDownloadState(completed)
        assertEquals(DownloadedStateMedia.DOWNLOADED.iconId, PlaylistSwipeAction.Download.getStateIcon(null, completed, shown))
        publish(completed)
        toggleSwipeDownload(context, media, Download.STATE_STOPPED, historyDownloadState(null), start)
        toggleSwipeDownload(context, media, completed, DownloadedStateMedia.CACHED, start)
        toggleSwipeDownload(context, media, completed, DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED, start)
        publish(Download.STATE_QUEUED)
        toggleSwipeDownload(context, media, completed, shown, start)

        verify(exactly = 0) { MyDownloadHelper.removeDownload(context, media) }
        verify(exactly = 0) { start() }
    }

    @Test
    fun `a remote song without a request starts and a local file is ignored`() {
        val local = MediaItem.Builder().setMediaId("local:42").build()
        toggleSwipeDownload(context, media, Download.STATE_STOPPED, DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED, start)
        toggleSwipeDownload(context, local, Download.STATE_STOPPED, DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED, start)
        toggleSwipeDownload(context, local, Download.STATE_COMPLETED, DownloadedStateMedia.DOWNLOADED, start)

        verify(exactly = 1) { start() }
        verify(exactly = 0) { MyDownloadHelper.removeDownload(context, any()) }
    }
}
