package app.n_zik.android.playback.services

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import app.n_zik.android.LOCAL_KEY_PREFIX
import app.n_zik.android.appContext
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.profiles.ReadOnlyProfileCache
import app.n_zik.android.core.profiles.ScopedTemporaryFiles
import app.n_zik.android.core.profiles.boundProcessStorageIdentity
import app.n_zik.android.download.utils.DownloadQuotaCache
import app.n_zik.android.download.utils.DownloadValidator
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.download.utils.cacheKey
import app.n_zik.android.download.utils.downloadRequestQuality
import app.n_zik.android.download.utils.storeDownloadTechnicalFormat
import app.n_zik.android.listentogether.ListenTogetherClient
import app.n_zik.android.listentogether.ListenTogetherPlayerBridge
import app.n_zik.android.models.Format
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.playback.exceptions.UnmatchedSongException
import app.n_zik.android.utils.DataStoreUtils
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.isConnectionMetered
import app.n_zik.android.utils.okHttpDataSourceFactory
import app.n_zik.android.utils.okHttpUpstreamDataSourceFactory
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.preferences
import android.content.Context
import android.net.ConnectivityManager
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.PlayerResponse
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import java.io.Closeable
import java.io.IOException
import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicReference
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
internal fun PlayerServiceModern.createDataSourceFactory(
    sourceSession: PlaybackSourceSession? = null,
    initial: InitialPlaybackResolution? = null,
    beforeRemotePlayback: (() -> Unit)? = null,
): DataSource.Factory = createPlaybackDataSourceFactory(maintainMetadata = true, sourceSession, initial, beforeRemotePlayback)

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
            fun requireRemotePlaybackAllowed() {
                if (beforeRemotePlayback != null) beforeRemotePlayback()
                else if (appContext().preferences.getBoolean(parentalControlEnabledKey, false)) requireAllowedPlayback(videoId)
            }
            requireRemotePlaybackAllowed()
            val download = completedDownload(videoId)
            val downloadKey = (pinned as? String)?.takeIf { it.startsWith("download:") }?.removePrefix("download:")
                ?: download?.request?.cacheKey?.takeIf { pinned == null }
            if (downloadKey != null) {
                selectWithCacheReader(downloadCache, downloadKey) { lease ->
                    val length = if (download?.request?.cacheKey == downloadKey) downloadCache.playbackDownloadLength(download)
                    else verifiedCacheLength(downloadCache, downloadKey)
                    length?.takeIf { downloadCache.matchesSabrDigest(downloadKey) }?.let {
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
                }?.let { return@select it }
                if (pinned != null) throw IOException("The downloaded audio is no longer available")
            }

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
                val prepared = initial.getAndSet(null)?.let { pending ->
                    pending.result.getOrThrow()
                        .takeIf { isCurrentProgressivePlaybackStream(videoId, pinnedQuality, it) }
                        ?.also { pending.validateSession() }
                }
                prepared ?: resolvePlaybackStream(videoId, pinnedQuality.preference, pinnedQuality.metered)
            } catch (failure: Exception) {
                if (pinned == null && online && canFallBackToCompleteStream(failure)) {
                    selectCompleteStream(allowOtherQuality = true)?.let { return@select it }
                }
                throw failure
            }
            check(stream.playbackTransport == PlaybackTransport.Progressive)
            val rendition = stream.playbackRendition
            val identity = rendition?.let { "stream:${it.identity}" } ?: stream.playbackIdentity
            if (pinned != null && pinned != identity) throw PlaybackRepresentationChangedException()
            val lease = rendition?.let { prepareStreamingSlot(cache, videoId, it) }
            val source = if (lease != null) streaming.createDataSource() else rangeSourceFactory.createDataSource()
            val retirePartialSlot = if (lease == null && rendition != null) {
                prepareSupersededSlotRetirement(cache, videoId, rendition)
            } else null
            PlaybackAudioSource.Selection(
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
                completeCacheFallback = {
                    requireRemotePlaybackAllowed()
                    selectCompleteStream(allowOtherQuality = true)
                },
                onFullRenditionRead = retirePartialSlot,
                renditionLength = rendition?.format?.contentLength,
            )
        }
    }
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
    val length = cache.verifiedCompleteStreamingLength(videoId, rendition) ?: return@selectWithCacheReader null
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
private fun prepareStreamingSlot(cache: Cache, videoId: String, rendition: PlaybackRendition): java.io.Closeable? {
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
        lease.takeIf { cache.streamingRendition(videoId)?.identity == rendition.identity }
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

/** Uses a resolution cache and retry budget separate from playback. */
@UnstableApi
internal fun MyDownloadHelper.createDownloadDataSourceFactory(
    videoId: String,
    audioQuality: InnerTubeXAudioQuality,
    downloadCache: Cache,
    cacheKey: String,
    cdnRetry: DownloadCdnRetry,
    verifyResumedRanges: Boolean = false,
    allowDurableAlternates: Boolean = false,
    isOwnerCurrent: () -> Boolean = { true },
    onFormat: (DownloadStreamFormat) -> Unit,
): DataSource.Factory {
    val upstreamFactory = okHttpUpstreamDataSourceFactory()
    fun checkOwner() {
        if (!isOwnerCurrent()) throw DownloadOwnerChangedException()
    }
    fun checkSession() {
        checkOwner()
        cdnRetry.validateSession()
    }

    return DataSource.Factory {
        var onAcceptedOpen: (() -> Unit)? = null
        var resolvedStream: CachedStreamUrl? = null
        var verifiedSabr: VerifiedSabrAudio? = null
        var validateSabrSession: (() -> Unit)? = null
        val upstream = upstreamFactory.createDataSource()
        val alternate = DownloadAlternateDataSource(
            upstream, checkOwner = ::checkOwner, canFallBack = { verifiedSabr == null },
        ) { verifiedSabr?.dataSource() }
        val resolving = ResolvingDataSource(alternate) { dataSpec ->
            fun resolve(): DataSpec {
                onAcceptedOpen = null
                resolvedStream = null
                verifiedSabr?.close()
                verifiedSabr = null
                validateSabrSession = null
                checkSession()
                return dataSpec.processForDownload(
                    videoId, audioQuality, downloadCache, cacheKey, allowDurableAlternates, cdnRetry, ::checkSession, onFormat,
                ) { stream, audio, validateSession, publish ->
                    resolvedStream = stream
                    verifiedSabr = audio
                    validateSabrSession = validateSession
                    onAcceptedOpen = publish
                }.buildUpon().setKey(cacheKey).build()
            }
            resolveDownloadWithRetry(
                resolve = ::resolve,
                beforeRetry = { firstError ->
                    Timber.tag("StreamResolver").w("Retrying download resolution for %s (%s)", videoId, firstError.javaClass.simpleName)
                },
                onFailure = { Timber.tag("StreamResolver").w("Download resolution failed for %s (%s)", videoId, it.javaClass.simpleName) },
            )
        }
        val source = DownloadHttpRangeDataSource(
            resolving, upstream,
            isVerifiedSabr = { verifiedSabr != null },
            verifyResumedRanges = verifyResumedRanges,
            expectedLength = { resolvedStream?.contentLength },
        )
        val remote = object : DataSource by source {
            override fun open(dataSpec: DataSpec): Long {
                try {
                    val length = cdnRetry.open(
                        checkOwner = ::checkSession,
                        open = { source.open(dataSpec) },
                        currentStream = { resolvedStream },
                        beforeRefresh = { rejected, cdnError ->
                            rejected?.let { songUrlCache.invalidateIfCurrent(videoId, it) }
                            if (cdnError != null) Timber.tag("StreamResolver").w(
                                "Download CDN rejected %s (status=%d, client=%s)", videoId, cdnError.status, cdnError.client,
                            )
                            source.close()
                        },
                    )
                    checkSession()
                    onAcceptedOpen?.invoke()
                    return length
                } catch (failure: Exception) {
                    try {
                        source.close()
                    } catch (closeFailure: Exception) {
                        failure.addSuppressed(closeFailure)
                    } finally {
                        verifiedSabr?.close()
                    }
                    throw failure
                } finally {
                    onAcceptedOpen = null
                    verifiedSabr = null
                }
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                checkOwner()
                validateSabrSession?.invoke()
                return source.read(buffer, offset, length)
            }
        }
        if (!allowDurableAlternates) remote else {
            DownloadAlternateDataSource(remote, checkOwner = ::checkOwner, canFallBack = { true }) select@{
                val existing = downloadCache.getContentMetadata(cacheKey)
                    .get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
                val expected = if (downloadCache.getCachedSpans(cacheKey).isEmpty()) null else existing ?: return@select null
                DownloadCachePromotion.select(
                    appContext(), videoId, audioQuality.name, expected,
                    beforeOpen = {
                        // The Media3 DataSource callback is synchronous, including the parental admission read.
                        runBlocking(NzikDispatchers.DATA) { requireDownloadPlaybackAllowed(videoId) }
                    },
                    onOpened = { rendition ->
                        checkOwner()
                        storeDownloadRepresentation(downloadCache, cacheKey, rendition.identity)
                        downloadCache.storeDownloadTechnicalFormat(cacheKey, rendition.identity, rendition.format)
                    },
                )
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
private class DownloadOwnerChangedException : IOException("The download owner changed")

private fun Throwable.rethrowDownloadInterruption() {
    if (this is DownloadResolutionInterrupted || this is DownloadRepresentationMismatch ||
        this is DownloadSabrRefresh || this is DownloadCdnRejection || this is PlaybackTransportSessionChangedException ||
        this is DownloadOwnerChangedException || isFatalCustomException()
    ) throw this
    if (Thread.currentThread().isInterrupted || generateSequence(this) { it.cause }.take(16).any { it is InterruptedException }) {
        throw DownloadResolutionInterrupted(this)
    }
    if (isPlaybackCancellation()) throw this
}

private suspend fun requireDownloadPlaybackAllowed(videoId: String) {
    if (appContext().preferences.getBoolean(parentalControlEnabledKey, false)) {
        val song = Database.songTable.findByIdDirect(videoId)
        if (song?.title?.isExplicitPlaybackTitle() == true) throw ExplicitContentException()
    }
    if (videoId.length != 11 && !videoId.startsWith(LOCAL_KEY_PREFIX)) throw UnmatchedSongException()
}

@UnstableApi
@OptIn(ExperimentalSabrApi::class)
private fun DataSpec.processForDownload(
    videoId: String,
    audioQuality: InnerTubeXAudioQuality,
    downloadCache: Cache,
    cacheKey: String,
    allowDurableAlternates: Boolean,
    retry: DownloadCdnRetry,
    checkSession: () -> Unit,
    onFormat: (DownloadStreamFormat) -> Unit,
    onResolved: (CachedStreamUrl, VerifiedSabrAudio?, (() -> Unit)?, () -> Unit) -> Unit,
): DataSpec {
    // runBlocking is necessary because ExoPlayer's ResolvingDataSource expects a synchronous return
    // (same hard constraint as DataSpec.process above) - the download DataSpec callback cannot be suspend.
    return try {
        runBlocking(NzikDispatchers.DATA) {
            requireDownloadPlaybackAllowed(videoId)
            checkSession()

            // Direct call to InnerTubeXPlayer - NO session change retry
            val connectivityManager = appContext().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

            // The download URL cache is only reusable at the same resolved quality
            val urlCache = MyDownloadHelper.songUrlCache
            val hasCachedSpans = downloadCache.getCachedSpans(cacheKey).isNotEmpty()
            val storedRepresentation = downloadCache.getContentMetadata(cacheKey)
                .get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
            val cachedStream = urlCache[videoId, audioQuality]
            if (cachedStream != null && retry.acceptsCached(cachedStream) && (!hasCachedSpans ||
                    storedRepresentation != null && storedRepresentation == cachedStream.downloadFormat?.representation)
            ) {
                onResolved(cachedStream, null, null) {
                    storeDownloadRepresentation(downloadCache, cacheKey, cachedStream.downloadFormat?.representation)
                    cachedStream.downloadFormat?.let(onFormat)
                }
                Timber.tag(STREAM_RESOLVER_TAG).d("Download URL cache hit for $videoId (quality=$audioQuality)")
                return@runBlocking withResolvedStream(cachedStream)
            }
            val urlGeneration = urlCache.generation(videoId)
            if (hasCachedSpans && storedRepresentation == null) {
                throw DownloadRepresentationMismatch()
            }

            Timber.tag(STREAM_RESOLVER_TAG).d("Download resolving for $videoId (quality=$audioQuality)")
            suspend fun resolve(allowSabr: Boolean, excluded: Set<String>) = InnerTubeXPlayer.playerResponseForPlayback(
                videoId = videoId,
                audioQuality = audioQuality,
                connectivityManager = connectivityManager,
                contentHints = ContentHints(sabrFirst = allowSabr),
                allowBoundedRange = false,
                allowSabr = allowSabr,
                excludedDownloadClients = excluded,
            )
            suspend fun resolveInitial(allowSabr: Boolean) = resolve(allowSabr, retry.beforeExtraction(checkSession))
            val pinnedSabr = storedRepresentation?.substringAfterLast('|')?.startsWith("sabr:") == true
            if (pinnedSabr && !allowDurableAlternates) throw DownloadRepresentationMismatch()
            val progressive = if (pinnedSabr || retry.preferSabr()) null else resolveInitial(allowSabr = false)
            progressive?.exceptionOrNull()?.rethrowDownloadInterruption()
            val result = if (!allowDurableAlternates || progressive?.isSuccess == true || hasCachedSpans && !pinnedSabr) {
                checkNotNull(progressive)
            } else {
                resolveInitial(allowSabr = true)
            }

            result.fold(
                onSuccess = { playbackData ->
                    checkSession()
                    val original = playbackData.format
                    val transport = playbackData.transport
                    val verified = if (transport is PlaybackTransport.Sabr) {
                        val bootstrap = transport.bootstrap
                        val owner = boundProcessStorageIdentity() ?: throw DownloadOwnerChangedException()
                        val configuredLimit = (downloadCache as? DownloadQuotaCache)?.let { cache ->
                            val ownBytes = cache.getCachedSpans(cacheKey).sumOf { it.length }
                            cache.remainingBytes().coerceAtMost(MAX_DURABLE_SABR_BYTES) + ownBytes
                        } ?: MAX_DURABLE_SABR_BYTES
                        val capture = SabrDurableCapture.create(
                            ScopedTemporaryFiles.sabrDirectory(appContext(), owner),
                            Format(
                                videoId, itag = original.itag, mimeType = original.mimeType,
                                contentLength = original.contentLength, lastModified = original.lastModified,
                            ),
                            bootstrap, audioQuality.name, configuredLimit,
                        ) ?: throw IOException("SABR audio has no verifiable complete representation")
                        try {
                            val httpClient = Innertube.extractionTransport().httpClient
                            checkSession()
                            val initial = InnerTubeXPlayer.sabrAttempt(httpClient, bootstrap, checkSession)
                            val chunks = initial.chunksWithRenewal(0L, renew = renew@{
                                val excluded = retry.beforeSabrRenewal(checkSession) ?: return@renew null
                                val response = resolve(allowSabr = true, excluded = excluded)
                                checkSession()
                                val renewed = response.getOrNull()?.transport as? PlaybackTransport.Sabr
                                renewed?.let { InnerTubeXPlayer.sabrAttempt(httpClient, it.bootstrap, checkSession) }
                            }, checkCurrent = checkSession)
                            collectVerifiedSabrAudio(chunks, capture, checkSession)
                        } catch (failure: Exception) {
                            failure.rethrowDownloadInterruption()
                            val sabrError = SabrPlaybackDataSource.producerFailure(failure)
                            if (sabrError is SabrBootstrapExpiredException) {
                                val refresh = (sabrError as? SabrAttestationRejectedException)?.refreshAttestation
                                if (retry.hasRemainingResolutions()) throw DownloadSabrRefresh(sabrError, refresh)
                                refresh?.invoke()
                                throw DownloadSabrRefresh(sabrError, null)
                            }
                            throw sabrError
                        } finally {
                            capture.close()
                        }
                    } else null
                    try {
                        checkSession()
                        val format = if (verified == null) original else original.copy(
                            contentLength = verified.rendition.format.contentLength,
                            lastModified = verified.rendition.format.lastModified,
                        )
                        val revision = playbackData.streamUrl.toUri().getQueryParameter("lmt")
                            ?.takeIf { it.isNotBlank() } ?: format.lastModified?.toString()
                        val representation = verified?.rendition?.identity ?: format.contentLength?.takeIf { it > 0 && revision != null }?.let { length ->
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
                        if (!retry.acceptsCached(stream)) throw IOException("Download resolution returned a rejected URL")
                        onResolved(stream, verified, if (verified == null) null else checkSession) {
                            checkSession()
                            storeDownloadRepresentation(downloadCache, cacheKey, representation)
                            if (verified == null) urlCache.put(
                                mediaId = videoId,
                                stream = stream,
                                expiresInSeconds = playbackData.streamExpiresInSeconds,
                                quality = audioQuality,
                                expectedGeneration = urlGeneration,
                            )
                            Timber.tag(STREAM_RESOLVER_TAG).d("Download stream opened for $videoId (client=${stream.clientName})")
                            onFormat(downloadFormat)
                        }
                        if (verified == null) withResolvedStream(stream) else this@processForDownload
                    } catch (failure: Exception) {
                        verified?.close()
                        throw failure
                    }
                },
                onFailure = { error ->
                    error.rethrowDownloadInterruption()
                    Timber.tag(STREAM_RESOLVER_TAG).w("Download failed for %s (%s)", videoId, error.javaClass.simpleName)
                    throw error
                }
            )
        }
    } catch (error: InterruptedException) {
        throw DownloadResolutionInterrupted(error)
    }
}

internal class DownloadRepresentationMismatch(cause: Throwable? = null) :
    IOException("The resolved download format does not match the saved audio", cause)

internal fun requireMatchingDownloadRepresentation(hasCachedSpans: Boolean, stored: String?, resolved: String?) {
    if (hasCachedSpans && (stored == null || stored != resolved)) {
        throw DownloadRepresentationMismatch()
    }
}

@UnstableApi
internal fun verifyRestoredDownload(videoId: String, cache: Cache, key: String) {
    if (appContext().preferences.getBoolean(parentalControlEnabledKey, false)) requireAllowedPlayback(videoId)
    val spans = cache.getCachedSpans(key)
    if (spans.isEmpty()) return
    val metadata = cache.getContentMetadata(key)
    val identity = metadata.get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
    val expectedLength = identity?.let { formatFromRepresentation(videoId, it)?.contentLength }
        ?: throw DownloadRepresentationMismatch()
    val cacheLength = ContentMetadata.getContentLength(metadata)
    if (identity.substringAfterLast('|').startsWith("sabr:") &&
        (!DownloadValidator.hasValidDownload(cache, key, expectedLength) || !cache.matchesSabrDigest(key, identity))
    ) throw DownloadRepresentationMismatch()
    if (cacheLength > 0L && cacheLength != expectedLength || spans.any {
            it.position < 0L || it.length <= 0L || it.length > expectedLength - it.position ||
                it.file?.length() != it.length
        }
    ) throw DownloadRepresentationMismatch()
}

@UnstableApi
internal fun verifyCompletedRestoredDownload(videoId: String, cache: Cache, key: String) {
    val identity = cache.getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
    val expectedLength = identity?.let { formatFromRepresentation(videoId, it)?.contentLength }
        ?: C.LENGTH_UNSET.toLong()
    if (!DownloadValidator.hasValidDownload(cache, key, expectedLength) || !cache.matchesSabrDigest(key, identity)) {
        throw DownloadRepresentationMismatch()
    }
}

private const val HTTP_RANGE_NOT_SATISFIABLE = 416
private val DOWNLOAD_CONTENT_RANGE = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)", RegexOption.IGNORE_CASE)

@UnstableApi
internal class DownloadHttpRangeDataSource(
    private val source: DataSource,
    private val upstream: HttpDataSource,
    private val isVerifiedSabr: () -> Boolean = { false },
    private val verifyResumedRanges: Boolean = true,
    private val expectedLength: () -> Long?,
) : DataSource by source {
    private var remaining = C.LENGTH_UNSET.toLong()

    override fun open(dataSpec: DataSpec): Long {
        remaining = C.LENGTH_UNSET.toLong()
        val opened = try {
            source.open(dataSpec)
        } catch (error: IOException) {
            if (verifyResumedRanges && dataSpec.position > 0L &&
                (DataSourceException.isCausedByPositionOutOfRange(error) ||
                    generateSequence<Throwable>(error) { it.cause }.any {
                        it is HttpDataSource.InvalidResponseCodeException && it.responseCode == HTTP_RANGE_NOT_SATISFIABLE
                    })
            ) throw DownloadRepresentationMismatch(error)
            throw error
        }
        if (isVerifiedSabr()) return opened
        val status = upstream.responseCode
        if (!verifyResumedRanges && status != HttpURLConnection.HTTP_PARTIAL) return opened

        val headers = source.responseHeaders
        fun header(name: String): String? {
            val values = headers.entries.filter { it.key.equals(name, ignoreCase = true) }.flatMap { it.value }
            if (values.size > 1) throw DownloadRepresentationMismatch()
            return values.singleOrNull()
        }

        val total = expectedLength()
        val rangeLength = verifyDownloadRange(status, header("Content-Range"), dataSpec, total)
        val rawContentLength = header("Content-Length")
        val contentLength = rawContentLength?.trim()?.toLongOrNull()?.takeIf { it >= 0L }
        if (rawContentLength != null && contentLength == null) throw DownloadRepresentationMismatch()
        if (rangeLength != null) {
            if (contentLength != null && contentLength != rangeLength) throw DownloadRepresentationMismatch()
            remaining = rangeLength
            return rangeLength
        }

        // OkHttp advances inside the full body but reports the requested length for bounded reads.
        if (total != null && contentLength != null && total != contentLength) throw DownloadRepresentationMismatch()
        val fullLength = total ?: contentLength ?: return opened
        val available = fullLength - dataSpec.position
        if (available <= 0L) throw DownloadRepresentationMismatch()
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) available else minOf(dataSpec.length, available)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (remaining == C.LENGTH_UNSET.toLong() || length == 0) return source.read(buffer, offset, length)
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val count = source.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
        // Chunked responses may close before the advertised range is complete.
        if (count == C.RESULT_END_OF_INPUT) throw DownloadRepresentationMismatch()
        remaining -= count
        return count
    }
}

@UnstableApi
internal fun verifyDownloadRange(status: Int, range: String?, spec: DataSpec, total: Long?): Long? {
    if (status == HttpURLConnection.HTTP_OK && range == null) return null
    if (status != HttpURLConnection.HTTP_PARTIAL || range == null) throw DownloadRepresentationMismatch()
    val parsed = DOWNLOAD_CONTENT_RANGE.matchEntire(range.trim()) ?: throw DownloadRepresentationMismatch()
    val start = parsed.groupValues[1].toLongOrNull() ?: throw DownloadRepresentationMismatch()
    val end = parsed.groupValues[2].toLongOrNull() ?: throw DownloadRepresentationMismatch()
    val resourceLength = parsed.groupValues[3].toLongOrNull() ?: throw DownloadRepresentationMismatch()
    if (start != spec.position || end !in start until resourceLength ||
        (total != null && total != resourceLength)
    ) throw DownloadRepresentationMismatch()
    val rangeLength = end - start + 1L
    val available = resourceLength - start
    val expectedRangeLength = if (spec.length == C.LENGTH_UNSET.toLong()) available else minOf(spec.length, available)
    if (rangeLength != expectedRangeLength) throw DownloadRepresentationMismatch()
    return rangeLength
}

@UnstableApi
private fun storeDownloadRepresentation(cache: Cache, key: String, representation: String?) {
    if (representation != null &&
        cache.getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?) != representation
    ) {
        cache.applyContentMetadataMutations(key, ContentMetadataMutations().set(DOWNLOAD_REPRESENTATION_KEY, representation))
    }
}
