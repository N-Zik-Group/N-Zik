package app.n_zik.android.download.utils

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.FormatTable
import app.n_zik.android.enums.DownloadQualityFormat
import app.n_zik.android.utils.ExternalUris
import app.n_zik.android.utils.asMediaItem

private const val QUALITY_REFRESH_QUERY_BATCH_SIZE = 500

/** Uses the request marker first and excludes legacy downloads only when Room confirms the match. */
@UnstableApi
internal suspend fun qualityRefreshTargets(
    downloads: Collection<Download>,
    quality: DownloadQualityFormat,
    formatTable: FormatTable,
): List<String> {
    val targets = mutableListOf<String>()
    val legacy = mutableListOf<String>()
    for (download in downloads) {
        if (download.state != Download.STATE_COMPLETED) continue
        val request = download.request
        when (downloadRequestQuality(request.data)) {
            null -> legacy += request.id
            quality -> Unit
            else -> targets += request.id
        }
    }
    for (batch in legacy.chunked(QUALITY_REFRESH_QUERY_BATCH_SIZE)) {
        val matching = formatTable.findSongIdsWithDownloadQuality(batch, quality.name).toHashSet()
        targets += batch.filterNot(matching::contains)
    }
    return targets
}

@UnstableApi
internal suspend fun qualityRefreshMediaItem(songId: String): MediaItem =
    Database.songTable.findByIdDirect(songId)?.asMediaItem
        ?: MediaItem.Builder()
            .setMediaId(songId)
            .setUri(Uri.parse(ExternalUris.youtubeMusic(songId)))
            .build()
