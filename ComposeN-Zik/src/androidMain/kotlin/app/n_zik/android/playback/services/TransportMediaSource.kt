package app.n_zik.android.playback.services

import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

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
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrAudioStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import timber.log.Timber

import app.n_zik.android.appContext
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.core.profiles.boundProcessStorageIdentity
import app.n_zik.android.core.profiles.isCurrentProcessStorageProfile
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.preferences
import app.n_zik.innertube.Innertube

@UnstableApi
internal fun PlayerServiceModern.createAudioTransportFactory(
    sourceSession: PlaybackSourceSession,
    loadErrorPolicy: LoadErrorHandlingPolicy,
): MediaSource.Factory {
    fun factory(source: DataSource.Factory) =
        DefaultMediaSourceFactory(source, DefaultExtractorsFactory()).setLoadErrorHandlingPolicy(loadErrorPolicy)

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
                    if (stream == null || transport == PlaybackTransport.Progressive) {
                        val sourceFactory = factory(createDataSourceFactory(sourceSession, initial, beforeRemotePlayback))
                        TransportChild(sourceFactory.createMediaSource(item))
                    } else {
                        val resolution = checkNotNull(initial)
                        val quality = audioQualityToInnerTubeX(resolution.quality.preference, resolution.quality.metered).name
                        val validateSession = {
                            validateProfile()
                            resolution.validateSession()
                        }
                        createRemoteTransportChild(
                            item, videoId, stream, occurrence, ::factory, cache, quality, maxPlaybackCaptureBytes,
                            validateSession,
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
    private val pendingAttestation = AtomicReference<(suspend () -> Unit)?>(null)
    @Volatile var item: MediaItem = originalItem

    val progressiveOnly: Boolean get() = rejected.get()
    fun rejectTransport(): Boolean = rejected.compareAndSet(false, true)
    fun renewTransport(refreshAttestation: (suspend () -> Unit)?): Boolean {
        if (!refreshedTransport.compareAndSet(false, true)) return false
        pendingAttestation.set(refreshAttestation)
        return true
    }

    suspend fun refreshRejectedAttestation() {
        val refresh = pendingAttestation.get() ?: return
        if (!progressiveOnly) refresh()
        pendingAttestation.compareAndSet(refresh, null)
    }

    fun owns(item: MediaItem?): Boolean = item === this.item || item === originalItem
}

internal class PlaybackTransportLoadFailure(
    val kind: PlaybackTransportKind,
    private val occurrence: PlaybackTransportOccurrence,
    cause: IOException,
    private val refreshAttestation: (suspend () -> Unit)? = null,
) : IOException("Unable to load audio over ${kind.name}", cause) {
    fun shouldRetry(): Boolean {
        if (occurrence.progressiveOnly) return false
        val needsFreshTransport = when (kind) {
            PlaybackTransportKind.Hls -> isExpiredUrlError()
            PlaybackTransportKind.Sabr -> cause is SabrBootstrapExpiredException
            PlaybackTransportKind.Progressive -> false
        }
        val attestation = refreshAttestation.takeIf { cause is SabrAttestationRejectedException }
        if (needsFreshTransport && occurrence.renewTransport(attestation)) return true
        return occurrence.rejectTransport()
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
    factory: (DataSource.Factory) -> MediaSource.Factory,
    cache: Cache,
    quality: String,
    maxCaptureBytes: Long,
    validateSession: () -> Unit,
    beforeOpen: () -> Unit,
): TransportChild {
    val transport = stream.playbackTransport
    val kind = when (transport) {
        PlaybackTransport.Hls -> PlaybackTransportKind.Hls
        is PlaybackTransport.Sabr -> PlaybackTransportKind.Sabr
        PlaybackTransport.Progressive -> error("Progressive playback uses the shared audio source")
    }
    val refreshAttestation: (suspend () -> Unit)? = (transport as? PlaybackTransport.Sabr)?.let { sabr ->
        { InnerTubeXPlayer.refreshRejectedSabrAttestation(sabr.bootstrap, validateSession) }
    }
    val failure = { cause: IOException -> PlaybackTransportLoadFailure(kind, occurrence, cause, refreshAttestation) }
    val source = when (transport) {
        PlaybackTransport.Hls -> {
            val dataSource = hlsDataSourceFactory(stream).guardTransportReads(beforeOpen, failure)
            createHlsAudioSource(item, stream.url, factory(dataSource))
        }
        is PlaybackTransport.Sabr -> {
            val bootstrap = transport.bootstrap
            val httpClient = Innertube.extractionTransport().httpClient
            val dataSource = DataSource.Factory {
                SabrPlaybackDataSource(
                    contentLength = bootstrap.contentLengthBytes ?: stream.contentLength,
                    durationMs = bootstrap.durationMs,
                    chunksAt = { startMs -> SabrAudioStream(httpClient, bootstrap, initialPlayerTimeMs = startMs).chunks() },
                    beginCapture = {
                        stream.playbackFormat?.let { SabrDurableCapture.create(it, bootstrap, quality, maxCaptureBytes) }
                    },
                    onCaptureComplete = { audio, checkActive ->
                        cache.publishVerifiedSabr(audio) {
                            checkActive()
                            beforeOpen()
                        }
                    },
                )
            }.guardTransportReads(beforeOpen, failure)
            factory(dataSource).createMediaSource(item)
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

private val crossOriginHlsHeaders = setOf("User-Agent", "Accept", "Accept-Language")

private fun HttpUrl.hasSameOrigin(other: HttpUrl?): Boolean =
    other != null && scheme == other.scheme && host == other.host && port == other.port

@UnstableApi
private fun hlsDataSourceFactory(stream: CachedStreamUrl): DataSource.Factory {
    val origin = stream.url.toHttpUrlOrNull()
    val client = NetworkClientFactory.getCachelessClient().newBuilder()
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            if (request.url.hasSameOrigin(origin)) return@addNetworkInterceptor chain.proceed(request)
            val sanitized = request.newBuilder()
            for (name in stream.requestHeaders.keys) {
                if (crossOriginHlsHeaders.none { it.equals(name, ignoreCase = true) }) sanitized.removeHeader(name)
            }
            chain.proceed(sanitized.build())
        }
        .build()
    val factory = OkHttpDataSource.Factory(client)
    return DataSource.Factory {
        val source = factory.createDataSource()
        object : DataSource by source {
            override fun open(dataSpec: DataSpec): Long {
                val url = dataSpec.uri.toString().toHttpUrlOrNull()
                if (url?.isHttps != true) throw IOException("HLS media must use HTTPS")
                val headers = if (url.hasSameOrigin(origin)) stream.requestHeaders else stream.requestHeaders.filterKeys {
                    name -> crossOriginHlsHeaders.any { it.equals(name, ignoreCase = true) }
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
