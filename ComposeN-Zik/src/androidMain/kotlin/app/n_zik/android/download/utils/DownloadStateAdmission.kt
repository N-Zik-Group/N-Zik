@file:JvmName("MyDownloadHelperKt")
@file:JvmMultifileClass

package app.n_zik.android.download.utils

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download

internal fun canAutoDownloadInState(state: Int?): Boolean =
    state == null || state == Download.STATE_FAILED

@UnstableApi
internal fun canStartManualDownload(state: Int?): Boolean =
    canAutoDownloadInState(state) || state == Download.STATE_STOPPED

@UnstableApi
internal fun Map<String, Download>.unavailableBatchDownloadIds(
    recovering: Map<String, Download> = emptyMap(),
): Set<String> = values.asSequence()
    .filterNot { canStartManualDownload(it.state) || recovering[it.request.id] === it }
    .mapTo(HashSet()) { it.request.id }

@UnstableApi
internal fun Map<String, Download>.completedDownloadRequestIds(): Set<String> = values.asSequence()
    .filter { it.state == Download.STATE_COMPLETED }
    .mapTo(HashSet()) { it.request.id }
