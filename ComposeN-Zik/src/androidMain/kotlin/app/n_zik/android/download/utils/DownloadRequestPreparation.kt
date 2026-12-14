package app.n_zik.android.download.utils

import java.util.concurrent.ConcurrentHashMap

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

private class MetadataPreload(var item: MediaItem?) {
    val mutex = Mutex()
    var lyricsLoaded = false
}

private val pendingMetadata = ConcurrentHashMap<Pair<ProfileDownloadCommands, String>, MetadataPreload>()

internal fun forgetDownloadMetadata(owner: ProfileDownloadCommands, songId: String) {
    pendingMetadata.remove(owner to songId)
}

/** Register on the manager looper so completion cannot overtake the restored transfer. */
internal fun prepareDownloadMetadataResume(owner: ProfileDownloadCommands, songId: String, restored: Boolean): Boolean {
    val key = owner to songId
    if (restored) pendingMetadata.putIfAbsent(key, MetadataPreload(null))
    return pendingMetadata.containsKey(key)
}

@UnstableApi
internal suspend fun preloadDownloadMetadata(
    context: Context,
    mediaItem: MediaItem,
    owner: ProfileDownloadCommands,
) = withContext(NzikDispatchers.DATA) {
    if (owner != ProfileDownloadCommands.capture(context)) return@withContext
    pendingMetadata.putIfAbsent(owner to mediaItem.mediaId, MetadataPreload(mediaItem))
    resumeDownloadMetadata(context, owner, mediaItem.mediaId)
}

// The transfer callback can race submission or repeat after a pause. Only run unfinished steps.
@UnstableApi
internal suspend fun resumeDownloadMetadata(
    context: Context,
    owner: ProfileDownloadCommands,
    songId: String,
    completed: Boolean = false,
) {
    val key = owner to songId
    val pending = pendingMetadata[key] ?: return
    fun eligible(): Boolean {
        if (pendingMetadata[key] !== pending) return false
        if (owner != ProfileDownloadCommands.capture(context)) {
            pendingMetadata.remove(key, pending)
            return false
        }
        return !downloadNetworkBlocked(context)
    }
    pending.mutex.withLock {
        try {
            if (!eligible()) return
            val item = pending.item ?: qualityRefreshMediaItem(songId).also { pending.item = it }
            if (!pending.lyricsLoaded) {
                if (!eligible()) return
                downloadSyncedLyrics(item.asSong)
                pending.lyricsLoaded = true
            }
            if (!eligible()) return
            ImageCacheFactory.preloadImage(item.mediaMetadata.artworkUri.toString())
        } catch (failure: Exception) {
            pendingMetadata.remove(key, pending)
            throw failure
        } finally {
            // Completion waits behind ongoing lyrics/artwork before retiring any blocked work.
            if (completed) pendingMetadata.remove(key, pending)
        }
        pendingMetadata.remove(key, pending)
    }
}
