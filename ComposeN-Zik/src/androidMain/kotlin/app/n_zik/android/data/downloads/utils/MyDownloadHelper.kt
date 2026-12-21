@file:JvmName("MyDownloadHelperKt")
@file:JvmMultifileClass

package app.n_zik.android.data.downloads.utils

import java.io.Closeable
import java.io.InterruptedIOException

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import timber.log.Timber

import app.n_zik.android.data.profiles.storage.ProfileDataDirNames
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.cache.DownloadCacheLocation
import app.n_zik.android.data.downloads.utils.cache.DownloadCacheSpace
import app.n_zik.android.data.downloads.utils.cache.resolveDownloadCacheLocation
import app.n_zik.android.data.downloads.utils.offline.OfflineDownloadCoordinator
import app.n_zik.android.data.downloads.utils.progress.BatchDownloadProgress
import app.n_zik.android.data.downloads.utils.progress.DownloadProgressTracker
import app.n_zik.android.data.downloads.utils.startup.restoreDownloadsOnForeground
import app.n_zik.android.data.downloads.utils.startup.startPendingStartupTransfers
import app.n_zik.android.data.downloads.utils.submission.DownloadCommandLedger
import app.n_zik.android.data.downloads.utils.submission.DownloadSubmission
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.sabr.SabrIntegrity
import app.n_zik.android.playback.services.sabr.downloadAvailable
import app.n_zik.android.playback.services.streaming.StreamUrlCache
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.downloads.utils.manager.DownloadManagerBinding
import app.n_zik.android.data.downloads.utils.manager.download
import app.n_zik.android.data.downloads.utils.manager.removeDownload

/** Process-wide entry point for downloads and the state they publish to the app. */
object MyDownloadHelper {
    private val coroutineScope = NzikDispatchers.fireAndForget(
        NzikDispatchers.DATA +
                CoroutineName("MyDownloadService-Executor-Scope")
    )

    // Scheduling seam lets the failure test exercise the real toast deterministically.
    internal var scheduleDownloadRequest: (ProfileDownloadCommands, Context, DownloadRequest) -> Result<Unit> =
        ProfileDownloadCommands::sendAdd

    const val DOWNLOAD_NOTIFICATION_CHANNEL_ID = "download_channel"

    /** The base (unsuffixed) downloads directory name, see [ProfileDataDirNames.DOWNLOADS_DIR]. */
    const val CACHE_DIRNAME = ProfileDataDirNames.DOWNLOADS_DIR

    /** The process cache, available after download cache initialization. */
    lateinit var downloadCache: Cache
    private val downloadCacheSpace = DownloadCacheSpace()
    internal lateinit var downloadCacheBytes: Flow<Long>
        private set

    /** The current quality, available after manager initialization. */
    @Volatile lateinit var downloadQualityFormat: DownloadQualityFormat

    // URL cache with LRU eviction (max 500 entries): uses StreamUrlCache for headers/client tracking
    internal val songUrlCache = StreamUrlCache()

    /** The downloads shown in the library and queue. */
    var downloads = MutableStateFlow<Map<String, Download>>(emptyMap())

    /** Shares one availability scan across all subscribed rows. */
    internal val visibleDownloads by lazy {
        combine(flow { emitAll(downloads) }, SabrIntegrity.downloadRevision) { entries, _ ->
            val cache = boundDownloadCache() ?: return@combine entries
            runInterruptible {
                entries.filterValues { download ->
                    download.state != Download.STATE_COMPLETED || cache.downloadAvailable(download)
                }
            }
        }.retryWhen { failure, _ ->
            if (failure !is InterruptedIOException && failure !is IllegalStateException) return@retryWhen false
            Timber.tag("MyDownloadHelper").w("Retrying interrupted download inspection")
            emit(emptyMap())
            delay(1_000L)
            true
        }.stateIn(coroutineScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), emptyMap())
    }

    /** The maintenance row starts empty and tracks manager events for this process. */
    var sessionDownloads = MutableStateFlow<Map<String, Download>>(emptyMap())

    private val progressTracker = DownloadProgressTracker()

    /** Live download progress shared by the app and Bridge. */
    val progresses = progressTracker.progresses

    /** Defers the stale-download toast until the app window has focus. */
    internal val pendingStaleStartupCount = MutableStateFlow(0)

    internal val batchProgress = BatchDownloadProgress()
    val batchTotal: Int get() = batchProgress.batchTotal
    val batchCompleted: Int get() = batchProgress.batchCompleted
    val isBatchActive: Boolean get() = batchProgress.isBatchActive

    private val commandLedger = DownloadCommandLedger(this, coroutineScope)
    internal val recoveringDownloads get() = commandLedger.recovering
    private val managerBinding = DownloadManagerBinding(this, coroutineScope, commandLedger, progressTracker)
    internal val observedNetworkBlock get() = managerBinding.networkPause?.observedNetworkBlock
    internal val offlinePause get() = managerBinding.offlinePause
    internal val activeCleanup get() = managerBinding.activeCleanup
    internal fun suspendForDownloadNetwork(context: Context, manager: DownloadManager): Boolean =
        managerBinding.networkPause?.suspendIfBlocked(context, manager) == true

    private val offline = OfflineDownloadCoordinator(this, coroutineScope, commandLedger, managerBinding)
    private val submission = DownloadSubmission(this, coroutineScope, commandLedger, offline)

    /** Whether the library has a completed download for the track. */
    fun isSongDownloaded(songId: String): Boolean {
        return downloads.value[songId]?.state == Download.STATE_COMPLETED
    }

    internal fun launchMediaBatch(
        owner: ProfileDownloadCommands,
        start: (() -> Unit)?,
        submit: suspend () -> Unit,
    ) {
        val job = coroutineScope.launch(start = CoroutineStart.LAZY) { submit() }
        synchronized(this) {
            start?.invoke()
            batchProgress.register(job, owner, online = start != null)
        }
        job.invokeOnCompletion { synchronized(this) { batchProgress.finish(job, 0) } }
        job.start()
    }

    internal suspend fun finishMediaBatch(accepted: Int) {
        val job = currentCoroutineContext().job
        synchronized(this) { batchProgress.finish(job, accepted) }
    }

    internal suspend fun forEachReadySong(songs: List<Song>, submit: suspend (Song) -> Unit) =
        commandLedger.forEachReady(songs, Song::id, submit)

    internal suspend fun forEachReadyMediaItem(items: List<MediaItem>, submit: suspend (MediaItem) -> Unit) =
        commandLedger.forEachReady(items, MediaItem::mediaId, submit)

    @Synchronized
    fun startBatchDownload(total: Int) = batchProgress.startBatchDownload(total)

    @Synchronized
    internal fun completeBatchAttempt(request: DownloadRequest) = batchProgress.complete(request)

    @Synchronized
    internal fun resetIdleBatch() = batchProgress.resetIfIdle()

    @Synchronized
    internal fun cancelBatchSubmissions(owner: ProfileDownloadCommands?) {
        batchProgress.cancel(owner)
        commandLedger.cancelBatchAdds(owner)
    }

    @Synchronized
    fun resetBatch() = batchProgress.resetBatch()

    /** Observes the current library entry for the track. */
    fun getDownload(songId: String): Flow<Download?> {
        return downloads.map { it[songId] }
    }

    /** Seeds the download library from the bound Media3 index. */
    @Synchronized
    fun getDownloads() = managerBinding.getDownloads()

    /** Returns the process download manager, binding it to the active profile on first use. */
    @Synchronized
    fun getDownloadManager(context: Context): DownloadManager = managerBinding.getDownloadManager(context)

    internal fun downloadCacheLocation(context: Context): DownloadCacheLocation = resolveDownloadCacheLocation(context)

    /** Opens the cache on first use and starts exposing its size. */
    @Synchronized
    fun getDownloadCache(context: Context): Cache {
        if (!MyDownloadHelper::downloadCache.isInitialized) {
            downloadCache = managerBinding.initDownloadCache(context, downloadCacheSpace)
            downloadCacheBytes = downloadCacheSpace.bytes(downloadCache)
        }

        return downloadCache
    }

    @Synchronized
    internal fun boundDownloadCache(): Cache? =
        if (MyDownloadHelper::downloadCache.isInitialized) downloadCache else null

    internal fun isBoundDownloadOwner(owner: ProfileDownloadCommands): Boolean =
        managerBinding.isBoundDownloadOwner(owner)

    internal fun ownsPlaybackFormatPublication(
        songId: String,
        expected: Download?,
        allowUninitializedIndex: Boolean = false,
    ): Boolean = managerBinding.ownsPlaybackFormatPublication(songId, expected, allowUninitializedIndex)

    internal fun isNotificationCancellationPending(id: String): Boolean =
        managerBinding.isNotificationCancellationPending(id)

    internal fun cancelNotificationDownloads(context: Context, owner: ProfileDownloadCommands) =
        managerBinding.cancelNotificationDownloads(context, owner) {
            cancelBatchSubmissions(owner)
            offline.cancelOfflineDownloadCopies(owner)
        }

    internal suspend fun restoreDownloadsOnForeground(context: Context) =
        managerBinding.restoreDownloadsOnForeground(context)

    internal suspend fun startRestoredDownloads(context: Context, owner: ProfileDownloadCommands, manager: DownloadManager) =
        startPendingStartupTransfers(context, owner, manager)

    /** Checks completed spans and SABR digests off the application looper at startup. */
    internal suspend fun revalidateCompletedDownloads(
        context: Context,
        downloadManager: DownloadManager,
        isOwnerCurrent: () -> Boolean = { true },
    ): Map<Download, Long> = managerBinding.revalidateCompletedDownloads(context, downloadManager, isOwnerCurrent)

    /** Receives download events for the session row, including tests without a live manager. */
    @Synchronized
    internal fun syncDownloads(
        download: Download,
        owner: ProfileDownloadCommands? = null,
        removed: Boolean = false,
    ) = managerBinding.syncDownloads(download, owner, removed)

    /** Queues a manual download for the active profile. */
    fun addDownload(context: Context, mediaItem: MediaItem) = submission.addDownload(context, mediaItem)

    /** Runs optional preparation after admission checks and before queuing the download. */
    internal fun addDownload(context: Context, mediaItem: MediaItem, beforeEnqueue: (() -> Unit)?) =
        submission.addDownload(context, mediaItem, beforeEnqueue)

    internal suspend fun addDownloadInBatch(
        context: Context,
        mediaItem: MediaItem,
        owner: ProfileDownloadCommands,
    ): Boolean = submission.addDownloadInBatch(context, mediaItem, owner)

    internal suspend fun copyCachedDownloadBatch(
        context: Context,
        items: List<MediaItem>,
        owner: ProfileDownloadCommands,
        requestAllowed: () -> Boolean = { true },
    ) = offline.copyCachedDownloadBatch(context, items, owner, requestAllowed)

    internal suspend fun addDownloadInternal(
        context: Context,
        mediaItem: MediaItem,
        owner: ProfileDownloadCommands? = ProfileDownloadCommands.capture(context),
        skipExisting: Boolean = false,
        submitted: Boolean = false,
    ) = submission.addDownloadInternal(context, mediaItem, owner, skipExisting, submitted)

    internal fun cancelOfflineDownloadCopy(owner: ProfileDownloadCommands, id: String): Boolean =
        offline.cancelOfflineDownloadCopy(owner, id)

    internal fun pauseDownloadCommands(context: Context, owner: ProfileDownloadCommands) =
        offline.pauseDownloadCommands(context, owner)

    internal fun resumeDownloadCommands(context: Context, owner: ProfileDownloadCommands) =
        offline.resumeDownloadCommands(context, owner)

    internal fun cancelOfflineDownloadsForExit() {
        cancelBatchSubmissions(null)
        offline.cancelOfflineDownloadsForExit()
    }

    internal fun hasOfflineDownloadCopies(owner: ProfileDownloadCommands): Boolean = offline.hasOfflineDownloadCopies(owner)

    internal fun beginOfflineDownloadCleanup(owner: ProfileDownloadCommands, ids: Set<String>? = null): Closeable =
        offline.beginOfflineDownloadCleanup(owner, ids)

    internal suspend fun prepareManualDownload(
        context: Context,
        owner: ProfileDownloadCommands,
        request: DownloadRequest,
        manager: DownloadManager,
        allowed: () -> Boolean,
    ): DownloadRequest? = try {
        commandLedger.prepareManualDownload(owner, request, manager, ownsStorage = {
            owner == ProfileDownloadCommands.capture(context)
        }) {
            !offline.hasCopy(owner, request.id) && allowed()
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Timber.tag("MyDownloadHelper").w("Manual download preparation failed")
        null
    }

    internal fun stageQualityReplacement(
        context: Context,
        owner: ProfileDownloadCommands,
        request: DownloadRequest,
    ): DownloadRequest? = managerBinding.stageQualityReplacement(context, owner, request)

    internal fun cancelQualityReplacements(manager: DownloadManager, id: String) =
        managerBinding.cancelQualityReplacements(manager, id)

    internal fun reserveQualityReplacement(owner: ProfileDownloadCommands, request: DownloadRequest): Boolean =
        commandLedger.reserveQualityReplacement(owner, request)

    internal fun admitQualityReplacement(owner: ProfileDownloadCommands, request: DownloadRequest): Boolean =
        commandLedger.admitQualityReplacement(owner, request)

    internal fun releaseRejectedQualityReplacement(request: DownloadRequest): Boolean =
        commandLedger.releaseRejectedQualityReplacement(request)

    internal fun releaseDownloadAdd(request: DownloadRequest) = commandLedger.releaseDownloadAdd(request)

    /** Queues removal for the active profile. */
    fun removeDownload(context: Context, mediaItem: MediaItem) = submission.removeDownload(context, mediaItem)

    internal suspend fun requestDownloadRemoval(context: Context, mediaItem: MediaItem, owner: ProfileDownloadCommands) =
        submission.requestDownloadRemoval(context, mediaItem, owner)

    internal fun queueRawDownloadRemoval(context: Context, mediaId: String, owner: ProfileDownloadCommands) =
        commandLedger.queueRawDownloadRemoval(context, mediaId, owner)

    internal fun removalIntersectsCleanup(mediaId: String): Boolean = commandLedger.removalIntersectsCleanup(mediaId)

    internal fun releaseDownloadRemoval(mediaId: String, token: String) =
        commandLedger.releaseDownloadRemoval(mediaId, token)

    /** Captures the owner, requested quality and candidates shown in the confirmation. */
    internal data class QualityRefresh(
        val owner: ProfileDownloadCommands,
        val quality: DownloadQualityFormat,
        val songIds: List<String>,
    )

    internal suspend fun prepareQualityRefresh(context: Context): QualityRefresh? = submission.prepareQualityRefresh(context)

    internal suspend fun updateDownloads(context: Context, refresh: QualityRefresh): Int? =
        submission.updateDownloads(context, refresh)

    /** Resumes transfers for the active profile. */
    fun resumeDownloads(context: Context) = submission.resumeDownloads(context)

    internal fun downloadNewlyLiked(context: Context, mediaItem: MediaItem) = submission.downloadNewlyLiked(context, mediaItem)

    internal fun removeNewlyUnliked(context: Context, mediaItem: MediaItem) = submission.removeNewlyUnliked(context, mediaItem)

    internal fun downloadBookmarkedAlbum(context: Context, albumId: String, previousAlbumFetch: Long?) =
        submission.downloadBookmarkedAlbum(context, albumId, previousAlbumFetch)

    internal suspend fun downloadBookmarkedPlaylist(
        context: Context,
        browseId: String?,
        playlist: Playlist? = null,
        completeTracks: List<MediaItem>? = null,
    ) = submission.downloadBookmarkedPlaylist(context, browseId, playlist, completeTracks)

    /** Adds, stops or removes a track according to its current download state. */
    fun handleDownload(context: Context, song: Song, removeIfDownloaded: Boolean = false) =
        submission.handleDownload(context, song, removeIfDownloaded)
}

/** Call on [NzikDispatchers.DATA] so cache and database initialization stay off the UI thread. */
internal suspend fun initDownloadManagerOffMain(context: Context) {
    runCatching {
        MyDownloadHelper.getDownloadManager(context)
    }.onFailure { e ->
        Timber.tag("MyDownloadHelper").e(e, "Download manager init failed")
    }
}
