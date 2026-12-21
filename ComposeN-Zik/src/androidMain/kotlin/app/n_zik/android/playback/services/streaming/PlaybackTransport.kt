package app.n_zik.android.playback.services.streaming

import java.io.IOException

import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.cache.verifiedCompleteStreamingLength
import app.n_zik.android.playback.services.sabr.DigestUse
import app.n_zik.android.playback.services.sabr.matchesSabrDigest
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.models.Format
import app.n_zik.android.core.network.metering.isConnectionMetered
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeSession

/** Maps streaming quality to InnerTubeX, with a low-quality fallback on metered networks in Auto mode. */
fun audioQualityToInnerTubeX(
    audioQualityFormat: AudioQualityFormat,
    connectionMetered: Boolean
): InnerTubeXAudioQuality = when (audioQualityFormat) {
    AudioQualityFormat.High -> InnerTubeXAudioQuality.HIGH
    AudioQualityFormat.Low -> InnerTubeXAudioQuality.LOW
    else -> if (connectionMetered) InnerTubeXAudioQuality.LOW else InnerTubeXAudioQuality.AUTO
}

/** Maps download quality to InnerTubeX, with a low-quality fallback on metered networks in Auto mode. */
fun downloadQualityToInnerTubeX(
    downloadQualityFormat: DownloadQualityFormat,
    connectionMetered: Boolean
): InnerTubeXAudioQuality = when (downloadQualityFormat) {
    DownloadQualityFormat.High -> InnerTubeXAudioQuality.HIGH
    DownloadQualityFormat.Low -> InnerTubeXAudioQuality.LOW
    else -> if (connectionMetered) InnerTubeXAudioQuality.LOW else InnerTubeXAudioQuality.AUTO
}

internal enum class PlaybackTransportKind { Progressive, Hls, Sabr }

@OptIn(ExperimentalSabrApi::class)
internal sealed interface PlaybackTransport {
    data object Progressive : PlaybackTransport
    data object Hls : PlaybackTransport
    class Sabr(val bootstrap: SabrBootstrap) : PlaybackTransport
}

@OptIn(ExperimentalSabrApi::class)
internal fun classifyPlaybackTransport(stream: ExtractedStream): PlaybackTransport {
    stream.sabrBootstrap?.let { return PlaybackTransport.Sabr(it) }
    val mime = stream.mimeType?.substringBefore(';')?.trim()
    return if (
        mime.equals(MimeTypes.APPLICATION_M3U8, ignoreCase = true) ||
        mime.equals("application/vnd.apple.mpegurl", ignoreCase = true) ||
        mime.equals("audio/mpegurl", ignoreCase = true) ||
        mime.equals("audio/x-mpegurl", ignoreCase = true) ||
        stream.audioUrl.toUri().path?.endsWith(".m3u8", ignoreCase = true) == true
    ) PlaybackTransport.Hls else PlaybackTransport.Progressive
}

internal class InitialPlaybackResolution(
    val quality: PlaybackAudioSource.Quality,
    val result: Result<CachedStreamUrl>,
    val validateSession: () -> Unit = {},
)

internal data class PlaybackTransportSession(
    val transportGeneration: Long,
    val accountGeneration: Long,
    val account: YouTubeSession,
)

internal class PlaybackTransportSessionChangedException : IOException("The audio transport session changed")

internal fun capturePlaybackTransportSession(): PlaybackTransportSession = synchronized(Innertube) {
    PlaybackTransportSession(
        Innertube.extractionTransport().generation,
        Innertube.browseSessionGeneration.value,
        Innertube.youtubeSessionSnapshot().copy(visitorData = null),
    )
}

internal suspend fun resolveWithPlaybackTransportSession(
    quality: PlaybackAudioSource.Quality,
    captureSession: () -> PlaybackTransportSession = ::capturePlaybackTransportSession,
    resolve: suspend () -> CachedStreamUrl,
): InitialPlaybackResolution {
    val owner = captureSession()
    val validateSession = {
        if (owner != captureSession()) throw PlaybackTransportSessionChangedException()
    }
    val stream = resolve()
    validateSession()
    return InitialPlaybackResolution(quality, Result.success(stream), validateSession)
}

@UnstableApi
internal suspend fun PlayerServiceModern.resolveItemAudioTransport(
    videoId: String,
    item: MediaItem,
    supportsHls: Boolean,
    supportsSabr: Boolean,
    validateProfile: () -> Unit,
): InitialPlaybackResolution? {
    val quality = PlaybackAudioSource.Quality(audioQualityFormat, applicationContext.isConnectionMetered())
    return try {
        resolveWhenPlaybackNeedsRemote(
            checkAllowed = {
                validateProfile()
                if (appContext().preferences.getBoolean(parentalControlEnabledKey, false)) requireAllowedPlaybackAsync(videoId, item)
            },
            online = { NetworkQualityHelper.isNetworkConnected(applicationContext) },
            hasDownload = {
                completedDownload(videoId)?.let { download ->
                    val key = download.request.cacheKey
                    probeCacheEntry(downloadCache, key) {
                        downloadCache.playbackDownloadLength(download)?.takeIf { downloadCache.matchesSabrDigest(key, use = DigestUse.Probe) }
                    }
                } == true
            },
            hasStream = {
                val rendition = cache.streamingRendition(videoId)
                val resolvedQuality = audioQualityToInnerTubeX(quality.preference, quality.metered).name
                rendition != null && rendition.quality == resolvedQuality && probeCacheEntry(cache, videoId) {
                    val current = cache.streamingRendition(videoId)
                    if (current?.identity != rendition.identity) null else cache.verifiedCompleteStreamingLength(videoId, current, DigestUse.Probe)
                }
            },
            resolve = {
                resolveWithPlaybackTransportSession(quality) {
                    resolvePlaybackStreamAsync(
                        videoId, quality.preference, quality.metered, allowHls = supportsHls, allowSabr = supportsSabr,
                    ).also { validateProfile() }
                }
            },
        )
    } catch (failure: CancellationException) {
        currentCoroutineContext().ensureActive()
        InitialPlaybackResolution(quality, Result.failure(IOException("Playback transport resolution was interrupted", failure)))
    } catch (failure: Exception) {
        InitialPlaybackResolution(quality, Result.failure(failure))
    }
}

internal suspend fun <T : Any> resolveWhenPlaybackNeedsRemote(
    checkAllowed: suspend () -> Unit,
    online: () -> Boolean,
    hasDownload: () -> Boolean,
    hasStream: () -> Boolean,
    resolve: suspend () -> T,
): T? {
    checkAllowed()
    return if (!online() || hasDownload() || hasStream()) null else resolve()
}

internal data class ResolvedPlaybackStream(
    val stream: CachedStreamUrl,
    val selectedFormat: Format,
)

internal fun InnerTubeXPlayer.PlaybackData.toResolvedPlaybackStream(
    videoId: String,
    qualityName: String,
): ResolvedPlaybackStream {
    val transport = this.transport
    val progressive = transport == PlaybackTransport.Progressive
    val contentLength = format.contentLength?.takeIf { it > 0L && transport != PlaybackTransport.Hls }
    val bounded = progressive && (requireBoundedRange || useRangeChunks) &&
        rangeChunkSizeBytes > 0
    val resolvedUrl = if (!progressive || bounded || contentLength == null) {
        streamUrl
    } else {
        "$streamUrl&range=0-$contentLength"
    }
    val format = this.format
    val revision = streamUrl.toUri().getQueryParameter("lmt")?.takeIf(String::isNotBlank)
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
        loudnessDb = audioConfig?.loudnessDb ?: format.loudnessDb?.toFloat(),
        perceptualLoudnessDb = audioConfig?.perceptualLoudnessDb,
    )
    val rendition = if (progressive && contentLength != null && revision != null) {
        val identity = "${format.itag}|${format.mimeType}|$contentLength|$revision"
        formatFromRepresentation(videoId, identity)?.let {
            PlaybackRendition(identity, qualityName, selectedFormat)
        }
    } else null
    val stream = CachedStreamUrl(
        url = resolvedUrl,
        requestHeaders = streamHeaders.toMap(),
        clientName = streamClient,
        requireBoundedRange = requireBoundedRange,
        rangeChunkSizeBytes = rangeChunkSizeBytes,
        useRangeChunks = useRangeChunks,
        contentLength = contentLength,
        playbackRendition = rendition,
        playbackFormat = selectedFormat.takeUnless { transport == PlaybackTransport.Hls },
        playbackTransport = transport,
    )
    return ResolvedPlaybackStream(stream, selectedFormat)
}
