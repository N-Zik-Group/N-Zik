package app.n_zik.android.data.downloads.utils.metadata

import app.n_zik.android.data.downloads.utils.submission.RETIRED_DOWNLOAD_KEY
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.data.downloads.utils.submission.hasPublishedAttemptKey

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadIndex

import app.n_zik.android.data.database.Database
import app.n_zik.android.models.Format
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.sabr.expectedSabrDigest
import app.n_zik.android.playback.services.sabr.matchesSabrDigest
import app.n_zik.android.playback.services.streaming.playbackDownloadFormat
import app.n_zik.android.playback.services.streaming.playbackDownloadLength
import app.n_zik.android.playback.services.metadata.preserveLegacyDownloadFormat
import app.n_zik.android.playback.services.metadata.withStoredDownloadTracking
import app.n_zik.android.data.downloads.utils.manager.download
import app.n_zik.android.data.downloads.utils.notifications.hasNotificationCancellation

@UnstableApi
internal suspend fun publishCachedDownloadFormat(
    cache: Cache,
    download: Download,
    playbackUrl: String? = null,
    isPublished: () -> Boolean,
): Boolean {
    val quality = downloadRequestQuality(download.request.data)?.name
    if (!isPublished()) return false
    val id = download.request.id
    val length = cache.playbackDownloadLength(download) ?: return false
    val key = download.request.cacheKey
    val identity = cache.getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
    if (cache.playbackDownloadFormat(id, key, length) == null || !cache.matchesSabrDigest(key, identity)) return false
    publishDownloadMetadata(
        quality,
        isPublished = isPublished,
        readFormat = { cache.playbackDownloadFormat(id, key, length)?.copy(playbackUrl = playbackUrl) },
    )
    return true
}

/** Repairs Room from the completed attempt whose exact cache files already passed startup validation. */
@UnstableApi
internal suspend fun recoverCompletedDownloadFormat(
    cache: Cache,
    index: DownloadIndex,
    download: Download,
    verifiedLength: Long,
    isOwnerCurrent: () -> Boolean,
) {
    val request = download.request
    if (download.state != Download.STATE_COMPLETED || !request.hasPublishedAttemptKey() || !isOwnerCurrent()) return
    val quality = downloadRequestQuality(request.data)?.name
    val key = request.cacheKey
    val metadata = cache.getContentMetadata(key)
    val revision = metadata.get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
        ?.takeIf { it.substringAfterLast('|').isNotBlank() } ?: return

    fun isPublished(): Boolean {
        if (!isOwnerCurrent()) return false
        val current = index.getDownload(request.id) ?: return false
        if (current.state != Download.STATE_COMPLETED || current.hasNotificationCancellation() ||
            current.request != request || current.startTimeMs != download.startTimeMs ||
            current.updateTimeMs != download.updateTimeMs || current.contentLength != download.contentLength
        ) return false
        val currentMetadata = cache.getContentMetadata(key)
        val cacheLength = ContentMetadata.getContentLength(currentMetadata)
        return currentMetadata.get(RETIRED_DOWNLOAD_KEY, 0L) != 1L &&
            currentMetadata.get(DOWNLOAD_REPRESENTATION_KEY, null as String?) == revision &&
            (cacheLength <= 0L || cacheLength == verifiedLength)
    }

    if (!isPublished()) return
    if (expectedSabrDigest(revision) != null) {
        val format = cache.playbackDownloadFormat(request.id, key, verifiedLength) ?: return
        val previous = Database.formatTable.findBySongIdDirect(request.id)
        val proposed = format.withStoredDownloadTracking(previous, quality).copy(downloadQuality = quality)
        if (previous == proposed || previous != null && preserveLegacyDownloadFormat(previous, format, quality)) return
        if (!cache.matchesSabrDigest(key, revision)) return
    }
    publishDownloadMetadata(
        quality,
        recovering = true,
        isPublished = ::isPublished,
        readFormat = { cache.playbackDownloadFormat(request.id, key, verifiedLength) },
    )
}

private suspend fun publishDownloadMetadata(
    quality: String?,
    recovering: Boolean = false,
    isPublished: () -> Boolean,
    readFormat: () -> Format?,
) {
    try {
        Database.awaitWriteBatch {
            transaction {
                if (!isPublished()) return@transaction
                val format = readFormat() ?: return@transaction
                val id = format.songId
                val previous = formatTable.findBySongIdDirect(id)
                if (recovering && previous != null && preserveLegacyDownloadFormat(previous, format, quality)) {
                    return@transaction
                }
                if (previous == null) songTable.insertIgnore(Song.makePlaceholder(id))
                val published = format.withStoredDownloadTracking(previous, quality)
                    .copy(downloadQuality = quality)
                if (previous != published) formatTable.upsert(published)
                if (!isPublished()) throw DownloadMetadataSuperseded()
            }
        }
    } catch (_: DownloadMetadataSuperseded) {
        // An owner change during the Room writes rolls back only this attempt.
    }
}

private class DownloadMetadataSuperseded : RuntimeException()
