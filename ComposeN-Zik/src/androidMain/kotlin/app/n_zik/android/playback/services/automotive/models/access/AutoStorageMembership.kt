package app.n_zik.android.playback.services.automotive.models.access

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.runInterruptible

import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.sabr.DigestUse
import app.n_zik.android.playback.services.sabr.downloadAvailable
import app.n_zik.android.playback.services.streaming.probeCacheEntry
import app.n_zik.android.playback.services.streaming.streamingRendition
import app.n_zik.android.playback.services.cache.verifiedCompleteStreamingLength
import app.n_zik.android.core.coroutines.NzikDispatchers

/** A streaming copy cannot qualify a song for the downloaded folder. */
@UnstableApi
internal suspend fun MyDownloadHelper.autoDownloads(
    cache: Cache? = boundDownloadCache(),
): Map<String, Download> = runInterruptible(NzikDispatchers.DATA) {
    downloads.value.filterValues { item ->
        item.state == Download.STATE_COMPLETED && cache?.downloadAvailable(item) != false
    }
}

/** Auto consumes one snapshot, so wait for cold integrity checks before returning it. */
@UnstableApi
internal suspend fun Cache.autoCached(key: String): Boolean = runInterruptible(NzikDispatchers.DATA) {
    probeCacheEntry(this, key) {
        verifiedCompleteStreamingLength(key, streamingRendition(key), DigestUse.Availability)
    }
}
