package app.n_zik.android.download.utils

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.cleanPrefix
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.enums.DownloadQualityFormat
import app.n_zik.android.enums.downloadQualityFormatKey
import app.n_zik.android.playback.services.downloadQualityToInnerTubeX
import app.n_zik.android.utils.ExternalUris
import app.n_zik.android.utils.artistTextOrDb
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.downloadSyncedLyrics
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.isConnectionMetered
import app.n_zik.android.utils.preferences

@UnstableApi
internal suspend fun createDownloadRequest(
    context: Context,
    mediaItem: MediaItem,
    token: String,
    replacementQuality: DownloadQualityFormat?,
    metered: Boolean = context.isConnectionMetered(),
): DownloadRequest {
    val artistTextRaw = mediaItem.artistTextOrDb()
    val artistText = if (artistTextRaw == "null" || artistTextRaw.isBlank()) context.getString(R.string.metadata_unknown_artist) else artistTextRaw
    val titleTextRaw = cleanPrefix(mediaItem.mediaMetadata.title?.toString().orEmpty())
    val titleText = if (titleTextRaw == "null" || titleTextRaw.isBlank()) context.getString(R.string.metadata_unknown_title) else titleTextRaw
    val notificationTitle = "$artistText - $titleText"

    val requestedQuality = replacementQuality
        ?: context.preferences.getEnum(downloadQualityFormatKey, DownloadQualityFormat.Auto)
    return DownloadRequest
        .Builder(
            /* id      = */ mediaItem.mediaId,
            /* uri     = */ mediaItem.requestMetadata.mediaUri
                ?: Uri.parse(ExternalUris.youtubeMusic(mediaItem.mediaId))
        )
        .setCustomCacheKey(mediaItem.mediaId)
        .setData(encodeDownloadDisplayName(
            notificationTitle, token, requestedQuality,
            downloadQualityToInnerTubeX(requestedQuality, metered),
        ))
        .build()
}

@UnstableApi
internal suspend fun preloadDownloadMetadata(
    context: Context,
    mediaItem: MediaItem,
    owner: ProfileDownloadCommands,
) = withContext(NzikDispatchers.DATA) {
    if (owner != ProfileDownloadCommands.capture(context)) return@withContext
    downloadSyncedLyrics(mediaItem.asSong)
    if (owner != ProfileDownloadCommands.capture(context)) return@withContext
    ImageCacheFactory.preloadImage(mediaItem.mediaMetadata.artworkUri.toString())
}
