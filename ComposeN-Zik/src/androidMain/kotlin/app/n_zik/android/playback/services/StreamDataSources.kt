package app.n_zik.android.playback.services

import android.content.ContentResolver
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import app.n_zik.android.LOCAL_KEY_PREFIX
import app.n_zik.android.appContext
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.profiles.ReadOnlyProfileCache
import app.n_zik.android.download.utils.DownloadValidator
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.download.utils.cacheKey
import app.n_zik.android.listentogether.ListenTogetherClient
import app.n_zik.android.listentogether.ListenTogetherPlayerBridge
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.playback.exceptions.UnmatchedSongException
import app.n_zik.android.utils.DataStoreUtils
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.isConnectionMetered
import app.n_zik.android.utils.okHttpDataSourceFactory
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.preferences
import com.metrolist.innertubex.extraction.ContentHints
import app.n_zik.innertube.models.PlayerResponse
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import timber.log.Timber

internal const val DOWNLOAD_REPRESENTATION_KEY = "nzik_download_representation"

internal class PlaybackRepresentationChangedException : IOException("The resolved playback format changed")

internal data class DownloadStreamFormat(
    val format: PlayerResponse.StreamingData.Format,
    val representation: String?,
    val perceptualLoudnessDb: Float?,
    val playbackUrl: String?,
    val loudnessDb: Float?,
)

@UnstableApi
fun PlayerServiceModern.createDataSourceFactory(): DataSource.Factory =
    createPlaybackDataSourceFactory(maintainMetadata = true)

/**
 * Data source factory dedicated to the Rewind deck's hidden background-music players
 * (spec "Deck Rewind — musique de fond"): pure stream resolution only — resolve the stream
 * URL, serve it from the stream LRU cache, fall back to the download cache,
 * parental-control gate included.
 *
 * Unlike [createDataSourceFactory], it launches **no metadata maintenance**: no
 * [upsertSongInfo] (no Innertube `nextPage` call, no artist/album page pre-caching) and no
 * [fetchFormatIfMissing] (no format row upserts) — the background players must only read
 * the music, never feed the library caches (spec: the deck's stats stay untouched).
 */
@UnstableApi
fun PlayerServiceModern.createBackgroundMusicDataSourceFactory(): DataSource.Factory =
    createPlaybackDataSourceFactory(maintainMetadata = false)

@UnstableApi
private fun PlayerServiceModern.createPlaybackDataSourceFactory(maintainMetadata: Boolean): DataSource.Factory {
    val upstreamFactory = DataSource.Factory { appContext().okHttpDataSourceFactory.createDataSource() }
    val rangeSourceFactory = DataSource.Factory { PlaybackRangeDataSource(upstreamFactory.createDataSource()) }
    val cachedDownload = CacheDataSource.Factory().setCache(downloadCache).setCacheWriteDataSinkFactory(null)
    val cachedStream = CacheDataSource.Factory().setCache(cache).setCacheWriteDataSinkFactory(null)
    val streaming = CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(rangeSourceFactory)
    return DataSource.Factory {
        PlaybackAudioSource select@{ dataSpec, pin ->
            val pinned = pin?.identity
            val videoId = dataSpec.key ?: dataSpec.uri.toString().substringAfter("watch?v=")
            if (dataSpec.uri.scheme == ContentResolver.SCHEME_CONTENT || dataSpec.uri.scheme == ContentResolver.SCHEME_FILE) {
                return@select PlaybackAudioSource.Selection(upstreamFactory.createDataSource(), dataSpec, videoId, "local")
            }
            if (appContext().preferences.getBoolean(parentalControlEnabledKey, false)) requireAllowedPlayback(videoId)
            val info: (PlaybackAudioSourceInfo) -> PlaybackAudioSourceInfo? = { it.takeIf { maintainMetadata } }
            val download = completedDownload(videoId)
            val downloadKey = pinned?.takeIf { it.startsWith("download:") }?.removePrefix("download:")
                ?: download?.request?.cacheKey?.takeIf { pinned == null }
            if (downloadKey != null) {
                selectWithCacheReader(downloadCache, downloadKey) { lease ->
                    val length = if (download?.request?.cacheKey == downloadKey) downloadCache.playbackDownloadLength(download)
                    else verifiedCacheLength(downloadCache, downloadKey)
                    length?.let {
                        PlaybackAudioSource.Selection(
                            cachedDownload.createDataSource(),
                            dataSpec.forCompleteCache(downloadKey, length),
                            videoId,
                            "download:$downloadKey",
                            lease,
                            info(PlaybackAudioSourceInfo(downloadKey, true, downloadCache.playbackDownloadFormat(videoId, downloadKey, length))),
                        )
                    }
                }?.let { return@select it }
                if (pinned != null) throw IOException("The downloaded audio is no longer available")
            }

            val pinnedQuality = pin?.quality ?: PlaybackAudioSource.Quality(
                audioQualityFormat, applicationContext.isConnectionMetered(),
            )
            val quality = audioQualityToInnerTubeX(pinnedQuality.preference, pinnedQuality.metered).name
            val online = NetworkQualityHelper.isNetworkConnected(applicationContext)
            fun selectCompleteStream(allowOtherQuality: Boolean) = selectWithCacheReader(cache, videoId) { streamLease ->
                val rendition = cache.streamingRendition(videoId)
                if (rendition == null && cache.getCachedSpans(videoId).isEmpty()) {
                    return@selectWithCacheReader null
                }
                val legacyLength = when {
                    rendition != null -> null
                    pinned?.startsWith("legacy:$videoId:") == true -> pinned.substringAfterLast(':').toLongOrNull()
                    !allowOtherQuality -> null
                    // This is a Media3 loader callback, so Room must finish before choosing offline bytes.
                    else -> runBlocking(NzikDispatchers.DATA) { Database.formatTable.findBySongIdDirect(videoId)?.contentLength }
                }
                val expectedLength = rendition?.format?.contentLength ?: legacyLength
                val length = expectedLength?.takeIf { cache.hasCachedStream(videoId, it) }
                val identity = rendition?.let { "stream:${it.identity}" } ?: "legacy:$videoId:$length"
                if (length != null && (pinned == identity || pinned == null && (allowOtherQuality || rendition?.quality == quality))) {
                    PlaybackAudioSource.Selection(
                        cachedStream.createDataSource(), dataSpec.forCompleteCache(videoId, length), videoId,
                        identity, streamLease, info(PlaybackAudioSourceInfo(videoId, false, rendition?.format
                            ?: app.n_zik.android.models.Format(videoId, contentLength = length))), pinnedQuality,
                    )
                } else null
            }
            selectCompleteStream(allowOtherQuality = !online)?.let { return@select it }

            if (maintainMetadata) {
                val isLtVideo = ListenTogetherPlayerBridge.isListenTogetherVideo(videoId)
                if (ListenTogetherPlayerBridge.shouldRunStreamInfoUpsert(
                    isLtVideo,
                    DataStoreUtils.getBoolean(appContext(), ListenTogetherClient.PREF_HISTORY, false)
                )) {
                    scope.launch(NzikDispatchers.PLAYBACK) { upsertSongInfo(videoId) }
                }
            }
            val stream = try {
                resolvePlaybackStream(videoId, pinnedQuality.preference, pinnedQuality.metered)
            } catch (failure: Exception) {
                if (pinned == null && online && canFallBackToCompleteStream(failure)) {
                    selectCompleteStream(allowOtherQuality = true)?.let { return@select it }
                }
                throw failure
            }
            val rendition = stream.playbackRendition
            val identity = rendition?.let { "stream:${it.identity}" } ?: "direct:${stream.url}"
            if (pinned != null && pinned != identity) throw PlaybackRepresentationChangedException()
            val lease = rendition?.let { prepareStreamingSlot(cache, videoId, it) }
            val source = if (lease != null) streaming.createDataSource() else rangeSourceFactory.createDataSource()
            PlaybackAudioSource.Selection(
                source, dataSpec.withResolvedStream(stream).buildUpon().setKey(videoId).build(), videoId, identity,
                lease, info(PlaybackAudioSourceInfo(videoId, false, rendition?.format, usesCache = lease != null)), pinnedQuality,
            )
        }
    }
}

internal fun canFallBackToCompleteStream(error: Exception): Boolean {
    if (Thread.currentThread().isInterrupted || error.isFatalCustomException()) return false
    val causes = generateSequence<Throwable>(error) { it.cause }.take(16)
    if (causes.any { it is InterruptedException || it is CancellationException }) return false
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
private fun verifiedCacheLength(cache: Cache, key: String, expected: Long? = null): Long? {
    val length = expected ?: ContentMetadata.getContentLength(cache.getContentMetadata(key))
    return length.takeIf { it > 0L && DownloadValidator.hasValidDownload(cache, key, it) }
}

@UnstableApi
private fun prepareStreamingSlot(cache: Cache, videoId: String, rendition: PlaybackRendition): java.io.Closeable? {
    if (cache is ReadOnlyProfileCache) return null
    // Keep a complete offline copy and readers of the current slot safe across quality changes.
    StreamingCacheReaders.ifIdle(cache, setOf(videoId)) {
        val previous = cache.streamingRendition(videoId)
        if (previous?.identity == rendition.identity || verifiedCacheLength(cache, videoId, previous?.format?.contentLength) == null) {
            if (previous?.identity != rendition.identity) cache.removeResource(videoId)
            cache.storeStreamingRendition(videoId, rendition)
        }
    }
    return selectWithCacheReader(cache, videoId) { lease ->
        lease.takeIf { cache.streamingRendition(videoId)?.identity == rendition.identity }
    }
}

/**
 * Dedicated download data source factory - separated from streaming resolver.
 * This prevents session changes from affecting downloads (like Metrolist/Cubic).
 */
@UnstableApi
internal fun MyDownloadHelper.createDownloadDataSourceFactory(
    videoId: String,
    audioQuality: InnerTubeXAudioQuality,
    downloadCache: Cache,
    cacheKey: String,
    onFormat: (DownloadStreamFormat) -> Unit,
): DataSource.Factory {
    val upstreamFactory = appContext().okHttpDataSourceFactory
    val cdnRetry = DownloadCdnRetry()

    return DataSource.Factory {
        var onAcceptedOpen: (() -> Unit)? = null
        val source = ResolvingDataSource(upstreamFactory.createDataSource()) { dataSpec ->
            fun resolve(): DataSpec {
                onAcceptedOpen = null
                return dataSpec.processForDownload(
                    videoId, audioQuality, downloadCache, cacheKey, onFormat,
                ) { publish ->
                    onAcceptedOpen = publish
                }.buildUpon().setKey(cacheKey).build()
            }
            resolveDownloadWithRetry(
                resolve = ::resolve,
                beforeRetry = { firstError ->
                    Timber.tag("StreamResolver").w(firstError, "Download resolve failed for $videoId, invalidating cache and retrying")
                    songUrlCache.invalidate(videoId)
                },
                onFailure = { Timber.tag("StreamResolver").e(it, "Download resolve failed for $videoId after retry") },
            )
        }
        object : DataSource by source {
            override fun open(dataSpec: DataSpec): Long {
                try {
                    val length = cdnRetry.open(
                        open = { source.open(dataSpec) },
                        beforeRefresh = {
                            source.close()
                            songUrlCache.invalidate(videoId)
                        },
                    )
                    onAcceptedOpen?.invoke()
                    return length
                } finally {
                    onAcceptedOpen = null
                }
            }
        }
    }
}

internal class DownloadCdnRetry {
    private val refreshed = AtomicBoolean()
    @Volatile private var terminalRejection: IOException? = null

    fun <T> open(
        open: () -> T,
        beforeRefresh: () -> Unit,
    ): T {
        terminalRejection?.let { throw it }
        return try {
            open()
        } catch (error: IOException) {
            if (error is DownloadRepresentationMismatch) terminalRejection = error
            if (Thread.currentThread().isInterrupted || !MyDownloadHelper.isExpiredStreamError(error) ||
                !refreshed.compareAndSet(false, true)
            ) throw error
            beforeRefresh()
            try {
                open()
            } catch (retryError: IOException) {
                if (retryError is DownloadRepresentationMismatch || MyDownloadHelper.isExpiredStreamError(retryError)) {
                    terminalRejection = retryError
                }
                throw retryError
            }
        }
    }
}

internal fun <T> resolveDownloadWithRetry(
    resolve: () -> T,
    beforeRetry: (Throwable) -> Unit,
    onFailure: (Throwable) -> Unit,
): T = runCatching(resolve).recoverCatching { error ->
    error.rethrowDownloadInterruption()
    beforeRetry(error)
    resolve()
}.getOrElse { error ->
    error.rethrowDownloadInterruption()
    onFailure(error)
    throw error
}

private class DownloadResolutionInterrupted(cause: Throwable) : IOException("Download stream resolution interrupted", cause)

private fun Throwable.rethrowDownloadInterruption() {
    if (this is DownloadResolutionInterrupted || this is DownloadRepresentationMismatch) throw this
    if (this is InterruptedException || cause is InterruptedException) throw DownloadResolutionInterrupted(this)
    if (this is CancellationException) throw this
}

/**
 * Simplified process function for downloads - NO session change retry.
 * Calls InnerTubeXPlayer.playerResponseForPlayback() directly like Metrolist.
 * This prevents session changes from affecting downloads.
 */
@UnstableApi
private fun DataSpec.processForDownload(
    videoId: String,
    audioQuality: InnerTubeXAudioQuality,
    downloadCache: Cache,
    cacheKey: String,
    onFormat: (DownloadStreamFormat) -> Unit,
    onResolved: (() -> Unit) -> Unit,
): DataSpec {
    // runBlocking is necessary because ExoPlayer's ResolvingDataSource expects a synchronous return
    // (same hard constraint as DataSpec.process above) - the download DataSpec callback cannot be suspend.
    return try {
        runBlocking(NzikDispatchers.DATA) {
            val parentalControlEnabled = appContext().preferences.getBoolean(parentalControlEnabledKey, false)
            if (parentalControlEnabled) {
                val song = Database.songTable.findByIdDirect(videoId)
                if (song?.title?.isExplicitPlaybackTitle() == true) {
                    throw ExplicitContentException()
                }
            }

            if (videoId.length != 11 && !videoId.startsWith(LOCAL_KEY_PREFIX)) {
                throw UnmatchedSongException()
            }

            // Direct call to InnerTubeXPlayer - NO session change retry
            val connectivityManager = appContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager

            // The download URL cache is only reusable at the same resolved quality
            val urlCache = MyDownloadHelper.songUrlCache
            val hasCachedSpans = downloadCache.getCachedSpans(cacheKey).isNotEmpty()
            val storedRepresentation = downloadCache.getContentMetadata(cacheKey)
                .get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
            val cachedStream = urlCache[videoId, audioQuality]
            if (cachedStream != null && (!hasCachedSpans ||
                    storedRepresentation != null && storedRepresentation == cachedStream.downloadFormat?.representation)
            ) {
                onResolved {
                    storeDownloadRepresentation(downloadCache, cacheKey, cachedStream.downloadFormat?.representation)
                    cachedStream.downloadFormat?.let(onFormat)
                }
                Timber.tag(STREAM_RESOLVER_TAG).d("Download URL cache hit for $videoId (quality=$audioQuality)")
                return@runBlocking withResolvedStream(cachedStream)
            }
            if (cachedStream != null) urlCache.invalidate(videoId)
            val urlGeneration = urlCache.generation(videoId)
            if (hasCachedSpans && storedRepresentation == null) {
                throw DownloadRepresentationMismatch()
            }

            Timber.tag(STREAM_RESOLVER_TAG).d("Download resolving for $videoId (quality=$audioQuality)")
            val result = InnerTubeXPlayer.playerResponseForPlayback(
                videoId = videoId,
                audioQuality = audioQuality,
                connectivityManager = connectivityManager,
                contentHints = ContentHints(),
                allowBoundedRange = false,
            )

            result.fold(
                onSuccess = { playbackData ->
                    val format = playbackData.format
                    val revision = playbackData.streamUrl.toUri().getQueryParameter("lmt")
                        ?.takeIf { it.isNotBlank() } ?: format.lastModified?.toString()
                    val representation = format.contentLength?.takeIf { it > 0 && revision != null }?.let { length ->
                        "${format.itag}|${format.mimeType}|$length|$revision"
                    }
                    requireMatchingDownloadRepresentation(
                        hasCachedSpans = hasCachedSpans,
                        stored = storedRepresentation,
                        resolved = representation,
                    )
                    val downloadFormat = DownloadStreamFormat(
                        format, representation, playbackData.audioConfig?.perceptualLoudnessDb,
                        playbackData.playbackTracking?.videostatsPlaybackUrl?.baseUrl,
                        playbackData.audioConfig?.loudnessDb,
                    )
                    val stream = CachedStreamUrl(
                        url = format.contentLength
                            ?.let { "${playbackData.streamUrl}&range=0-$it" }
                            ?: playbackData.streamUrl,
                        requestHeaders = playbackData.streamHeaders,
                        clientName = playbackData.streamClient,
                        requireBoundedRange = playbackData.requireBoundedRange,
                        rangeChunkSizeBytes = playbackData.rangeChunkSizeBytes,
                        useRangeChunks = playbackData.useRangeChunks,
                        contentLength = format.contentLength,
                        downloadFormat = downloadFormat,
                    )
                    if (urlGeneration != urlCache.generation(videoId)) {
                        throw IOException("Download URL was invalidated during resolution")
                    }
                    onResolved {
                        storeDownloadRepresentation(downloadCache, cacheKey, representation)
                        urlCache.put(
                            mediaId = videoId,
                            url = stream.url,
                            requestHeaders = stream.requestHeaders,
                            clientName = stream.clientName,
                            expiresInSeconds = playbackData.streamExpiresInSeconds,
                            requireBoundedRange = stream.requireBoundedRange,
                            rangeChunkSizeBytes = stream.rangeChunkSizeBytes,
                            useRangeChunks = stream.useRangeChunks,
                            quality = audioQuality,
                            expectedGeneration = urlGeneration,
                            contentLength = stream.contentLength,
                            downloadFormat = downloadFormat,
                        )
                        Timber.tag(STREAM_RESOLVER_TAG).d("Download stream opened for $videoId (client=${stream.clientName})")
                        onFormat(downloadFormat)
                    }
                    withResolvedStream(stream)
                },
                onFailure = { error ->
                    error.rethrowDownloadInterruption()
                    Timber.tag(STREAM_RESOLVER_TAG).e(error, "Download failed for $videoId")
                    throw error
                }
            )
        }
    } catch (error: InterruptedException) {
        throw DownloadResolutionInterrupted(error)
    }
}

private class DownloadRepresentationMismatch : IOException("The resolved download format does not match the saved audio")

internal fun requireMatchingDownloadRepresentation(hasCachedSpans: Boolean, stored: String?, resolved: String?) {
    if (hasCachedSpans && (stored == null || stored != resolved)) {
        throw DownloadRepresentationMismatch()
    }
}

@UnstableApi
private fun storeDownloadRepresentation(cache: Cache, key: String, representation: String?) {
    if (representation != null &&
        cache.getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?) != representation
    ) {
        cache.applyContentMetadataMutations(key, ContentMetadataMutations().set(DOWNLOAD_REPRESENTATION_KEY, representation))
    }
}
