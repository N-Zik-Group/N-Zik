package app.n_zik.android.playback.services.streaming

import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

import android.content.Context
import android.net.ConnectivityManager
import android.os.Handler
import android.os.Looper
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.CompositeMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.FilteringMediaSource
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorsFactory
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import timber.log.Timber

import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.engine.isExpiredUrlError
import app.n_zik.android.playback.services.sabr.MAX_PROACTIVE_SABR_ATTEMPTS
import app.n_zik.android.playback.services.sabr.SabrAttestationRejectedException
import app.n_zik.android.playback.services.sabr.SabrBootstrapExpiredException
import app.n_zik.android.playback.services.sabr.SabrDurableCapture
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSource
import app.n_zik.android.playback.services.sabr.SabrSeekHints
import app.n_zik.android.playback.services.sabr.chunksWithRenewal
import app.n_zik.android.playback.services.sabr.publishVerifiedSabr
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.ReadOnlyProfileCache
import app.n_zik.android.data.profiles.storage.ScopedTemporaryFiles
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.innertube.Innertube

@UnstableApi
internal fun PlayerServiceModern.createAudioTransportFactory(
    sourceSession: PlaybackSourceSession,
    loadErrorPolicy: LoadErrorHandlingPolicy,
): MediaSource.Factory {
    fun factory(source: DataSource.Factory, extractors: ExtractorsFactory = DefaultExtractorsFactory()) =
        DefaultMediaSourceFactory(source, extractors).setLoadErrorHandlingPolicy(loadErrorPolicy)

    val progressive = factory(createDataSourceFactory(sourceSession))
    val supportsHls = C.CONTENT_TYPE_HLS in progressive.supportedTypes
    val routed = object : MediaSource.Factory by progressive {
        override fun createMediaSource(mediaItem: MediaItem): MediaSource {
            val videoId = mediaItem.playbackPolicyKey()?.takeIf(String::isCanonicalRemotePlaybackKey)
                ?: return progressive.createMediaSource(mediaItem)
            val owner = boundProcessStorageIdentity()
            val validateProfile = {
                if (owner != boundProcessStorageIdentity() ||
                    owner != null && !isCurrentProcessStorageProfile(appContext(), owner)
                ) throw IOException("The playback profile changed")
            }
            val occurrence = PlaybackTransportOccurrence(mediaItem)
            val beforeRemotePlayback = {
                validateProfile()
                if (appContext().preferences.getBoolean(parentalControlEnabledKey, false)) {
                    requireAllowedPlayback(videoId, occurrence.item)
                }
            }
            return TransportMediaSource(
                occurrence = occurrence,
                resolve = {
                    occurrence.refreshRejectedAttestation()
                    val supportsAlternate = !occurrence.progressiveOnly
                    resolveItemAudioTransport(
                        videoId, occurrence.item, supportsHls && supportsAlternate, supportsAlternate, validateProfile,
                    )
                },
                createChild = { item, initial ->
                    val stream = initial?.result?.getOrNull()
                    val transport = stream?.playbackTransport
                    Timber.tag("TransportMediaSource").d("Audio route (%s)", transport?.javaClass?.simpleName ?: "shared")
                    if (stream == null || transport == PlaybackTransport.Progressive) {
                        val endCheck = StreamingEndCheck(cache)
                        val sourceFactory = factory(
                            createDataSourceFactory(sourceSession, initial, beforeRemotePlayback, endCheck),
                            endCheck.wrap(DefaultExtractorsFactory()),
                        )
                        TransportChild(sourceFactory.createMediaSource(item))
                    } else {
                        val resolution = checkNotNull(initial)
                        val quality = audioQualityToInnerTubeX(resolution.quality.preference, resolution.quality.metered)
                        val validateSession = {
                            validateProfile()
                            resolution.validateSession()
                        }
                        createRemoteTransportChild(
                            item, videoId, stream, occurrence, ::factory, cache, quality, maxPlaybackCaptureBytes,
                            owner, validateSession,
                        ) {
                            beforeRemotePlayback()
                            resolution.validateSession()
                        }
                    }
                },
                publishInfo = { sourceSession.publisherForCreatingPeriod()(it) },
            )
        }
    }
    return sourceSession.wrap(routed)
}

@UnstableApi
internal data class TransportChild(
    val source: MediaSource,
    val info: PlaybackAudioSourceInfo? = null,
    val failure: ((IOException) -> PlaybackTransportLoadFailure)? = null,
)

internal class PlaybackTransportOccurrence(private val originalItem: MediaItem) {
    private val rejected = AtomicBoolean()
    private val refreshedTransport = AtomicBoolean()
    private val proactiveSabrAttempts = AtomicInteger()
    private val pendingAttestation = AtomicReference<(suspend () -> Unit)?>(null)
    @Volatile var item: MediaItem = originalItem

    val progressiveOnly: Boolean get() = rejected.get()
    fun rejectTransport(refreshAttestation: (suspend () -> Unit)? = null): Boolean {
        if (!rejected.compareAndSet(false, true)) return false
        if (refreshAttestation != null) pendingAttestation.set(refreshAttestation)
        return true
    }
    fun renewTransport(refreshAttestation: (suspend () -> Unit)?): Boolean {
        if (!refreshedTransport.compareAndSet(false, true)) return false
        pendingAttestation.set(refreshAttestation)
        return true
    }

    fun tryProactiveSabrRenewal(): Boolean =
        !progressiveOnly && proactiveSabrAttempts.getAndIncrement() < MAX_PROACTIVE_SABR_ATTEMPTS

    suspend fun refreshRejectedAttestation() {
        val refresh = pendingAttestation.get() ?: return
        if (pendingAttestation.compareAndSet(refresh, null)) refresh()
    }

    fun owns(item: MediaItem?): Boolean = item === this.item || item === originalItem
}

internal class PlaybackTransportLoadFailure(
    val kind: PlaybackTransportKind,
    private val occurrence: PlaybackTransportOccurrence,
    cause: IOException,
) : IOException("Unable to load audio over ${kind.name}", cause) {
    fun shouldRetry(): Boolean {
        if (occurrence.progressiveOnly) return false
        val needsFreshTransport = when (kind) {
            PlaybackTransportKind.Hls -> isExpiredUrlError()
            PlaybackTransportKind.Sabr -> cause is SabrBootstrapExpiredException
            PlaybackTransportKind.Progressive -> false
        }
        val attestation = (cause as? SabrAttestationRejectedException)?.refreshAttestation
        if (needsFreshTransport && occurrence.renewTransport(attestation)) return true
        return occurrence.rejectTransport(attestation)
    }

    fun owns(item: MediaItem?): Boolean = occurrence.owns(item)
}

internal fun Throwable.playbackTransportLoadFailure(): PlaybackTransportLoadFailure? =
    generateSequence(this) { it.cause }.take(16).filterIsInstance<PlaybackTransportLoadFailure>().firstOrNull()

@UnstableApi
@OptIn(ExperimentalSabrApi::class)
private fun createRemoteTransportChild(
    item: MediaItem,
    videoId: String,
    stream: CachedStreamUrl,
    occurrence: PlaybackTransportOccurrence,
    factory: (DataSource.Factory, ExtractorsFactory) -> MediaSource.Factory,
    cache: Cache,
    quality: InnerTubeXAudioQuality,
    maxCaptureBytes: Long,
    storageOwner: ProfileStorageIdentity?,
    validateSession: () -> Unit,
    beforeOpen: () -> Unit,
): TransportChild {
    val transport = stream.playbackTransport
    val kind = when (transport) {
        PlaybackTransport.Hls -> PlaybackTransportKind.Hls
        is PlaybackTransport.Sabr -> PlaybackTransportKind.Sabr
        PlaybackTransport.Progressive -> error("Progressive playback uses the shared audio source")
    }
    val failure = { cause: IOException -> PlaybackTransportLoadFailure(kind, occurrence, cause) }
    val source = when (transport) {
        PlaybackTransport.Hls -> {
            val dataSource = remoteMediaDataSourceFactory(stream.url, stream.requestHeaders)
                .guardTransportReads(beforeOpen, failure)
            createHlsAudioSource(item, stream.url, factory(dataSource, DefaultExtractorsFactory()))
        }
        is PlaybackTransport.Sabr -> {
            val bootstrap = transport.bootstrap
            val httpClient = Innertube.extractionTransport().httpClient
            val seekHints = SabrSeekHints()
            val dataSource = DataSource.Factory {
                SabrPlaybackDataSource(
                    contentLength = bootstrap.contentLengthBytes ?: stream.contentLength,
                    durationMs = bootstrap.durationMs,
                    chunksAt = { startMs ->
                        val initial = InnerTubeXPlayer.sabrAttempt(httpClient, bootstrap, validateSession)
                        initial.chunksWithRenewal(startMs, renew = renew@{
                            validateSession()
                            if (!occurrence.tryProactiveSabrRenewal()) return@renew null
                            val connectivity = appContext().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                            val response = InnerTubeXPlayer.playerResponseForPlayback(
                                videoId = videoId,
                                audioQuality = quality,
                                connectivityManager = connectivity,
                                contentHints = ContentHints(sabrFirst = true),
                                allowSabr = true,
                            )
                            validateSession()
                            val renewed = response.getOrNull()?.transport as? PlaybackTransport.Sabr
                            renewed?.let { InnerTubeXPlayer.sabrAttempt(httpClient, it.bootstrap, validateSession) }
                        }, checkCurrent = validateSession)
                    },
                    beginCapture = {
                        val format = stream.playbackFormat
                        if (storageOwner == null || format == null || cache is ReadOnlyProfileCache) null else SabrDurableCapture.create(
                            ScopedTemporaryFiles.sabrDirectory(appContext(), storageOwner),
                            format, bootstrap, quality.name, maxCaptureBytes,
                        )
                    },
                    onCaptureComplete = { audio, checkActive ->
                        cache.publishVerifiedSabr(audio, checkActive = {
                            checkActive()
                            validateSession()
                        }) {
                            checkActive()
                            beforeOpen()
                        }
                    },
                    seekTimeMs = seekHints::timeMs,
                )
            }.guardTransportReads(beforeOpen, failure)
            factory(dataSource, seekHints.wrap(DefaultExtractorsFactory())).createMediaSource(item)
        }
        PlaybackTransport.Progressive -> error("Progressive playback uses the shared audio source")
    }
    maintainStreamMetadata(videoId)
    return TransportChild(
        source,
        PlaybackAudioSourceInfo(
            videoId, PlaybackSourceType.Stream, stream.playbackFormat, stream.clientName, streamTransport = kind,
        ),
        failure,
    )
}

@UnstableApi
private fun DataSource.Factory.guardTransportReads(
    beforeOpen: () -> Unit,
    wrap: (IOException) -> PlaybackTransportLoadFailure,
): DataSource.Factory = DataSource.Factory {
    val upstream = createDataSource()
    object : DataSource by upstream {
        override fun open(dataSpec: DataSpec): Long = try {
            beforeOpen()
            upstream.open(dataSpec)
        } catch (failure: IOException) {
            throw wrap(failure)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = try {
            upstream.read(buffer, offset, length)
        } catch (failure: IOException) {
            throw wrap(failure)
        }
    }
}

@UnstableApi
private fun hlsTransportItem(item: MediaItem, manifestUrl: String): MediaItem =
    item.buildUpon()
        .setUri(manifestUrl.toUri())
        .setMimeType(MimeTypes.APPLICATION_M3U8)
        .setCustomCacheKey(null)
        .build()

@UnstableApi
internal fun createHlsAudioSource(item: MediaItem, manifestUrl: String, factory: MediaSource.Factory): MediaSource =
    FilteringMediaSource(factory.createMediaSource(hlsTransportItem(item, manifestUrl)), C.TRACK_TYPE_AUDIO)

private val crossOriginMediaHeaders = setOf("User-Agent", "Accept", "Accept-Language")

private fun HttpUrl.hasSameOrigin(other: HttpUrl?): Boolean =
    other != null && scheme == other.scheme && host == other.host && port == other.port

/** Shares profile network policy and redirect handling across HLS and progressive video. */
@UnstableApi
internal fun remoteMediaDataSourceFactory(
    url: String,
    requestHeaders: Map<String, String>,
    validateSession: () -> Unit = {},
): DataSource.Factory {
    val origin = url.toHttpUrlOrNull()
    val client = NetworkClientFactory.getCachelessClient().newBuilder()
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            if (request.url.hasSameOrigin(origin)) return@addNetworkInterceptor chain.proceed(request)
            val sanitized = request.newBuilder()
            for (name in requestHeaders.keys) {
                if (crossOriginMediaHeaders.none { it.equals(name, ignoreCase = true) }) sanitized.removeHeader(name)
            }
            chain.proceed(sanitized.build())
        }
        .build()
    val factory = OkHttpDataSource.Factory(client)
    return DataSource.Factory {
        val source = factory.createDataSource()
        object : DataSource by source {
            override fun open(dataSpec: DataSpec): Long {
                validateSession()
                val target = dataSpec.uri.toString().toHttpUrlOrNull()
                if (target?.isHttps != true) throw IOException("Remote media must use HTTPS")
                val headers = if (target.hasSameOrigin(origin)) requestHeaders else requestHeaders.filterKeys { name ->
                    crossOriginMediaHeaders.any { it.equals(name, ignoreCase = true) }
                }
                return source.open(dataSpec.withRequestHeaders(headers + dataSpec.httpRequestHeaders))
            }
        }
    }
}

/** Resolves only when Media3 prepares this occurrence and hides the child URI from its caller. */
@UnstableApi
internal class TransportMediaSource(
    private val occurrence: PlaybackTransportOccurrence,
    private val resolve: suspend () -> InitialPlaybackResolution?,
    private val createChild: (MediaItem, InitialPlaybackResolution?) -> TransportChild,
    private val publishInfo: (PlaybackAudioSourceInfo) -> Unit,
) : CompositeMediaSource<Unit>() {
    private val item: MediaItem get() = occurrence.item
    private var handler: Handler? = null
    private var resolution: Job? = null
    private var child: TransportChild? = null
    private var preparationFailure: IOException? = null

    override fun getMediaItem(): MediaItem = item

    override fun canUpdateMediaItem(mediaItem: MediaItem): Boolean {
        return item.localConfiguration == mediaItem.localConfiguration &&
            item.clippingConfiguration == mediaItem.clippingConfiguration &&
            item.liveConfiguration == mediaItem.liveConfiguration
    }

    override fun updateMediaItem(mediaItem: MediaItem) {
        occurrence.item = mediaItem
        val current = child?.source ?: return
        val updated = current.mediaItem.buildUpon()
            .setMediaId(mediaItem.mediaId)
            .setMediaMetadata(mediaItem.mediaMetadata)
            .build()
        if (current.canUpdateMediaItem(updated)) current.updateMediaItem(updated)
    }

    override fun prepareSourceInternal(mediaTransferListener: TransferListener?) {
        super.prepareSourceInternal(mediaTransferListener)
        val callbackHandler = Handler(checkNotNull(Looper.myLooper()))
        handler = callbackHandler
        resolution = CoroutineScope(NzikDispatchers.DATA + CoroutineName("PlaybackTransport")).launch {
            val initial = try {
                resolve()
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                callbackHandler.post {
                    if (handler === callbackHandler) reportPreparationFailure(failure)
                }
                return@launch
            }
            ensureActive()
            callbackHandler.post {
                if (handler !== callbackHandler) return@post
                try {
                    val selected = createChild(item, initial)
                    child = selected
                    prepareChildSource(Unit, selected.source)
                } catch (failure: RuntimeException) {
                    reportPreparationFailure(failure)
                }
            }
        }
    }

    override fun maybeThrowSourceInfoRefreshError() {
        preparationFailure?.let { throw it }
        try {
            super.maybeThrowSourceInfoRefreshError()
        } catch (failure: IOException) {
            if (failure.playbackTransportLoadFailure() != null) throw failure
            throw child?.failure?.invoke(failure) ?: failure
        }
    }

    override fun createPeriod(id: MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod {
        val selected = checkNotNull(child)
        return selected.source.createPeriod(id, allocator, startPositionUs).also {
            selected.info?.let(publishInfo)
        }
    }

    override fun releasePeriod(mediaPeriod: MediaPeriod) {
        checkNotNull(child).source.releasePeriod(mediaPeriod)
    }

    override fun releaseSourceInternal() {
        resolution?.cancel()
        resolution = null
        handler?.removeCallbacksAndMessages(null)
        handler = null
        super.releaseSourceInternal()
        child = null
        preparationFailure = null
    }

    override fun onChildSourceInfoRefreshed(id: Unit, mediaSource: MediaSource, newTimeline: Timeline) {
        refreshSourceInfo(object : ForwardingTimeline(newTimeline) {
            override fun getWindow(windowIndex: Int, window: Timeline.Window, defaultPositionProjectionUs: Long): Timeline.Window =
                super.getWindow(windowIndex, window, defaultPositionProjectionUs).also { it.mediaItem = item }
        })
    }

    private fun reportPreparationFailure(failure: Exception) {
        Timber.tag("TransportMediaSource").w("Audio source preparation failed (%s)", failure.javaClass.simpleName)
        preparationFailure = if (failure is IOException) failure else IOException("Audio source preparation failed")
    }
}
