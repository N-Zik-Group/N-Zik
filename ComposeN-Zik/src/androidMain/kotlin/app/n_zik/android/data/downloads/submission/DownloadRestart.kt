package app.n_zik.android.data.downloads.submission

import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.withContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.downloads.metadata.downloadRequestEffectiveQuality
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY

internal suspend fun needsDownloadRestart(
    cache: Cache,
    previousKey: String,
    removing: Boolean,
    previous: Download,
    request: DownloadRequest,
    ownsStorage: () -> Boolean,
): Boolean? {
    return withContext(NzikDispatchers.DATA) {
        val restartRequired = if (removing) {
            if (!cache.markDownloadRetired(previousKey)) return@withContext null
            false
        } else {
            previous.state == Download.STATE_FAILED || cache.getCachedSpans(previousKey).isNotEmpty() &&
                (cache.getContentMetadata(previousKey).get(DOWNLOAD_REPRESENTATION_KEY, null as String?) == null ||
                    downloadRequestEffectiveQuality(previous.request.data) != downloadRequestEffectiveQuality(request.data))
        }
        restartRequired.takeIf { ownsStorage() }
    }
}
