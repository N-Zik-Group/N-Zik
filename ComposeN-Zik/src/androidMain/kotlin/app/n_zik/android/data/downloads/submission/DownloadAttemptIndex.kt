package app.n_zik.android.data.downloads.submission

import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ConcurrentHashMap
import app.n_zik.android.data.downloads.validation.isAudioUpgradeOver
import app.n_zik.android.playback.services.streaming.playbackDownloadFormat
import app.n_zik.android.playback.services.streaming.playbackDownloadLength
import android.database.sqlite.SQLiteException
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadCursor
import androidx.media3.exoplayer.offline.DownloadProgress
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.WritableDownloadIndex
import timber.log.Timber
import app.n_zik.android.data.downloads.manager.download
import app.n_zik.android.data.downloads.manager.removeDownload
import app.n_zik.android.data.downloads.metadata.downloadAddToken
import app.n_zik.android.data.downloads.metadata.downloadRequestEffectiveQuality
import app.n_zik.android.data.downloads.metadata.downloadRequestQuality
import app.n_zik.android.data.downloads.notifications.DOWNLOAD_NOTIFICATION_CANCEL
import app.n_zik.android.data.downloads.notifications.DownloadNotificationCancellation
import app.n_zik.android.data.downloads.notifications.hasNotificationCancellation
import app.n_zik.android.data.downloads.notifications.progressiveCacheKey
import app.n_zik.android.data.downloads.offline.markCachedCleanupPending
import app.n_zik.android.data.downloads.startup.DOWNLOAD_STARTUP_HOLD
import app.n_zik.android.data.downloads.startup.hasOwnedAttemptKey
import app.n_zik.android.data.downloads.startup.withStartupState
import app.n_zik.android.data.downloads.validation.DownloadValidator
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.sabr.matchesSabrDigest
import app.n_zik.android.playback.services.streaming.formatFromRepresentation

internal const val UNCERTAIN_DOWNLOAD_OWNER = "nzik_uncertain_download_owner"
internal const val RETIRED_DOWNLOAD_KEY = "nzik_download_retired"
internal const val OFFLINE_DOWNLOAD_RETIRED_KEY = "nzik_offline_download_retired"

/** A new physical key can be admitted only when cleanup of the previous key remains recoverable. */
@UnstableApi
internal fun Cache.markDownloadRetired(key: String, cleanupMarker: String = RETIRED_DOWNLOAD_KEY): Boolean = try {
    applyContentMetadataMutations(key, ContentMetadataMutations().set(cleanupMarker, 1L))
    true
} catch (error: Exception) {
    Timber.tag("DownloadAttemptIndex").w(error, "Unable to mark the old download cache entry for cleanup")
    false
}

/** Returns the physical key whose ownership the failed request proves. */
@UnstableApi
internal fun Download.ownedFailedDownloadKey(): String? =
    request.cacheKey.takeIf { state == Download.STATE_FAILED && request.hasOwnedAttemptKey() }

/** Matches the persisted snapshot that admitted an offline retry. */
@UnstableApi
internal fun Download.matchesFailedDownload(previous: Download): Boolean =
    state == Download.STATE_FAILED && previous.state == Download.STATE_FAILED &&
        request == previous.request && startTimeMs == previous.startTimeMs &&
        updateTimeMs == previous.updateTimeMs && stopReason == previous.stopReason &&
        failureReason == previous.failureReason && contentLength == previous.contentLength &&
        bytesDownloaded == previous.bytesDownloaded && percentDownloaded == previous.percentDownloaded

/** Publishes completed replacements on the same Media3 thread that updates the download index. */
@UnstableApi
internal class DownloadAttemptIndex(
    private val index: WritableDownloadIndex,
    private val databaseProvider: DatabaseProvider,
    private val cache: Cache,
    private val cancellation: DownloadNotificationCancellation? = null,
    private val restoreMetadata: ((Collection<DownloadRequest>) -> Unit)? = null,
    private val mayRestore: (() -> Boolean)? = null,
) : WritableDownloadIndex by index {
    data class Admission(val previous: DownloadRequest, val isOwnerCurrent: () -> Boolean)
    data class Promotion(val previousCacheKey: String, val download: Download)

    private val admissions = ConcurrentHashMap<String, Admission>()
    private val promotions = ConcurrentHashMap<String, Promotion>()

    private val restored = ConcurrentHashMap<DownloadRequest, Boolean>()
    private var startupReconciled = false
    @Volatile private var startupOwnerDenied = false

    fun wasRestored(request: DownloadRequest): Boolean = restored.containsKey(request)

    /** Media3 may start a restored request repeatedly. Claim its library lookup only once. */
    fun claimRestoredMetadata(request: DownloadRequest): Boolean =
        (restoreMetadata == null || downloadAddToken(request.data) == null) && restored.replace(request, false, true)

    /** Publishes a verified local copy while its admitted canonical row is absent or still failed. */
    fun publishOfflineCopy(
        download: Download,
        isOwnerCurrent: () -> Boolean,
        previousFailure: Download? = null,
        claimPublication: () -> Boolean,
    ): Boolean {
        val request = download.request
        if (download.state != Download.STATE_COMPLETED || !request.hasOwnedAttemptKey() || !request.isProgressive()) {
            return false
        }
        if (previousFailure != null && (previousFailure.state != Download.STATE_FAILED ||
                previousFailure.request.id != request.id || previousFailure.request.cacheKey == request.cacheKey)
        ) return false

        try {
            if (!isOwnerCurrent() || !matchesOfflineAdmission(request.id, previousFailure)) return false
            // Write the cache marker outside the index transaction. Cache writes can take the same database lock.
            val retiredKey = previousFailure?.ownedFailedDownloadKey()
            if (retiredKey != null && !cache.markDownloadRetired(retiredKey, OFFLINE_DOWNLOAD_RETIRED_KEY)) return false
            val database = databaseProvider.writableDatabase
            database.beginTransaction()
            try {
                if (!isOwnerCurrent() || !matchesOfflineAdmission(request.id, previousFailure)) return false
                index.putDownload(download)
                if (!claimPublication()) return false
                database.setTransactionSuccessful()
            } finally {
                database.endTransaction()
            }
            return true
        } catch (error: SQLiteException) {
            throw IOException("Unable to publish the offline copy", error)
        }
    }

    private fun matchesOfflineAdmission(id: String, previousFailure: Download?): Boolean {
        val row = index.getDownload(id)
        if (previousFailure == null) return row == null
        return row?.matchesFailedDownload(previousFailure) == true
    }

    override fun setDownloadingStatesToQueued() {
        val allowed = mayRestore?.invoke()
        if (allowed == false) startupOwnerDenied = true
        if (startupOwnerDenied) return
        if (!startupReconciled && allowed == true) {
            reconcileStartup()
            startupReconciled = true
        }
        index.setDownloadingStatesToQueued()
    }

    override fun getDownloads(vararg states: Int): DownloadCursor {
        if (!startupOwnerDenied) return index.getDownloads(*states)
        // Media3 must not load active rows when this process cannot normalize or remove them.
        if (states.isEmpty()) return index.getDownloads(Download.STATE_COMPLETED, Download.STATE_FAILED)
        val terminal = states.filter { it == Download.STATE_COMPLETED || it == Download.STATE_FAILED }
        return if (terminal.isEmpty()) EmptyDownloadCursor() else index.getDownloads(*terminal.toIntArray())
    }

    override fun setStopReason(id: String, stopReason: Int) {
        // Media3 falls back to this terminal-row update when completion won on its worker.
        if (stopReason != DOWNLOAD_NOTIFICATION_CANCEL) index.setStopReason(id, stopReason)
    }

    private fun reconcileStartup() {
        val rows = index.getDownloads().use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.download) }
        }
        val (cancelled, retained) = rows.partition(Download::hasNotificationCancellation)
        reconcileCancelled(retained, cancelled)

        val completedKeys = retained.asSequence()
            .filter { it.state == Download.STATE_COMPLETED && it.request.replacementSongId() == null }
            .map { it.request.cacheKey }.toHashSet()
        for ((key, group) in retained.groupBy { it.request.progressiveCacheKey }) {
            val protected = key in completedKeys
            val exclusive = group.size == 1 && !protected
            val removalFallback = if (group.size > 1 && !protected) fallbackRemovalForRejectedKey(key, group) else null
            reconcileKey(group, key, exclusive, removalFallback)
        }
        recoverMetadata(retained)
    }

    private fun reconcileCancelled(retained: List<Download>, cancelled: List<Download>) {
        val retainedKeys = retained.mapTo(mutableSetOf()) { it.request.progressiveCacheKey }
        val removingKeys = mutableSetOf<String>()
        for (row in cancelled) {
            val request = row.request
            val key = request.progressiveCacheKey
            if (key !in retainedKeys && request.isProgressive() && removingKeys.add(key)) {
                markRemoving(row, DOWNLOAD_NOTIFICATION_CANCEL)
            } else {
                index.removeDownload(request.id)
            }
        }
    }

    private fun reconcileKey(
        group: List<Download>,
        key: String,
        exclusive: Boolean,
        removalFallback: Download?,
    ) {
        for (row in group) {
            val request = row.request
            val staged = request.replacementSongId() != null
            if (row.isTerminalState && !staged) continue

            val ownsAttempt = request.hasOwnedAttemptKey()
            val progressive = request.isProgressive()
            val eligible = exclusive && ownsAttempt && progressive && eligibleAtStartup(request, key)
            when {
                !staged && eligible && row.state in STARTUP_PENDING_STATES -> {
                    holdForStartup(row)
                }
                row.request.id == removalFallback?.request?.id ||
                    mayRetire(request, exclusive, progressive, staged, ownsAttempt) -> markRemoving(row)
                else -> index.removeDownload(request.id)
            }
        }
    }

    private fun mayRetire(
        request: DownloadRequest,
        exclusive: Boolean,
        progressive: Boolean,
        staged: Boolean,
        ownsAttempt: Boolean,
    ): Boolean = exclusive && progressive && (staged || ownsAttempt || request.customCacheKey == request.id)

    private fun holdForStartup(row: Download) {
        restored[row.request] = false
        if (row.state != Download.STATE_STOPPED) {
            // DownloadService resumes its manager on first attach, before app commands are admitted.
            index.putDownload(row.withStartupState(Download.STATE_STOPPED, DOWNLOAD_STARTUP_HOLD))
        }
    }

    private fun eligibleAtStartup(request: DownloadRequest, key: String): Boolean =
        request.id.matches(VIDEO_ID) &&
            downloadRequestQuality(request.data) != null && downloadRequestEffectiveQuality(request.data) != null &&
            cache.getContentMetadata(key).get(RETIRED_DOWNLOAD_KEY, 0L) != 1L

    private fun recoverMetadata(retained: List<Download>) {
        if (mayRestore?.invoke() == true) {
            restoreMetadata?.invoke(retained.mapNotNull { row ->
                val request = row.request
                val completed = row.state == Download.STATE_COMPLETED && request.replacementSongId() == null &&
                    request.isProgressive() && row.stopReason != DOWNLOAD_NOTIFICATION_CANCEL
                request.takeIf { completed || wasRestored(it) }
            })
        }
    }

    private fun fallbackRemovalForRejectedKey(key: String, rows: List<Download>): Download? {
        if (rows.any { !it.request.isProgressive() || it.isTerminalState && it.request.replacementSongId() == null }) {
            return null
        }
        val owner = rows.firstOrNull {
            it.request.hasOwnedAttemptKey() || it.request.replacementSongId() != null
        } ?: return null
        if (cache.getCachedSpans(key).isEmpty()) return null
        // Persist cleanup before dropping every reference. Keep one removal row if marking fails.
        return owner.takeUnless { cache.markDownloadRetired(key) }
    }

    private fun markRemoving(row: Download, reason: Int = Download.STOP_REASON_NONE) {
        if (row.state != Download.STATE_REMOVING) {
            index.putDownload(row.withStartupState(Download.STATE_REMOVING, reason))
        }
    }

    private fun DownloadRequest.isProgressive(): Boolean =
        Util.inferContentTypeForUriAndMimeType(uri, mimeType) == C.CONTENT_TYPE_OTHER

    private class EmptyDownloadCursor : DownloadCursor {
        private var position = -1
        private var closed = false

        override fun getDownload(): Download = error("No download at the current position")
        override fun getCount(): Int = 0
        override fun getPosition(): Int = position
        override fun moveToPosition(position: Int): Boolean {
            this.position = position.coerceIn(-1, 0)
            return false
        }
        override fun isClosed(): Boolean = closed
        override fun close() { closed = true }
    }

    fun admit(request: DownloadRequest, previous: DownloadRequest, isOwnerCurrent: () -> Boolean) {
        check(request.replacementSongId() == previous.id)
        admissions[request.id] = Admission(previous, isOwnerCurrent)
    }

    fun finish(stageId: String): Promotion? {
        admissions.remove(stageId)
        return promotions.remove(stageId)
    }

    fun cancelStagesFor(songId: String): List<String> =
        admissions.entries.mapNotNull { (stageId, admission) ->
            stageId.takeIf { admission.previous.id == songId && admissions.remove(stageId, admission) }
        }

    override fun putDownload(download: Download) {
        val request = download.request
        if (download.hasNotificationCancellation() &&
            (mayRestore?.invoke() == false || cancellation?.mayPersist(download) { index.getDownload(request.id) } == false)
        ) return
        if (download.state == Download.STATE_REMOVING) {
            val previous = index.getDownload(request.id)
            if (previous?.request == request && previous.startTimeMs == download.startTimeMs &&
                previous.hasNotificationCancellation()
            ) {
                // Keep the claim durable if the process exits before physical removal finishes.
                index.putDownload(download.withStartupState(Download.STATE_REMOVING, DOWNLOAD_NOTIFICATION_CANCEL))
                return
            }
        }
        val songId = request.replacementSongId()
        if (songId == null || download.state != Download.STATE_COMPLETED) {
            if (download.state == Download.STATE_COMPLETED && request.isProgressive() && mayRestore?.invoke() != false) {
                cache.markCachedCleanupPending(request.cacheKey)
            }
            index.putDownload(download)
            return
        }

        putReplacement(download, songId)
    }

    private fun putReplacement(download: Download, songId: String) {
        val request = download.request
        val admission = admissions[request.id]
        val previous = index.getDownload(songId)
        val (representation, reported, length) = replacementLength(download, songId)
        if (admission == null || !admission.isOwnerCurrent() || previous == null || previous.state != Download.STATE_COMPLETED ||
            previous.request != admission.previous || length <= 0L || (reported > 0L && reported != length) ||
            !DownloadValidator.hasValidDownload(cache, request.cacheKey, length)
        ) {
            index.putDownload(download.asFailed())
            return
        }
        if (!verifyUpgrade(songId, request, previous, length, representation, admission)) {
            index.putDownload(download.asFailed())
            return
        }

        val published = Download(
            request.copyWithId(songId), Download.STATE_COMPLETED, previous.startTimeMs, download.updateTimeMs,
            length, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
            DownloadProgress().apply {
                bytesDownloaded = length
                percentDownloaded = 100f
            },
        )

        val previousKey = previous.request.cacheKey
        // The marker makes cleanup retryable after a process exit. Referenced keys are never deleted.
        if (!cache.markDownloadRetired(previousKey)) {
            index.putDownload(download.asFailed())
            return
        }
        cache.markCachedCleanupPending(request.cacheKey)
        commitReplacement(request, admission, published)
        promotions[request.id] = Promotion(previousKey, published)
    }

    private data class ReplacementLength(val representation: String?, val reported: Long, val expected: Long)

    private fun replacementLength(download: Download, songId: String): ReplacementLength {
        val metadata = cache.getContentMetadata(download.request.cacheKey)
        val representation = metadata.get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
        val expected = representation?.let { formatFromRepresentation(songId, it)?.contentLength }
        val reported = download.contentLength.takeIf { it > 0L } ?: ContentMetadata.getContentLength(metadata)
        return ReplacementLength(representation, reported, expected ?: reported)
    }

    private fun verifyUpgrade(
        songId: String,
        request: DownloadRequest,
        previous: Download,
        length: Long,
        representation: String?,
        admission: Admission,
    ): Boolean {
        // A fallback or a changed source can differ from the format seen before confirmation.
        val old = cache.playbackDownloadLength(previous)?.let {
            cache.playbackDownloadFormat(songId, previous.request.cacheKey, it)
        }
        val candidate = cache.playbackDownloadFormat(songId, request.cacheKey, length)
        if (old == null || candidate?.isAudioUpgradeOver(old) != true) return false
        val verified = try {
            cache.matchesSabrDigest(request.cacheKey, representation)
        } catch (_: InterruptedIOException) {
            Timber.tag("DownloadAttemptIndex").d("Replacement verification was interrupted")
            false
        }
        return verified && admission.isOwnerCurrent()
    }

    private fun commitReplacement(request: DownloadRequest, admission: Admission, published: Download) {
        try {
            val database = databaseProvider.writableDatabase
            database.beginTransaction()
            try {
                if (admissions[request.id] !== admission || !admission.isOwnerCurrent()) {
                    throw IOException("The replacement is no longer admitted by the current download owner")
                }
                index.putDownload(published)
                index.removeDownload(request.id)
                database.setTransactionSuccessful()
            } finally {
                database.endTransaction()
            }
        } catch (error: SQLiteException) {
            throw IOException("Unable to publish the completed replacement", error)
        }
    }

    private fun Download.asFailed(): Download = Download(
        request, Download.STATE_FAILED, startTimeMs, updateTimeMs, contentLength,
        stopReason, Download.FAILURE_REASON_UNKNOWN,
    )

    private companion object {
        val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
        val STARTUP_PENDING_STATES = setOf(Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_STOPPED)
    }
}
