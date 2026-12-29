package app.n_zik.android.data.downloads.submission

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.cache.UncertainDownloadCopies
import app.n_zik.android.data.downloads.manager.download
import app.n_zik.android.data.downloads.manager.removeDownload
import app.n_zik.android.data.downloads.metadata.downloadAddToken
import app.n_zik.android.data.downloads.notifications.progressiveCacheKey
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.playback.services.cache.StreamingCacheReaders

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
        val indexed: DownloadRequest?,
    ) {
        // A staged add may have been promoted by Media3 before the remove command reaches it.
        var retiring: DownloadRequest? = null
        var completed = false
        var addRejected = false

        fun acknowledges(addToken: String?): Boolean = addToken != null &&
            (addToken == indexed?.data?.let(::downloadAddToken) || addToken == supersededAdd)

        fun matches(request: DownloadRequest): Boolean = request == indexed ||
            (supersededAdd != null && downloadAddToken(request.data) == supersededAdd)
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
        val removal = pendingDownloadRemovals[key]
        if ((removed || download.state == Download.STATE_REMOVING) && removal?.matches(download.request) == true) {
            removal.retiring = download.request
            if (removed) {
                removal.completed = true
                pendingDownloadRemovals.remove(key)
            }
        }
        if (removed) {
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
        owner to id in pendingDownloadRemovals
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

    /** Snapshot on the application looper, then revalidate after each blocking preparation. */
    suspend fun prepareManualDownload(
        owner: ProfileDownloadCommands,
        request: DownloadRequest,
        manager: DownloadManager,
        ownsStorage: () -> Boolean = { true },
        allowed: () -> Boolean = { true },
    ): DownloadRequest? {
        val token = downloadAddToken(request.data)
        val id = request.id
        val key = owner to id
        val previous: Download?
        val cache: Cache
        val removal: PendingRemoval?
        synchronized(helper) {
            if (pendingDownloadAdds[key] != token || !allowed()) return null
            removal = pendingDownloadRemovals[key]
            if (removal != null && removal.supersededAdd == token) return null
            previous = helper.downloads.value[id]
            cache = helper.boundDownloadCache() ?: return null
        }
        val context = currentCoroutineContext()
        fun current(): Boolean {
            context.ensureActive()
            return canAdmitAttempt(key, token, previous, removal, cache, allowed)
        }

        if (previous == null) {
            return prepareNewAttempt(request, token, cache, ownsStorage, ::current)
        }
        val previousKey = previous.request.cacheKey

        val uncertain = previous.state == Download.STATE_STOPPED && previous.stopReason == DOWNLOAD_UNCERTAIN_LENGTH
        if (uncertain) {
            if (removal != null) return null
            return request.retryUncertainDownload(helper, previous, manager, cache, ownsStorage, onAccepted = {
                if (token != null) queuedBatchAdds.remove(token)
                uncertainCopies.track(owner.owner, id, previousKey)
            }) { current() }
        }
        if (removal == null && !canStartManualDownload(previous.state)) return null
        if (!synchronized(helper) { current() }) return null
        val restart = needsDownloadRestart(cache, previousKey, removal != null, previous, request, ownsStorage) ?: return null
        return restartAttempt(request, cache, token, previousKey, removal != null, restart, manager, ::current)
    }

    private fun canAdmitAttempt(
        key: Pair<ProfileDownloadCommands, String>,
        token: String?,
        previous: Download?,
        removal: PendingRemoval?,
        cache: Cache,
        allowed: () -> Boolean,
    ): Boolean {
        val (owner, id) = key
        return pendingDownloadAdds[key] == token && sameAttempt(key, previous, removal) &&
            helper.boundDownloadCache() === cache &&
            helper.isBoundDownloadOwner(owner) && !helper.isNotificationCancellationPending(id) &&
            helper.activeCleanup == null && id !in restartReservations && allowed()
    }

    private fun sameAttempt(
        key: Pair<ProfileDownloadCommands, String>,
        previous: Download?,
        removal: PendingRemoval?,
    ): Boolean {
        val pending = pendingDownloadRemovals[key]
        val row = helper.downloads.value[key.second]
        if (row === previous) return pending === removal ||
            (row == null && pending == null && removal?.completed == true)
        return row == null && removal != null && previous != null && removal.retiring == previous.request &&
            (pending === removal || pending == null && removal.completed)
    }

    private suspend fun prepareNewAttempt(
        request: DownloadRequest,
        token: String?,
        cache: Cache,
        ownsStorage: () -> Boolean,
        current: () -> Boolean,
    ): DownloadRequest? {
        val id = request.id
        val nextKey = downloadAttemptCacheKey(id, token ?: UUID.randomUUID().toString())
        if (!withContext(NzikDispatchers.DATA) { ownsStorage() }) return null
        return synchronized(helper) {
            if (!current() || StreamingCacheReaders.isReserved(cache, id) ||
                StreamingCacheReaders.isReserved(cache, nextKey)
            ) return null
            if (token != null) queuedBatchAdds.remove(token)
            request.withCacheKey(nextKey)
        }
    }

    private fun restartAttempt(
        request: DownloadRequest,
        cache: Cache,
        token: String?,
        previousKey: String,
        removing: Boolean,
        restart: Boolean,
        manager: DownloadManager,
        current: () -> Boolean,
    ): DownloadRequest? {
        val id = request.id
        return synchronized(helper) {
            if (!current() || StreamingCacheReaders.isReserved(cache, id) ||
                StreamingCacheReaders.isReserved(cache, previousKey)
            ) return null
            if (token != null) queuedBatchAdds.remove(token)
            if (removing) {
                return request.withCacheKey(downloadAttemptCacheKey(id, token ?: UUID.randomUUID().toString()))
            }
            val next = request.withCacheKey(previousKey)
            if (restart) {
                if (!reserveRestart(cache, id, previousKey, token, manager)) return null
            }
            next
        }
    }

    private fun reserveRestart(cache: Cache, id: String, previousKey: String, token: String?, manager: DownloadManager): Boolean {
        val lease = StreamingCacheReaders.reserveIdle(cache, setOf(id, previousKey)) ?: return false
        restartReservations[id] = RestartReservation(token.orEmpty(), lease)
        try {
            helper.songUrlCache.invalidate(id)
            manager.removeDownload(id)
        } catch (error: RuntimeException) {
            restartReservations.remove(id)?.lease?.close()
            throw error
        }
        return true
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
        val queued = queuedBatchAdds[token]
        if (queued != null && queued.second.id != request.id) return@synchronized false
        val key = queued?.let { it.first to request.id }
            ?: pendingDownloadAdds.entries.firstOrNull { it.key.second == request.id && it.value == token }?.key
            ?: pendingDownloadRemovals.entries.firstOrNull { (key, removal) ->
                key.second == request.id && removal.supersededAdd == token && !removal.addRejected
            }?.key
            ?: return@synchronized false
        queuedBatchAdds.remove(token)
        pendingDownloadAdds.remove(key, token)
        val removal = pendingDownloadRemovals[key]
        if (removal?.supersededAdd == token) removal.addRejected = true
        // A rejected first add never reached Media3, so there is no removal callback to wait for.
        if (removal?.supersededAdd == token && removal.indexed == null && removal.retiring == null &&
            helper.downloads.value[request.id] == null
        ) pendingDownloadRemovals.remove(key)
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
            PendingRemoval(UUID.randomUUID().toString(), pendingAdd, indexedDownload?.request)
        } else null
    }

    fun releaseDownloadRemoval(mediaId: String, token: String): Unit = synchronized(helper) {
        pendingDownloadRemovals.entries.removeAll { it.key.second == mediaId && it.value.token == token }
    }
}
