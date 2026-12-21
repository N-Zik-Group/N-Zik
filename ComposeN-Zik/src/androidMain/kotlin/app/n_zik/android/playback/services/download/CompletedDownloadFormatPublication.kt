package app.n_zik.android.playback.services.download

import app.n_zik.android.playback.services.metadata.enrichPlaybackCatalogue
import app.n_zik.android.playback.services.metadata.saveFormatSafe
import app.n_zik.android.playback.services.streaming.STREAM_RESOLVER_TAG
import app.n_zik.innertube.models.responses.PlayerResponse
import kotlinx.coroutines.CancellationException
import org.jetbrains.annotations.NonBlocking
import timber.log.Timber
import app.n_zik.android.models.Album
import app.n_zik.android.models.Format

internal suspend fun enrichPlaybackCatalogueUnlessJustDownloaded(videoId: String, preferredAlbumId: String? = null): Album? {
    if (videoId == justInserted) return null
    return enrichPlaybackCatalogue(videoId, preferredAlbumId)
}

/** Skips catalogue enrichment for the last song format saved by a completed download. */
@set:Synchronized
private var justInserted: String = ""

@NonBlocking
internal suspend fun publishCompletedDownloadFormat(
    videoId: String,
    format: PlayerResponse.StreamingData.Format,
    perceptualLoudnessDb: Float? = null,
    playbackUrl: String? = null,
    audioConfigLoudnessDb: Float? = null,
    downloadQuality: String? = null,
    isCurrent: () -> Boolean = { true },
) {
    try {
        val formatToSave = completedDownloadFormat(
            videoId, format, perceptualLoudnessDb, playbackUrl, audioConfigLoudnessDb, downloadQuality,
        )
        saveFormatSafe(formatToSave, isCurrent, createPlaceholder = true, fromCompletedDownload = true)
        justInserted = videoId
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag(STREAM_RESOLVER_TAG).w(error, "Unable to save song format")
    }
}
