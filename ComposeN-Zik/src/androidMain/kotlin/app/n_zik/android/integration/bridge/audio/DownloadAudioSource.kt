package app.n_zik.android.integration.bridge.audio

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.sabr.matchesSabrDigest
import app.n_zik.android.playback.services.streaming.playbackDownloadLength
import java.io.Closeable
import java.io.IOException

/** A media3 [DataSource] already opened, as one upstream request. */
@OptIn(UnstableApi::class)
private class DataSourceConnection(private val source: DataSource) : UpstreamConnection {
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val read = source.read(buffer, offset, length)
        return if (read == C.RESULT_END_OF_INPUT) -1 else read
    }

    override fun close() = source.close()
}

@OptIn(UnstableApi::class)
internal fun DataSource.openConnection(spec: DataSpec): UpstreamConnection {
    try {
        open(spec)
    } catch (e: Exception) {
        runCatching { close() }
        throw e
    }
    return DataSourceConnection(this)
}

/** A completed download bound to one physical cache key for all of its byte ranges. */
@OptIn(UnstableApi::class)
internal class DownloadAudioSource private constructor(
    private val cache: Cache,
    private val key: String,
    private val uri: Uri,
    private val factory: DataSource.Factory,
    override val length: Long,
    override val contentType: String,
) : AudioByteSource {
    fun isAvailable(): Boolean = cache.isCached(key, 0, length)

    fun pinUntilRetirement(): Closeable {
        val pin = StreamingCacheReaders.pinUntilRetirement(cache, key)
        try {
            if (!isAvailable()) throw IOException("The completed download is no longer available")
            return pin
        } catch (failure: Throwable) {
            pin.close()
            throw failure
        }
    }

    override suspend fun openStream(position: Long, length: Long): AudioStream =
        openDownloadRange(cache, key, uri, factory, position, length)

    companion object {
        suspend fun open(
            cache: Cache,
            download: Download,
            uri: Uri,
            declaredMimeType: suspend () -> String?,
            factory: DataSource.Factory = CacheDataSource.Factory().setCache(cache).setCacheWriteDataSinkFactory(null),
        ): DownloadAudioSource? {
            val length = cache.playbackDownloadLength(download) ?: return null
            val key = download.request.cacheKey
            if (!cache.matchesSabrDigest(key)) return null
            val head = openDownloadRange(cache, key, uri, factory, 0, minOf(SNIFF_BYTES.toLong(), length))
                .use { it.readFully() }
            // The stored format may describe a later stream at another quality.
            val type = AudioTypes.sniff(head) ?: AudioTypes.resolve(declaredMimeType(), null)
            return DownloadAudioSource(cache, key, uri, factory, length, type)
        }
    }
}

@OptIn(UnstableApi::class)
private fun openDownloadRange(
    cache: Cache,
    key: String,
    uri: Uri,
    factory: DataSource.Factory,
    position: Long,
    length: Long,
): AudioStream {
    // Keep the key across every inner connection, including the gaps between cache spans.
    val lease = StreamingCacheReaders.acquire(cache, key)
    val stream = try {
        SequentialStream(position, length) { start, remaining ->
            val spec = DataSpec.Builder().setUri(uri).setKey(key).setPosition(start).setLength(remaining).build()
            factory.createDataSource().openConnection(spec)
        }
    } catch (failure: Throwable) {
        lease.close()
        throw failure
    }
    return object : AudioStream by stream {
        override fun close() {
            try {
                stream.close()
            } finally {
                lease.close()
            }
        }
    }
}
