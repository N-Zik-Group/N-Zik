package app.n_zik.android.data.downloads.cleanup

import java.io.Closeable
import java.io.File
import android.content.Context
import android.net.Uri
import android.system.Os
import android.system.OsConstants
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadIndex
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.rescue.snapshot.ProfileResetSnapshot
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.cache.removeConfirmedCopy
import app.n_zik.android.data.downloads.cache.uncertainOwner
import app.n_zik.android.data.downloads.network.downloadNetworkBlocked
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.submission.cacheKey
import app.n_zik.android.data.downloads.submission.replacementSongId
import app.n_zik.android.data.profiles.legacy.LegacyMediaAccess
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.downloadsDir
import app.n_zik.android.data.profiles.storage.isProcessStorageProfile
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.playback.services.cache.ActiveStreamingCleanup
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.streaming.isCurrentPlaybackCacheKey

/** Uses only the manager already bound to the confirmed active profile. */
@UnstableApi
internal object ActiveDownloadCleanup {
    data class Span(val file: File, val fingerprint: String)

    data class Entry(
        val request: DownloadRequest,
        val startTime: Long,
        val spans: List<Span>,
        val cacheOnly: Boolean = false,
        val markedOwner: String? = null,
    )

    data class Target(
        val commands: ProfileDownloadCommands,
        val root: File,
        val rootIdentity: Pair<Long, Long>?,
        val entries: List<Entry>,
        val protectedMediaId: String?,
    ) {
        val eligibleEntries: List<Entry>
            get() = ActiveDownloadCleanup.excludePlayingEntries(entries, protectedMediaId)
        val hasProtectedEntries: Boolean
            get() = eligibleEntries.size < entries.size

        fun protects(mediaId: String?): Boolean = entries.any { ActiveDownloadCleanup.isPlaying(it.request, mediaId) }

        fun confirmedEntries(includesPlaying: Boolean): List<Entry> = if (includesPlaying) entries else eligibleEntries
    }

    enum class Outcome { COMPLETED, SKIPPED, FAILED }

    suspend fun hasEntries(context: Context): Boolean {
        val owner = ProfileDownloadCommands.capture(context)
        if (owner != null && MyDownloadHelper.hasOfflineDownloadCopies(owner)) return true
        val manager = withContext(NzikDispatchers.UI) { MyDownloadHelper.getDownloadManager(context) }
        return withContext(NzikDispatchers.DATA) {
            val cache = MyDownloadHelper.getDownloadCache(context)
            manager.downloadIndex.getDownloads().use { it.moveToNext() } ||
                cache.keys.any { cache.uncertainOwner(it) != null && cache.getCachedSpans(it).isNotEmpty() }
        }
    }

    suspend fun capture(context: Context, profile: ProfileStorageIdentity, currentMediaId: String?): Target? {
        if (!isProcessStorageProfile(context, profile.id) ||
            profile != profileStorageIdentity(context, profile.id) ||
            LegacyMediaAccess.isProtected(context, profile.id, ProfileDataItem.DOWNLOADS)
        ) return null
        val commands = ProfileDownloadCommands.capture(context)?.takeIf {
            it.consumer == profile && it.owner == profile
        } ?: return null
        val root = downloadsDir(context, profile.id)?.let {
            checkNotNull(it.parentFile).canonicalFile.resolve(it.name)
        } ?: return null
        val manager = withContext(NzikDispatchers.UI) { MyDownloadHelper.getDownloadManager(context) }
        val entries = readEntries(context, manager, root)
        return Target(commands, root, rootIdentity(root), entries, currentMediaId)
    }

    private fun rootIdentity(root: File): Pair<Long, Long>? =
        if (root.exists()) {
            val stat = Os.lstat(root.path)
            val base = Os.lstat(checkNotNull(root.parentFile).path)
            check(OsConstants.S_ISDIR(stat.st_mode) && stat.st_dev == base.st_dev)
            stat.st_dev to stat.st_ino
        } else null

    suspend fun execute(context: Context, target: Target, currentMediaId: () -> String?): Outcome =
        MyDownloadHelper.beginOfflineDownloadCleanup(target.commands).use {
            execute(context, target, target.eligibleEntries, currentMediaId)
        }

    /** Removes only the confirmed song IDs after revalidating their manager entries and cache spans. */
    suspend fun executeSelected(
        context: Context,
        commands: ProfileDownloadCommands,
        ids: Set<String>,
        currentMediaId: () -> String?,
    ): Outcome = MyDownloadHelper.beginOfflineDownloadCleanup(commands, ids).use {
        val playing = withContext(NzikDispatchers.UI) { currentMediaId() }
        val target = capture(context, commands.consumer, playing)
            ?.takeIf { it.commands == commands } ?: return@use Outcome.SKIPPED
        val selected = target.entries.filter { (it.request.replacementSongId() ?: it.request.id) in ids }
        val protectedKeys = target.entries.asSequence().filterNot(selected::contains).map { it.cacheKey }.toSet()
        if (selected.any { it !in target.eligibleEntries || it.cacheKey in protectedKeys }) return@use Outcome.SKIPPED
        execute(context, target, selected, currentMediaId)
    }

    suspend fun executeAfterPlayerDestruction(context: Context, target: Target): Outcome =
        MyDownloadHelper.beginOfflineDownloadCleanup(target.commands).use {
            execute(context, target, target.confirmedEntries(includesPlaying = true)) { null }
        }

    private suspend fun execute(
        context: Context,
        target: Target,
        confirmed: List<Entry>,
        currentMediaId: () -> String?,
    ): Outcome =
        withContext(NzikDispatchers.UI) {
            if (target.commands != ProfileDownloadCommands.capture(context)) return@withContext Outcome.SKIPPED
            if (confirmed.isEmpty()) return@withContext Outcome.COMPLETED

            val manager = MyDownloadHelper.getDownloadManager(context)
            if (!manager.isInitialized) return@withContext Outcome.SKIPPED
            val cache = MyDownloadHelper.getDownloadCache(context)
            val (copies, indexed) = confirmed.partition { it.cacheOnly }
            val reserved = indexed.groupBy { it.cacheKey }
                .mapNotNull { (_, entries) -> reserveIndexed(cache, entries)?.let { entries to it } }
            if (reserved.isEmpty() && copies.isEmpty()) return@withContext Outcome.SKIPPED
            val listener = pauseForRemoval(manager, target, context, reserved)
            manager.addListener(listener)
            try {
                val current = recaptureIdleTarget(context, target, manager, listener) ?: return@withContext Outcome.SKIPPED

                // A transfer may have flushed new data while stopping. Preserve every changed
                // entry and any other request sharing its physical cache key.
                val unchanged = unchangedEntries(target.entries, current.entries, currentMediaId())
                val eligible = reserved.flatMap { (entries, _) -> entries.filter(unchanged::contains) }
                val retained = copies.filter(unchanged::contains)

                if (!listener.removeIndexed(manager, eligible)) return@withContext Outcome.FAILED
                if (hasRemainingData(manager, cache, eligible)) return@withContext Outcome.FAILED

                // A legacy cache key can also be the ID reserved for the failed replacement.
                reserved.forEach { (_, reservation) -> reservation.close() }
                removeCopies(
                    retained, currentMediaId, cache, manager, target, context, eligible.size, confirmed.size,
                )
            } finally {
                listener.releaseWhenFinished(manager)
            }
        }

    private fun pauseForRemoval(
        manager: DownloadManager,
        target: Target,
        context: Context,
        reserved: List<Pair<List<Entry>, Closeable>>,
    ): RemovalProgress {
        val cleanupPause = MyDownloadHelper.offlinePause.holdForCleanup(manager) {
            target.commands == ProfileDownloadCommands.capture(context) &&
                !target.commands.isPaused(context) && !downloadNetworkBlocked(context)
        }
        fun release() {
            reserved.forEach { (_, reservation) -> reservation.close() }
            cleanupPause.close()
        }
        return RemovalProgress(::release)
    }

    private suspend fun recaptureIdleTarget(
        context: Context,
        target: Target,
        manager: DownloadManager,
        listener: RemovalProgress,
    ): Target? {
        if (!manager.isIdle && !listener.awaitIdle()) {
            return null
        }
        listener.changed = false
        val current = capture(context, target.commands.consumer, target.protectedMediaId)
        // Compare and enqueue on the same looper turn. Reject mutations during the disk read.
        if (current == null || current.root != target.root || current.rootIdentity != target.rootIdentity ||
            listener.changed || !manager.isIdle || target.commands != ProfileDownloadCommands.capture(context)
        ) return null
        return current
    }

    private class RemovalProgress(val release: () -> Unit) : DownloadManager.Listener {
        private val idle = CompletableDeferred<Unit>()
        private val remaining = mutableSetOf<String>()
        val finished = CompletableDeferred<Boolean>()
        var changed = false
        var submitted = false
        var abandoned = false

        fun releaseWhenFinished(manager: DownloadManager) {
            // Deletion can outlive the UI timeout or cancellation.
            if (!submitted || finished.isCompleted) {
                manager.removeListener(this)
                release()
            } else {
                abandoned = true
            }
        }

        override fun onDownloadChanged(
            downloadManager: DownloadManager,
            download: Download,
            finalException: Exception?,
        ) {
            changed = true
        }

        override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
            changed = true
            remaining.remove(download.request.id)
            if (submitted && remaining.isEmpty()) finish(downloadManager, true)
        }

        override fun onIdle(downloadManager: DownloadManager) {
            if (submitted) finish(downloadManager, remaining.isEmpty()) else idle.complete(Unit)
        }

        private fun finish(downloadManager: DownloadManager, success: Boolean) {
            downloadManager.removeListener(this)
            if (abandoned) release()
            finished.complete(success)
        }

        suspend fun awaitIdle(): Boolean = withTimeoutOrNull(5_000L) {
            idle.await()
            true
        } == true

        suspend fun removeIndexed(manager: DownloadManager, eligible: List<Entry>): Boolean {
            for (entry in eligible) {
                val id = entry.request.id
                manager.removeDownload(id)
                remaining.add(id)
                submitted = true
            }
            return !submitted || withTimeoutOrNull(30_000L) { finished.await() } == true
        }
    }

    private suspend fun hasRemainingData(manager: DownloadManager, cache: Cache, eligible: List<Entry>): Boolean {
        val ids = eligible.map { it.request.id }.toSet()
        val keys = eligible.map { it.cacheKey }.toSet()
        return withContext(NzikDispatchers.DATA) {
            val remainingRows = manager.downloadIndex.getDownloads().use { rows ->
                var found = false
                while (!found && rows.moveToNext()) found = rows.download.request.id in ids
                found
            }
            val spansRemain = keys.any { cache.getCachedSpans(it).isNotEmpty() }
            remainingRows || spansRemain || eligible.any { it.spans.any { span -> span.file.exists() } }
        }
    }

    private suspend fun removeCopies(
        retained: List<Entry>,
        currentMediaId: () -> String?,
        cache: Cache,
        manager: DownloadManager,
        target: Target,
        context: Context,
        indexedCount: Int,
        confirmedCount: Int,
    ): Outcome {
        var removed = 0
        for (entry in retained) {
            if (isPlaying(entry.request, currentMediaId())) continue
            val result = withContext(NzikDispatchers.DATA) {
                removeCopy(cache, manager.downloadIndex, target.root, entry) {
                    rootIdentity(target.root) == target.rootIdentity &&
                        target.commands == ProfileDownloadCommands.capture(context) &&
                        !LegacyMediaAccess.isProtected(context, target.commands.owner.id, ProfileDataItem.DOWNLOADS)
                }
            }
            when (result) {
                Outcome.COMPLETED -> removed++
                Outcome.FAILED -> return Outcome.FAILED
                Outcome.SKIPPED -> Unit
            }
        }

        return if (indexedCount + removed == confirmedCount) Outcome.COMPLETED else Outcome.SKIPPED
    }

    internal fun reserveIndexed(cache: Cache, entries: List<Entry>): Closeable? {
        val key = entries.first().cacheKey
        val keys = entries.map { it.request.id }.toSet() + key
        if (entries.none { it.markedOwner != null }) return StreamingCacheReaders.reserveIdle(cache, keys)
        if (entries.any { it.markedOwner != it.request.id }) return null
        return StreamingCacheReaders.reserveRetiredIdle(cache, keys)
    }

    internal fun unchangedEntries(confirmed: List<Entry>, current: List<Entry>, playing: String?): Set<Entry> {
        val confirmedSet = confirmed.toSet()
        val currentSet = current.toSet()
        val changedKeys = (
            confirmed.filter {
                it !in currentSet || isPlaying(it.request, playing) ||
                    it.markedOwner != null && isCurrentPlaybackCacheKey(it.cacheKey)
            } +
                current.filterNot(confirmedSet::contains)
            ).mapTo(mutableSetOf()) { it.cacheKey }
        return confirmedSet.filterTo(mutableSetOf()) { it.cacheKey !in changedKeys }
    }

    private val Entry.cacheKey get() = request.cacheKey
    private val DownloadRequest.cacheKey get() = customCacheKey ?: id

    private fun List<DownloadRequest>.playingKeys(mediaId: String?): Set<String> =
        filter { isPlaying(it, mediaId) }.mapTo(mutableSetOf()) { it.cacheKey }

    private fun excludePlayingEntries(entries: List<Entry>, playing: String?): List<Entry> {
        val protectedKeys = entries.map { it.request }.playingKeys(playing)
        return entries.filter { it.cacheKey !in protectedKeys }
    }

    private suspend fun readEntries(
        context: Context,
        manager: DownloadManager,
        root: File,
    ): List<Entry> = withContext(NzikDispatchers.DATA) {
        check(root.canonicalFile == root.absoluteFile)
        val cache = MyDownloadHelper.getDownloadCache(context)
        manager.downloadIndex.getDownloads().use { rows ->
            buildList<Entry> {
                while (rows.moveToNext()) {
                    val download = rows.download
                    val request = download.request
                    add(
                        Entry(
                            request, download.startTimeMs, spans(cache, request.cacheKey, root),
                            markedOwner = cache.uncertainOwner(request.cacheKey),
                        ),
                    )
                }
                addAll(markedEntries(cache, root, mapTo(mutableSetOf()) { it.cacheKey }))
            }.sortedBy { it.request.id }
        }
    }

    internal fun markedEntries(cache: Cache, root: File, indexedKeys: Set<String>): List<Entry> =
        cache.keys.mapNotNull { key ->
            if (key in indexedKeys) return@mapNotNull null
            val id = cache.uncertainOwner(key) ?: return@mapNotNull null
            val files = spans(cache, key, root)
            if (files.isEmpty()) return@mapNotNull null
            // Only carries the logical ID and physical key for selection, never sent to Media3.
            val request = DownloadRequest.Builder(id, Uri.EMPTY).setCustomCacheKey(key).build()
            Entry(request, 0L, files, cacheOnly = true)
        }

    internal fun removeCopy(
        cache: Cache,
        index: DownloadIndex,
        root: File,
        entry: Entry,
        isCurrent: () -> Boolean,
    ): Outcome {
        require(entry.cacheOnly)
        val key = entry.cacheKey
        val removed = cache.removeConfirmedCopy(
            index, key, entry.request.id,
            filesMatch = { spans(cache, key, root) == entry.spans },
            stillConfirmed = { isCurrent() && !isCurrentPlaybackCacheKey(key) },
        )
        return when {
            !removed -> Outcome.SKIPPED
            cache.getCachedSpans(key).isNotEmpty() || entry.spans.any { it.file.exists() } -> Outcome.FAILED
            else -> Outcome.COMPLETED
        }
    }

    private fun spans(cache: Cache, key: String, root: File): List<Span> =
        cache.getCachedSpans(key).map { span ->
            val file = ActiveStreamingCleanup.normalizeSpanFile(root, checkNotNull(span.file))
            Span(file, ProfileResetSnapshot.fingerprint(file))
        }.sortedBy { it.file.path }

    private fun isPlaying(request: DownloadRequest, mediaId: String?): Boolean {
        if (mediaId == null) return false
        val normalized = mediaId.substringAfterLast('/')
        return request.id == mediaId || request.id == normalized ||
            request.customCacheKey == mediaId || request.customCacheKey == normalized
    }
}
