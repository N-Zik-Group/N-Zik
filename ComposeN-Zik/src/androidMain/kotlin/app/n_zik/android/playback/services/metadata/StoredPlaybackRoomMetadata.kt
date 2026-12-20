package app.n_zik.android.playback.services.metadata

import app.n_zik.android.core.database.Database
import app.n_zik.android.models.Format

internal suspend fun publishStoredRoomFormat(
    format: Format,
    identity: String,
    downloadQuality: String?,
    fromCompletedDownload: Boolean,
    isCurrent: () -> Boolean,
) {
    try {
        Database.awaitWriteBatch {
            transaction {
                if (!isCurrent()) return@transaction
                val previous = formatTable.findBySongIdDirect(format.songId)
                val updated = storedPlaybackRoomFormat(
                    previous, format, identity, downloadQuality, fromCompletedDownload,
                ) ?: return@transaction
                if (updated == previous || songTable.countById(format.songId) == 0 || !isCurrent()) return@transaction
                formatTable.upsert(updated)
                if (!isCurrent()) throw StoredRoomPublicationSuperseded()
            }
        }
    } catch (_: StoredRoomPublicationSuperseded) {
        // The transaction rolls back when the verified copy is replaced before publication.
    }
}

internal fun storedPlaybackRoomFormat(
    previous: Format?,
    format: Format,
    identity: String,
    downloadQuality: String?,
    fromCompletedDownload: Boolean,
): Format? {
    if (format.numericRepresentation() != identity) return null
    if (previous == null) return format.copy(downloadQuality = downloadQuality)

    if (previous.songId != format.songId ||
        (fromCompletedDownload && previous.downloadQuality != null && previous.downloadQuality != downloadQuality)
    ) return null
    if (previous.numericRepresentation() == identity) {
        val verified = if (!fromCompletedDownload && previous.downloadQuality != null) {
            format.withMissingPlaybackFields(previous)
        } else format
        return verified.copy(downloadQuality = downloadQuality, playbackUrl = format.playbackUrl ?: previous.playbackUrl)
    }
    // The publication guard has verified that a cached source has no completed download to protect.
    if (!fromCompletedDownload && previous.downloadQuality != null) return format.copy(downloadQuality = null)
    if (previous == Format(format.songId) ||
        (previous.isLegacyCopyFor(format, downloadQuality) && !format.wouldLoseKnownFieldsFrom(previous))
    ) return format.copy(
        downloadQuality = downloadQuality,
        playbackUrl = format.playbackUrl ?: previous.playbackUrl,
    )
    return null
}

private fun Format.isLegacyCopyFor(format: Format, quality: String?): Boolean =
    lastModified == null && isSameDownloadForRepair(format, quality)

private fun Format.isSameDownloadForRepair(format: Format, quality: String?): Boolean =
    (lastModified == null || lastModified == format.lastModified) && songId == format.songId &&
        (downloadQuality == null || downloadQuality == quality) &&
        itag == format.itag && mimeType == format.mimeType && contentLength == format.contentLength

/** Retains tracking from the same download during a repair without transferring its technical fields. */
internal fun Format.withStoredDownloadTracking(previous: Format?, quality: String?): Format =
    copy(playbackUrl = playbackUrl ?: previous?.takeIf { it.isSameDownloadForRepair(this, quality) }?.playbackUrl)

/** Keeps an older download row intact until equivalent fields can be republished from verified bytes. */
internal fun preserveLegacyDownloadFormat(previous: Format, format: Format, quality: String?): Boolean =
    previous.isLegacyCopyFor(format, quality) && format.wouldLoseKnownFieldsFrom(previous)

private fun Format.wouldLoseKnownFieldsFrom(previous: Format): Boolean =
    withMissingPlaybackFields(previous) != withMissingPlaybackFields(Format(songId))

private class StoredRoomPublicationSuperseded : RuntimeException()
