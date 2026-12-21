package app.n_zik.android.data.downloads.utils.cache

import java.util.concurrent.ConcurrentHashMap
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadIndex
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.validation.DownloadValidator
import app.n_zik.android.data.downloads.utils.offline.OFFLINE_DOWNLOAD_STAGE_KEY
import app.n_zik.android.data.downloads.utils.notifications.hasNotificationCancellation
import app.n_zik.android.data.downloads.utils.validation.matchesCompletedAttempt
import app.n_zik.android.data.downloads.utils.offline.removeUnreferencedDownloadKey
import app.n_zik.android.data.downloads.utils.startup.hasOwnedAttemptKey
import app.n_zik.android.data.downloads.utils.submission.OFFLINE_DOWNLOAD_RETIRED_KEY
import app.n_zik.android.data.downloads.utils.submission.RETIRED_DOWNLOAD_KEY
import app.n_zik.android.data.downloads.utils.submission.UNCERTAIN_DOWNLOAD_OWNER
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.sabr.verifySabrDigest
import app.n_zik.android.playback.services.streaming.formatFromRepresentation

@UnstableApi
internal fun Cache.uncertainOwner(key: String): String? =
    getContentMetadata(key).get(UNCERTAIN_DOWNLOAD_OWNER, null as String?)?.takeIf(String::isNotBlank)

@UnstableApi
internal fun Cache.removeConfirmedCopy(
    index: DownloadIndex,
    key: String,
    id: String,
    filesMatch: () -> Boolean,
    stillConfirmed: () -> Boolean,
): Boolean {
    val reservation = StreamingCacheReaders.reserveRetiredIdle(this, key) ?: return false
    return reservation.use {
        if (!filesMatch()) return@use false
        var approved = false
        removeUnreferencedDownloadKey(index, key) {
            approved = stillConfirmed() && uncertainOwner(key) == id
            approved
        }
        approved
    }
}

@UnstableApi
internal fun recoverAbandonedDownloads(
    context: Context,
    owner: ProfileDownloadCommands,
    index: DownloadIndex,
    cache: Cache,
    scope: CoroutineScope,
    isCurrentPlaybackCacheKey: (String) -> Boolean,
    uncertainCopies: UncertainDownloadCopies,
) {
    for (key in cache.keys) {
        val metadata = cache.getContentMetadata(key)
        val songId = metadata.get(UNCERTAIN_DOWNLOAD_OWNER, null as String?)
        if (songId != null) {
            uncertainCopies.track(owner.owner, songId, key)
            uncertainCopies.checkReplacement(context, owner, index, cache, scope, songId, isCurrentPlaybackCacheKey)
        } else if (metadata.get(RETIRED_DOWNLOAD_KEY, 0L) == 1L ||
            metadata.get(OFFLINE_DOWNLOAD_RETIRED_KEY, 0L) == 1L ||
            metadata.get(OFFLINE_DOWNLOAD_STAGE_KEY, 0L) == 1L
        ) {
            scope.launch { removeRetiredDownloadKey(context, owner, index, cache, key, isCurrentPlaybackCacheKey) }
        }
    }
}

@UnstableApi
internal suspend fun removeRetiredDownloadKey(
    context: Context,
    owner: ProfileDownloadCommands,
    index: DownloadIndex,
    cache: Cache,
    key: String,
    isCurrentPlaybackCacheKey: (String) -> Boolean,
    requiredOwner: String? = null,
) {
    while (owner == ProfileDownloadCommands.capture(context)) {
        if (isCurrentPlaybackCacheKey(key)) {
            delay(1_000L)
            continue
        }
        val reservation = StreamingCacheReaders.reserveRetiredIdle(cache, key)
        if (reservation == null) {
            delay(1_000L)
            continue
        }
        reservation.use {
            cache.removeUnreferencedDownloadKey(index, key) {
                val songId = cache.getContentMetadata(key).get(UNCERTAIN_DOWNLOAD_OWNER, null as String?)
                (requiredOwner == null || requiredOwner == songId) &&
                    (songId == null || cache.hasVerifiedReplacement(index, songId, key)) &&
                    !isCurrentPlaybackCacheKey(key) && owner == ProfileDownloadCommands.capture(context)
            }
        }
        return
    }
}

@UnstableApi
private fun Cache.hasVerifiedReplacement(index: DownloadIndex, id: String, previousKey: String): Boolean {
    val current = index.getDownload(id) ?: return false
    val key = current.request.cacheKey
    if (current.state != Download.STATE_COMPLETED || current.hasNotificationCancellation() ||
        key == previousKey || !current.request.hasOwnedAttemptKey()
    ) return false
    val length = DownloadValidator.expectedDownloadLength(this, current) ?: return false
    val representation = getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
    if (representation != null && formatFromRepresentation(id, representation)?.contentLength != length) return false
    return DownloadValidator.hasValidDownload(this, key, length) && verifySabrDigest(key, representation) &&
        getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?) == representation &&
        index.getDownload(id).matchesCompletedAttempt(current)
}

/** The cache marker survives process death. This lookup avoids rescanning all keys on every completion. */
@UnstableApi
internal class UncertainDownloadCopies {
    private val pending = mutableMapOf<Pair<ProfileStorageIdentity, String>, MutableSet<String>>()
    internal val pendingTrackCount get() = synchronized(pending) { pending.size }

    fun track(storage: ProfileStorageIdentity, id: String, key: String) {
        synchronized(pending) { pending.getOrPut(storage to id) { mutableSetOf() }.add(key) }
    }

    private fun forget(track: Pair<ProfileStorageIdentity, String>, key: String) {
        synchronized(pending) {
            val keys = pending[track] ?: return
            keys.remove(key)
            if (keys.isEmpty()) pending.remove(track)
        }
    }

    fun checkReplacement(
        context: Context,
        owner: ProfileDownloadCommands,
        index: DownloadIndex,
        cache: Cache,
        scope: CoroutineScope,
        id: String,
        isCurrentPlaybackCacheKey: (String) -> Boolean,
    ) {
        val track = owner.owner to id
        val keys = synchronized(pending) { pending[track]?.toList() } ?: return
        for (key in keys) scope.launch {
            try {
                val marker = cache.uncertainOwner(key)
                if (marker == null) forget(track, key)
                if (marker != id) return@launch
                removeRetiredDownloadKey(context, owner, index, cache, key, isCurrentPlaybackCacheKey, id)
                if (cache.getCachedSpans(key).isEmpty()) forget(track, key)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("DownloadRecovery").w("Unable to release uncertain download (%s)", error.javaClass.simpleName)
            }
        }
    }
}

@UnstableApi
internal class DownloadRetiredCacheCleanup(private val scope: CoroutineScope) {
    private val scheduledRequests = ConcurrentHashMap.newKeySet<DownloadRequest>()

    fun schedule(request: DownloadRequest, retire: suspend () -> Unit) {
        if (!scheduledRequests.add(request)) return
        scope.launch {
            try {
                retire()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("MyDownloadHelper").w(error, "Unable to clean redundant cached audio")
            } finally {
                scheduledRequests.remove(request)
            }
        }
    }
}
