package app.n_zik.android.ui.screens.history

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.enums.HistoryType

internal enum class HistoryView { Activity, Songs, YouTube }

internal fun HistoryType.showsHistorySort() = this == HistoryType.History

internal fun showEmptyHistory(loading: Boolean, failed: Boolean, searching: Boolean, noRows: Boolean) =
    noRows && !loading && !failed && !searching

@androidx.annotation.OptIn(UnstableApi::class)
internal fun historyDownloadState(state: Int?) =
    if (state == Download.STATE_COMPLETED) DownloadedStateMedia.DOWNLOADED
    else DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
