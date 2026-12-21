package app.n_zik.android.data.downloads.utils.validation

import app.n_zik.android.data.downloads.utils.progress.withDownloadBatch
import app.n_zik.android.data.downloads.utils.submission.preloadDownloadMetadata

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.FormatTable
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.core.uri.ExternalUris
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.manager.download
import app.n_zik.android.data.downloads.utils.metadata.downloadRequestQuality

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

internal suspend fun MyDownloadHelper.captureQualityRefresh(context: Context): MyDownloadHelper.QualityRefresh? =
    withContext(NzikDispatchers.DATA) {
        val owner = ProfileDownloadCommands.capture(context) ?: return@withContext null
        val quality = downloadQualityFormat
        val targets = qualityRefreshTargets(downloads.value.values, quality, Database.formatTable)
        if (owner == ProfileDownloadCommands.capture(context) && quality == downloadQualityFormat) {
            MyDownloadHelper.QualityRefresh(owner, quality, targets)
        } else null
    }

/** Returns the number of confirmed requests submitted, or null if a guard fails before submission. */
internal suspend fun MyDownloadHelper.submitQualityRefresh(
    context: Context,
    refresh: MyDownloadHelper.QualityRefresh,
    scope: CoroutineScope,
    submitTitle: suspend (String) -> DownloadRequest?,
): Int? {
    if (!isNetworkConnected(context)) {
        Toaster.noInternet()
        return null
    }
    val (owner, quality, targets) = refresh
    if (owner != ProfileDownloadCommands.capture(context) || quality != downloadQualityFormat || owner.isPaused(context)) {
        Toaster.e(R.string.downloads_failed)
        return null
    }
    if (targets.isEmpty()) return null

    Timber.tag("MyDownloadHelper").i("updateDownloads: re-downloading ${targets.size} downloads with $quality")
    val submitted = mutableListOf<DownloadRequest>()
    try {
        return withDownloadBatch(owner, targets.size, { submitted.size }) { batch ->
            withContext(batch) {
                for (songId in targets) {
                    if (!isNetworkConnected(context)) {
                        if (submitted.isNotEmpty()) break
                        Toaster.noInternet()
                        return@withContext null
                    }
                    if (owner != ProfileDownloadCommands.capture(context) || quality != downloadQualityFormat) {
                        if (submitted.isNotEmpty()) break
                        Toaster.e(R.string.downloads_failed)
                        return@withContext null
                    }
                    val request = try {
                        submitTitle(songId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.tag("MyDownloadHelper").w(error, "Unable to submit a re-download request")
                        null
                    }
                    if (request == null) continue
                    submitted += request
                }
                submitted.size
            }
        }
    } finally {
        if (submitted.isNotEmpty()) {
            scope.launch {
                for (request in submitted) {
                    try {
                        preloadDownloadMetadata(context, request, owner)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.tag("MyDownloadHelper").w(error, "Unable to preload re-download metadata")
                    }
                }
            }
        }
    }
}
