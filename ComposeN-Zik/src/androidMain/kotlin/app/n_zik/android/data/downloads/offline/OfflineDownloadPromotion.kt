package app.n_zik.android.data.downloads.offline

import java.io.EOFException
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadIndex
import androidx.media3.exoplayer.offline.DownloadProgress
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import timber.log.Timber
import app.n_zik.android.data.downloads.metadata.downloadRequestEffectiveQuality
import app.n_zik.android.data.downloads.notifications.hasNotificationCancellation
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.startup.hasOwnedAttemptKey
import app.n_zik.android.data.downloads.submission.cacheKey
import app.n_zik.android.data.downloads.submission.storeDownloadTechnicalFormat
import app.n_zik.android.data.downloads.validation.DownloadValidator
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.download.DownloadCachePromotion
import app.n_zik.android.playback.services.sabr.matchesSabrDigest
import app.n_zik.android.playback.services.streaming.PlaybackRendition
import app.n_zik.android.playback.services.streaming.playbackDownloadLength

internal const val OFFLINE_DOWNLOAD_STAGE_KEY = "nzik_download_offline_stage"
internal const val DOWNLOAD_CACHED_CLEANUP_KEY = "nzik_download_cached_cleanup"

/** Persists the cleanup intent before Media3 publishes a completed row. */
@UnstableApi
internal fun Cache.markCachedCleanupPending(key: String) {
    try {
        applyContentMetadataMutations(key, ContentMetadataMutations().set(DOWNLOAD_CACHED_CLEANUP_KEY, 1L))
    } catch (error: Exception) {
        Timber.tag("OfflineDownloadPromotion").w(error, "Unable to persist the redundant cache cleanup")
    }
}

/** Reaps an abandoned physical key while the caller owns its cache reservation. */
@UnstableApi
internal fun Cache.removeUnreferencedDownloadKey(index: DownloadIndex, key: String, mayRemove: () -> Boolean) {
    val referenced = index.getDownloads().use { rows ->
        while (rows.moveToNext()) {
            if (rows.download.request.cacheKey == key) return@use true
        }
        false
    }
    if (!referenced && mayRemove()) removeResource(key)
}

@UnstableApi
private fun DownloadRequest.matchesRendition(length: Long, rendition: PlaybackRendition): Boolean =
    length > 0L && rendition.format.songId == id && hasOwnedAttemptKey() &&
        rendition.quality == downloadRequestEffectiveQuality(data)?.name

@UnstableApi
private fun Cache.verifiedCopy(key: String, length: Long, rendition: PlaybackRendition): Boolean =
    DownloadValidator.hasValidDownload(this, key, length) && matchesSabrDigest(key, rendition.identity)

/** Publishes a cache-only copy while its unique physical key is reserved. */
@UnstableApi
internal suspend fun copyOfflineDownload(
    cache: Cache,
    request: DownloadRequest,
    source: DataSource,
    rendition: PlaybackRendition,
    isCurrent: () -> Boolean,
    canPublish: suspend () -> Boolean,
    publish: (Download, onPublished: () -> Unit) -> Unit,
): Boolean {
    val length = rendition.format.contentLength ?: return false
    val key = request.cacheKey
    val coroutine = currentCoroutineContext()
    if (!request.matchesRendition(length, rendition)) return false
    val reservation = StreamingCacheReaders.reserveIdle(cache, setOf(key)) ?: return false
    return reservation.use stage@{
        if (!isCurrent() || cache.getCachedSpans(key).isNotEmpty()) return@stage false
        val hole = cache.startReadWriteNonBlocking(key, 0L, length) ?: return@stage false
        if (hole.isCached) return@stage false
        var published = false
        var holeHeld = true
        try {
            cache.stageRendition(key, length, rendition)

            if (!cache.copyCompleteFile(key, length, source, coroutine, isCurrent)) return@stage false
            cache.releaseHoleSpan(hole)
            holeHeld = false
            if (!canPublish() || !cache.verifiedCopy(key, length, rendition)) return@stage false

            val now = System.currentTimeMillis()
            publish(Download(
                request, Download.STATE_COMPLETED, now, now, length,
                Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
                DownloadProgress().apply {
                    bytesDownloaded = length
                    percentDownloaded = 100f
                },
            )) {
                published = true
                cache.clearOfflineStage(key)
                reservation.close()
            }
            published
        } finally {
            if (holeHeld) cache.releaseHoleSpan(hole)
            if (!published) cache.removeResource(key)
        }
    }
}

@UnstableApi
private fun Cache.clearOfflineStage(key: String) {
    try {
        applyContentMetadataMutations(key, ContentMetadataMutations().remove(OFFLINE_DOWNLOAD_STAGE_KEY))
    } catch (error: Exception) {
        Timber.tag("OfflineDownloadPromotion").w(error, "Unable to clear the published promotion marker")
    }
}

@UnstableApi
private fun Cache.copyCompleteFile(
    key: String,
    length: Long,
    source: DataSource,
    coroutine: CoroutineContext,
    isCurrent: () -> Boolean,
): Boolean {
    val file = startFile(key, 0L, length)
    try {
        file.outputStream().buffered().use { output ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var remaining = length
            while (remaining > 0) {
                coroutine.ensureActive()
                if (!isCurrent()) return false
                val read = source.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                if (read <= 0) throw EOFException("Cached audio ended before the complete rendition was copied")
                output.write(buffer, 0, read)
                remaining -= read
            }
        }
        if (!isCurrent()) return false
        commitFile(file, length)
    } finally {
        // Only files attached by commitFile belong to SimpleCache afterwards.
        if (getCachedSpans(key).none { it.file == file }) file.delete()
    }
    return true
}

@UnstableApi
private fun Cache.stageRendition(key: String, length: Long, rendition: PlaybackRendition) {
    val metadata = ContentMetadataMutations()
        .set(OFFLINE_DOWNLOAD_STAGE_KEY, 1L)
        .set(DOWNLOAD_CACHED_CLEANUP_KEY, 1L)
        .set(DOWNLOAD_REPRESENTATION_KEY, rendition.identity)
    ContentMetadataMutations.setContentLength(metadata, length)
    applyContentMetadataMutations(key, metadata)
    storeDownloadTechnicalFormat(key, rendition.identity, rendition.format)
}

@UnstableApi
internal suspend fun retireRedundantStreamingCopy(
    cache: Cache,
    context: Context,
    download: Download,
    owner: ProfileDownloadCommands,
    isRemovalPending: () -> Boolean,
    publishedDownload: () -> Download?,
    indexedDownload: () -> Download?,
    withCommand: suspend (suspend () -> Boolean) -> Boolean,
) {
    val request = download.request
    val id = request.id
    val key = request.cacheKey
    if (cache.getContentMetadata(key).get(DOWNLOAD_CACHED_CLEANUP_KEY, 0L) != 1L) return
    fun isSameCompletion(current: Download?): Boolean =
        current != null && current.state == Download.STATE_COMPLETED && !current.hasNotificationCancellation() &&
            current.request == request && current.startTimeMs == download.startTimeMs &&
            current.updateTimeMs == download.updateTimeMs && current.contentLength == download.contentLength
    fun isCurrent(): Boolean = getActiveProfile(context) == owner.consumer.id &&
        !isRemovalPending() && isSameCompletion(publishedDownload())
    fun ownsIndexRow(): Boolean = isCurrent() && owner == ProfileDownloadCommands.capture(context) &&
        isSameCompletion(indexedDownload())
    DownloadCachePromotion.removeDownloadedCopyWhenIdle(context, id, ::isCurrent) { evict ->
        withCommand {
            val reader = try {
                StreamingCacheReaders.acquire(cache, key)
            } catch (_: IOException) {
                return@withCommand false
            }
            reader.use {
                val cleaned = ownsIndexRow() && cache.playbackDownloadLength(download) != null &&
                    cache.matchesSabrDigest(key) && ownsIndexRow() && evict()
                if (cleaned && ownsIndexRow()) {
                    cache.applyContentMetadataMutations(
                        key, ContentMetadataMutations().remove(DOWNLOAD_CACHED_CLEANUP_KEY),
                    )
                }
                cleaned
            }
        }
    }
}
