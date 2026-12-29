package app.n_zik.android.data.downloads.validation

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
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.core.uri.ExternalUris
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.manager.download
import app.n_zik.android.data.downloads.network.downloadNetworkBlocked
import app.n_zik.android.data.downloads.submission.cacheKey
import app.n_zik.android.models.Format
import app.n_zik.android.playback.services.streaming.InnerTubeXPlayer
import app.n_zik.android.playback.services.streaming.playbackDownloadFormat
import app.n_zik.android.playback.services.streaming.playbackDownloadLength
import app.n_zik.android.playback.services.download.completedDownloadFormat
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import app.n_zik.android.data.downloads.progress.withDownloadBatch
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.submission.preloadDownloadMetadata
import app.n_zik.android.design.toast.Toaster

/** Compare verified audio in the same codec family, never preference names. */
internal fun Format.isAudioUpgradeOver(old: Format): Boolean {
    fun Format.codec() = codecs?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
    val encoding = codec() ?: return false
    if (songId != old.songId || encoding != old.codec()) return false
    if (encoding != "opus" && !encoding.startsWith("mp4a.") && encoding != "vorbis") return false
    if ((old.bitrate ?: 0L) < 1000L || (bitrate ?: 0L) <= (old.bitrate ?: 0L)) return false
    if ((old.audioChannels ?: 0) <= 0 || audioChannels != old.audioChannels) return false
    return (old.sampleRate ?: 0) > 0 && (sampleRate ?: 0) >= (old.sampleRate ?: 0)
}

@UnstableApi
internal suspend fun qualityRefreshTargets(
    downloads: Collection<Download>,
    stored: (Download) -> Format?,
    available: suspend (String) -> Format?,
): List<String>? {
    var unresolved = false
    val targets = mutableListOf<String>()
    for (download in downloads) {
        currentCoroutineContext().ensureActive()
        if (download.state != Download.STATE_COMPLETED) continue
        val old = stored(download) ?: continue
        if ((old.bitrate ?: 0L) < 1000L || old.codecs.isNullOrBlank() ||
            (old.sampleRate ?: 0) <= 0 || (old.audioChannels ?: 0) <= 0) continue
        val id = download.request.id
        val candidate = available(id)
        if (candidate == null) unresolved = true
        else if (candidate.isAudioUpgradeOver(old)) targets += id
    }
    // A failed lookup cannot establish that no upgrade exists.
    return targets.takeUnless { unresolved && it.isEmpty() }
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
        val cache = boundDownloadCache() ?: return@withContext null
        fun allowed() = owner == ProfileDownloadCommands.capture(context) && !owner.isPaused(context) &&
            isNetworkConnected(context) && !downloadNetworkBlocked(context)
        if (!allowed()) return@withContext null
        val targets = qualityRefreshTargets(downloads.value.values, { download ->
            val length = cache.playbackDownloadLength(download) ?: return@qualityRefreshTargets null
            cache.playbackDownloadFormat(download.request.id, download.request.cacheKey, length)
        }) { id ->
            if (!allowed()) return@qualityRefreshTargets null
            suspend fun resolve(sabr: Boolean) = InnerTubeXPlayer.playerResponseForPlayback(
                videoId = id, audioQuality = InnerTubeXAudioQuality.HIGH,
                contentHints = com.metrolist.innertubex.extraction.ContentHints(sabrFirst = sabr),
                allowSabr = sabr,
            ).getOrElse {
                if (it is CancellationException) throw it
                Timber.tag("MyDownloadHelper").w("Quality lookup failed (SABR=%s): %s", sabr, it.javaClass.simpleName)
                null
            }
            val response = resolve(false) ?: (if (allowed()) resolve(true) else null)
                ?: return@qualityRefreshTargets null
            completedDownloadFormat(id, response.format, null, null, null, null)
        } ?: return@withContext null
        if (allowed()) MyDownloadHelper.QualityRefresh(owner, DownloadQualityFormat.High, targets) else null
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
    if (owner != ProfileDownloadCommands.capture(context) || quality != DownloadQualityFormat.High || downloadNetworkBlocked(context) || owner.isPaused(context)) {
        Toaster.e(R.string.downloads_failed)
        return null
    }
    if (targets.isEmpty()) return null

    Timber.tag("MyDownloadHelper").i("updateDownloads: re-downloading ${targets.size} downloads with $quality")
    val submitted = mutableListOf<DownloadRequest>()
    try {
        return withDownloadBatch(owner, targets.size, { submitted.size }) { batch ->
            withContext(batch) {
                submitQualityTargets(context, refresh, submitted, submitTitle)
            }
        }
    } finally {
        preloadSubmitted(scope, context, owner, submitted)
    }
}

private suspend fun submitQualityTargets(
    context: Context,
    refresh: MyDownloadHelper.QualityRefresh,
    submitted: MutableList<DownloadRequest>,
    submitTitle: suspend (String) -> DownloadRequest?,
): Int? {
    val (owner, quality, targets) = refresh
    for (songId in targets) {
        if (!isNetworkConnected(context)) {
            if (submitted.isNotEmpty()) break
            Toaster.noInternet()
            return null
        }
        if (owner != ProfileDownloadCommands.capture(context) || quality != DownloadQualityFormat.High || downloadNetworkBlocked(context)) {
            if (submitted.isNotEmpty()) break
            Toaster.e(R.string.downloads_failed)
            return null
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
    return submitted.size
}

private fun preloadSubmitted(
    scope: CoroutineScope,
    context: Context,
    owner: ProfileDownloadCommands,
    submitted: List<DownloadRequest>,
) {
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
