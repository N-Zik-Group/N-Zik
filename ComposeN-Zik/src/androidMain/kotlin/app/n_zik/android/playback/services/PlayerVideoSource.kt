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

    class Direct(
        val uri: Uri,
        val headers: Map<String, String>,
        override val mimeType: String?,
    ) : PlayerVideoSource

    class Sabr(
        val bootstrap: SabrBootstrap,
        val contentLength: Long?,
        val owner: PlaybackTransportSession,
        override val mimeType: String?,
    ) : PlayerVideoSource
}

@OptIn(ExperimentalSabrApi::class)
internal fun playerVideoSource(stream: ExtractedStream, owner: PlaybackTransportSession): PlayerVideoSource? {
    if (owner != capturePlaybackTransportSession()) return null
    stream.sabrVideoBootstrap?.let { bootstrap ->
        return PlayerVideoSource.Sabr(bootstrap, stream.videoContentLengthBytes, owner, stream.videoMimeType)
    }
    if (stream.sabrBootstrap != null) return null
    val uri = stream.videoUrl?.toUri()?.takeIf { it.scheme == "https" && !it.host.isNullOrBlank() } ?: return null
    return PlayerVideoSource.Direct(uri, stream.headers, stream.videoMimeType)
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
