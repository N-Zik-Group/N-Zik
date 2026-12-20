package app.n_zik.android.playback.services.streaming

import androidx.core.net.toUri
import androidx.media3.datasource.DataSpec
import app.n_zik.android.playback.services.download.DownloadStreamFormat
import app.n_zik.android.models.Format
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality

internal data class CachedStreamUrl(
    val url: String,
    val requestHeaders: Map<String, String>,
    val clientName: String,
    val requireBoundedRange: Boolean = false,
    val rangeChunkSizeBytes: Long = 0L,
    val useRangeChunks: Boolean = false,
    val contentLength: Long? = null,
    val downloadFormat: DownloadStreamFormat? = null,
    val playbackRendition: PlaybackRendition? = null,
    val playbackFormat: Format? = null,
    val playbackTransport: PlaybackTransport = PlaybackTransport.Progressive,
    val downloadScope: StreamNetworkScope? = null,
) {
    // Unverified audio can only reopen while it still has the same resolution.
    val playbackIdentity = Any()
}

internal fun DataSpec.withResolvedStream(stream: CachedStreamUrl): DataSpec {
    val resolved =
        withUri(stream.url.toUri())
            .withRequestHeaders(httpRequestHeaders + stream.requestHeaders)
    if ((!stream.requireBoundedRange && !stream.useRangeChunks) || stream.rangeChunkSizeBytes <= 0L) {
        return resolved
    }
    return resolved.buildUpon()
        .setCustomData(BoundedStreamRange(stream.rangeChunkSizeBytes, stream.contentLength))
        .build()
}

internal class StreamUrlCache(
    private val maxEntries: Int = 500,
    private val currentTimeMillis: () -> Long = System::currentTimeMillis,
) {
    private data class Entry(
        val stream: CachedStreamUrl,
        val quality: InnerTubeXAudioQuality,
        val expiresAtMillis: Long,
    )

    private val entries =
        object : LinkedHashMap<String, Entry>(0, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean =
                size > maxEntries
        }
    private val generations = HashMap<String, Long>()
    private var generationClock = 0L
    private var defaultGeneration = 0L

    init {
        require(maxEntries > 0) { "maxEntries must be greater than zero" }
    }

    operator fun get(mediaId: String, quality: InnerTubeXAudioQuality): CachedStreamUrl? =
        synchronized(entries) {
            val entry = entries[mediaId] ?: return@synchronized null
            if (entry.expiresAtMillis <= currentTimeMillis()) {
                entries.remove(mediaId)
                advanceGeneration(mediaId)
                return@synchronized null
            }
            // A resolved URL is only reusable for the quality it was resolved with:
            // reusing it for another quality would silently download the wrong bitrate.
            if (entry.quality != quality) return@synchronized null
            entry.stream
        }

    fun matchingRendition(mediaId: String, identity: String): PlaybackRendition? =
        synchronized(entries) {
            entries[mediaId]?.stream?.playbackRendition?.takeIf { it.identity == identity }
        }

    fun clientName(mediaId: String): String? =
        synchronized(entries) { entries[mediaId]?.stream?.clientName }

    fun generation(mediaId: String): Long =
        synchronized(entries) { generations[mediaId] ?: defaultGeneration }

    fun put(
        mediaId: String,
        url: String,
        requestHeaders: Map<String, String>,
        clientName: String,
        expiresInSeconds: Int,
        requireBoundedRange: Boolean = false,
        rangeChunkSizeBytes: Long = 0L,
        useRangeChunks: Boolean = false,
        contentLength: Long? = null,
        quality: InnerTubeXAudioQuality,
        expectedGeneration: Long = generation(mediaId),
        downloadFormat: DownloadStreamFormat? = null,
        playbackRendition: PlaybackRendition? = null,
    ): Boolean = put(
        mediaId = mediaId,
        stream = CachedStreamUrl(
            url = url,
            requestHeaders = requestHeaders.toMap(),
            clientName = clientName,
            requireBoundedRange = requireBoundedRange,
            rangeChunkSizeBytes = rangeChunkSizeBytes,
            useRangeChunks = useRangeChunks,
            contentLength = contentLength,
            downloadFormat = downloadFormat,
            playbackRendition = playbackRendition,
        ),
        quality = quality,
        expiresInSeconds = expiresInSeconds,
        expectedGeneration = expectedGeneration,
    )

    fun put(
        mediaId: String,
        stream: CachedStreamUrl,
        quality: InnerTubeXAudioQuality,
        expiresInSeconds: Int,
        expectedGeneration: Long,
    ): Boolean {
        val now = currentTimeMillis()
        val ttlMillis = expiresInSeconds.coerceAtLeast(0).toLong() * 1_000L
        val expiresAtMillis =
            runCatching { Math.addExact(now, ttlMillis) }
                .getOrDefault(Long.MAX_VALUE)

        synchronized(entries) {
            if ((generations[mediaId] ?: defaultGeneration) != expectedGeneration) return false
            entries[mediaId] = Entry(stream, quality, expiresAtMillis)
            return true
        }
    }

    fun invalidate(mediaId: String) {
        synchronized(entries) {
            entries.remove(mediaId)
            advanceGeneration(mediaId)
        }
    }

    fun invalidateIfCurrent(mediaId: String, stream: CachedStreamUrl): Boolean = synchronized(entries) {
        if (entries[mediaId]?.stream !== stream) return@synchronized false
        entries.remove(mediaId)
        advanceGeneration(mediaId)
        true
    }

    fun clear() {
        synchronized(entries) {
            entries.clear()
            generations.clear()
            // A clear invalidates in-flight resolutions even for IDs with no entry yet.
            defaultGeneration = ++generationClock
        }
    }

    private fun advanceGeneration(mediaId: String) {
        generations[mediaId] = ++generationClock
    }
}
