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
import com.metrolist.innertubex.extraction.ContentHints
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jetbrains.annotations.NonBlocking
import timber.log.Timber

import app.n_zik.android.playback.services.download.enrichPlaybackCatalogueUnlessJustDownloaded
import app.n_zik.android.playback.services.download.publishCompletedDownloadFormat
import app.n_zik.android.playback.services.engine.toStreamResolutionPlaybackException
import app.n_zik.android.playback.services.metadata.MetadataPlayerResponseTransport
import app.n_zik.android.playback.services.metadata.saveFormatSafe
import app.n_zik.android.playback.services.session.ResolvedSessionDuration
import app.n_zik.android.data.metadata.LOCAL_KEY_PREFIX
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.models.Album
import app.n_zik.android.models.Format
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.playback.exceptions.StreamResolutionOfflineException
import app.n_zik.android.playback.exceptions.UnmatchedSongException
import app.n_zik.android.playback.exceptions.UnplayableException
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.hasYouTubeAuthCookie
import app.n_zik.innertube.models.responses.PlayerResponse

internal const val STREAM_RESOLVER_TAG = "StreamResolver"

/**
 * Issue #881 (gh-881): resolutions above this duration are worth a warn line in the
 * diagnostic log (spec S4 — the slow resolution after the screen off→on cycle is the
 * prime suspect). Internal for testing only — production callers stay within this file.
 */
internal const val RESOLUTION_SLOW_THRESHOLD_MS = 10_000L

/** Shared process-lifetime scope for stream work and catalogue enrichment. */
internal val scope = NzikDispatchers.fireAndForget(NzikDispatchers.PLAYBACK)

private val metadataPlayerResponseTransport = MetadataPlayerResponseTransport()

private val webRemixFailedIds = Collections.synchronizedSet(mutableSetOf<String>())

// Per-client failure tracking: clientName → map of videoId → failure timestamp
private val clientFailedIds = ConcurrentHashMap<String, MutableMap<String, Long>>()
private const val CLIENT_FAILURE_TTL_MS = 5 * 60 * 1000L // 5 minutes

// Delay before retrying stream resolution after an InnerTube session change
private const val SESSION_CHANGE_RETRY_DELAY_MS = 200L

/**
 * Mark a videoId as having failed with a specific client.
 * Next resolve will skip that client for this videoId for CLIENT_FAILURE_TTL_MS.
 */
fun markClientFailed(clientName: String, videoId: String) {
    synchronized(streamMetadataLock) {
        updateStreamNetworkScope()
        if (playbackDataCache[videoId]?.networkEpoch != streamNetworkEpoch) return
        clientFailedIds.getOrPut(clientName) { ConcurrentHashMap() }[videoId] = System.currentTimeMillis()
    }
    Timber.tag(STREAM_RESOLVER_TAG).d("Marked $clientName failed for $videoId")
}

/**
 * Clear all client failure markers.
 * Called when cipher config is refreshed so all clients get another chance.
 */
fun clearAllFailures() {
    webRemixFailedIds.clear()
    clientFailedIds.clear()
    Timber.tag(STREAM_RESOLVER_TAG).d("Cleared all client failures")
}

/**
 * Get the set of client names that have recently failed for a given videoId.
 * Used by InnerTubeXPlayer to build the excludedClients set.
 */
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

/**
 * Returns true if [e] was thrown by InnerTubeX because the session generation changed
 * (i.e. [com.metrolist.innertubex.InnerTube.cancelStaleSessionRequests] cancelled the
 * in-flight request). Such cancellations are safe to retry once with the new session;
 * any other cancellation (caller scope cancelled, timeout) must propagate as-is.
 */
internal fun isInnerTubeSessionChangeCancellation(e: CancellationException): Boolean =
    e.message?.contains("InnerTube session changed", ignoreCase = true) == true

/**
 * Try to resolve stream via InnerTubeX (new pipeline).
 * Returns null if InnerTubeX fails, allowing fallback to legacy cipher pipeline.
 *
 * Retries once on [CancellationException] caused by InnerTubeX session changes
 * (e.g. when PoTokenWebView creation triggers fetchFreshVisitorData, which
 * increments the session generation and cancels in-flight requests).
 */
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

    // A visitor-data refresh can cancel a player request once during resolution.
    var lastCancellation: CancellationException? = null
    for (attempt in 0..1) {
        try {
            val session = Innertube.youtubeSessionSnapshot()
            val connectivityManager = appContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val audioQuality = audioQualityToInnerTubeX(audioQualityFormat, connectionMetered)

            if (attempt > 0) {
                Timber.tag(STREAM_RESOLVER_TAG).d("Retrying InnerTubeX for $videoId after session change (attempt ${attempt + 1})")
            } else {
                Timber.tag(STREAM_RESOLVER_TAG).d("Trying InnerTubeX for $videoId (quality=$audioQuality)")
            }
            val result = InnerTubeXPlayer.playerResponseForPlayback(
                videoId = videoId,
                audioQuality = audioQuality,
                connectivityManager = connectivityManager,
                contentHints = contentHints,
                allowBoundedRange = allowBoundedRange,
                allowHls = allowHls,
                allowSabr = allowSabr,
            )

            return result.fold(
                onSuccess = { playbackData ->
                    currentCoroutineContext().ensureActive()
                    val current = Innertube.youtubeSessionSnapshot()
                    if (session.cookie != current.cookie || session.dataSyncId != current.dataSyncId ||
                        session.authUser != current.authUser || session.delegated != current.delegated
                    ) throw StaleStreamResolutionException()

                    val (stream, selectedFormat) = playbackData.toResolvedPlaybackStream(videoId, audioQuality.name)
                    val progressive = stream.playbackTransport == PlaybackTransport.Progressive
                    val published = synchronized(streamMetadataLock) {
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
                        Timber.tag(STREAM_RESOLVER_TAG).d("InnerTubeX success for $videoId (client=${playbackData.streamClient})")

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
                    ResolvedSessionDuration.notifyResolved()

                    // Upsert song format in background — skipped for Listen Together
                    // items: no Format row and no blank Song placeholder in the user's
//
                    // library (the item's library rows must not be created by playback;
                    // the in-memory StreamUrlCache still covers re-resolution).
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
                    stream
                },
                onFailure = { error ->
                    Timber.tag(STREAM_RESOLVER_TAG).w(error, "InnerTubeX failed for $videoId")
                    throw toStreamResolutionPlaybackException(videoId, error)
                }
            )
        } catch (e: CancellationException) {
            // Retry once after InnerTubeX replaces the session, once concurrent publishers settle.
            // Caller or ExoPlayer cancellation still propagates, including during the delay.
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

private class StaleStreamResolutionException : IOException("Stream was invalidated during resolution")

/**
 * Core stream resolution logic (single attempt).
 *
 * InnerTubeX is the only stream resolution path.
 * Returns a [CachedStreamUrl] containing the resolved URL and request headers.
 */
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

/**
 * Cache of resolved stream URLs by videoId, tagged with the quality each URL was resolved at.
 * An entry is only reusable at the same resolved quality (see [StreamUrlCache.get]).
 * Exposed internally so [PlayerServiceModern.onPlayerError] can invalidate stale entries.
 */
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

/**
 * Clear all stream caches when stream client settings change.
 * This forces re-resolution with the new client on next playback.
 * WARNING: This will cause current playback to re-buffer.
 */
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

/**
 * S5 (offline gate, 2026-10-22): true when [videoId] is a network-only stream id
 * (11 chars — local files carry the [LOCAL_KEY_PREFIX] and a longer id, so they are
 * never fast-failed) and the network is unavailable: the stream URL can never
 * resolve, so [resolvePlaybackStream] fails fast before the first Innertube call and the
 * load-error policy (isOfflineLoadFailure) defers to the onPlayerError gate.
 *
 * Pure so the decision is unit-testable (same pattern as isOfflineLoadFailure).
 */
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
        // Issue #881 (gh-881): log the failing link (exception class only — never the URL),
        // then propagate as-is so ExoPlayer's retry policy sees the original exception.
        Timber.tag(PLAYBACK_DIAG_TAG).w(
            "RESOLUTION videoId=%s outcome=FAILED exception=%s elapsedMs=%d",
            videoId,
            e.javaClass.simpleName,
            elapsedMs(),
        )
        throw e
    }
}

/**
 * Issue #881 (gh-881): log level of one RESOLUTION line — warn above
 * [RESOLUTION_SLOW_THRESHOLD_MS], debug otherwise (spec S4). Lifted so the threshold
 * decision is unit-testable without running a full resolution (review gh-881).
 */
internal fun resolutionOutcomeLevel(elapsedMs: Long): Int =
    if (elapsedMs > RESOLUTION_SLOW_THRESHOLD_MS) Log.WARN else Log.DEBUG

/** Issue #881 (gh-881): one PlaybackDiag line per stream resolution — debug normally, warn when the resolution exceeded [RESOLUTION_SLOW_THRESHOLD_MS] (spec S4). */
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
