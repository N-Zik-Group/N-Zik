package app.n_zik.android.data.downloads.submission

import java.util.concurrent.ConcurrentHashMap
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.request.ArtworkPreloadResult
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.artistTextOrDb
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.core.media.options.downloadQualityFormatKey
import app.n_zik.android.core.network.metering.isConnectionMetered
import app.n_zik.android.core.uri.ExternalUris
import app.n_zik.android.data.downloads.metadata.DownloadMetadataJournal
import app.n_zik.android.data.downloads.metadata.DownloadMetadataStage
import app.n_zik.android.data.downloads.metadata.downloadAddToken
import app.n_zik.android.data.downloads.metadata.encodeDownloadDisplayName
import app.n_zik.android.data.downloads.network.downloadNetworkBlocked
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.validation.qualityRefreshMediaItem
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.feature.player.components.lyrics.download.downloadSyncedLyrics
import app.n_zik.android.feature.player.components.lyrics.fetching.LyricsPreloadInterrupted
import app.n_zik.android.playback.services.streaming.downloadQualityToInnerTubeX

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

private class MetadataPreload(
    val token: String?,
    var item: MediaItem?,
    val journal: DownloadMetadataJournal? = null,
    var stage: DownloadMetadataStage = DownloadMetadataStage.LYRICS,
    val isCurrent: () -> Boolean = { true },
) {
    val mutex = Mutex()
    @Volatile var started = false
    @Volatile var retryDelayMs = 0L
}

private val pendingMetadata = ConcurrentHashMap<Pair<ProfileDownloadCommands, String>, MetadataPreload>()

private fun discardMetadata(
    key: Pair<ProfileDownloadCommands, String>,
    pending: MetadataPreload,
    durable: Boolean = false,
) {
    if (pendingMetadata.remove(key, pending) && pending.token != null) {
        pending.journal?.clear(key.second, pending.token, durable)
    }
}

private fun checkpointMetadata(
    key: Pair<ProfileDownloadCommands, String>,
    pending: MetadataPreload,
    stage: DownloadMetadataStage,
) {
    pending.stage = stage
    val token = pending.token ?: return
    if (pendingMetadata[key] !== pending) return
    pending.journal?.checkpoint(key.second, token, stage)
    if (pendingMetadata[key] !== pending) pending.journal?.clear(key.second, token)
}

// A retry can already be registered when Media3 removes the previous request.
// A legacy row without a token must only match another tokenless row.
internal fun forgetDownloadMetadata(owner: ProfileDownloadCommands, request: DownloadRequest) {
    val key = owner to (request.replacementSongId() ?: request.id)
    val pending = pendingMetadata[key] ?: return
    if (pending.token == downloadAddToken(request.data)) discardMetadata(key, pending)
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

internal fun registerDownloadMetadata(
    owner: ProfileDownloadCommands,
    item: MediaItem,
    request: DownloadRequest,
    journal: DownloadMetadataJournal? = null,
    isCurrent: () -> Boolean = { true },
) {
    val key = owner to item.mediaId
    val pending = MetadataPreload(downloadAddToken(request.data), item, journal, isCurrent = isCurrent)
    val old = pendingMetadata.put(key, pending)
    if (old?.token != null) old.journal?.clear(item.mediaId, old.token)
    checkpointMetadata(key, pending, DownloadMetadataStage.LYRICS)
}

internal fun restoreDownloadMetadata(
    context: Context,
    owner: ProfileDownloadCommands,
    requests: Collection<DownloadRequest>,
    isCurrent: (DownloadRequest) -> Boolean,
) {
    if (owner != ProfileDownloadCommands.capture(context)) return
    val journal = DownloadMetadataJournal(context, owner)
    journal.reconcile(requests, { id, token -> pendingMetadata[owner to id]?.token == token }) { request, token, stage ->
        pendingMetadata.putIfAbsent(owner to request.id, MetadataPreload(token, null, journal, stage) {
            isCurrent(request)
        })
    }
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
            resumeDownloadMetadata(context, owner, key.second, pending, policyChanged = true)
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
    policyChanged: Boolean = false,
) {
    val key = owner to songId
    // A reconnect queued during the first fetch must observe its retry checkpoint.
    val retryDelay = if (policyChanged && pending.retryDelayMs == 0L) {
        pending.mutex.withLock { pending.retryDelayMs }
    } else pending.retryDelayMs
    pending.started = true
    fun eligible() = canResumeMetadata(context, key, pending)
    // Transfer events can race the initial dispatch. Only a later policy event admits a retry.
    if (retryDelay > 0) {
        if (!policyChanged || !eligible()) return
        delay(retryDelay)
    }
    pending.mutex.withLock {
        if (pending.retryDelayMs != retryDelay) return
        resumeMetadataStages(key, pending, ::eligible)
    }
}

@UnstableApi
private suspend fun resumeMetadataStages(
    key: Pair<ProfileDownloadCommands, String>,
    pending: MetadataPreload,
    eligible: () -> Boolean,
) {
    try {
        if (!eligible()) return
        val item = pending.item ?: qualityRefreshMediaItem(key.second).also { pending.item = it }
        if (pending.stage == DownloadMetadataStage.LYRICS) {
            if (!eligible()) return
            downloadSyncedLyrics(item.asSong, eligible)
            checkpointMetadata(key, pending, DownloadMetadataStage.ARTWORK)
        }
        if (!eligible()) return
        if (!preloadPendingArtwork(item, key, pending, eligible)) return
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: LyricsPreloadInterrupted) {
        return
    } catch (failure: Exception) {
        discardMetadata(key, pending)
        throw failure
    }
    discardMetadata(key, pending, durable = true)
}

@UnstableApi
private fun canResumeMetadata(
    context: Context,
    key: Pair<ProfileDownloadCommands, String>,
    pending: MetadataPreload,
): Boolean {
    if (pendingMetadata[key] !== pending) return false
    if (key.first != ProfileDownloadCommands.capture(context)) {
        pendingMetadata.remove(key, pending)
        return false
    }
    if (!pending.isCurrent()) {
        discardMetadata(key, pending)
        return false
    }
    return !downloadNetworkBlocked(context)
}

@UnstableApi
private suspend fun preloadPendingArtwork(
    item: MediaItem,
    key: Pair<ProfileDownloadCommands, String>,
    pending: MetadataPreload,
    eligible: () -> Boolean,
): Boolean {
    when (ImageCacheFactory.preloadImage(item.mediaMetadata.artworkUri?.toString(), eligible = eligible)) {
        ArtworkPreloadResult.INTERRUPTED -> return false
        ArtworkPreloadResult.RETRY -> pending.stage.retry()?.let {
            pending.retryDelayMs = if (it == DownloadMetadataStage.ARTWORK_RETRY) 1_000L else 2_000L
            checkpointMetadata(key, pending, it)
            return false
        }
        ArtworkPreloadResult.FINISHED -> Unit
    }
    return true
}
