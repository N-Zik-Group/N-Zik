package app.n_zik.android.playback.services.streaming

import java.io.Closeable
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.engine.expiredUrlResponseCode
import app.n_zik.android.playback.services.engine.isFatalCustomException
import app.n_zik.android.playback.services.engine.isPlaybackCancellation
import app.n_zik.android.playback.services.sabr.SabrIntegrity
import app.n_zik.android.data.downloads.submission.DOWNLOAD_AUDIO_CHANNELS_KEY
import app.n_zik.android.data.downloads.submission.DOWNLOAD_BITRATE_KEY
import app.n_zik.android.data.downloads.submission.DOWNLOAD_FORMAT_REPRESENTATION_KEY
import app.n_zik.android.data.downloads.submission.DOWNLOAD_LOUDNESS_KEY
import app.n_zik.android.data.downloads.submission.DOWNLOAD_PERCEPTUAL_LOUDNESS_KEY
import app.n_zik.android.data.downloads.submission.DOWNLOAD_SAMPLE_RATE_KEY
import app.n_zik.android.data.downloads.validation.DownloadValidator
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.submission.cacheKey
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.models.Format

private const val STREAM_REPRESENTATION = "nzik_stream_representation"
private const val STREAM_QUALITY = "nzik_stream_quality"
private const val STREAM_BITRATE = "nzik_stream_bitrate"
private const val STREAM_SAMPLE_RATE = "nzik_stream_sample_rate"
private const val STREAM_AUDIO_CHANNELS = "nzik_stream_audio_channels"
private const val STREAM_LOUDNESS = "nzik_stream_loudness"
private const val STREAM_PERCEPTUAL_LOUDNESS = "nzik_stream_perceptual_loudness"

internal data class PlaybackRendition(val identity: String, val quality: String, val format: Format)

internal enum class PlaybackSourceType { Stream, Cached, Downloaded, OnDevice }

internal data class PlaybackAudioSourceInfo(
    val songId: String,
    val type: PlaybackSourceType,
    val format: Format? = null,
    val streamClient: String? = null,
    val downloadCacheKey: String? = null,
    val streamTransport: PlaybackTransportKind? = null,
    val storedRepresentation: String? = null,
    val bitDepth: Int? = null,
    val sourceMime: String? = null,
    val localDurationMs: Long? = null,
)

@UnstableApi
internal fun completedDownload(songId: String): Download? =
    MyDownloadHelper.downloads.value[songId]?.takeIf { it.state == Download.STATE_COMPLETED }

@UnstableApi
internal fun Cache.playbackDownloadLength(download: Download): Long? {
    val key = download.request.cacheKey
    val expected = DownloadValidator.expectedDownloadLength(this, download) ?: run {
        if (download.state == Download.STATE_COMPLETED &&
            DownloadValidator.validatedDownloadLength(this, key, download.contentLength) == null
        ) SabrIntegrity.reportMissingDownload(this, key)
        return null
    }
    val verified = DownloadValidator.validatedDownloadLength(this, key, expected)
    if (verified == null && download.state == Download.STATE_COMPLETED) SabrIntegrity.reportMissingDownload(this, key)
    return verified
}

@UnstableApi
internal fun Cache.playbackDownloadFormat(songId: String, key: String, length: Long): Format? {
    val metadata = getContentMetadata(key)
    val identity = metadata.get(DOWNLOAD_REPRESENTATION_KEY, null as String?) ?: return null
    val known = formatFromRepresentation(songId, identity)?.takeIf { it.contentLength == length } ?: return null
    if (metadata.get(DOWNLOAD_FORMAT_REPRESENTATION_KEY, null as String?) != identity) return known
    return known.copy(
        bitrate = metadata.get(DOWNLOAD_BITRATE_KEY, 0L).takeIf { it > 0 },
        sampleRate = metadata.positiveInt(DOWNLOAD_SAMPLE_RATE_KEY),
        audioChannels = metadata.positiveInt(DOWNLOAD_AUDIO_CHANNELS_KEY),
        loudnessDb = metadata.get(DOWNLOAD_LOUDNESS_KEY, null as String?)?.toFloatOrNull(),
        perceptualLoudnessDb = metadata.get(DOWNLOAD_PERCEPTUAL_LOUDNESS_KEY, null as String?)?.toFloatOrNull(),
    )
}

private fun ContentMetadata.positiveInt(key: String): Int? =
    get(key, 0L).takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt()

@UnstableApi
internal fun Cache.streamingRendition(songId: String): PlaybackRendition? {
    val metadata = getContentMetadata(songId)
    val identity = metadata.get(STREAM_REPRESENTATION, null as String?) ?: return null
    val quality = metadata.get(STREAM_QUALITY, null as String?) ?: return null
    val format = formatFromRepresentation(songId, identity) ?: return null
    return PlaybackRendition(
        identity,
        quality,
        format.copy(
            bitrate = metadata.get(STREAM_BITRATE, 0L).takeIf { it > 0 },
            sampleRate = metadata.positiveInt(STREAM_SAMPLE_RATE),
            audioChannels = metadata.positiveInt(STREAM_AUDIO_CHANNELS),
            loudnessDb = metadata.get(STREAM_LOUDNESS, null as String?)?.toFloatOrNull(),
            perceptualLoudnessDb = metadata.get(STREAM_PERCEPTUAL_LOUDNESS, null as String?)?.toFloatOrNull(),
        ),
    )
}

@UnstableApi
internal fun Cache.storeStreamingRendition(songId: String, rendition: PlaybackRendition) {
    val previous = streamingRendition(songId)?.takeIf { it.identity == rendition.identity }?.format
    val known = rendition.format
    applyContentMetadataMutations(
        songId,
        ContentMetadataMutations()
            .set(STREAM_REPRESENTATION, rendition.identity)
            .set(STREAM_QUALITY, rendition.quality)
            .set(STREAM_BITRATE, known.bitrate ?: previous?.bitrate ?: 0L)
            .set(STREAM_SAMPLE_RATE, (known.sampleRate ?: previous?.sampleRate ?: 0).toLong())
            .set(STREAM_AUDIO_CHANNELS, (known.audioChannels ?: previous?.audioChannels ?: 0).toLong())
            .set(STREAM_LOUDNESS, (known.loudnessDb ?: previous?.loudnessDb)?.toString().orEmpty())
            .set(STREAM_PERCEPTUAL_LOUDNESS, (known.perceptualLoudnessDb ?: previous?.perceptualLoudnessDb)?.toString().orEmpty()),
    )
}

internal fun formatFromRepresentation(songId: String, representation: String): Format? {
    val fields = representation.split('|')
    if (fields.size != 4) return null
    val itag = fields[0].toIntOrNull() ?: return null
    val length = fields[2].toLongOrNull()?.takeIf { it > 0L } ?: return null
    val revision = fields[3]
    val providerRevision = if (revision.startsWith("sabr:")) {
        revision.removePrefix("sabr:").substringBefore(':').toLongOrNull()
    } else revision.toLongOrNull()
    return Format(
        songId = songId,
        itag = itag,
        mimeType = fields[1],
        contentLength = length,
        lastModified = providerRevision,
        codecs = fields[1].substringAfter("codecs=", "").trim('"').takeIf(String::isNotEmpty),
    )
}

@UnstableApi
internal class PlaybackAudioSource(
    private val onOpened: (PlaybackAudioSourceInfo) -> Unit = {},
    private val select: (DataSpec, Pin?) -> Selection,
) : DataSource {
    data class Quality(val preference: AudioQualityFormat, val metered: Boolean)
    data class Pin(val identity: Any, val quality: Quality?)
    data class Selection(
        val source: DataSource,
        val spec: DataSpec,
        val songId: String,
        val identity: Any,
        val lease: Closeable? = null,
        val info: PlaybackAudioSourceInfo? = null,
        val quality: Quality? = null,
        val onUrlRejected: ((Int) -> Unit)? = null,
        val completeCacheFallback: (() -> Selection?)? = null,
        val onFullRenditionRead: (() -> Unit)? = null,
        val renditionLength: Long? = null,
    )

    private val listeners = mutableListOf<TransferListener>()
    private var active: Selection? = null
    private var previousSong: String? = null
    private var previous: Pin? = null
    private var bytesRead = 0L
    private var previousSource: PlaybackAudioSourceInfo? = null

    override fun open(dataSpec: DataSpec): Long {
        val songId = dataSpec.key ?: dataSpec.uri.toString().substringAfter("watch?v=")
        val pinned = previous.takeIf { songId == previousSong }
        val selected = select(dataSpec, pinned)
        val length = try {
            openSelection(selected, pinned)
        } catch (failure: Exception) {
            val responseCode = failure.expiredUrlResponseCode() ?: throw failure
            selected.onUrlRejected?.invoke(responseCode)
            if (pinned == null && dataSpec.position != 0L) throw failure
            try {
                val fallback = selected.completeCacheFallback?.invoke() ?: throw failure
                openSelection(fallback, pinned)
            } catch (fallbackFailure: Exception) {
                if (fallbackFailure.isFatalCustomException() || fallbackFailure.isPlaybackCancellation()) throw fallbackFailure
                if (fallbackFailure !== failure) failure.addSuppressed(fallbackFailure)
                throw failure
            }
        }
        val opened = checkNotNull(active)
        previousSong = songId
        previous = Pin(opened.identity, opened.quality)
        bytesRead = 0L
        opened.info?.let { info ->
            val totalLength = if (opened.spec.length == C.LENGTH_UNSET.toLong() && length > 0) {
                opened.spec.position + length
            } else null
            val previousFormat = previousSource?.takeIf { pinned != null && it.type == info.type }?.format
            val resolved = when (info.type) {
                PlaybackSourceType.OnDevice -> Format(info.songId, contentLength = totalLength ?: previousFormat?.contentLength)
                PlaybackSourceType.Downloaded -> info.format?.copy(
                    downloadQuality = info.format.downloadQuality ?: previousFormat?.downloadQuality,
                )
                else -> info.format
            }
            val source = info.copy(format = resolved)
            previousSource = source
            onOpened(source)
        }
        return length
    }

    private fun openSelection(selected: Selection, pinned: Pin?): Long {
        active = selected
        try {
            if (pinned != null && selected.identity != pinned.identity) throw PlaybackRepresentationChangedException()
            listeners.forEach(selected.source::addTransferListener)
            return selected.source.open(selected.spec)
        } catch (failure: Throwable) {
            try {
                close()
            } catch (closeFailure: Throwable) {
                if (closeFailure !== failure) failure.addSuppressed(closeFailure)
            }
            throw failure
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val opened = checkNotNull(active)
        val count = try {
            opened.source.read(buffer, offset, length)
        } catch (failure: Exception) {
            failure.expiredUrlResponseCode()?.let { opened.onUrlRejected?.invoke(it) }
            throw failure
        }
        if (opened.onFullRenditionRead != null && opened.spec.position == 0L &&
            opened.spec.length == C.LENGTH_UNSET.toLong()
        ) {
            if (count > 0) bytesRead += count
            if (count == C.RESULT_END_OF_INPUT && bytesRead == opened.renditionLength) {
                opened.onFullRenditionRead.invoke()
                bytesRead = 0L
            }
        }
        return count
    }

    override fun getUri(): Uri? = active?.source?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active?.source?.responseHeaders.orEmpty()

    override fun addTransferListener(transferListener: TransferListener) {
        listeners.add(transferListener)
        active?.source?.addTransferListener(transferListener)
    }

    override fun close() {
        val selection = active ?: return
        active = null
        try {
            selection.source.close()
        } finally {
            selection.lease?.close()
        }
    }
}
