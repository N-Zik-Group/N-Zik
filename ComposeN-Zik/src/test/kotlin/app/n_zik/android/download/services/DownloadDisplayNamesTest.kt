package app.n_zik.android.download.services

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.download.utils.downloadAddToken
import app.n_zik.android.download.utils.downloadDisplayName
import app.n_zik.android.download.utils.downloadRequestQuality
import app.n_zik.android.download.utils.downloadRequestEffectiveQuality
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import app.n_zik.android.download.utils.encodeDownloadDisplayName
import app.n_zik.android.enums.media.DownloadQualityFormat
import app.n_zik.android.extensions.audiobar.utils.WaveformExtractor
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DownloadDisplayNamesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun cleanup() {
        MyDownloadHelper.resetBatch()
        unmockkAll()
    }

    private fun download(label: String, state: Int = Download.STATE_QUEUED) = Download(
        DownloadRequest.Builder("modified:track-id", Uri.parse("https://example.com/track"))
            .setData(label.encodeToByteArray()).build(),
        state, 0L, 0L, 100L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
    )

    @Test
    fun `progress and paused notifications hide old request markers without mutating requests`() {
        val raw = "modified:Artist: collective - modified:e:Title: live"
        val item = download(raw)
        val builder = DownloadProgressNotification(context)

        for (paused in listOf(false, true)) {
            val notification = builder.build(listOf(item), paused, 1, 0)
            assertEquals("Artist: collective - Title: live", notification.extras.getString(Notification.EXTRA_TEXT))
        }
        assertEquals(raw, item.request.data.decodeToString())
        assertEquals("modified:track-id", item.request.id)
    }

    @Test
    fun `terminal notification cleans old labels and keeps ordinary title punctuation`() {
        mockkObject(WaveformExtractor)
        justRun { WaveformExtractor.deleteWaveform(any(), any()) }
        val raw = "modified:Artist - Topic - modified:e:Title - modified: phrase"
        val completed = download(raw, Download.STATE_COMPLETED)
        val manager = mockk<DownloadManager> {
            every { currentDownloads } returns listOf(completed)
            every { downloadsPaused } returns true
        }
        val listener = MyDownloadService.TerminalStateNotificationHelper(context, 8990)

        listener.onDownloadChanged(manager, completed, null)
        listener.onIdle(manager)

        val notifications = context.getSystemService(NotificationManager::class.java)
        val notification = shadowOf(notifications).getNotification(8990)
        assertEquals("Artist - Topic - Title - modified: phrase", notification.extras.getString(Notification.EXTRA_SUB_TEXT))
        assertEquals(raw, completed.request.data.decodeToString())
    }

    @Test
    fun `progress preserves literal marker text with a space after the colon`() {
        val raw = "Artist - modified: project - Title"
        val notification = DownloadProgressNotification(context).build(listOf(download(raw)), false, 1, 0)

        assertEquals(raw, notification.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun `progress leaves display-ready request labels untouched`() {
        val label = "Artist - modified:Project - Title"
        val builder = DownloadProgressNotification(context)
        val token = "12345678-1234-1234-1234-123456789abc"
        for (marker in listOf(null, token)) {
            val encoded = encodeDownloadDisplayName(label, marker).decodeToString()
            val notification = builder.build(listOf(download(encoded)), false, 1, 0)
            assertEquals(label, notification.extras.getString(Notification.EXTRA_TEXT))
        }
    }

    @Test
    fun `Auto keeps the selected effective quality in the admitted request`() {
        val label = "Artist - Song"
        val token = "12345678-1234-1234-1234-123456789abc"
        val data = encodeDownloadDisplayName(label, token, DownloadQualityFormat.Auto, InnerTubeXAudioQuality.LOW)

        assertEquals(DownloadQualityFormat.Auto, downloadRequestQuality(data))
        assertEquals(InnerTubeXAudioQuality.LOW, downloadRequestEffectiveQuality(data))
        assertEquals(label, downloadDisplayName(data.decodeToString()))
        assertEquals(token, downloadAddToken(data))
        assertNull(downloadRequestEffectiveQuality(encodeDownloadDisplayName(label, token, DownloadQualityFormat.Auto)))
    }

    @Test
    fun `new download requests carry selected quality without changing labels or ownership tokens`() {
        val label = "Artist - Song"
        val token = "12345678-1234-1234-1234-123456789abc"
        DownloadQualityFormat.entries.forEach { quality ->
            val data = encodeDownloadDisplayName(label, token, quality)

            assertEquals(quality, downloadRequestQuality(data))
            assertEquals(token, downloadAddToken(data))
            assertEquals(label, downloadDisplayName(data.decodeToString()))
        }
        val legacy = encodeDownloadDisplayName(label, token)
        assertNull(downloadRequestQuality(legacy))
        assertEquals(token, downloadAddToken(legacy))
    }
}
