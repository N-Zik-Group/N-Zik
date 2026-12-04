package app.n_zik.android.playback.services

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
import app.n_zik.android.download.utils.DownloadValidator
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.download.utils.cacheKey
import app.n_zik.android.enums.AudioQualityFormat
import app.n_zik.android.models.Format
import java.io.Closeable

private const val STREAM_REPRESENTATION = "nzik_stream_representation"
private const val STREAM_QUALITY = "nzik_stream_quality"
private const val STREAM_BITRATE = "nzik_stream_bitrate"
private const val STREAM_SAMPLE_RATE = "nzik_stream_sample_rate"

internal data class PlaybackRendition(val identity: String, val quality: String, val format: Format)

internal data class PlaybackAudioSourceInfo(
    val cacheKey: String,
    val downloaded: Boolean,
    val format: Format?,
    val usesCache: Boolean = true,
)

private val playbackAudioSources = object : LinkedHashMap<String, PlaybackAudioSourceInfo>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PlaybackAudioSourceInfo>): Boolean =
        size > 100
}
private var currentPlaybackSongId: String? = null

internal fun markCurrentPlaybackSong(songId: String?) {
    synchronized(playbackAudioSources) { currentPlaybackSongId = songId }
}

internal fun isCurrentPlaybackCacheKey(key: String): Boolean = synchronized(playbackAudioSources) {
    val source = currentPlaybackSongId?.let(playbackAudioSources::get)
    source?.downloaded == true && source.cacheKey == key
}

internal fun playbackAudioSourceInfo(songId: String): PlaybackAudioSourceInfo? =
    synchronized(playbackAudioSources) { playbackAudioSources[songId] }

internal fun recordPlaybackAudioSource(songId: String, source: PlaybackAudioSourceInfo) {
    synchronized(playbackAudioSources) { playbackAudioSources[songId] = source }
}

@UnstableApi
internal fun completedDownload(songId: String): Download? =
    MyDownloadHelper.downloads.value[songId]?.takeIf { it.state == Download.STATE_COMPLETED }

@UnstableApi
internal fun Cache.playbackDownloadLength(download: Download): Long? {
    val key = download.request.cacheKey
    val length = download.contentLength.takeIf { it > 0L }
        ?: ContentMetadata.getContentLength(getContentMetadata(key)).takeIf { it > 0L }
        ?: return null
    return length.takeIf { DownloadValidator.hasValidDownload(this, key, it) }
}

@UnstableApi
internal fun Cache.playbackDownloadFormat(songId: String, key: String, length: Long): Format? =
    getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
        ?.let { formatFromRepresentation(songId, it) }
        ?.takeIf { it.contentLength == length }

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
            sampleRate = metadata.get(STREAM_SAMPLE_RATE, 0L).takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt(),
        ),
    )
}

@UnstableApi
internal fun Cache.storeStreamingRendition(songId: String, rendition: PlaybackRendition) {
    applyContentMetadataMutations(
        songId,
        ContentMetadataMutations()
            .set(STREAM_REPRESENTATION, rendition.identity)
            .set(STREAM_QUALITY, rendition.quality)
            .set(STREAM_BITRATE, rendition.format.bitrate ?: 0L)
            .set(STREAM_SAMPLE_RATE, rendition.format.sampleRate?.toLong() ?: 0L),
    )
}

internal fun formatFromRepresentation(songId: String, representation: String): Format? {
    val fields = representation.split('|')
    if (fields.size != 4) return null
    val itag = fields[0].toIntOrNull() ?: return null
    val length = fields[2].toLongOrNull()?.takeIf { it > 0L } ?: return null
    return Format(
        songId = songId,
        itag = itag,
        mimeType = fields[1],
        contentLength = length,
        lastModified = fields[3].toLongOrNull(),
        codecs = fields[1].substringAfter("codecs=", "").trim('"').takeIf(String::isNotEmpty),
    )
}

@UnstableApi
internal class PlaybackAudioSource(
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
        opened.info?.let { recordPlaybackAudioSource(opened.songId, it) }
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
