package app.n_zik.android.playback.services.streaming

import java.io.IOException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.ProxyInfo
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jetbrains.annotations.NonBlocking
import timber.log.Timber

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.metadata.LOCAL_KEY_PREFIX
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.models.Album
import app.n_zik.android.models.Format
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.playback.exceptions.StreamResolutionOfflineException
import app.n_zik.android.playback.exceptions.UnmatchedSongException
import app.n_zik.android.playback.exceptions.UnplayableException
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG
import app.n_zik.android.playback.services.download.enrichPlaybackCatalogueUnlessJustDownloaded
import app.n_zik.android.playback.services.download.publishCompletedDownloadFormat
import app.n_zik.android.playback.services.engine.toStreamResolutionPlaybackException
import app.n_zik.android.playback.services.metadata.MetadataPlayerResponseTransport
import app.n_zik.android.playback.services.metadata.saveFormatSafe
import app.n_zik.android.playback.services.session.ResolvedSessionDuration
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.responses.PlayerResponse
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.session.hasYouTubeAuthCookie

internal const val STREAM_RESOLVER_TAG = "StreamResolver"

/** Threshold for warning about slow stream resolutions in playback diagnostics. */
internal const val RESOLUTION_SLOW_THRESHOLD_MS = 10_000L

/** Shared process-lifetime scope for stream work and catalogue enrichment. */
internal val scope = NzikDispatchers.fireAndForget(NzikDispatchers.PLAYBACK)

private val metadataPlayerResponseTransport = MetadataPlayerResponseTransport()

private val webRemixFailedIds = Collections.synchronizedSet(mutableSetOf<String>())

private val clientFailedIds = ConcurrentHashMap<String, MutableMap<String, Long>>()
private const val CLIENT_FAILURE_TTL_MS = 5 * 60 * 1000L // 5 minutes

private const val SESSION_CHANGE_RETRY_DELAY_MS = 200L

/** Skip the failed client for this video until the failure expires. */
fun markClientFailed(clientName: String, videoId: String) {
    synchronized(streamMetadataLock) {
        updateStreamNetworkScope()
        if (playbackDataCache[videoId]?.networkEpoch != streamNetworkEpoch) return
        clientFailedIds.getOrPut(clientName) { ConcurrentHashMap() }[videoId] = System.currentTimeMillis()
    }
    Timber.tag(STREAM_RESOLVER_TAG).d("Marked $clientName failed for $videoId")
}

/** A refreshed cipher configuration gives every client another chance. */
fun clearAllFailures() {
    webRemixFailedIds.clear()
    clientFailedIds.clear()
    Timber.tag(STREAM_RESOLVER_TAG).d("Cleared all client failures")
}

/** Excludes recent failures when InnerTubeX chooses a client. */
fun getFailedClientNames(videoId: String): Set<String> {
    val now = System.currentTimeMillis()
    return buildSet {
        clientFailedIds.forEach { (clientName, failureMap) ->
            val failureTime = failureMap[videoId]
            if (failureTime != null && now - failureTime in 0 until CLIENT_FAILURE_TTL_MS) {
                add(clientName)
            }
        }
    }
}

internal suspend fun upsertSongInfo(videoId: String, preferredAlbumId: String? = null): Album? =
    enrichPlaybackCatalogueUnlessJustDownloaded(videoId, preferredAlbumId)

@NonBlocking
internal suspend fun upsertSongFormat(
    videoId: String,
    format: PlayerResponse.StreamingData.Format,
    perceptualLoudnessDb: Float? = null,
    playbackUrl: String? = null,
    audioConfigLoudnessDb: Float? = null,
    downloadQuality: String? = null,
    isCurrent: () -> Boolean = { true },
) {
    publishCompletedDownloadFormat(
        videoId, format, perceptualLoudnessDb, playbackUrl, audioConfigLoudnessDb, downloadQuality, isCurrent,
    )
}

/** Only a cancellation caused by an InnerTubeX session change is retryable. */
internal fun isInnerTubeSessionChangeCancellation(e: CancellationException): Boolean =
    e.message?.contains("InnerTube session changed", ignoreCase = true) == true

/** Retry once if visitor data changes during resolution. Caller cancellations propagate. */
@UnstableApi
private suspend fun resolveStreamUriViaInnerTubeX(
    videoId: String,
    audioQualityFormat: AudioQualityFormat,
    connectionMetered: Boolean,
    contentHints: ContentHints = ContentHints(),
    allowBoundedRange: Boolean = true,
    allowHls: Boolean = false,
    allowSabr: Boolean = false,
): CachedStreamUrl? {
    val expectedGeneration = streamUrlCache.generation(videoId)

    var lastCancellation: CancellationException? = null
    for (attempt in 0..1) {
        try {
            val session = Innertube.youtubeSessionSnapshot()
            val audioQuality = audioQualityToInnerTubeX(audioQualityFormat, connectionMetered)

            if (attempt > 0) {
                Timber.tag(STREAM_RESOLVER_TAG).d("Retrying InnerTubeX for $videoId after session change (attempt ${attempt + 1})")
            } else {
                Timber.tag(STREAM_RESOLVER_TAG).d("Trying InnerTubeX for $videoId (quality=$audioQuality)")
            }
            val result = InnerTubeXPlayer.playerResponseForPlayback(
                videoId = videoId,
                audioQuality = audioQuality,
                contentHints = contentHints,
                allowBoundedRange = allowBoundedRange,
                allowHls = allowHls,
                allowSabr = allowSabr,
            )

            return result.fold(
                onSuccess = { playbackData ->
                    publishResolvedStream(videoId, session, audioQuality, expectedGeneration, playbackData)
                },
                onFailure = { error ->
                    Timber.tag(STREAM_RESOLVER_TAG).w(error, "InnerTubeX failed for $videoId")
                    throw toStreamResolutionPlaybackException(videoId, error)
                }
            )
        } catch (e: CancellationException) {
            if (isInnerTubeSessionChangeCancellation(e) && attempt == 0) {
                lastCancellation = e
                Timber.tag(STREAM_RESOLVER_TAG).d("Stream resolution cancelled by InnerTube session change for $videoId, retrying once")
                delay(SESSION_CHANGE_RETRY_DELAY_MS)
                continue
            }
            throw e
        } catch (e: PlaybackException) {
            throw e
        } catch (e: StaleStreamResolutionException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(STREAM_RESOLVER_TAG).w(e, "InnerTubeX exception for $videoId")
            throw PlaybackException(
                "Unexpected stream resolution error for $videoId: ${e.message}",
                e,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED
            )
        }
    }
    throw lastCancellation ?: CancellationException("InnerTubeX stream resolution cancelled")
}

@UnstableApi
private suspend fun publishResolvedStream(
    videoId: String,
    session: YouTubeSession,
    audioQuality: InnerTubeXAudioQuality,
    expectedGeneration: Long,
    playbackData: InnerTubeXPlayer.PlaybackData,
): CachedStreamUrl {
    currentCoroutineContext().ensureActive()
    val current = Innertube.youtubeSessionSnapshot()
    if (session.cookie != current.cookie || session.dataSyncId != current.dataSyncId ||
        session.authUser != current.authUser || session.delegated != current.delegated
    ) throw StaleStreamResolutionException()

    val (stream, selectedFormat) = playbackData.toResolvedPlaybackStream(videoId, audioQuality.name)
    val progressive = stream.playbackTransport == PlaybackTransport.Progressive
    val published = publishStreamMetadata(videoId, audioQuality, expectedGeneration, playbackData, stream, progressive)
    ResolvedSessionDuration.notifyResolved()

    // Listen Together tracks must not create placeholder library rows.
    if (progressive && !ListenTogetherPlayerBridge.isListenTogetherVideo(videoId)) {
        val owner = boundProcessStorageIdentity()
        scope.launch(NzikDispatchers.PLAYBACK) {
            if (streamUrlCache.generation(videoId) != expectedGeneration) return@launch
            saveFormatSafe(
                selectedFormat.copy(playbackUrl = playbackData.playbackTracking?.videostatsPlaybackUrl?.baseUrl),
                isCurrent = {
                    streamUrlCache.generation(videoId) == expectedGeneration &&
                        playbackDataCache[videoId] === published &&
                        boundProcessStorageIdentity() == owner
                },
                createPlaceholder = true,
            )
        }
    }

    if (streamUrlCache.generation(videoId) != expectedGeneration) {
        throw StaleStreamResolutionException()
    }
    return stream
}

@UnstableApi
private fun publishStreamMetadata(
    videoId: String,
    audioQuality: InnerTubeXAudioQuality,
    expectedGeneration: Long,
    playbackData: InnerTubeXPlayer.PlaybackData,
    stream: CachedStreamUrl,
    progressive: Boolean,
): PlaybackData = synchronized(streamMetadataLock) {
    updateStreamNetworkScope()
    if (streamUrlCache.generation(videoId) != expectedGeneration) throw StaleStreamResolutionException()
    val accepted = !progressive || streamUrlCache.put(
        mediaId = videoId,
        stream = stream,
        quality = audioQuality,
        expiresInSeconds = playbackData.streamExpiresInSeconds,
        expectedGeneration = expectedGeneration,
    )
    if (!accepted) throw StaleStreamResolutionException()
    Timber.tag(STREAM_RESOLVER_TAG).d("InnerTubeX success (client=${playbackData.streamClient})")

    val metadata = PlaybackData(
        streamUrl = playbackData.streamUrl,
        format = playbackData.format,
        loudnessDb = playbackData.audioConfig?.loudnessDb,
        videoDetails = playbackData.videoDetails,
        playbackTracking = playbackData.playbackTracking,
        streamExpiresInSeconds = playbackData.streamExpiresInSeconds.toLong(),
        streamClient = playbackData.streamClient,
        clientPlaybackNonce = playbackData.clientPlaybackNonce,
        networkEpoch = streamNetworkEpoch,
    )
    playbackDataCache[videoId] = metadata
    PlaybackDataStore.saveStreamClient(appContext(), videoId, playbackData.streamClient)
    metadata
}

private class StaleStreamResolutionException : IOException("Stream was invalidated during resolution")

/** Resolves the stream and request headers through InnerTubeX. */
@UnstableApi
private suspend fun resolveStreamUriInternal(
    videoId: String,
    audioQualityFormat: AudioQualityFormat,
    connectionMetered: Boolean,
    allowBoundedRange: Boolean,
    allowHls: Boolean,
    allowSabr: Boolean,
): CachedStreamUrl {
    return resolveStreamUriViaInnerTubeX(
        videoId, audioQualityFormat, connectionMetered,
        allowBoundedRange = allowBoundedRange, allowHls = allowHls, allowSabr = allowSabr,
    ) ?: throw UnplayableException("InnerTubeX failed to resolve stream for $videoId")
}

/** URL reuse requires the same resolved quality. */
internal val streamUrlCache = StreamUrlCache()
internal val streamMetadataLock = Any()

internal fun resolvedTechnicalFormat(songId: String, representation: String): Format? =
    synchronized(streamMetadataLock) {
        updateStreamNetworkScope()
        streamUrlCache.matchingRendition(songId, representation)?.format
    }

internal data class StreamNetworkScope(
    val network: Network?,
    val proxy: ProxyInfo?,
    val transportGeneration: Long,
    val accountGeneration: Long,
)
private var streamNetworkScope: StreamNetworkScope? = null
private var streamNetworkEpoch = 0L

internal fun captureStreamNetworkScope(manager: ConnectivityManager?): StreamNetworkScope {
    val network = manager?.activeNetwork
    val proxy = manager?.defaultProxy
    return synchronized(Innertube) {
        StreamNetworkScope(network, proxy, Innertube.extractionTransport().generation, Innertube.browseSessionGeneration.value)
    }
}

/** Call under [streamMetadataLock] before looking up or publishing a network URL. */
private fun updateStreamNetworkScope(): StreamNetworkScope {
    val manager = appContext().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    val current = captureStreamNetworkScope(manager)
    if (streamNetworkScope != current) {
        if (streamNetworkScope != null) {
            streamUrlCache.clear()
            clearAllFailures()
        }
        streamNetworkScope = current
        streamNetworkEpoch++
    }
    return current
}

internal val playbackDataCache = playbackMetadataCache<PlaybackData>()

/** Clear resolved sources after a client settings change. Active playback may rebuffer. */
fun clearStreamCaches() {
    synchronized(streamMetadataLock) {
        streamUrlCache.clear()
        playbackDataCache.clear()
        PlaybackDataStore.clearStreamClients(appContext())
    }
    clearAllFailures()
    MyDownloadHelper.songUrlCache.clear()
    Timber.tag(STREAM_RESOLVER_TAG).d("Stream URL, playback metadata and client failure caches cleared")
}

/** Fetches metadata and playback tracking without resolving playable streams. */
suspend fun playerResponseForMetadata(
    videoId: String,
    playlistId: String? = null,
): Result<PlayerResponse> = metadataPlayerResponseTransport.fetch(videoId, playlistId)

/** Network-only IDs can fail fast offline. Local tracks must still resolve. */
internal fun shouldFastFailOffline(videoId: String, networkConnected: Boolean): Boolean =
    videoId.length == 11 && !networkConnected

internal fun isCurrentProgressivePlaybackStream(
    videoId: String,
    quality: PlaybackAudioSource.Quality,
    stream: CachedStreamUrl,
): Boolean = synchronized(streamMetadataLock) {
    updateStreamNetworkScope()
    streamUrlCache[videoId, audioQualityToInnerTubeX(quality.preference, quality.metered)] === stream
}

@UnstableApi
internal fun resolvePlaybackStream(
    videoId: String,
    audioQualityFormat: AudioQualityFormat,
    connectionMetered: Boolean,
    allowBoundedRange: Boolean = true,
): CachedStreamUrl = try {
    // Media3's synchronous DataSource.open requires resolution before it can read audio.
    runBlocking(NzikDispatchers.DATA) {
        resolvePlaybackStreamAsync(videoId, audioQualityFormat, connectionMetered, allowBoundedRange)
    }
} catch (error: InterruptedException) {
    throw IOException("Stream resolution interrupted for $videoId", error)
}

@UnstableApi
internal suspend fun resolvePlaybackStreamAsync(
    videoId: String,
    audioQualityFormat: AudioQualityFormat,
    connectionMetered: Boolean,
    allowBoundedRange: Boolean = true,
    allowHls: Boolean = false,
    allowSabr: Boolean = false,
): CachedStreamUrl {
    val startedAtNanos = System.nanoTime()
    fun elapsedMs(): Long = (System.nanoTime() - startedAtNanos) / 1_000_000
    if (shouldFastFailOffline(videoId, NetworkQualityHelper.isNetworkConnected(appContext()))) {
        logResolutionOutcome(videoId, "OFFLINE", elapsedMs())
        throw StreamResolutionOfflineException(videoId)
    }
    return try {
        val isLoggedIn = hasYouTubeAuthCookie(Innertube.cookie)
        Timber.tag(STREAM_RESOLVER_TAG).d("Resolving stream for videoId=$videoId, isLoggedIn=$isLoggedIn")

        if (appContext().preferences.getBoolean(parentalControlEnabledKey, false)) requireAllowedPlaybackAsync(videoId)
        if (videoId.length != 11 && !videoId.startsWith(LOCAL_KEY_PREFIX)) throw UnmatchedSongException()

        val quality = audioQualityToInnerTubeX(audioQualityFormat, connectionMetered)
        val cachedStream = synchronized(streamMetadataLock) {
            updateStreamNetworkScope()
            streamUrlCache[videoId, quality]
        }

        if (cachedStream != null) {
            Timber.tag(STREAM_RESOLVER_TAG).d("StreamUrlCache hit for $videoId (client=${cachedStream.clientName})")
            logResolutionOutcome(videoId, "CACHE_HIT", elapsedMs())
            return cachedStream
        }

        Timber.tag(STREAM_RESOLVER_TAG).d("StreamUrlCache miss for $videoId, resolving...")
        val resolvedStream = resolveStreamUriInternal(
            videoId, audioQualityFormat, connectionMetered, allowBoundedRange, allowHls, allowSabr,
        )
        logResolutionOutcome(videoId, "OK", elapsedMs())
        resolvedStream
    } catch (e: CancellationException) {
        logResolutionOutcome(videoId, "CANCELLED", elapsedMs())
        throw e
    } catch (e: Exception) {
        // Do not leak URLs from exception messages or mask failures from the retry policy.
        Timber.tag(PLAYBACK_DIAG_TAG).w(
            "RESOLUTION videoId=%s outcome=FAILED exception=%s elapsedMs=%d",
            videoId,
            e.javaClass.simpleName,
            elapsedMs(),
        )
        throw e
    }
}

/** Slow resolutions use the warning level. */
internal fun resolutionOutcomeLevel(elapsedMs: Long): Int =
    if (elapsedMs > RESOLUTION_SLOW_THRESHOLD_MS) Log.WARN else Log.DEBUG

private fun logResolutionOutcome(videoId: String, outcome: String, elapsedMs: Long) {
    val line = "RESOLUTION videoId=%s outcome=%s elapsedMs=%d"
    val tag = Timber.tag(PLAYBACK_DIAG_TAG)
    if (resolutionOutcomeLevel(elapsedMs) == Log.WARN) {
        tag.w(line, videoId, outcome, elapsedMs)
    } else {
        tag.d(line, videoId, outcome, elapsedMs)
    }
}

internal fun requireAllowedPlayback(videoId: String, item: MediaItem? = null) {
    // Media3's Resolver returns synchronously on its loading thread. Read before opening audio.
    runBlocking(NzikDispatchers.DATA) { requireAllowedPlaybackAsync(videoId, item) }
}

internal suspend fun requireAllowedPlaybackAsync(videoId: String, item: MediaItem? = null) {
    val committed = Database.songTable.findByIdDirect(videoId)?.title?.committedExplicitMarker()
    if (isExplicitForPlayback(committed, item?.takeIf { it.playbackPolicyKey() == videoId }) == true) {
        throw ExplicitContentException()
    }
}
