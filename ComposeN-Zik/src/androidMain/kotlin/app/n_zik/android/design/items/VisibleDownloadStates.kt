package app.n_zik.android.design.items

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download

import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.downloads.MyDownloadHelper

@UnstableApi
internal class VisibleDownloadStates(val downloads: State<Map<String, Download>>) {
    val completedIds = derivedStateOf {
        buildSet {
            for (download in downloads.value.values) {
                if (download.state == Download.STATE_COMPLETED) add(download.request.id)
            }
        }
    }
}

@UnstableApi
@Composable
internal fun rememberVisibleDownloadStates(): VisibleDownloadStates {
    val downloads = MyDownloadHelper.visibleDownloads.collectAsStateWithLifecycle(
        initialValue = MyDownloadHelper.visibleDownloads.value,
        context = NzikDispatchers.DATA,
    )
    return remember(downloads) { VisibleDownloadStates(downloads) }
}
