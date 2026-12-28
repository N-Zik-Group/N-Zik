package app.n_zik.android.feature.maintenance.components

import java.util.Locale

import android.app.Application
import android.net.Uri
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.work.WorkInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.data.backup.BackupManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class MaintenanceSummaryTest {
    private val res get() = RuntimeEnvironment.getApplication().resources

    @Test
    fun `the optional listened count appears directly after songs`() {
        val missing = res.getString(R.string.maintenance_no_data)
        assertEquals(missing, librarySummary(res, null, 2))
        val songs = res.getString(R.string.maintenance_library_songs, 9)
        val listened = res.getString(R.string.maintenance_library_listened, 2)
        val rest = listOf(
            res.getString(R.string.maintenance_library_artists, 3),
            res.getString(R.string.maintenance_library_albums, 4),
            res.getString(R.string.maintenance_library_playlists, 5),
        )
        val counts = intArrayOf(9, 3, 4, 5)
        assertEquals((listOf(songs, listened) + rest).joinToString(" · "), librarySummary(res, counts, 2))
        assertEquals((listOf(songs) + rest).joinToString(" · "), librarySummary(res, counts, null))
    }

    @Test
    fun `paused startup is distinct from a nonempty session with no active rows`() {
        val paused = res.getString(R.string.maintenance_downloads_paused)
        assertEquals(MaintenanceSummaryRow(paused, RowColorKey.Blue), downloadSessionRow(res, emptyList(), true))
        val none = res.getString(R.string.maintenance_downloads_none)
        assertEquals(none, downloadSessionRow(res, emptyList(), false).text)
        val idle = listOf(download(Download.STATE_STOPPED))
        assertEquals(res.getString(R.string.maintenance_no_data), downloadSessionRow(res, idle, false).text)
    }

    @Test
    fun `failed downloads outrank paused and running states without hiding counts`() {
        val downloads = listOf(
            download(Download.STATE_DOWNLOADING), download(Download.STATE_QUEUED),
            download(Download.STATE_RESTARTING), download(Download.STATE_COMPLETED),
        )
        assertEquals(RowColorKey.Accent, downloadSessionRow(res, downloads, false).color)
        assertEquals(RowColorKey.Blue, downloadSessionRow(res, downloads, true).color)
        val label = listOf(
            res.getString(R.string.maintenance_downloads_in_progress, 3),
            res.getString(R.string.maintenance_downloads_completed, 1),
            res.getString(R.string.maintenance_downloads_failed, 1),
            res.getString(R.string.maintenance_downloads_paused),
        ).joinToString(" · ")
        val mixed = downloadSessionRow(res, downloads + download(Download.STATE_FAILED), true)
        assertEquals(MaintenanceSummaryRow(label, RowColorKey.Red), mixed)
    }

    @Test
    fun `backup shows schedule then last state and prioritizes failure over disabled`() {
        val disabled = res.getString(R.string.maintenance_backup_disabled)
        assertEquals(MaintenanceSummaryRow(disabled, RowColorKey.Blue), backupSummaryRow(res, null, Locale.US))
        val job = JobSnapshot("backup", WorkInfo.State.FAILED, 10_000L)
        val result = backupSummaryRow(res, MaintenanceSnapshot(backupJob = job), Locale.US)
        val next = res.getString(R.string.maintenance_backup_next, formatTimestamp(10_000L, Locale.US))
        val last = res.getString(R.string.maintenance_backup_last, res.getString(workStateResId(WorkInfo.State.FAILED)))
        assertEquals(MaintenanceSummaryRow("$disabled · $next · $last", RowColorKey.Red), result)
        val daily = MaintenanceSnapshot(backupInterval = BackupManager.INTERVAL_DAILY)
        assertEquals(res.getString(R.string.backup_auto_interval_daily), backupSummaryRow(res, daily, Locale.US).text)
    }

    private fun download(state: Int): Download {
        val request = DownloadRequest.Builder(state.toString(), Uri.parse("https://example.invalid/$state")).build()
        val failure = if (state == Download.STATE_FAILED) Download.FAILURE_REASON_UNKNOWN else Download.FAILURE_REASON_NONE
        return Download(request, state, 0L, 0L, 1000L, 0, failure)
    }
}
