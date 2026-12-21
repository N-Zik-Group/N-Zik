package app.n_zik.android.playback.services.cache

import java.io.IOException
import java.io.InterruptedIOException

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import timber.log.Timber

import app.n_zik.android.playback.services.sabr.DigestUse
import app.n_zik.android.playback.services.sabr.SabrIntegrity
import app.n_zik.android.playback.services.sabr.expectedSabrDigest
import app.n_zik.android.playback.services.sabr.verifySabrDigest
import app.n_zik.android.playback.services.streaming.PlaybackAudioSourceInfo
import app.n_zik.android.playback.services.streaming.PlaybackRendition
import app.n_zik.android.playback.services.streaming.PlaybackSourceType
import app.n_zik.android.playback.services.streaming.PlaybackTransportKind
import app.n_zik.android.playback.services.streaming.probeCacheEntry
import app.n_zik.android.playback.services.streaming.streamingRendition
import app.n_zik.android.data.downloads.utils.validation.DownloadValidator

/** Verifies coverage against the cache's rendition or legacy Media3 content length. */
@UnstableApi
internal fun Cache.completeStreamingLength(key: String, rendition: PlaybackRendition? = streamingRendition(key)): Long? {
    if (StreamingCacheChanges.isRejected(this, key, rendition?.identity)) return null
    val recordedEnd = ContentMetadata.getContentLength(getContentMetadata(key))
    val length = rendition?.format?.contentLength ?: recordedEnd
    if (recordedEnd in 1L until length) return null
    return length.takeIf { it > 0L && DownloadValidator.hasValidDownload(this, key, it) }
}

@UnstableApi
internal fun Cache.hasCompleteStreamingEntry(key: String): Boolean = completeStreamingLength(key) != null

/** Reads integrity evidence on the data dispatcher and requests missing checks from the service. */
@UnstableApi
internal fun Cache.hasAvailableStreamingEntry(key: String): Boolean {
    return try {
        val rendition = streamingRendition(key)
        if (SabrIntegrity.needsFreshDigest(this, key, rendition?.identity)) {
            return probeCacheEntry(this, key) {
                verifiedCompleteStreamingLength(key, rendition, DigestUse.Availability)
                    ?.takeIf { streamingRendition(key)?.identity == rendition?.identity }
            }
        }
        if (completeStreamingLength(key, rendition) == null) return false
        if (SabrIntegrity.available(this, key, rendition?.identity) == true) return true
        StreamingCacheChanges.requestVerification(this, key)
        false
    } catch (failure: IllegalStateException) {
        Timber.tag("StreamingCacheMembership").d("Cache closed before inspection")
        false
    } catch (failure: IOException) {
        Timber.tag("StreamingCacheMembership").w("Unable to inspect streaming spans")
        false
    }
}

/** Checks the complete stored payload before opening or copying it. */
@UnstableApi
internal fun Cache.verifiedCompleteStreamingLength(
    key: String,
    rendition: PlaybackRendition?,
    use: DigestUse = DigestUse.Verify,
): Long? {
    val length = completeStreamingLength(key, rendition) ?: return null
    if (rendition == null || expectedSabrDigest(rendition.identity) == null) return length
    val spans = StreamingCacheChanges.originalSpans(this, key)
    try {
        if (verifySabrDigest(key, rendition.identity, use)) return length
    } catch (failure: InterruptedIOException) {
        throw failure
    } catch (failure: IOException) {
        Timber.tag("StreamingCacheMembership").w("Unable to read persisted SABR audio")
        return null
    }
    StreamingCacheChanges.reject(this, key, rendition.identity, spans)
    return null
}

internal data class PlaybackCacheCoverage(val songId: String, val identity: String, val length: Long)

internal fun PlaybackAudioSourceInfo.progressiveCacheCoverage(): PlaybackCacheCoverage? {
    if (type != PlaybackSourceType.Stream || streamTransport != PlaybackTransportKind.Progressive) return null
    val identity = storedRepresentation ?: return null
    val length = format?.contentLength?.takeIf { it > 0L } ?: return null
    return PlaybackCacheCoverage(songId, identity, length)
}

@UnstableApi
internal fun Cache.observePlaybackCacheCoverage(
    revisions: Flow<StreamingCacheChanges.Snapshot?>,
    coverage: PlaybackCacheCoverage,
    ownsStorage: () -> Boolean,
): Flow<Long?> = revisions.map { snapshot ->
    if (snapshot == null || !ownsStorage()) null else try {
        synchronized(this) {
            val rendition = streamingRendition(coverage.songId)
            if (rendition?.identity != coverage.identity || rendition.format.contentLength != coverage.length) {
                null
            } else {
                getCachedBytes(coverage.songId, 0L, coverage.length)
                    .coerceAtMost(coverage.length).takeIf { it > 0L }
            }
        }
    } catch (failure: IllegalStateException) {
        Timber.tag("StreamingCacheMembership").d("Streaming cache closed before coverage could be measured")
        null
    }
}.distinctUntilChanged()
