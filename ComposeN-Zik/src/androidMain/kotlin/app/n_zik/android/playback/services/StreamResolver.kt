package app.n_zik.android.playback.services

import java.io.IOException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.ProxyInfo
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.hasYouTubeAuthCookie
import app.n_zik.innertube.models.PlayerResponse
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import io.ktor.client.call.body
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.jetbrains.annotations.NonBlocking
import timber.log.Timber

import app.n_zik.android.LOCAL_KEY_PREFIX
import app.n_zik.android.appContext
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.core.network.client.Store
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.profiles.boundProcessStorageIdentity
import app.n_zik.android.core.security.potoken.PoTokenGenerator
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.enums.AudioQualityFormat
import app.n_zik.android.enums.DownloadQualityFormat
import app.n_zik.android.listentogether.ListenTogetherPlayerBridge
import app.n_zik.android.models.Album
import app.n_zik.android.models.Format
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.playback.exceptions.StreamResolutionOfflineException
import app.n_zik.android.playback.exceptions.UnmatchedSongException
import app.n_zik.android.playback.exceptions.UnplayableException
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.preferences

internal const val STREAM_RESOLVER_TAG = "StreamResolver"

/**
 * Issue #881 (gh-881): resolutions above this duration are worth a warn line in the
 * diagnostic log (spec S4 — the slow resolution after the screen off→on cycle is the
 * prime suspect). Internal for testing only — production callers stay within this file.
 */
internal const val RESOLUTION_SLOW_THRESHOLD_MS = 10_000L

private val PARTIAL_CONTENT_RANGE = Regex("""bytes\s+0-0/(\d+)""", RegexOption.IGNORE_CASE)
private val UNSATISFIED_CONTENT_RANGE = Regex("""bytes\s+\*/(\d+)""", RegexOption.IGNORE_CASE)

/** Shared process-lifetime scope for stream work and catalogue enrichment. */
internal val scope = NzikDispatchers.fireAndForget(NzikDispatchers.PLAYBACK)

// PoTokenGenerator for metadata-only requests (playerResponseForMetadata).
// Stream playback uses InnerTubeXPlayer's own PoTokenGenerator instance.
private val poTokenGenerator = PoTokenGenerator()

/**
 * Issue #881 (Phase 3, Fix A): per-video gate for [fetchFormatIfMissing].
 *
 * The id is marked the moment the fire-and-forget fetch starts (not when it finishes), so rapid
 * data-source re-opens — one per seek on progressive streams — can no longer re-launch
 * redundant player-response fetches while one is still running or already done. Stable outcomes
 * (format saved, or the client response has no selectable adaptive audio format) keep the id
 * marked for the process; a hard failure releases it so the next re-open may retry.
 *
 * Cancellation: [scope] is process-lifetime, so the launched fetch is never cancelled today and
 * the mark is always resolved (saved / released / kept). If the fetch is ever moved to a bounded
 * or cancellable scope, the cancellation path must define its own release semantics — as written,
 * a cancelled fetch would keep the id marked forever.
 */
internal class FormatFetchGate {
    private val marked = Collections.synchronizedSet(mutableSetOf<String>())

    /** @return true if [videoId] was not yet marked and now is (the caller owns the fetch). */
    fun tryMark(videoId: String): Boolean = marked.add(videoId)

    /** Releases a previously marked id so the next open may retry (hard failures only). */
    fun release(videoId: String) {
        marked.remove(videoId)
    }

    /** Empties the gate (stream client settings change — mirrors the former set's `clear`). */
    fun clear() {
        marked.clear()
    }
}

private val formatFetchGate = FormatFetchGate()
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

/** Allows JVM tests to exercise format fetching without a device context. */
internal var fetchFormatIfMissingNetworkCheck: () -> Boolean =
    { NetworkQualityHelper.isNetworkConnected(appContext()) }

internal suspend fun upsertSongInfo(videoId: String, preferredAlbumId: String? = null): Album? {
    if (videoId == justInserted) return null
    return enrichPlaybackCatalogue(videoId, preferredAlbumId)
}

/**
 * Fetches format metadata for a videoId if missing from DB.
 * Called fire-and-forget for every playback, including downloaded songs
 * where the stream resolver is bypassed by downloadCache.
 *
 * Uses [playerResponseForMetadata] to get format info (bitrate, codec, etc.)
 * and [playerConfig] for perceptual loudness. Then does a HEAD request
 * on the stream URL to resolve content-length if not provided by the API.
 */
internal fun fetchFormatIfMissing(videoId: String) {
    if (videoId.startsWith(LOCAL_KEY_PREFIX)) return
    if (videoId.length != 11) return
    // S5 (offline gate, 2026-10-22): pure network enrichment — offline it can only
    // DNS-fail, so skip it (the load itself is already fast-failed in [resolvePlaybackStream]).
//
    // Seam (not an inline call): the plain-JVM gate test forces it online.
    if (!fetchFormatIfMissingNetworkCheck()) {
        Timber.tag(STREAM_RESOLVER_TAG).d("fetchFormatIfMissing skipped for $videoId: no network")
        return
    }
    // Issue #881 (Phase 3, Fix A): mark the id in-flight BEFORE launching. The previous version
    // added it only after the block completed — which it never did for the silent early exits
//
    // below — so every data-source re-open (one per seek on progressive streams) re-launched a
    // redundant player-response fetch (field logs 2026-10-03: 50/50 and 34/34 seeks each
//
    // re-fetched the same videoId, up to two fetches in parallel).
    if (!formatFetchGate.tryMark(videoId)) return
    val generation = streamUrlCache.generation(videoId)
    val owner = boundProcessStorageIdentity()
    scope.launch(NzikDispatchers.PLAYBACK) {
        try {
            val existing = Database.formatTable.findBySongIdDirect(videoId)
            if (existing?.downloadQuality != null && completedDownload(videoId) != null) return@launch
            if (existing != null) {
                Timber.tag(STREAM_RESOLVER_TAG).d("fetchFormatIfMissing: re-fetch $videoId (existing in DB)")
            } else {
                Timber.tag(STREAM_RESOLVER_TAG).d("fetchFormatIfMissing: new $videoId (no format in DB)")
            }

            val response = playerResponseForMetadata(videoId).getOrNull() ?: run {
                // Request-level failure (network / session): release the gate so the next
                // re-open may retry; log the exit so the field log shows why it happened.
                formatFetchGate.release(videoId)
                Timber.tag(STREAM_RESOLVER_TAG).w("fetchFormatIfMissing: no metadata response for $videoId (gate released, will retry)")
                return@launch
            }
            val api = response.streamingData?.adaptiveFormats
                ?.filter { it.isAudio && (it.url != null || it.signatureCipher != null) }
                ?.maxByOrNull { scoreCodec(it.mimeType) * 10000 + (it.bitrate ?: 0) }
                ?: run {
                    // Issue #881 (gh-881), Phase 3 Fix A (review patch): split the two "no
                    // format" outcomes. A successful response WITHOUT streamingData is a
//
                    // degraded/transient answer — release the gate so the next re-open may
                    // retry. The stable "no selectable adaptive audio" outcome (streamingData
//
                    // present but empty of selectable audio) keeps the gate marked, no retry.
//
                    if (response.streamingData == null) {
                        formatFetchGate.release(videoId)
                        Timber.tag(STREAM_RESOLVER_TAG).w("fetchFormatIfMissing: no streamingData in response for $videoId (gate released, will retry)")
                    } else {
                        // Stable for this client (WEB_REMIX): keep the gate marked, no retry.
                        Timber.tag(STREAM_RESOLVER_TAG).w("fetchFormatIfMissing: no adaptive audio format for $videoId (gate kept, no retry)")
                    }
                    return@launch
                }
            if (existing?.itag != null &&
                (existing.itag != api.itag || existing.mimeType != api.mimeType ||
                    existing.lastModified != api.lastModified)
            ) return@launch
            val apiPerceptual = response.playerConfig?.audioConfig?.perceptualLoudnessDb
            val apiLoudness = response.playerConfig?.audioConfig?.loudnessDb
            val codecs = api.mimeType.substringAfter("codecs=", "").removeSurrounding("\"").takeIf { it.isNotEmpty() }

            // Try to get contentLength: DB > API > HEAD on resolved stream URL
            val finalSize = existing?.contentLength?.takeIf { it > 0 }
                ?: api.contentLength?.takeIf { it > 0 }
                ?: runCatching {
                    val streamUri = resolveFormatUrl(videoId, api, "WEB_REMIX") ?: return@runCatching null
                    val headRequest = Request.Builder()
                        .header("Range", "bytes=0-0")
                        .url(streamUri.toString())
                        .build()
                    NetworkClientFactory.getCachelessClient().newCall(headRequest).execute().use { resp ->
                        val statusCode = resp.code
                        val contentRange = resp.header("Content-Range")
                        val contentLength = resp.header("Content-Length")
                        when (statusCode) {
                            206 -> contentRange?.let { PARTIAL_CONTENT_RANGE.find(it) }?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0L }
                            416 -> contentRange?.let { UNSATISFIED_CONTENT_RANGE.find(it) }?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0L }
                            200 -> contentLength?.toLongOrNull()?.takeIf { it > 0L }
                            else -> null
                        }
                    }
                }.onFailure { Timber.tag(STREAM_RESOLVER_TAG).w(it, "HEAD content-length failed for $videoId") }.getOrNull()
            val finalLoudness = existing?.loudnessDb ?: api.loudnessDb?.toFloat() ?: apiLoudness
            val finalPerceptual = existing?.perceptualLoudnessDb ?: apiPerceptual
            val finalBitrate = existing?.bitrate?.takeIf { it > 0 } ?: api.bitrate.toLong()
            val finalCodecs = existing?.codecs?.takeIf { it.isNotEmpty() } ?: codecs
            val finalSampleRate = existing?.sampleRate ?: api.audioSampleRate
            val finalChannels = existing?.audioChannels ?: api.audioChannels

            val formatToSave = Format(
                songId = videoId,
                itag = existing?.itag ?: api.itag,
                mimeType = existing?.mimeType ?: api.mimeType,
                bitrate = finalBitrate,
                contentLength = finalSize,
                lastModified = existing?.lastModified ?: api.lastModified,
                loudnessDb = finalLoudness,
                codecs = finalCodecs,
                sampleRate = finalSampleRate,
                perceptualLoudnessDb = finalPerceptual,
                audioChannels = finalChannels,
                playbackUrl = existing?.playbackUrl,
                downloadQuality = null
            )
            saveFormatSafe(
                formatToSave,
                isCurrent = { streamUrlCache.generation(videoId) == generation && boundProcessStorageIdentity() == owner },
                acceptsPrevious = { it == existing },
            )
            // The id stays marked (in-flight marking happened at entry) — no re-fetch for the
            // process lifetime unless a hard failure released it.
            Timber.tag(STREAM_RESOLVER_TAG).d("fetchFormatIfMissing: videoId=$videoId" +
                " existing=${existing != null}" +
                " apiSize=${api.contentLength}" +
                " finalSize=$finalSize" +
                " loudness=$finalLoudness" +
                " perceptual=$finalPerceptual" +
                " bitrate=$finalBitrate" +
                " sampleRate=$finalSampleRate" +
                " channels=$finalChannels" +
                " codecs=$finalCodecs")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Timber.tag(STREAM_RESOLVER_TAG).w(e, "Failed to fetch missing format for $videoId")
            // Hard failure: release the gate so the next re-open may retry.
            formatFetchGate.release(videoId)
        }
    }
}

/**
 * Maps an [AudioQualityFormat] to an InnerTubeX audio quality (streaming).
 * InnerTubeX only supports AUTO/HIGH/LOW, so Auto resolves to LOW on metered
 * connections and AUTO otherwise.
 */
fun audioQualityToInnerTubeX(
    audioQualityFormat: AudioQualityFormat,
    connectionMetered: Boolean
): InnerTubeXAudioQuality = when (audioQualityFormat) {
    AudioQualityFormat.High -> InnerTubeXAudioQuality.HIGH
    AudioQualityFormat.Low -> InnerTubeXAudioQuality.LOW
    else -> if (connectionMetered) InnerTubeXAudioQuality.LOW else InnerTubeXAudioQuality.AUTO
}

/**
 * Maps a [DownloadQualityFormat] to an InnerTubeX audio quality.
 * Identical to the streaming mapping: InnerTubeX only supports AUTO/HIGH/LOW,
 * so Auto resolves to LOW on metered connections and AUTO otherwise.
 */
fun downloadQualityToInnerTubeX(
    downloadQualityFormat: DownloadQualityFormat,
    connectionMetered: Boolean
): InnerTubeXAudioQuality = when (downloadQualityFormat) {
    DownloadQualityFormat.High -> InnerTubeXAudioQuality.HIGH
    DownloadQualityFormat.Low -> InnerTubeXAudioQuality.LOW
    else -> if (connectionMetered) InnerTubeXAudioQuality.LOW else InnerTubeXAudioQuality.AUTO
}

/** Skips catalogue enrichment for the last song format saved by a completed download. */
@set:Synchronized
private var justInserted: String = ""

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
    try {
        // Extract codecs from mimeType (e.g. "audio/webm; codecs=opus" -> "opus")
        val codecs = format.mimeType
            .substringAfter("codecs=", "")
            .removeSurrounding("\"")
            .takeIf { it.isNotEmpty() }

        // Prefer audioConfig.loudnessDb (player-level, more reliable) over format-level loudnessDb
        val loudnessDb = audioConfigLoudnessDb ?: format.loudnessDb?.toFloat()

        val formatToSave = Format(
            songId = videoId,
            itag = format.itag,
            mimeType = format.mimeType,
            bitrate = format.bitrate.toLong(),
            contentLength = format.contentLength,
            lastModified = format.lastModified,
            loudnessDb = loudnessDb,
            codecs = codecs,
            sampleRate = format.audioSampleRate,
            perceptualLoudnessDb = perceptualLoudnessDb,
            audioChannels = format.audioChannels,
            playbackUrl = playbackUrl,
            downloadQuality = downloadQuality
        )
        saveFormatSafe(formatToSave, isCurrent, createPlaceholder = true, fromCompletedDownload = true)
        justInserted = videoId
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag(STREAM_RESOLVER_TAG).w(error, "Unable to save song format")
    }
}

private fun scoreCodec(mimeType: String): Int = when {
    mimeType.contains("opus", ignoreCase = true) -> 2
    mimeType.contains("mp4a", ignoreCase = true) -> 1
    else -> 0
}

/**
 * Resolves the stream URL for a given format.
 *
 * - For ANDROID_VR / ANDROID / IOS: uses the direct URL from the format.
 * - For WEB_REMIX / web clients: returns direct URL if available, null otherwise.
 *   Note: Legacy cipher deobfuscation removed — InnerTubeX handles web clients now.
 */
private suspend fun resolveFormatUrl(
    videoId: String,
    format: PlayerResponse.StreamingData.Format,
    clientName: String
): Uri? {
    // Direct URL clients (no signature cipher, no n-transform)
    val webClients = setOf("WEB", "WEB_REMIX", "WEB_CREATOR", "TVHTML5", "TVHTML5_SIMPLY", "TVHTML5_SIMPLY_EMBEDDED_PLAYER")
    if (clientName !in webClients) {
        val directUrl = format.url ?: return null
        Timber.tag(STREAM_RESOLVER_TAG).d("Direct URL for $clientName: ${directUrl.take(80)}...")
        return directUrl.toUri()
    }

    // Legacy cipher pipeline removed — InnerTubeX is now the primary path
    // For web clients with signatureCipher, we cannot deobfuscate without CipherDeobfuscator
    val formatUrl = format.url
    val resolvedUri = if (formatUrl != null) {
        Uri.parse(formatUrl)
    } else {
        Timber.tag(STREAM_RESOLVER_TAG).w("No direct URL for web client $clientName (signatureCipher requires legacy cipher)")
        null
    }

    return resolvedUri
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

    // Retry loop: catches CancellationException from session changes and retries once.
    // InnerTubeX's fetchFreshVisitorData() can cancel in-flight player requests when
//
    // it publishes a new session — this is expected and recoverable.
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
                        session.authUser != current.authUser
                    ) throw StaleStreamResolutionException()

                    val transport = playbackData.transport
                    val progressive = transport == PlaybackTransport.Progressive
                    val contentLength = playbackData.format.contentLength?.takeIf { it > 0L && transport != PlaybackTransport.Hls }
                    val bounded = progressive && (playbackData.requireBoundedRange || playbackData.useRangeChunks) &&
                        playbackData.rangeChunkSizeBytes > 0
                    val streamUrl = if (!progressive || bounded || contentLength == null) playbackData.streamUrl
                    else "${playbackData.streamUrl}&range=0-$contentLength"
                    val format = playbackData.format
                    val revision = playbackData.streamUrl.toUri().getQueryParameter("lmt")?.takeIf(String::isNotBlank)
                        ?: format.lastModified?.toString()
                    val selectedFormat = Format(
                        songId = videoId,
                        itag = format.itag,
                        mimeType = format.mimeType,
                        bitrate = format.bitrate.toLong().takeIf { it > 0 },
                        contentLength = contentLength,
                        lastModified = revision?.toLongOrNull(),
                        codecs = format.mimeType.substringAfter("codecs=", "").trim('"').takeIf(String::isNotEmpty),
                        sampleRate = format.audioSampleRate?.takeIf { it > 0 },
                        audioChannels = format.audioChannels?.takeIf { it > 0 },
                        loudnessDb = playbackData.audioConfig?.loudnessDb ?: format.loudnessDb?.toFloat(),
                        perceptualLoudnessDb = playbackData.audioConfig?.perceptualLoudnessDb,
                    )
                    val rendition = if (progressive && contentLength != null && revision != null) {
                        val identity = "${format.itag}|${format.mimeType}|$contentLength|$revision"
                        formatFromRepresentation(videoId, identity)?.let {
                            PlaybackRendition(identity, audioQuality.name, selectedFormat)
                        }
                    } else null
                    val stream = CachedStreamUrl(
                        url = streamUrl,
                        requestHeaders = playbackData.streamHeaders.toMap(),
                        clientName = playbackData.streamClient,
                        requireBoundedRange = playbackData.requireBoundedRange,
                        rangeChunkSizeBytes = playbackData.rangeChunkSizeBytes,
                        useRangeChunks = playbackData.useRangeChunks,
                        contentLength = contentLength,
                        playbackRendition = rendition,
                        playbackFormat = selectedFormat.takeUnless { transport == PlaybackTransport.Hls },
                        playbackTransport = transport,
                    )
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

                        // Cache PlaybackData for metadata access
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
            // InnerTubeX cancels in-flight session-bound requests whenever a new session is
            // published (e.g. fetchFreshVisitorData during first-time PoToken generation).
//
            // Retry once with the stable session instead of letting ExoPlayer re-drive the
            // whole load from scratch. The message is specific to
//
            // InnerTube.cancelStaleSessionRequests; any other cancellation (caller scope
//
            // cancelled, ExoPlayer interrupt) propagates as-is. If our own job is being
//
            // cancelled, delay() below throws immediately and aborts the retry.
            if (isInnerTubeSessionChangeCancellation(e) && attempt == 0) {
                lastCancellation = e
                Timber.tag(STREAM_RESOLVER_TAG).d("Stream resolution cancelled by InnerTube session change for $videoId, retrying once")
                // Brief pause so concurrent session publishers (visitor-data fetch, PoToken
                // generation) settle before the retry reads the new session.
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
private val streamMetadataLock = Any()

internal fun resolvedTechnicalFormat(songId: String, representation: String): Format? =
    synchronized(streamMetadataLock) {
        updateStreamNetworkScope()
        streamUrlCache.matchingRendition(songId, representation)?.format
    }

private data class StreamNetworkScope(
    val network: Network?,
    val proxy: ProxyInfo?,
    val transportGeneration: Long,
    val accountGeneration: Long,
)
private var streamNetworkScope: StreamNetworkScope? = null
private var streamNetworkEpoch = 0L

/** Call under [streamMetadataLock] before looking up or publishing a network URL. */
private fun updateStreamNetworkScope(): StreamNetworkScope {
    val manager = appContext().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    val network = manager?.activeNetwork
    val proxy = manager?.defaultProxy
    val current = synchronized(Innertube) {
        StreamNetworkScope(network, proxy, Innertube.extractionTransport().generation, Innertube.browseSessionGeneration.value)
    }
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

/**
 * Cache of PlaybackData by videoId.
 * Stores enriched metadata (audioConfig, videoDetails, playbackTracking) from stream resolution.
 */
internal val playbackDataCache = ConcurrentHashMap<String, PlaybackData>()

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
    formatFetchGate.clear()
    MyDownloadHelper.songUrlCache.clear()
    Timber.tag("StreamResolver").d("All stream caches cleared (format + playback data + webRemix failures + URL cache)")
}

/**
 * Player response intended for metadata / playback-tracking retrieval.
 * Stream URLs of this response might not work — don't use them for playback.
 * Used for getting videoDetails, playbackTracking, audioConfig without resolving streams.
 */
suspend fun playerResponseForMetadata(
    videoId: String,
    playlistId: String? = null,
): Result<PlayerResponse> {
    Timber.tag(STREAM_RESOLVER_TAG).d("Fetching metadata player response for videoId: $videoId")

    val signatureTimestamp: Int? = null

    val sessionId = Store.getIosVisitorData() ?: Innertube.DEFAULT_VISITOR_DATA
    val poToken = runCatching {
        poTokenGenerator.getWebClientPoToken(videoId, sessionId)
    }.getOrNull()

    return Innertube.player(
        videoId = videoId,
        playlistId = playlistId,
        signatureTimestamp = signatureTimestamp,
        poToken = poToken?.playerRequestPoToken,
    ).let { httpResponse ->
        runCatching {
            httpResponse.body<PlayerResponse>()
        }.onSuccess {
            Timber.tag(STREAM_RESOLVER_TAG).d("Successfully fetched metadata player response")
        }.onFailure {
            Timber.tag(STREAM_RESOLVER_TAG).e(it, "Failed to fetch metadata player response")
        }
    }
}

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
