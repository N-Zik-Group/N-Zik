package app.n_zik.android.playback.services.video

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import timber.log.Timber

import app.n_zik.android.playback.services.engine.isPlaybackCancellation
import app.n_zik.android.playback.services.sabr.SabrBootstrapExpiredException
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSource
import app.n_zik.android.playback.services.sabr.SabrSeekHints
import app.n_zik.android.playback.services.streaming.InnerTubeXPlayer
import app.n_zik.android.playback.services.streaming.PlaybackTransportSession
import app.n_zik.android.playback.services.streaming.PlaybackTransportSessionChangedException
import app.n_zik.android.playback.services.streaming.capturePlaybackTransportSession
import app.n_zik.android.playback.services.streaming.remoteMediaDataSourceFactory
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.innertube.Innertube

@OptIn(ExperimentalSabrApi::class)
internal sealed interface PlayerVideoSource {
    val mimeType: String?
    val owner: PlaybackTransportSession
    val selectedHeight: Int?
    val availableHeights: List<Int>

    class Direct(
        val uri: Uri,
        val headers: Map<String, String>,
        override val mimeType: String?,
        override val owner: PlaybackTransportSession,
        override val selectedHeight: Int?,
        heights: List<Int>,
    ) : PlayerVideoSource {
        override val availableHeights = videoHeights(heights, selectedHeight)
    }

    class Sabr(
        val bootstrap: SabrBootstrap,
        val contentLength: Long?,
        override val owner: PlaybackTransportSession,
        override val mimeType: String?,
    ) : PlayerVideoSource {
        override val selectedHeight get() = bootstrap.selectedVideoHeight
        override val availableHeights get() = videoHeights(bootstrap.videoVariants.map { it.height }, selectedHeight)

        fun atHeight(height: Int): Sabr? {
            val variant = bootstrap.videoVariants.firstOrNull { it.height == height } ?: return null
            return Sabr(bootstrap.withVideoVariant(variant), variant.contentLengthBytes, owner, variant.mimeType)
        }
    }
}

internal const val RESTRICTED_VIDEO_HEIGHT = 480

internal fun videoQualityForNetwork(quality: Int, metered: Boolean): Int =
    if (quality == 0 && metered) RESTRICTED_VIDEO_HEIGHT else quality

internal fun videoHeightLimit(maxHeight: Int): Int = when {
    maxHeight == 0 -> Int.MAX_VALUE
    maxHeight > 0 -> maxHeight
    else -> 720
}

private fun videoHeights(heights: List<Int>, selected: Int?): List<Int> =
    (heights + listOfNotNull(selected)).filter { it > 0 }.distinct().sortedDescending()

@OptIn(ExperimentalSabrApi::class)
internal fun playerVideoSource(stream: ExtractedStream, owner: PlaybackTransportSession): PlayerVideoSource? {
    if (owner != capturePlaybackTransportSession()) return null
    stream.sabrVideoBootstrap?.let { bootstrap ->
        if (bootstrap.videoId != stream.videoId) return null
        return PlayerVideoSource.Sabr(bootstrap, stream.videoContentLengthBytes, owner, stream.videoMimeType)
    }
    if (stream.sabrBootstrap != null) return null
    val uri = stream.videoUrl?.toUri()?.takeIf { it.scheme == "https" && !it.host.isNullOrBlank() } ?: return null
    return PlayerVideoSource.Direct(
        uri, stream.headers, stream.videoMimeType, owner, stream.videoHeight, stream.availableVideoHeights,
    )
}

// SDK v0.14.0 only accepts the video token on the bootstrap, unlike its audio stream.
@OptIn(ExperimentalSabrApi::class)
internal suspend fun SabrBootstrap.withVideoAttestation(supplier: (suspend () -> ByteArray?)?): SabrBootstrap {
    if (poToken?.isNotEmpty() == true) return this
    val token = supplier?.invoke()?.takeIf { it.isNotEmpty() } ?: return this
    return copy(poToken = token)
}

@UnstableApi
private class VideoLoadPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val error = loadErrorInfo.exception
        if (error is SabrBootstrapExpiredException || error is PlaybackTransportSessionChangedException ||
            error.isPlaybackCancellation()
        ) return C.TIME_UNSET
        return super.getRetryDelayMsFor(loadErrorInfo)
    }
}

/** Builds a video-only source for the player's independent Media3 instance. */
@UnstableApi
@OptIn(ExperimentalSabrApi::class)
internal fun createPlayerVideoMediaSource(source: PlayerVideoSource, meter: VideoThroughput): MediaSource {
    val profile = boundProcessStorageIdentity()
    fun validateSession() {
        if (profile != null && !isCurrentProcessStorageProfile(appContext(), profile)) {
            throw PlaybackTransportSessionChangedException()
        }
        if (source.owner != capturePlaybackTransportSession()) throw PlaybackTransportSessionChangedException()
    }
    Timber.tag("PlayerMusicVideo").d("Preparing video (%s)", source.javaClass.simpleName)
    val item = MediaItem.Builder().setMimeType(source.mimeType)
    return when (source) {
        is PlayerVideoSource.Direct -> {
            val dataSource = remoteMediaDataSourceFactory(source.uri.toString(), source.headers, ::validateSession)
            ProgressiveMediaSource.Factory(meter.measure(dataSource)).createMediaSource(item.setUri(source.uri).build())
        }
        is PlayerVideoSource.Sabr -> {
            val transport = Innertube.extractionTransport()
            val seekHints = SabrSeekHints()
            val factory = DataSource.Factory {
                SabrPlaybackDataSource(
                    contentLength = source.contentLength,
                    video = true,
                    durationMs = source.bootstrap.durationMs,
                    chunksAt = { startMs ->
                        InnerTubeXPlayer.sabrAttempt(
                            transport.httpClient, source.bootstrap, ::validateSession, video = true,
                        ).chunksAt(startMs)
                    },
                    seekTimeMs = seekHints::timeMs,
                )
            }
            val extractors = seekHints.wrap(DefaultExtractorsFactory())
            ProgressiveMediaSource.Factory(meter.measure(factory), extractors)
                .setLoadErrorHandlingPolicy(VideoLoadPolicy())
                .createMediaSource(item.setUri("sabr-video://stream").build())
        }
    }
}
