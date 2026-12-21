package app.n_zik.android.playback.services.download

import java.io.Closeable
import java.io.IOException

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import timber.log.Timber

import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.cache.verifiedCompleteStreamingLength
import app.n_zik.android.playback.services.engine.isFatalCustomException
import app.n_zik.android.playback.services.engine.isPlaybackCancellation
import app.n_zik.android.playback.services.streaming.PlaybackRendition
import app.n_zik.android.playback.services.streaming.selectWithCacheReader
import app.n_zik.android.playback.services.streaming.streamingRendition
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.ReadOnlyProfileCache
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile

@UnstableApi
internal object DownloadCachePromotion {
    private class BoundCache(val owner: ProfileStorageIdentity, val cache: Cache)
    private val current = MutableStateFlow<BoundCache?>(null)

    fun bind(owner: ProfileStorageIdentity, cache: Cache): Closeable {
        val slot = BoundCache(owner, cache)
        current.value = slot
        return Closeable { current.compareAndSet(slot, null) }
    }

    fun select(
        context: Context,
        songId: String,
        quality: String,
        expectedRepresentation: String?,
        beforeOpen: () -> Unit,
        onOpened: (PlaybackRendition) -> Unit,
    ): DataSource? {
        val slot = current.value ?: return null
        return try {
            selectPromotionSource(slot.cache, songId, quality, expectedRepresentation, beforeOpen, onOpened) {
                current.value === slot && isCurrentProcessStorageProfile(context, slot.owner)
            }
        } catch (_: IllegalStateException) {
            // The service can release SimpleCache while a download is resolving.
            Timber.tag("DownloadCachePromotion").d("Streaming cache closed before promotion")
            null
        }
    }

    suspend fun withOfflineSource(
        context: Context,
        songId: String,
        quality: String,
        copy: suspend (DataSource, PlaybackRendition, () -> Boolean) -> Boolean,
    ): Boolean {
        val slot = current.value ?: return false
        fun ownsSource(): Boolean = current.value === slot && isCurrentProcessStorageProfile(context, slot.owner)
        if (!ownsSource()) return false
        var rendition: PlaybackRendition? = null
        val source = selectPromotionSource(
            slot.cache, songId, quality, onOpened = { rendition = it }, isCurrent = { current.value === slot },
        ) ?: return false
        try {
            val length = source.open(DataSpec.Builder().setUri(Uri.EMPTY).setKey(songId).build())
            val selected = rendition?.takeIf { it.format.contentLength == length } ?: return false
            return copy(source, selected, ::ownsSource)
        } finally {
            try {
                source.close()
            } catch (error: IOException) {
                Timber.tag("DownloadCachePromotion").w(error, "Unable to close the offline promotion reader")
            }
        }
    }

    suspend fun removeDownloadedCopyWhenIdle(
        context: Context,
        songId: String,
        isDownloadCurrent: () -> Boolean,
        evictIfVerified: suspend (() -> Boolean) -> Boolean,
    ): Boolean {
        val slot = current.first { it != null || !isDownloadCurrent() } ?: return false
        if (slot.cache is ReadOnlyProfileCache || !isCurrentProcessStorageProfile(context, slot.owner)) return false
        return removeRedundantStreamingCopyWhenIdle(
            slot.cache, songId,
            isCurrent = { current.value === slot && isDownloadCurrent() },
            evictIfVerified = { evict ->
                evictIfVerified { isCurrentProcessStorageProfile(context, slot.owner) && evict() }
            },
        )
    }
}

@UnstableApi
internal suspend fun removeRedundantStreamingCopyWhenIdle(
    cache: Cache,
    songId: String,
    isCurrent: () -> Boolean,
    evictIfVerified: suspend (() -> Boolean) -> Boolean,
): Boolean {
    val reservation = StreamingCacheReaders.reserveIdleWhenAvailable(cache, songId, isCurrent) ?: return false
    reservation.use {
        if (!isCurrent()) return false
        if (cache.getCachedSpans(songId).isEmpty()) return true
        return evictIfVerified evict@{
            if (!isCurrent()) return@evict false
            cache.removeResource(songId)
            true
        }
    }
}

@UnstableApi
internal fun selectPromotionSource(
    cache: Cache,
    songId: String,
    quality: String,
    expectedRepresentation: String? = null,
    beforeOpen: () -> Unit = {},
    onOpened: (PlaybackRendition) -> Unit,
    isCurrent: () -> Boolean,
): DataSource? {
    if (!isCurrent()) return null
    return selectWithCacheReader(cache, songId) { lease ->
        val rendition = cache.streamingRendition(songId)?.takeIf {
            it.quality == quality && it.format.itag?.let { tag -> tag > 0 } == true &&
                it.format.mimeType?.startsWith("audio/") == true && (it.format.lastModified ?: 0L) > 0L &&
                (expectedRepresentation == null || it.identity == expectedRepresentation)
        } ?: return@selectWithCacheReader null
        val length = cache.verifiedCompleteStreamingLength(songId, rendition) ?: return@selectWithCacheReader null
        val source = CacheDataSource.Factory().setCache(cache).setCacheWriteDataSinkFactory(null).createDataSource()
        object : DataSource by source {
            override fun open(dataSpec: DataSpec): Long = whileCurrent {
                beforeOpen()
                val remaining = length - dataSpec.position
                if (remaining <= 0L) throw IOException("The cached audio range is unavailable")
                val count = if (dataSpec.length == C.LENGTH_UNSET.toLong()) remaining else minOf(remaining, dataSpec.length)
                source.open(dataSpec.buildUpon().setKey(songId).setLength(count).build()).also {
                    if (!isCurrent()) throw IOException("The streaming cache profile changed")
                    onOpened(rendition)
                }
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = whileCurrent {
                source.read(buffer, offset, length)
            }

            override fun close() {
                try {
                    source.close()
                } finally {
                    lease.close()
                }
            }

            private inline fun <T> whileCurrent(action: () -> T): T {
                if (!isCurrent()) throw IOException("The streaming cache profile changed")
                return try {
                    action()
                } catch (failure: IllegalStateException) {
                    if (isCurrent()) throw failure
                    throw IOException("The streaming cache closed during promotion", failure)
                }
            }
        }
    }
}

@UnstableApi
internal class DownloadAlternateDataSource(
    private val network: DataSource,
    private val checkOwner: () -> Unit,
    private val canFallBack: () -> Boolean,
    private val select: () -> DataSource?,
) : DataSource {
    private val listeners = mutableListOf<TransferListener>()
    private var active: DataSource? = null

    override fun open(dataSpec: DataSpec): Long {
        checkOwner()
        val alternate = select()
        if (alternate != null) {
            active = alternate
            listeners.forEach(alternate::addTransferListener)
            try {
                return alternate.open(dataSpec)
            } catch (failure: IOException) {
                try {
                    close()
                } catch (closeFailure: Exception) {
                    failure.addSuppressed(closeFailure)
                }
                if (!canFallBack() || failure.isFatalCustomException() || failure.isPlaybackCancellation() ||
                    Thread.currentThread().isInterrupted
                ) throw failure
                Timber.tag("DownloadCachePromotion").d("Cached audio unavailable at open; retrying upstream")
            }
        }
        checkOwner()
        active = network
        return network.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        checkOwner()
        return checkNotNull(active).read(buffer, offset, length)
    }

    override fun getUri(): Uri? = active?.uri
    override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders.orEmpty()

    override fun addTransferListener(transferListener: TransferListener) {
        listeners.add(transferListener)
        network.addTransferListener(transferListener)
        if (active !== network) active?.addTransferListener(transferListener)
    }

    override fun close() {
        val source = active ?: return
        active = null
        source.close()
    }
}
