package app.n_zik.android.playback.services

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrVideoStream
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart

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

/** Auto mirrors audio streaming. A manual selection wins even on a metered network. */
internal fun videoQualityForNetwork(quality: Int, metered: Boolean): Int =
    if (quality == 0 && metered) 144 else quality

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

/** Builds a video-only source for the player's independent Media3 instance. */
@UnstableApi
@OptIn(ExperimentalSabrApi::class)
internal fun createPlayerVideoMediaSource(source: PlayerVideoSource): MediaSource {
    val item = MediaItem.Builder().setMimeType(source.mimeType)
    return when (source) {
        is PlayerVideoSource.Direct -> {
            val dataSource = DefaultHttpDataSource.Factory().setDefaultRequestProperties(source.headers)
            ProgressiveMediaSource.Factory(dataSource).createMediaSource(item.setUri(source.uri).build())
        }
        is PlayerVideoSource.Sabr -> {
            val transport = Innertube.extractionTransport()
            val seekHints = SabrSeekHints()
            fun validateSession() {
                if (source.owner != capturePlaybackTransportSession()) throw PlaybackTransportSessionChangedException()
            }
            val factory = DataSource.Factory {
                SabrPlaybackDataSource(
                    contentLength = source.contentLength,
                    video = true,
                    durationMs = source.bootstrap.durationMs,
                    chunksAt = { startMs ->
                        SabrVideoStream(
                            httpClient = transport.httpClient,
                            bootstrap = source.bootstrap,
                            initialPlayerTimeMs = startMs,
                        ).chunks().onStart { validateSession() }.onEach { validateSession() }
                    },
                    seekTimeMs = seekHints::timeMs,
                )
            }
            val extractors = seekHints.wrap(DefaultExtractorsFactory())
            ProgressiveMediaSource.Factory(factory, extractors)
                .createMediaSource(item.setUri("sabr-video://stream").build())
        }
    }
}
