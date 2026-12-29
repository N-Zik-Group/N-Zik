package app.n_zik.android.data.downloads.submission

import java.util.UUID
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.manager.download
import app.n_zik.android.data.downloads.manager.removeDownload
import app.n_zik.android.data.downloads.metadata.DownloadMetadataJournal
import app.n_zik.android.data.downloads.metadata.enqueueBookmarkedAlbumTracks
import app.n_zik.android.data.downloads.metadata.enqueueBookmarkedPlaylistTracks
import app.n_zik.android.data.downloads.metadata.enqueueNewlyLikedSong
import app.n_zik.android.data.downloads.metadata.removeNewlyUnlikedSong
import app.n_zik.android.data.downloads.offline.OfflineDownloadCoordinator
import app.n_zik.android.data.downloads.progress.BatchSubmission
import app.n_zik.android.data.downloads.progress.BatchSubmissionStopped
import app.n_zik.android.data.downloads.progress.currentBatchJob
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.validation.captureQualityRefresh
import app.n_zik.android.data.downloads.validation.qualityRefreshMediaItem
import app.n_zik.android.data.downloads.validation.submitQualityRefresh
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal

internal class DownloadSubmission(
    private val helper: MyDownloadHelper,
    private val coroutineScope: CoroutineScope,
    private val ledger: DownloadCommandLedger,
    private val offline: OfflineDownloadCoordinator,
) {
    private val downloadPreparationSemaphore = Semaphore(3)

    fun addDownload(context: Context, mediaItem: MediaItem) {
        addDownload(context, mediaItem, beforeEnqueue = null)
    }

    /** Runs optional preparation after admission checks and before queuing the download. */
    fun addDownload(context: Context, mediaItem: MediaItem, beforeEnqueue: (() -> Unit)?) {
        val owner = ProfileDownloadCommands.capture(context) ?: return
        enqueueDownload(context, mediaItem, owner, skipExisting = false, beforeEnqueue = beforeEnqueue)
    }

    private fun enqueueDownload(
        context: Context,
        mediaItem: MediaItem,
        owner: ProfileDownloadCommands,
        skipExisting: Boolean,
        beforeEnqueue: (() -> Unit)? = null,
    ) {
        if (!canEnqueueDownload(context, mediaItem, owner)) return
        beforeEnqueue?.invoke()
        submitDownload(context, mediaItem, owner, skipExisting)
    }

    /** Submits a track only if it is eligible for the current batch and download owner. */
    suspend fun addDownloadInBatch(
        context: Context,
        mediaItem: MediaItem,
        owner: ProfileDownloadCommands,
    ): Boolean {
        val batch = currentCoroutineContext()[BatchSubmission]
        if (!ledger.awaitBatchRecovery(mediaItem.mediaId)) return false
        batch?.ensureAllowed()
        if (!canStartManualDownload(helper.downloads.value[mediaItem.mediaId]?.state)) return false
        if (!canEnqueueDownload(context, mediaItem, owner)) return false
        if (owner != ProfileDownloadCommands.capture(context)) return false
        if (!isNetworkConnected(context)) {
            Toaster.noInternet()
            if (batch != null) throw BatchSubmissionStopped()
            return false
        }
        val batchJob = currentBatchJob()
        val scheduled = ledger.withDownloadCommand(owner, mediaItem.mediaId) {
            batch?.ensureAllowed()
            if (!canStartManualDownload(helper.downloads.value[mediaItem.mediaId]?.state) ||
                ledger.hasActiveCommand(mediaItem.mediaId) || !canEnqueueDownload(context, mediaItem, owner)
            ) return@withDownloadCommand null
            if (!isNetworkConnected(context)) {
                Toaster.noInternet()
                if (batch != null) throw BatchSubmissionStopped()
                return@withDownloadCommand null
            }
            insertDownloadSong(context, mediaItem, owner)
            prepareAndScheduleDownload(context, mediaItem, owner, batchJob = batchJob)
        }
        if (scheduled != null) coroutineScope.launch { preloadDownloadMetadata(context, scheduled, owner) }
        return scheduled != null
    }

    private fun submitDownload(
        context: Context,
        mediaItem: MediaItem,
        owner: ProfileDownloadCommands,
        skipExisting: Boolean,
    ) {
        // Join the track's queue before dispatching to DATA so a following removal cannot overtake.
        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            addDownloadInternal(context, mediaItem, owner, skipExisting, submitted = true)
        }
    }

    /** Preloads lyrics and artwork after the add command leaves the queue. */
    suspend fun addDownloadInternal(
        context: Context,
        mediaItem: MediaItem,
        owner: ProfileDownloadCommands?,
        skipExisting: Boolean,
        submitted: Boolean,
    ) {
        if (owner == null) return
        val preload = ledger.withDownloadCommand(owner, mediaItem.mediaId) {
            if (owner != ProfileDownloadCommands.capture(context)) return@withDownloadCommand null
            if (submitted && !isNetworkConnected(context)) {
                if (!skipExisting) offline.promoteOfflineDownload(context, mediaItem, owner)
                return@withDownloadCommand null
            }
            if (submitted) insertDownloadSong(context, mediaItem, owner)
            prepareAndScheduleDownload(context, mediaItem, owner, skipExisting)
        }
        if (preload != null) preloadDownloadMetadata(context, preload, owner)
    }

    private suspend fun prepareAndScheduleDownload(
        context: Context,
        mediaItem: MediaItem,
        owner: ProfileDownloadCommands,
        skipExisting: Boolean = false,
        replacementQuality: DownloadQualityFormat? = null,
        batchJob: Job? = null,
    ): DownloadRequest? = downloadPreparationSemaphore.withPermit {
        val batch = currentCoroutineContext()[BatchSubmission]
        batch?.ensureAllowed()
        if (owner != ProfileDownloadCommands.capture(context)) return@withPermit null
        if (skipExisting && ledger.isDownloadAlreadyRequested(owner, mediaItem.mediaId)) return@withPermit null
        val token = UUID.randomUUID().toString()
        val downloadRequest = createDownloadRequest(context, mediaItem, token, replacementQuality)
        if (owner != ProfileDownloadCommands.capture(context)) return@withPermit null

        batch?.ensureAllowed()
        val reserved = reserveRequest(
            owner, mediaItem, token, skipExisting, downloadRequest, replacementQuality, batchJob,
        )
        if (!reserved) return@withPermit null
        var accepted = false
        try {
            // Recovery may have claimed this id between entering the queue and reserving the add.
            ledger.awaitCorruptRemoval(mediaItem.mediaId)
            batch?.ensureAllowed()
            if (owner != ProfileDownloadCommands.capture(context)) return@withPermit null
            registerDownloadMetadata(owner, mediaItem, downloadRequest, DownloadMetadataJournal(context, owner)) {
                !ledger.isAttemptRemovalPending(owner, mediaItem.mediaId, token)
            }
            currentCoroutineContext().ensureActive()
            batch?.ensureAllowed()
            if (!submitRequest(owner, context, downloadRequest, replacementQuality)) return@withPermit null
            accepted = true
            downloadRequest
        } finally {
            if (!accepted) {
                releaseRejectedRequest(batchJob, token, downloadRequest, replacementQuality)
            }
        }
    }

    private fun releaseRejectedRequest(
        batchJob: Job?,
        token: String,
        downloadRequest: DownloadRequest,
        replacementQuality: DownloadQualityFormat?,
    ) {
        if (batchJob != null) synchronized(helper) { helper.batchProgress.discard(token) }
        if (replacementQuality == null) ledger.releaseDownloadAdd(downloadRequest)
        else ledger.releaseRejectedQualityReplacement(downloadRequest)
    }

    private fun reserveRequest(
        owner: ProfileDownloadCommands,
        mediaItem: MediaItem,
        token: String,
        skipExisting: Boolean,
        downloadRequest: DownloadRequest,
        replacementQuality: DownloadQualityFormat?,
        batchJob: Job?,
    ): Boolean {
        return synchronized(helper) {
            batchJob?.ensureActive()
            val added = if (replacementQuality == null) {
                ledger.reserveDownloadAdd(owner, mediaItem.mediaId, token, skipExisting, batchJob?.let { downloadRequest })
            } else {
                ledger.reserveQualityReplacement(owner, downloadRequest)
            }
            if (added && batchJob != null) helper.batchProgress.track(batchJob, token)
            added
        }
    }

    private suspend fun submitRequest(
        owner: ProfileDownloadCommands,
        context: Context,
        downloadRequest: DownloadRequest,
        replacementQuality: DownloadQualityFormat?,
    ): Boolean {
        val submission = if (replacementQuality == null) {
            helper.scheduleDownloadRequest(owner, context, downloadRequest)
        } else {
            owner.sendReplacement(context, downloadRequest, replacementQuality)
        }
        val error = submission.exceptionOrNull()
        if (error is CancellationException) throw error
        if (error != null) {
            Timber.tag("MyDownloadHelper").e(error, "Unable to schedule download")
            if (replacementQuality == null) Toaster.e(R.string.downloads_failed)
            return false
        }
        return true
    }

    fun removeDownload(context: Context, mediaItem: MediaItem) {
        if (mediaItem.isLocal) return
        val owner = ProfileDownloadCommands.capture(context) ?: return
        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                requestDownloadRemoval(context, mediaItem, owner)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("MyDownloadHelper").e(error, "Unable to schedule download removal")
            }
        }
    }

    /** Returns once Android accepts the command for the captured download owner. */
    suspend fun requestDownloadRemoval(context: Context, mediaItem: MediaItem, owner: ProfileDownloadCommands) {
        require(!mediaItem.isLocal) { "A local track has no download to remove" }
        if (owner == ProfileDownloadCommands.capture(context) && offline.cancelOfflineDownloadCopy(owner, mediaItem.mediaId)) return
        ledger.withDownloadCommand(owner, mediaItem.mediaId) {
            ledger.removeDownloadInternal(context, mediaItem.mediaId, owner)
        }
    }

    suspend fun prepareQualityRefresh(context: Context): MyDownloadHelper.QualityRefresh? =
        helper.captureQualityRefresh(context)

    suspend fun updateDownloads(context: Context, refresh: MyDownloadHelper.QualityRefresh): Int? =
        helper.submitQualityRefresh(context, refresh, coroutineScope) { songId ->
            val (owner, quality) = refresh
            val batchJob = currentBatchJob()
            ledger.withDownloadCommand(owner, songId) {
                if (owner != ProfileDownloadCommands.capture(context)) return@withDownloadCommand null
                val item = qualityRefreshMediaItem(songId)
                helper.songUrlCache.invalidate(songId)
                prepareAndScheduleDownload(context, item, owner, replacementQuality = quality, batchJob = batchJob)
            }
        }

    fun resumeDownloads(context: Context) {
        val target = ProfileDownloadCommands.capture(context) ?: return
        context.startService(target.intent(context, DownloadService.ACTION_RESUME_DOWNLOADS))
    }

    /** Enqueues a newly liked title using the current profile's download settings. */
    fun downloadNewlyLiked(context: Context, mediaItem: MediaItem) {
        enqueueNewlyLikedSong(context, mediaItem) { item, owner ->
            enqueueDownload(context, item, owner, skipExisting = true)
        }
    }

    /** Removes a title that leaves favorites when like-based downloads are enabled. */
    fun removeNewlyUnliked(context: Context, mediaItem: MediaItem) {
        removeNewlyUnlikedSong(context, mediaItem) { removeDownload(context, it) }
    }

    /** Uses cached tracks for a known album and fetches uncached online albums on demand. */
    fun downloadBookmarkedAlbum(context: Context, albumId: String, previousAlbumFetch: Long?) {
        enqueueBookmarkedAlbumTracks(context, coroutineScope, albumId, previousAlbumFetch) { item, owner ->
            enqueueDownload(context, item, owner, skipExisting = true)
        }
    }

    /** Downloads the saved membership or loads the full remote source for a new music playlist. */
    suspend fun downloadBookmarkedPlaylist(
        context: Context,
        browseId: String?,
        playlist: Playlist?,
        completeTracks: List<MediaItem>?,
    ) {
        enqueueBookmarkedPlaylistTracks(context, browseId, playlist, completeTracks) { item, owner ->
            enqueueDownload(context, item, owner, skipExisting = true)
        }
    }

    fun handleDownload(context: Context, song: Song, removeIfDownloaded: Boolean) {
        if (song.isLocal) return

        val download = helper.downloads.value.values.firstOrNull { it.request.id == song.id }
        val isDownloaded = download?.state == Download.STATE_COMPLETED
        val isDownloading = download?.state == Download.STATE_DOWNLOADING ||
            download?.state == Download.STATE_QUEUED ||
            download?.state == Download.STATE_RESTARTING

        when {
            isDownloading -> {
                removeDownload(context, song.asMediaItem)
            }
            isDownloaded && removeIfDownloaded -> {
                removeDownload(context, song.asMediaItem)
            }
            !isDownloaded && !isDownloading -> {
                addDownload(context, song.asMediaItem)
            }
        }
    }
}

internal fun canEnqueueDownload(
    context: Context,
    mediaItem: MediaItem,
    owner: ProfileDownloadCommands,
    announceRejection: Boolean = true,
): Boolean {
    if (mediaItem.isLocal || owner != ProfileDownloadCommands.capture(context)) return false

    if (context.preferences.getBoolean(parentalControlEnabledKey, false) && isExplicitDownloadItem(mediaItem)) {
        if (announceRejection) Toaster.w(R.string.parental_control_is_enabled)
        return false
    }

    return true
}

internal fun isExplicitDownloadItem(mediaItem: MediaItem): Boolean {
    val title = mediaItem.mediaMetadata.title?.toString().orEmpty()
    return mediaItem.isExplicit || title.hasExplicitPrefix() || title.startsWith("\uD83C\uDD74 ")
}

internal fun insertDownloadSong(context: Context, mediaItem: MediaItem, owner: ProfileDownloadCommands) {
    Database.asyncTransaction {
        if (owner == ProfileDownloadCommands.capture(context)) insertIgnore(mediaItem, autoFix = false)
    }
}
