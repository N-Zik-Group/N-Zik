package app.n_zik.android.data.downloads.offline

import java.io.Closeable
import java.util.UUID
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadIndex
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.core.media.options.downloadQualityFormatKey
import app.n_zik.android.core.network.metering.isConnectionMetered
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.cache.removeRetiredDownloadKey
import app.n_zik.android.data.downloads.manager.DownloadManagerBinding
import app.n_zik.android.data.downloads.metadata.downloadRequestEffectiveQuality
import app.n_zik.android.data.downloads.metadata.isCanonicalDownloadId
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.submission.DownloadCommandLedger
import app.n_zik.android.data.downloads.submission.canEnqueueDownload
import app.n_zik.android.data.downloads.submission.createDownloadRequest
import app.n_zik.android.data.downloads.submission.downloadAttemptCacheKey
import app.n_zik.android.data.downloads.submission.insertDownloadSong
import app.n_zik.android.data.downloads.submission.isExplicitDownloadItem
import app.n_zik.android.data.downloads.submission.matchesFailedDownload
import app.n_zik.android.data.downloads.submission.ownedFailedDownloadKey
import app.n_zik.android.data.downloads.submission.withCacheKey
import app.n_zik.android.data.profiles.legacy.LegacyMediaAccess
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.playback.services.download.DownloadCachePromotion
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.streaming.isCurrentPlaybackCacheKey
import app.n_zik.android.playback.services.streaming.isExplicitPlaybackTitle
import app.n_zik.android.playback.services.streaming.streamUrlCache

/** Coordinates cached copy admission, publication and cancellation for the captured profile. */
internal class OfflineDownloadCoordinator(
    private val helper: MyDownloadHelper,
    private val coroutineScope: CoroutineScope,
    private val ledger: DownloadCommandLedger,
    private val binding: DownloadManagerBinding,
) {
    private class OfflineCopy {
        var publicationClaimed = false
        var removeAfterPublication = false
    }

    private val offlineLock = Any()
    private val offlineCopies = mutableMapOf<Pair<ProfileDownloadCommands, String>, OfflineCopy>()

    private class OfflineBatch(val owner: ProfileDownloadCommands, val pending: MutableSet<String>)
    private val offlineBatches = mutableSetOf<OfflineBatch>()
    private val pausedOfflineOwners = mutableSetOf<ProfileDownloadCommands>()
    private var exiting = false

    private class OfflineCleanup(val owner: ProfileDownloadCommands, val ids: Set<String>?) {
        fun matches(owner: ProfileDownloadCommands, id: String): Boolean =
            this.owner == owner && (ids == null || id in ids)
    }

    private val offlineCleanups = mutableSetOf<OfflineCleanup>()

    /** Copies already available audio without opening the Room writer or starting a Media3 batch. */
    suspend fun copyCachedDownloadBatch(
        context: Context,
        items: List<MediaItem>,
        owner: ProfileDownloadCommands,
        requestAllowed: () -> Boolean,
    ) = withContext(NzikDispatchers.DATA) {
        if (!requestAllowed() || owner != ProfileDownloadCommands.capture(context)) return@withContext
        val targets = items.filterNot { it.isLocal }.distinctBy { it.mediaId }
        if (targets.isEmpty()) return@withContext
        val quality = context.preferences.getEnum(downloadQualityFormatKey, DownloadQualityFormat.Auto)
        val metered = context.isConnectionMetered()
        val admission = OfflineBatch(owner, targets.mapTo(mutableSetOf()) { it.mediaId })
        if (!admitBatch(context, owner, admission)) return@withContext
        try {
            var copied = 0
            ledger.forEachReady(targets, MediaItem::mediaId) { item ->
                if (copyBatchItem(context, owner, item, admission, quality, metered, requestAllowed)) copied++
            }
            if (!requestAllowed() || owner != ProfileDownloadCommands.capture(context)) return@withContext
            when (copied) {
                targets.size -> Toaster.s(R.string.downloads_offline_batch_completed, formatArgs = arrayOf(copied))
                0 -> Toaster.i(R.string.downloads_offline_batch_unavailable)
                else -> Toaster.w(R.string.downloads_offline_batch_partial, copied, targets.size - copied)
            }
        } finally {
            synchronized(offlineLock) { offlineBatches.remove(admission) }
        }
    }

    private fun admitBatch(context: Context, owner: ProfileDownloadCommands, admission: OfflineBatch): Boolean {
        synchronized(offlineLock) {
            if (exiting || owner in pausedOfflineOwners || owner.isPaused(context)) return false
            admission.pending.removeAll { id -> offlineCleanups.any { it.matches(owner, id) } }
            offlineBatches += admission
        }
        return true
    }

    private suspend fun copyBatchItem(
        context: Context,
        owner: ProfileDownloadCommands,
        item: MediaItem,
        admission: OfflineBatch,
        quality: DownloadQualityFormat,
        metered: Boolean,
        requestAllowed: () -> Boolean,
    ): Boolean {
        if (!requestAllowed() || owner != ProfileDownloadCommands.capture(context)) return false
        val id = item.mediaId
        fun mayCopy() = requestAllowed() && synchronized(offlineLock) { id in admission.pending }
        if (!mayCopy()) return false
        val accepted = ledger.withDownloadCommand(owner, id) {
            if (!mayCopy()) return@withDownloadCommand false
            promoteOfflineDownload(
                context, item, owner, announceRejection = false,
                requestedQuality = quality, metered = metered, requestAllowed = ::mayCopy,
            )
        }
        synchronized(offlineLock) { admission.pending.remove(id) }
        return accepted
    }

    suspend fun promoteOfflineDownload(
        context: Context,
        mediaItem: MediaItem,
        owner: ProfileDownloadCommands,
        announceRejection: Boolean = true,
        requestedQuality: DownloadQualityFormat? = null,
        metered: Boolean = context.isConnectionMetered(),
        requestAllowed: () -> Boolean = { true },
    ): Boolean {
        val id = mediaItem.mediaId
        if (!requestAllowed() || helper.downloads.value[id]?.state == Download.STATE_COMPLETED || owner.isPaused(context)) {
            return false
        }
        if (!isCanonicalDownloadId(id) || helper.downloadCacheLocation(context).dir == null ||
            LegacyMediaAccess.isProtected(context, owner.consumer.id, ProfileDataItem.DOWNLOADS)
        ) {
            if (announceRejection) Toaster.noInternet()
            return false
        }

        return OfflinePromotion(context, mediaItem, owner, announceRejection, requestAllowed)
            .run(requestedQuality, metered)
    }

    private inner class OfflinePromotion(
        private val context: Context,
        private val mediaItem: MediaItem,
        private val owner: ProfileDownloadCommands,
        private val announceRejection: Boolean,
        private val requestAllowed: () -> Boolean,
    ) {
        private val id = mediaItem.mediaId
        private val token = UUID.randomUUID().toString()
        private val key = owner to id
        private val admission = OfflineCopy()
        private var parentalAtPublication = false
        private var blocked = false

        suspend fun run(requestedQuality: DownloadQualityFormat?, metered: Boolean): Boolean {
            if (!reserve()) return false
            try {
                return copyToIndex(requestedQuality, metered)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("MyDownloadHelper").w(error, "Unable to save the cached download")
                if (announceRejection && isCurrent()) {
                    if (error is Cache.CacheException) Toaster.e(R.string.downloads_failed) else Toaster.noInternet()
                }
                return false
            } finally {
                synchronized(offlineLock) { offlineCopies.remove(key, admission) }
            }
        }

        private suspend fun copyToIndex(requestedQuality: DownloadQualityFormat?, metered: Boolean): Boolean {
            val index = helper.getDownloadManager(context).downloadIndex
            if (!helper.isBoundDownloadOwner(owner) || !isCurrent()) return false
            val indexed = index.getDownload(id)
            if (!canCopy(indexed)) return false
            val request = createDownloadRequest(context, mediaItem, token, requestedQuality, metered)
                .withCacheKey(downloadAttemptCacheKey(id, token))
            val quality = downloadRequestEffectiveQuality(request.data)?.name ?: return false
            val copied = copy(request, quality, index, indexed)
            if (copied && owner == ProfileDownloadCommands.capture(context)) {
                recordCopy(request, index)
            } else if (announceRejection && !blocked && isCurrent()) {
                Toaster.noInternet()
            }
            return copied
        }

        private fun reserve(): Boolean {
            // Service admission checks the same locks in this order.
            synchronized(helper) {
                if (ledger.hasPendingAddOrRemoval(owner, id)) return false
                synchronized(offlineLock) {
                    if (exiting || owner in pausedOfflineOwners || key in offlineCopies ||
                        offlineCleanups.any { it.matches(owner, id) }
                    ) return false
                    offlineCopies[key] = admission
                }
            }
            return true
        }

        private fun isAdmitted(): Boolean = requestAllowed() && synchronized(offlineLock) { offlineCopies[key] === admission }
        private fun isCurrent(): Boolean = isAdmitted() && owner == ProfileDownloadCommands.capture(context) && !owner.isPaused(context)

        private suspend fun canCopy(indexed: Download?): Boolean {
            // Wait until Media3's terminal event is reflected in the app before replacing its failure.
            if (indexed != null && helper.downloads.value[id]?.matchesFailedDownload(indexed) != true) {
                if (announceRejection && indexed.state != Download.STATE_COMPLETED) Toaster.noInternet()
                return false
            }
            if (!canEnqueueDownload(context, mediaItem, owner, announceRejection)) return false
            val parental = context.preferences.getBoolean(parentalControlEnabledKey, false)
            if (parental && Database.songTable.findByIdDirect(id)?.title?.isExplicitPlaybackTitle() == true) {
                if (announceRejection) Toaster.w(R.string.parental_control_is_enabled)
                return false
            }
            parentalAtPublication = parental
            return true
        }

        private suspend fun copy(
            request: DownloadRequest,
            quality: String,
            index: DownloadIndex,
            indexed: Download?,
        ): Boolean = DownloadCachePromotion.withOfflineSource(context, id, quality) { source, rendition, ownsSource ->
            copyOfflineDownload(helper.downloadCache, request, source, rendition, ::isAdmitted, ::canPublish) { download, onPublished ->
                publish(download, index, indexed, ownsSource, onPublished)
            }
        }

        private suspend fun canPublish(): Boolean {
            if (!isCurrent()) return false
            parentalAtPublication = context.preferences.getBoolean(parentalControlEnabledKey, false)
            blocked = parentalAtPublication && (isExplicitDownloadItem(mediaItem) ||
                Database.songTable.findByIdDirect(id)?.title?.isExplicitPlaybackTitle() == true)
            if (blocked && announceRejection) Toaster.w(R.string.parental_control_is_enabled)
            return !blocked
        }

        private fun publish(
            download: Download,
            index: DownloadIndex,
            indexed: Download?,
            ownsSource: () -> Boolean,
            onPublished: () -> Unit,
        ) {
            fun mayPublish(): Boolean = isCurrent() && ownsSource() && parentalAtPublication ==
                context.preferences.getBoolean(parentalControlEnabledKey, false)
            val published = binding.publishOfflineCopy(download, ::mayPublish, previousFailure = indexed) {
                if (!mayPublish()) return@publishOfflineCopy false
                synchronized(offlineLock) {
                    if (owner in pausedOfflineOwners || offlineCopies[key] !== admission) return@synchronized false
                    admission.publicationClaimed = true
                    true
                }
            }
            if (!published) return
            onPublished()
            streamUrlCache.invalidate(id)
            if (owner == ProfileDownloadCommands.capture(context)) helper.syncDownloads(download, owner)
            indexed?.ownedFailedDownloadKey()?.let { retiredKey ->
                coroutineScope.launch {
                    removeRetiredDownloadKey(
                        context, owner, index, helper.downloadCache, retiredKey, ::isCurrentPlaybackCacheKey,
                    )
                }
            }
            val remove = synchronized(offlineLock) {
                offlineCopies.remove(key, admission)
                admission.removeAfterPublication
            }
            if (remove && owner == ProfileDownloadCommands.capture(context)) {
                ledger.removeDownloadInternal(context, id, owner)
            }
        }

        private suspend fun recordCopy(request: DownloadRequest, index: DownloadIndex) {
            insertDownloadSong(context, mediaItem, owner)
            helper.downloads.value[id]?.takeIf { it.request == request && it.state == Download.STATE_COMPLETED }
                ?.let { download ->
                    binding.publishDownloadFormat(context, download, owner, isCurrentIndexRow = {
                        !ledger.isDownloadRemovalPending(owner, id) &&
                            index.getDownload(id)?.let { it.state == Download.STATE_COMPLETED && it.request == request } == true
                    })
                }
        }
    }

    /** Consumes removal immediately or forwards it once the claimed row reaches Media3. */
    fun cancelOfflineDownloadCopy(owner: ProfileDownloadCommands, id: String): Boolean = synchronized(offlineLock) {
        val key = owner to id
        offlineBatches.forEach { if (it.owner == owner) it.pending.remove(id) }
        val admission = offlineCopies[key] ?: return@synchronized false
        if (admission.publicationClaimed) admission.removeAfterPublication = true else offlineCopies.remove(key)
        true
    }

    fun cancelOfflineDownloadCopies(owner: ProfileDownloadCommands, ids: Set<String>? = null) = synchronized(offlineLock) {
        offlineBatches.forEach { batch ->
            if (batch.owner == owner) {
                if (ids == null) batch.pending.clear() else batch.pending.removeAll(ids)
            }
        }
        offlineCopies.entries.removeAll { (key, admission) ->
            !admission.publicationClaimed && owner == key.first && (ids == null || key.second in ids)
        }
    }

    fun pauseDownloadCommands(context: Context, owner: ProfileDownloadCommands) {
        synchronized(offlineLock) {
            pausedOfflineOwners += owner
            cancelOfflineDownloadCopies(owner)
        }
        owner.setPaused(context, true)
    }

    fun resumeDownloadCommands(context: Context, owner: ProfileDownloadCommands) {
        owner.setPaused(context, false)
        synchronized(offlineLock) { pausedOfflineOwners.remove(owner) }
    }

    /** Invalidates local stages before the process commits to exiting. */
    fun cancelOfflineDownloadsForExit() {
        synchronized(offlineLock) {
            exiting = true
            offlineBatches.forEach { it.pending.clear() }
            offlineCopies.entries.removeAll { !it.value.publicationClaimed }
        }
    }

    fun hasOfflineDownloadCopies(owner: ProfileDownloadCommands): Boolean =
        synchronized(offlineLock) {
            offlineCopies.keys.any { it.first == owner } || offlineBatches.any { it.owner == owner && it.pending.isNotEmpty() }
        }

    fun beginOfflineDownloadCleanup(owner: ProfileDownloadCommands, ids: Set<String>? = null): Closeable =
        synchronized(offlineLock) {
            val cleanup = OfflineCleanup(owner, ids)
            offlineCleanups += cleanup
            cancelOfflineDownloadCopies(owner, ids)
            Closeable { synchronized(offlineLock) { offlineCleanups.remove(cleanup) } }
        }

    fun hasCopy(owner: ProfileDownloadCommands, id: String): Boolean =
        synchronized(offlineLock) { owner to id in offlineCopies }
}
