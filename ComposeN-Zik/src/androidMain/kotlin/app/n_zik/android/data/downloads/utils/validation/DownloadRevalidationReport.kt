package app.n_zik.android.data.downloads.utils.validation

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import timber.log.Timber

import app.n_zik.android.core.maintenance.DownloadRevalidationRecord
import app.n_zik.android.core.maintenance.MaintenanceDownloadRevalidationState
import app.n_zik.android.core.maintenance.MaintenanceDownloadSelfHealState
import app.n_zik.android.core.maintenance.MaintenanceStateStore
import app.n_zik.android.data.downloads.utils.manager.download

@OptIn(UnstableApi::class)
internal fun recordDownloadRevalidation(context: Context, stale: List<Download>): Int {
    val staleIds = stale.map { it.request.id }
    if (staleIds.isEmpty()) {
        Timber.tag("MyDownloadHelper").d("Download re-validation: completed library intact")
        runCatching {
            MaintenanceStateStore.saveDownloadRevalidation(
                context,
                MaintenanceDownloadRevalidationState(System.currentTimeMillis(), 0, emptyList()),
            )
        }.onFailure { Timber.tag("MyDownloadHelper").w(it, "Failed to save the download re-validation state") }
        saveSelfHealCleanRun(context)
        return 0
    }
    val removedTracks = stale.map { download ->
        DownloadRevalidationRecord(
            mediaId = download.request.id,
            title = download.request.data.decodeToString().takeIf { it.isNotBlank() } ?: download.request.id,
        )
    }
    Timber.tag("MyDownloadHelper").w(
        "Download re-validation: removing ${staleIds.size} stale completed entr${if (staleIds.size == 1) "y" else "ies"}: $staleIds"
    )
    runCatching {
        MaintenanceStateStore.saveDownloadRevalidation(
            context,
            MaintenanceDownloadRevalidationState(System.currentTimeMillis(), staleIds.size, removedTracks),
        )
    }.onFailure { Timber.tag("MyDownloadHelper").w(it, "Failed to save the download re-validation state") }
    saveSelfHealCleanRun(context)
    return staleIds.size
}

/** Dates the S2 row until pre-playback self-heal records a healed track. */
private fun saveSelfHealCleanRun(context: Context) {
    runCatching {
        MaintenanceStateStore.saveDownloadSelfHeal(
            context,
            MaintenanceDownloadSelfHealState(System.currentTimeMillis(), "", ""),
        )
    }.onFailure { Timber.tag("MyDownloadHelper").w(it, "Failed to save the download self-heal state") }
}
