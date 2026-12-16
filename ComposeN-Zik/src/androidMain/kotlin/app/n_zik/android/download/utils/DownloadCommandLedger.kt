package app.n_zik.android.download.utils

import java.io.Closeable
import java.util.UUID
import java.util.WeakHashMap

import android.content.Context
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.playback.services.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.StreamingCacheReaders
import app.n_zik.android.utils.coroutines.NzikDispatchers

/** Owns command reservations under the helper monitor and queues commands per profile and track. */
internal class DownloadCommandLedger(
    private val helper: MyDownloadHelper,
    private val coroutineScope: CoroutineScope,
) {
    val uncertainCopies = UncertainDownloadCopies()

    private class DownloadCommandLock {
        val mutex = Mutex()
        var users = 0
    }

    private val downloadCommandLocks = mutableMapOf<Pair<ProfileDownloadCommands, String>, DownloadCommandLock>()
    private val pendingDownloadAdds = mutableMapOf<Pair<ProfileDownloadCommands, String>, String>()

    private val queuedBatchAdds = mutableMapOf<String, Pair<ProfileDownloadCommands, DownloadRequest>>()

    fun cancelBatchAdds(owner: ProfileDownloadCommands?) = synchronized(helper) {
        val queued = queuedBatchAdds.filterValues { owner == null || it.first == owner }
        for ((token, entry) in queued) {
            queuedBatchAdds.remove(token)
            pendingQualityReplacements.remove(entry.first to entry.second.id, token)
            releaseDownloadAdd(entry.second)
            helper.batchProgress.cancelQueuedAttempt(token)
        }
    }

    private data class RestartReservation(val token: String, val lease: Closeable, val corrupt: Download? = null) {
        val removalDone = corrupt?.let { CompletableDeferred<Unit>() }

        fun release() {
            lease.close()
            removalDone?.complete(Unit)
        }
    }
    private val restartReservations = mutableMapOf<String, RestartReservation>()

    private val pendingQualityReplacements = mutableMapOf<Pair<ProfileDownloadCommands, String>, String>()

    private data class PendingRemoval(
        val token: String,
        val supersededAdd: String?,
        val indexedAdd: String?,
    ) {
        // A staged add may have been promoted by Media3 before the remove command reaches it.
        fun acknowledges(addToken: String?): Boolean = addToken == indexedAdd || addToken == supersededAdd
    }

    private val pendingDownloadRemovals = mutableMapOf<Pair<ProfileDownloadCommands, String>, PendingRemoval>()

    fun reserveNotificationCancellation(
        owner: ProfileDownloadCommands,
        request: DownloadRequest,
        cache: Cache,
    ): Closeable? = synchronized(helper) {
        val id = request.id
        val commandKey = owner to id
        if (commandKey in pendingDownloadAdds || commandKey in pendingDownloadRemovals) return@synchronized null
        val restart = restartReservations[id]
        if (restart != null && restart.corrupt == null && restart.token == downloadAddToken(request.data).orEmpty()) {
            // The restart's worker still holds these keys. Transfer its lease to the cancellation.
            restartReservations.remove(id)
            return@synchronized restart.lease
        }
        StreamingCacheReaders.reserveIdle(cache, setOf(id, request.progressiveCacheKey))
    }

    /** Runs commands for the same profile and track in arrival order, with independent tracks using separate locks. */
    suspend fun <T> withDownloadCommand(
        owner: ProfileDownloadCommands,
        mediaId: String,
        command: suspend () -> T,
    ): T {
        val key = owner to mediaId
        val lock = synchronized(downloadCommandLocks) {
            downloadCommandLocks.getOrPut(key, ::DownloadCommandLock).also { it.users++ }
        }
        try {
            return lock.mutex.withLock {
                withContext(NzikDispatchers.DATA) {
                    // The public entry points enter the queue undispatched from their callers.
                    yield()
                    awaitCorruptRemoval(mediaId)
                    command()
                }
            }
        } finally {
            synchronized(downloadCommandLocks) {
                if (--lock.users == 0) downloadCommandLocks.remove(key)
            }
        }
    }

    private val checks = mutableMapOf<Download, CompletableDeferred<Boolean>>()
    val recovering = MutableStateFlow<Map<String, Download>>(emptyMap())

    // A scan can still hold this exact row when an observer has already retired it.
    private val retiredChecks = WeakHashMap<Download, Boolean>()

    /** Null gives the caller ownership. Wait for a concurrent observer outside the helper lock. */
    fun startOrJoinCheck(attempt: Download): Deferred<Boolean>? = synchronized(helper) {
        checks[attempt] ?: if (beginCheck(attempt)) null else CompletableDeferred(retiredChecks[attempt] == true)
    }

    fun beginCheck(attempt: Download): Boolean = synchronized(helper) {
        val id = attempt.request.id
        if (helper.downloads.value[id] !== attempt || attempt in checks) return@synchronized false
        checks[attempt] = CompletableDeferred()
        recovering.update { it + (id to attempt) }
        true
    }

    fun finishCheck(attempt: Download, retired: Boolean) {
        val pending = synchronized(helper) {
            val id = attempt.request.id
            recovering.update { if (it[id] === attempt) it - id else it }
            if (retired) retiredChecks[attempt] = true
            checks.remove(attempt)
        }
        pending?.complete(retired)
    }

    /** Drain ready tracks in order, then resume on whichever reader or removal finishes first. */
    suspend fun <T> forEachReady(
        items: List<T>,
        idOf: (T) -> String,
        submit: suspend (T) -> Unit,
    ) {
        val pending = linkedMapOf<String, Pair<T, Deferred<*>>>()
        suspend fun offer(item: T) {
            currentCoroutineContext().ensureActive()
            val id = idOf(item)
            val signal = synchronized(helper) {
                checks[helper.downloads.value[id]] ?: restartReservations[id]?.removalDone
            }
            if (signal == null) submit(item) else pending[id] = item to signal
        }
        for (item in items) offer(item)
        while (pending.isNotEmpty()) {
            val (id, accepted) = select<Pair<String, Boolean>> {
                pending.forEach { (id, entry) ->
                    entry.second.onAwait { result -> id to (result != false) }
                }
            }
            val item = pending.remove(id) ?: continue
            if (accepted) offer(item.first)
        }
    }

    suspend fun awaitBatchRecovery(id: String): Boolean {
        val check = synchronized(helper) { checks[helper.downloads.value[id]] }
        if (check?.await() == false) return false
        awaitCorruptRemoval(id)
        return true
    }

    fun hasActiveCommand(id: String): Boolean = synchronized(helper) {
        pendingDownloadAdds.keys.any { it.second == id } || pendingDownloadRemovals.keys.any { it.second == id } ||
            pendingQualityReplacements.keys.any { it.second == id } || id in restartReservations
    }

    fun acknowledgeDownload(owner: ProfileDownloadCommands, download: Download, removed: Boolean): Unit = synchronized(helper) {
        val key = owner to download.request.id
        val token = downloadAddToken(download.request.data)
        if (removed) {
            if (pendingDownloadRemovals[key]?.acknowledges(token) == true) pendingDownloadRemovals.remove(key)
            if (token != null) pendingDownloadAdds.remove(key, token)
        } else if (download.state != Download.STATE_REMOVING && token != null &&
            pendingDownloadAdds[key] == token
        ) {
            pendingDownloadAdds.remove(key)
            if (pendingDownloadRemovals[key]?.acknowledges(token) != true) pendingDownloadRemovals.remove(key)
        }
    }

    fun hasPendingAddOrRemoval(owner: ProfileDownloadCommands, id: String): Boolean = synchronized(helper) {
        val key = owner to id
        key in pendingDownloadAdds || key in pendingDownloadRemovals
    }

    fun isDownloadRemovalPending(owner: ProfileDownloadCommands, id: String): Boolean = synchronized(helper) {
        (owner to id) in pendingDownloadRemovals
    }

    fun isAttemptRemovalPending(owner: ProfileDownloadCommands, id: String, token: String): Boolean =
        synchronized(helper) { pendingDownloadRemovals[owner to id]?.acknowledges(token) == true }

    fun isDownloadAlreadyRequested(owner: ProfileDownloadCommands, mediaId: String): Boolean = synchronized(helper) {
        val key = owner to mediaId
        // Media3 may still show the previous request while a removal is queued.
        val pendingRemoval = pendingDownloadRemovals[key]
        val pendingAdd = pendingDownloadAdds[key]
        (pendingAdd != null && pendingAdd != pendingRemoval?.supersededAdd) ||
            (pendingRemoval == null && !canAutoDownloadInState(helper.downloads.value[mediaId]?.state))
    }

    fun reserveDownloadAdd(
        owner: ProfileDownloadCommands,
        mediaId: String,
        token: String,
        skipExisting: Boolean,
        batchRequest: DownloadRequest? = null,
    ): Boolean = synchronized(helper) {
        if (skipExisting && isDownloadAlreadyRequested(owner, mediaId)) return@synchronized false
        if (batchRequest != null) queuedBatchAdds[token] = owner to batchRequest
        pendingDownloadAdds[owner to mediaId] = token
        true
    }

    /** Restarts failed or incompatible requests by sending REMOVE before Media3 receives ADD. */
    fun prepareManualDownload(
        owner: ProfileDownloadCommands,
        request: DownloadRequest,
        manager: DownloadManager,
    ): DownloadRequest? = synchronized(helper) {
        val token = downloadAddToken(request.data)
        if (token != null && pendingDownloadAdds[owner to request.id] != token) return@synchronized null
        if (token != null) queuedBatchAdds.remove(token)
        val previous = helper.downloads.value[request.id]
        val removalPending = pendingDownloadRemovals[owner to request.id] != null
        if (previous?.state == Download.STATE_STOPPED && previous.stopReason == DOWNLOAD_UNCERTAIN_LENGTH) {
            val cache = helper.boundDownloadCache() ?: return@synchronized null
            if (removalPending) return@synchronized null
            return@synchronized request.retryUncertainDownload(helper, previous, manager, cache) {
                helper.downloads.value[request.id] === previous && helper.isBoundDownloadOwner(owner) &&
                    helper.boundDownloadCache() === cache && !helper.isNotificationCancellationPending(request.id) &&
                    helper.activeCleanup == null
            }?.also { uncertainCopies.track(request.id, previous.request.cacheKey) }
        }
        if (previous == null || removalPending) {
            if (removalPending && previous != null) {
                val cache = helper.boundDownloadCache() ?: return@synchronized null
                if (!cache.markDownloadRetired(previous.request.cacheKey)) return@synchronized null
            }
            return@synchronized request.withCacheKey(downloadAttemptCacheKey(request.id, token ?: UUID.randomUUID().toString()))
        }
        if (!canStartManualDownload(previous.state)) return@synchronized null

        val previousKey = previous.request.cacheKey
        val cache = helper.boundDownloadCache() ?: return@synchronized null
        val spansPresent = cache.getCachedSpans(previousKey).isNotEmpty()
        val knownRepresentation = cache.getContentMetadata(previousKey)
            .get(DOWNLOAD_REPRESENTATION_KEY, null as String?) != null
        val restart = previous.state == Download.STATE_FAILED ||
            spansPresent && (!knownRepresentation ||
                downloadRequestEffectiveQuality(previous.request.data) != downloadRequestEffectiveQuality(request.data))
        val next = request.withCacheKey(previousKey)
        if (!restart) return@synchronized next

        val lease = StreamingCacheReaders.reserveIdle(cache, setOf(request.id, previousKey)) ?: return@synchronized null
        restartReservations[request.id] = RestartReservation(token.orEmpty(), lease)
        try {
            helper.songUrlCache.invalidate(request.id)
            manager.removeDownload(request.id)
        } catch (error: RuntimeException) {
            restartReservations.remove(request.id)?.lease?.close()
            throw error
        }
        next
    }

    suspend fun awaitCorruptRemoval(id: String) {
        val completion = synchronized(helper) { restartReservations[id]?.removalDone }
        completion?.await()
    }

    fun holdCorruptRemoval(attempt: Download, lease: Closeable) = synchronized(helper) {
        val id = attempt.request.id
        check(id !in restartReservations)
        restartReservations[id] = RestartReservation(downloadAddToken(attempt.request.data).orEmpty(), lease, attempt)
    }

    fun releaseCorruptRemovals() = synchronized(helper) {
        restartReservations.entries.removeAll { (_, reservation) ->
            if (reservation.corrupt == null) false else {
                reservation.removalDone?.cancel()
                reservation.release()
                true
            }
        }
    }

    fun releaseRestartReservation(download: Download, removed: Boolean = false): Unit = synchronized(helper) {
        val id = download.request.id
        val reservation = restartReservations[id] ?: return@synchronized
        val token = downloadAddToken(download.request.data).orEmpty()
        val corrupt = reservation.corrupt
        if (corrupt != null) {
            if ((removed || download.state == Download.STATE_FAILED) &&
                download.request == corrupt.request && download.startTimeMs == corrupt.startTimeMs
            ) restartReservations.remove(id)?.release()
            return@synchronized
        }
        if (removed || token == reservation.token &&
            download.state != Download.STATE_RESTARTING && download.state != Download.STATE_REMOVING
        ) restartReservations.remove(id)?.release()
    }

    fun reserveQualityReplacement(owner: ProfileDownloadCommands, request: DownloadRequest): Boolean = synchronized(helper) {
        val token = downloadAddToken(request.data) ?: return@synchronized false
        val key = owner to request.id
        if (key in pendingDownloadAdds || key in pendingDownloadRemovals ||
            key in pendingQualityReplacements || !helper.isSongDownloaded(request.id)
        ) return@synchronized false
        pendingDownloadAdds[key] = token
        queuedBatchAdds[token] = owner to request
        pendingQualityReplacements[key] = token
        true
    }

    /** Consumes the authorization once, even if Android subsequently redelivers the intent. */
    fun admitQualityReplacement(owner: ProfileDownloadCommands, request: DownloadRequest): Boolean = synchronized(helper) {
        val token = downloadAddToken(request.data) ?: return@synchronized false
        val key = owner to request.id
        if (pendingDownloadAdds[key] != token || key in pendingDownloadRemovals || !helper.isSongDownloaded(request.id)) {
            return@synchronized false
        }
        if (!pendingQualityReplacements.remove(key, token)) return@synchronized false
        queuedBatchAdds.remove(token)
        true
    }

    fun releaseRejectedQualityReplacement(request: DownloadRequest): Boolean = synchronized(helper) {
        val token = downloadAddToken(request.data) ?: return@synchronized false
        val key = pendingQualityReplacements.entries.firstOrNull { it.key.second == request.id && it.value == token }?.key
            ?: return@synchronized false
        pendingQualityReplacements.remove(key)
        queuedBatchAdds.remove(token)
        pendingDownloadAdds.remove(key, token)
        forgetDownloadMetadata(key.first, request)
        true
    }

    fun releaseDownloadAdd(request: DownloadRequest): Boolean = synchronized(helper) {
        val token = downloadAddToken(request.data) ?: return@synchronized false
        val key = pendingDownloadAdds.entries.firstOrNull { it.key.second == request.id && it.value == token }?.key
            ?: return@synchronized false
        queuedBatchAdds.remove(token)
        pendingDownloadAdds.remove(key)
        forgetDownloadMetadata(key.first, request)
        true
    }

    /** Orders independent service removal actions with helper commands for the same song. */
    fun queueRawDownloadRemoval(context: Context, mediaId: String, owner: ProfileDownloadCommands) {
        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            withDownloadCommand(owner, mediaId) {
                withContext(NzikDispatchers.UI) {
                    if (owner != ProfileDownloadCommands.capture(context) || !helper.isBoundDownloadOwner(owner)) return@withContext
                    if (removalIntersectsCleanup(mediaId)) return@withContext
                    val manager = helper.getDownloadManager(context)
                    synchronized(helper) {
                        val key = owner to mediaId
                        val removal = makePendingRemoval(owner, mediaId)
                        helper.cancelQualityReplacements(manager, mediaId)
                        manager.removeDownload(mediaId)
                        if (removal != null) pendingDownloadRemovals.putIfAbsent(key, removal)
                    }
                }
            }
        }
    }

    fun removalIntersectsCleanup(mediaId: String): Boolean {
        val cache = helper.boundDownloadCache() ?: return false
        if (helper.isNotificationCancellationPending(mediaId)) return false
        val cacheKey = helper.downloads.value[mediaId]?.request?.cacheKey
        return StreamingCacheReaders.isReserved(cache, mediaId) ||
            cacheKey != null && StreamingCacheReaders.isReserved(cache, cacheKey)
    }

    fun removeDownloadInternal(context: Context, mediaId: String, owner: ProfileDownloadCommands): Unit = synchronized(helper) {
        val removal = makePendingRemoval(owner, mediaId)
        owner.sendRemove(context, mediaId, removal?.token ?: UUID.randomUUID().toString()).getOrThrow()
        if (removal != null) pendingDownloadRemovals[owner to mediaId] = removal
    }

    private fun makePendingRemoval(owner: ProfileDownloadCommands, mediaId: String): PendingRemoval? {
        val key = owner to mediaId
        val pendingAdd = pendingDownloadAdds[key]
        val indexedDownload = helper.downloads.value[mediaId]
        return if (pendingAdd != null || indexedDownload != null) {
            PendingRemoval(UUID.randomUUID().toString(), pendingAdd, indexedDownload?.request?.data?.let(::downloadAddToken))
        } else null
    }

    fun releaseDownloadRemoval(mediaId: String, token: String): Unit = synchronized(helper) {
        pendingDownloadRemovals.entries.removeAll { it.key.second == mediaId && it.value.token == token }
    }
}
