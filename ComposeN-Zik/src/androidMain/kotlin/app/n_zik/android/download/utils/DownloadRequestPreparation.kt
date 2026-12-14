package app.n_zik.android.download.utils

import java.util.concurrent.ConcurrentHashMap

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.cleanPrefix
import app.n_zik.android.components.player.lyrics.LyricsPreloadInterrupted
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

private class MetadataPreload(val token: String?, var item: MediaItem?) {
    val mutex = Mutex()
    var lyricsLoaded = false
    @Volatile var started = false
}

private val pendingMetadata = ConcurrentHashMap<Pair<ProfileDownloadCommands, String>, MetadataPreload>()

// A retry can already be registered when Media3 removes the previous request.
// A legacy row without a token must only match another tokenless row.
internal fun forgetDownloadMetadata(owner: ProfileDownloadCommands, request: DownloadRequest) {
    val key = owner to (request.replacementSongId() ?: request.id)
    val pending = pendingMetadata[key] ?: return
    if (pending.token == downloadAddToken(request.data)) pendingMetadata.remove(key, pending)
}

/** Register on the manager looper so completion cannot overtake the restored transfer. */
internal fun prepareDownloadMetadataResume(
    owner: ProfileDownloadCommands,
    request: DownloadRequest,
    restored: Boolean,
): Boolean {
    val key = owner to (request.replacementSongId() ?: request.id)
    val token = downloadAddToken(request.data)
    if (restored) pendingMetadata.putIfAbsent(key, MetadataPreload(token, null))
    val pending = pendingMetadata[key] ?: return false
    return pending.token == token
}

internal fun registerDownloadMetadata(owner: ProfileDownloadCommands, item: MediaItem, request: DownloadRequest) {
    pendingMetadata[owner to item.mediaId] = MetadataPreload(downloadAddToken(request.data), item)
}

// Completed transfers no longer receive Media3 callbacks when connectivity returns.
@UnstableApi
internal suspend fun onMetadataPolicyChanged(context: Context, owner: ProfileDownloadCommands, current: Boolean) {
    for ((key, pending) in pendingMetadata.entries) {
        if (key.first != owner) continue
        if (!current) {
            pendingMetadata.remove(key, pending)
            continue
        }
        if (!pending.started || downloadNetworkBlocked(context)) continue
        try {
            resumeDownloadMetadata(context, owner, key.second, pending)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("MyDownloadHelper").w(error, "Unable to retry download metadata")
        }
    }
}

@UnstableApi
internal suspend fun preloadDownloadMetadata(
    context: Context,
    request: DownloadRequest,
    owner: ProfileDownloadCommands,
) = withContext(NzikDispatchers.DATA) {
    resumeDownloadMetadata(context, owner, request)
}

// The transfer callback can race submission or repeat after a pause. Only run unfinished steps.
@UnstableApi
internal suspend fun resumeDownloadMetadata(
    context: Context,
    owner: ProfileDownloadCommands,
    request: DownloadRequest,
) {
    val songId = request.replacementSongId() ?: request.id
    val pending = pendingMetadata[owner to songId] ?: return
    if (pending.token != downloadAddToken(request.data)) return
    resumeDownloadMetadata(context, owner, songId, pending)
}

@UnstableApi
private suspend fun resumeDownloadMetadata(
    context: Context,
    owner: ProfileDownloadCommands,
    songId: String,
    pending: MetadataPreload,
) {
    val key = owner to songId
    pending.started = true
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
                downloadSyncedLyrics(item.asSong, ::eligible)
                pending.lyricsLoaded = true
            }
            if (!eligible()) return
            ImageCacheFactory.preloadImage(item.mediaMetadata.artworkUri.toString())
        } catch (_: LyricsPreloadInterrupted) {
            return
        } catch (failure: Exception) {
            pendingMetadata.remove(key, pending)
            throw failure
        }
        pendingMetadata.remove(key, pending)
    }
}
