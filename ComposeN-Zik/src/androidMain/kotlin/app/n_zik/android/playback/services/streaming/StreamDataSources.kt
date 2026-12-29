package app.n_zik.android.playback.services.streaming

import java.io.Closeable
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.core.network.datasource.okHttpDataSourceFactory
import app.n_zik.android.core.network.metering.isConnectionMetered
import app.n_zik.android.data.downloads.metadata.downloadRequestQuality
import app.n_zik.android.data.downloads.submission.cacheKey
import app.n_zik.android.data.downloads.validation.DownloadValidator
import app.n_zik.android.data.profiles.storage.ReadOnlyProfileCache
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient
import app.n_zik.android.models.Format
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.cache.StreamingCacheChanges
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.cache.completeStreamingLength
import app.n_zik.android.playback.services.cache.verifiedCompleteStreamingLength
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.engine.isFatalCustomException
import app.n_zik.android.playback.services.engine.isPlaybackCancellation
import app.n_zik.android.playback.services.sabr.DigestUse
import app.n_zik.android.playback.services.sabr.matchesSabrDigest

internal class PlaybackRepresentationChangedException : IOException("The resolved playback format changed")

@UnstableApi
internal fun PlayerServiceModern.createDataSourceFactory(
    sourceSession: PlaybackSourceSession? = null,
    initial: InitialPlaybackResolution? = null,
    beforeRemotePlayback: (() -> Unit)? = null,
    endCheck: StreamingEndCheck? = null,
): DataSource.Factory = createPlaybackDataSourceFactory(true, sourceSession, initial, beforeRemotePlayback, endCheck)

/** Resolves the Rewind deck's audio without running library metadata maintenance. */
@UnstableApi
fun PlayerServiceModern.createBackgroundMusicDataSourceFactory(): DataSource.Factory =
    createPlaybackDataSourceFactory(maintainMetadata = false)

@UnstableApi
private fun PlayerServiceModern.createPlaybackDataSourceFactory(
    maintainMetadata: Boolean,
    sourceSession: PlaybackSourceSession? = null,
    initialResolution: InitialPlaybackResolution? = null,
    beforeRemotePlayback: (() -> Unit)? = null,
    endCheck: StreamingEndCheck? = null,
): DataSource.Factory {
    val initial = AtomicReference(initialResolution)
    val upstreamFactory = DataSource.Factory { appContext().okHttpDataSourceFactory.createDataSource() }
    val rangeSourceFactory = DataSource.Factory { PlaybackRangeDataSource(upstreamFactory.createDataSource()) }
    val cachedDownload = CacheDataSource.Factory().setCache(downloadCache).setCacheWriteDataSinkFactory(null)
    val cachedStream = CacheDataSource.Factory().setCache(cache).setCacheWriteDataSinkFactory(null)
    val streaming = CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(rangeSourceFactory)
    return DataSource.Factory {
        val publishSource = sourceSession?.publisherForCreatingPeriod(cache)
        val publishMetadata = sourceSession?.metadataPublisherForCreatingPeriod()
        PlaybackAudioSource({ source ->
            endCheck?.opened(source)
            publishSource?.invoke(source)
            if (publishMetadata != null) {
                storedPlaybackMetadata?.request(source) { publishMetadata(source, it) }
            }
        }) select@{ dataSpec, pin ->
            selectLocalPlaybackAudio(dataSpec, upstreamFactory) {
                appContext().preferences.getBoolean(parentalControlEnabledKey, false)
            }?.let { return@select it }
            val pinned = pin?.identity
            val videoId = dataSpec.key ?: dataSpec.uri.toString().substringAfter("watch?v=")
            requireRemotePlaybackAllowed(videoId, beforeRemotePlayback)
            selectDownloadedAudio(videoId, dataSpec, pinned, cachedDownload)?.let { return@select it }

            val pinnedQuality = pin?.quality ?: initial.get()?.quality ?: PlaybackAudioSource.Quality(
                audioQualityFormat, applicationContext.isConnectionMetered(),
            )
            val quality = audioQualityToInnerTubeX(pinnedQuality.preference, pinnedQuality.metered).name
            val online = NetworkQualityHelper.isNetworkConnected(applicationContext)
            fun selectCompleteStream(allowOtherQuality: Boolean) = selectCompleteStreamingPlayback(
                cache, dataSpec, videoId, pin, pinnedQuality, quality, allowOtherQuality, cachedStream,
            )
            selectCompleteStream(allowOtherQuality = !online)?.let { return@select it }

            if (maintainMetadata) maintainStreamMetadata(videoId)
            val stream = try {
                resolveProgressiveStream(initial, videoId, pinnedQuality)
            } catch (failure: Exception) {
                if (pinned == null && online && canFallBackToCompleteStream(failure)) {
                    selectCompleteStream(allowOtherQuality = true)?.let { return@select it }
                }
                throw failure
            }
            progressiveSelection(stream, videoId, dataSpec, pinned, pinnedQuality, streaming, rangeSourceFactory) {
                requireRemotePlaybackAllowed(videoId, beforeRemotePlayback)
                selectCompleteStream(allowOtherQuality = true)
            }
        }
    }
}

private fun requireRemotePlaybackAllowed(videoId: String, beforeRemotePlayback: (() -> Unit)?) {
    if (beforeRemotePlayback != null) beforeRemotePlayback()
    else if (appContext().preferences.getBoolean(parentalControlEnabledKey, false)) requireAllowedPlayback(videoId)
}

@UnstableApi
private fun PlayerServiceModern.selectDownloadedAudio(
    videoId: String,
    dataSpec: DataSpec,
    pinned: Any?,
    cachedDownload: DataSource.Factory,
): PlaybackAudioSource.Selection? {
    val download = completedDownload(videoId)
    val downloadKey = (pinned as? String)?.takeIf { it.startsWith("download:") }?.removePrefix("download:")
        ?: download?.request?.cacheKey?.takeIf { pinned == null }
    if (downloadKey == null) return null
    selectWithCacheReader(downloadCache, downloadKey) { lease ->
        val length = if (download?.request?.cacheKey == downloadKey) downloadCache.playbackDownloadLength(download)
        else verifiedCacheLength(downloadCache, downloadKey)
        length?.takeIf { downloadCache.matchesSabrDigest(downloadKey, use = DigestUse.Open) }?.let {
            PlaybackAudioSource.Selection(
                cachedDownload.createDataSource(),
                dataSpec.forCompleteCache(downloadKey, length),
                videoId,
                "download:$downloadKey",
                lease,
                PlaybackAudioSourceInfo(
                    videoId,
                    PlaybackSourceType.Downloaded,
                    (downloadCache.playbackDownloadFormat(videoId, downloadKey, length)
                        ?: Format(videoId, contentLength = length)).copy(
                        downloadQuality = download?.request?.takeIf { it.cacheKey == downloadKey }
                            ?.let { downloadRequestQuality(it.data)?.name },
                    ),
                    downloadCacheKey = downloadKey,
                    storedRepresentation = downloadCache.getContentMetadata(downloadKey)
                        .get(DOWNLOAD_REPRESENTATION_KEY, null as String?),
                ),
            )
        }
    }?.let { return it }
    if (pinned != null) throw IOException("The downloaded audio is no longer available")
    return null
}

@UnstableApi
private fun PlayerServiceModern.progressiveSelection(
    stream: CachedStreamUrl,
    videoId: String,
    dataSpec: DataSpec,
    pinned: Any?,
    pinnedQuality: PlaybackAudioSource.Quality,
    streaming: DataSource.Factory,
    rangeSourceFactory: DataSource.Factory,
    completeCacheFallback: () -> PlaybackAudioSource.Selection?,
): PlaybackAudioSource.Selection {
    check(stream.playbackTransport == PlaybackTransport.Progressive)
    val rendition = stream.playbackRendition
    val identity = rendition?.let { "stream:${it.identity}" } ?: stream.playbackIdentity
    if (pinned != null && pinned != identity) throw PlaybackRepresentationChangedException()
    val lease = rendition?.let { prepareStreamingSlot(cache, videoId, it) }
    val source = if (lease != null) streaming.createDataSource() else rangeSourceFactory.createDataSource()
    val retirePartialSlot = if (lease == null && rendition != null) {
        prepareSupersededSlotRetirement(cache, videoId, rendition)
    } else null
    return PlaybackAudioSource.Selection(
        source, dataSpec.withResolvedStream(stream).buildUpon().setKey(videoId).build(), videoId, identity,
        lease, PlaybackAudioSourceInfo(
            videoId, PlaybackSourceType.Stream, stream.playbackFormat, stream.clientName,
            streamTransport = PlaybackTransportKind.Progressive,
            storedRepresentation = rendition?.identity?.takeIf { lease != null },
        ),
        pinnedQuality,
        onUrlRejected = { responseCode ->
            if (streamUrlCache.invalidateIfCurrent(videoId, stream) && (responseCode == 401 || responseCode == 403)) {
                markClientFailed(stream.clientName, videoId)
                markClientFailed("WEB_REMIX", videoId)
                scope.launch(NzikDispatchers.PLAYBACK) { InnerTubeXPlayer.refreshAfterStreamRejection() }
            }
        },
        completeCacheFallback = completeCacheFallback,
        onFullRenditionRead = retirePartialSlot,
        renditionLength = rendition?.format?.contentLength,
    )
}

@UnstableApi
private fun resolveProgressiveStream(
    initial: AtomicReference<InitialPlaybackResolution?>,
    videoId: String,
    pinnedQuality: PlaybackAudioSource.Quality,
): CachedStreamUrl {
    val prepared = initial.getAndSet(null)?.let { pending ->
        pending.result.getOrThrow()
            .takeIf { isCurrentProgressivePlaybackStream(videoId, pinnedQuality, it) }
            ?.also { pending.validateSession() }
    }
    return prepared ?: resolvePlaybackStream(videoId, pinnedQuality.preference, pinnedQuality.metered)
}

internal fun maintainStreamMetadata(videoId: String) {
    if (ListenTogetherPlayerBridge.shouldRunStreamInfoUpsert(
        ListenTogetherPlayerBridge.isListenTogetherVideo(videoId),
        DataStoreUtils.getBoolean(appContext(), ListenTogetherClient.PREF_HISTORY, false),
    )) {
        scope.launch(NzikDispatchers.PLAYBACK) { upsertSongInfo(videoId) }
    }
}

@UnstableApi
internal fun selectCompleteStreamingPlayback(
    cache: Cache,
    dataSpec: DataSpec,
    videoId: String,
    pin: PlaybackAudioSource.Pin?,
    pinnedQuality: PlaybackAudioSource.Quality,
    quality: String,
    allowOtherQuality: Boolean,
    factory: DataSource.Factory,
): PlaybackAudioSource.Selection? = selectWithCacheReader(cache, videoId) { lease ->
    val rendition = cache.streamingRendition(videoId)
    if (pin == null && !allowOtherQuality && rendition?.quality != quality) return@selectWithCacheReader null
    val length = cache.verifiedCompleteStreamingLength(videoId, rendition, DigestUse.Open) ?: return@selectWithCacheReader null
    val identity = rendition?.let { "stream:${it.identity}" } ?: "legacy:$videoId:$length"
    if (pin != null && pin.identity != identity) return@selectWithCacheReader null
    PlaybackAudioSource.Selection(
        factory.createDataSource(), dataSpec.forCompleteCache(videoId, length), videoId, identity, lease,
        PlaybackAudioSourceInfo(
            videoId, PlaybackSourceType.Cached, rendition?.format ?: Format(videoId, contentLength = length),
            storedRepresentation = rendition?.identity,
        ),
        pinnedQuality,
    )
}

@UnstableApi
internal fun selectLocalPlaybackAudio(
    dataSpec: DataSpec,
    upstreamFactory: DataSource.Factory,
    isParentalControlEnabled: () -> Boolean,
): PlaybackAudioSource.Selection? {
    if (!dataSpec.uri.isLocalPlaybackUri()) return null

    val key = dataSpec.key
    if (key != null && key.isCanonicalLocalPlaybackKey() && isParentalControlEnabled()) {
        requireAllowedPlayback(key)
    }
    val songId = dataSpec.key ?: dataSpec.uri.toString().substringAfter("watch?v=")
    return PlaybackAudioSource.Selection(
        upstreamFactory.createDataSource(), dataSpec, songId, "local",
        info = PlaybackAudioSourceInfo(songId, PlaybackSourceType.OnDevice),
    )
}

internal fun canFallBackToCompleteStream(error: Exception): Boolean {
    if (error.isPlaybackCancellation() || error.isFatalCustomException()) return false
    return error is IOException || (error is PlaybackException && error.errorCode in listOf(
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    ))
}

@UnstableApi
private fun DataSpec.forCompleteCache(key: String, size: Long): DataSpec {
    val remaining = size - position
    val builder = buildUpon().setKey(key)
    if (remaining > 0L) builder.setLength(if (length == C.LENGTH_UNSET.toLong()) remaining else minOf(length, remaining))
    return builder.build()
}

@UnstableApi
internal fun probeCacheEntry(cache: Cache, key: String, probe: () -> Long?): Boolean {
    val reader = try { StreamingCacheReaders.acquire(cache, key) } catch (_: IOException) { return false }
    return reader.use { probe() != null }
}

@UnstableApi
internal fun <T : Any> selectWithCacheReader(cache: Cache, key: String, select: (Closeable) -> T?): T? {
    val reader = try { StreamingCacheReaders.acquire(cache, key) } catch (_: IOException) { return null }
    var selected: T? = null
    try {
        selected = select(reader)
        return selected
    } finally {
        if (selected == null) reader.close()
    }
}

@UnstableApi
private fun verifiedCacheLength(cache: Cache, key: String): Long? {
    val length = ContentMetadata.getContentLength(cache.getContentMetadata(key))
    return length.takeIf { it > 0L && DownloadValidator.hasValidDownload(cache, key, it) }
}

@UnstableApi
private fun prepareStreamingSlot(cache: Cache, videoId: String, rendition: PlaybackRendition): Closeable? {
    if (cache is ReadOnlyProfileCache) return null
    // Open a different rendition directly while the slot still holds audio for the old one.
    StreamingCacheReaders.ifIdle(cache, setOf(videoId)) {
        val previous = cache.streamingRendition(videoId)
        if (previous?.identity == rendition.identity || cache.getCachedSpans(videoId).isEmpty()) {
            if (previous?.identity != rendition.identity) cache.removeResource(videoId)
            cache.storeStreamingRendition(videoId, rendition)
        }
    }
    return selectWithCacheReader(cache, videoId) { lease ->
        lease.takeIf {
            cache.streamingRendition(videoId)?.identity == rendition.identity &&
                !StreamingCacheChanges.isRejected(cache, videoId, rendition.identity)
        }
    }
}

@UnstableApi
internal fun prepareSupersededSlotRetirement(
    cache: Cache,
    videoId: String,
    replacement: PlaybackRendition,
): (() -> Unit)? {
    if (cache is ReadOnlyProfileCache) return null
    val prior = cache.streamingRendition(videoId)
    if (prior?.identity == replacement.identity) return null
    val legacySpans: List<CacheSpan>? = if (prior == null) cache.getCachedSpans(videoId).toList() else null
    if (legacySpans?.isEmpty() == true || cache.completeStreamingLength(videoId, prior) != null) return null
    // Keep an earlier slot until the replacement has been read in full. An in-use or
    // completed slot can still serve another player or offline playback.
    return {
        runCatching {
            StreamingCacheReaders.ifIdle(cache, setOf(videoId)) {
                if (cache.streamingRendition(videoId)?.identity == prior?.identity &&
                    (legacySpans == null || cache.getCachedSpans(videoId).toList() == legacySpans) &&
                    cache.completeStreamingLength(videoId, prior) == null
                ) {
                    cache.removeResource(videoId)
                    cache.storeStreamingRendition(videoId, replacement)
                }
            }
        }.onFailure { Timber.tag("StreamDataSources").w("Unable to retire superseded playback cache for %s", videoId) }
    }
}
