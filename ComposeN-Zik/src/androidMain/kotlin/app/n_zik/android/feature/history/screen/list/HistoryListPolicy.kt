package app.n_zik.android.feature.history.screen.list

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.feature.library.options.HistoryType

internal enum class HistoryView { Activity, Songs, YouTube }

internal fun HistoryType.showsHistorySort() = this == HistoryType.History

internal fun showEmptyHistory(loading: Boolean, failed: Boolean, searching: Boolean, noRows: Boolean) =
    noRows && !loading && !failed && !searching

@androidx.annotation.OptIn(UnstableApi::class)
internal fun historyDownloadState(state: Int?) =
    if (state == Download.STATE_COMPLETED) DownloadedStateMedia.DOWNLOADED
    else DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED

internal data class HistoryLoadStatus(val loading: Boolean, val failed: Boolean, val cached: Boolean = false)

internal fun localHistoryStatus(events: Result<*>?) =
    HistoryLoadStatus(loading = events == null, failed = events?.isFailure == true)

/** Keep the cached page on refresh failures, but wait for explicit-content markers before showing rows. */
internal fun onlineHistoryStatus(
    hasPage: Boolean,
    refreshing: Boolean,
    failed: Boolean,
    waitingForMarkers: Boolean,
) = HistoryLoadStatus(
    loading = waitingForMarkers || (!hasPage && (refreshing || !failed)),
    failed = failed && !refreshing,
    cached = hasPage,
)
