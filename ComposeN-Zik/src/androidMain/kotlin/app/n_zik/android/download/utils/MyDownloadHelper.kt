package app.n_zik.android.download.utils

import app.n_zik.android.core.database.Database
import app.n_zik.android.core.maintenance.DownloadRevalidationRecord
import app.n_zik.android.core.maintenance.MaintenanceDownloadRevalidationState
import app.n_zik.android.core.maintenance.MaintenanceDownloadSelfHealState
import app.n_zik.android.core.maintenance.MaintenanceStateStore
import app.n_zik.android.core.profiles.ProfileDataDirNames
import app.n_zik.android.core.profiles.LegacyMediaAccess
import app.n_zik.android.core.profiles.ProfileDataItem
import app.n_zik.android.core.profiles.cacheDatabaseProvider
import app.n_zik.android.core.profiles.downloadsDir
import app.n_zik.android.core.profiles.profileDataPrefs
import app.n_zik.android.core.profiles.profileSharedItems
import app.n_zik.android.core.profiles.resolveProfileDataDirNames
import app.n_zik.android.core.profiles.settingsProfileFor
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.util.UUID
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap

import app.n_zik.android.download.services.DownloadProgressNotification
import app.n_zik.android.download.services.MyDownloadService
import app.n_zik.android.download.services.ProfileDownloadCommands

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.DownloadIndex
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.offline.Downloader
import androidx.media3.exoplayer.scheduler.Requirements
import app.n_zik.android.utils.artistTextOrDb
import app.n_zik.android.playback.services.preserveLegacyDownloadFormat
import app.n_zik.android.playback.services.withStoredDownloadTracking
import app.n_zik.android.playback.services.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.DownloadCdnRetry
import app.n_zik.android.playback.services.DownloadCachePromotion
import app.n_zik.android.playback.services.DownloadStreamFormat
import app.n_zik.android.playback.services.isCurrentPlaybackCacheKey
import app.n_zik.android.playback.services.isExplicitPlaybackTitle
import app.n_zik.android.playback.services.streamUrlCache
import app.n_zik.android.playback.services.StreamingCacheReaders
import app.n_zik.android.playback.services.createDownloadDataSourceFactory
import app.n_zik.android.playback.services.downloadQualityToInnerTubeX
import app.n_zik.android.playback.services.expectedSabrDigest
import app.n_zik.android.playback.services.matchesSabrDigest
import app.n_zik.android.playback.services.verifySabrDigest
import app.n_zik.android.playback.services.playbackDownloadFormat
import app.n_zik.android.playback.services.playbackDownloadLength
import app.n_zik.android.playback.services.verifyCompletedRestoredDownload
import app.n_zik.android.playback.services.verifyRestoredDownload
import app.n_zik.android.playback.services.upsertSongFormat
import app.n_zik.android.playback.services.upsertSongInfo

import app.n_zik.android.enums.DownloadQualityFormat
import app.n_zik.android.enums.downloadQualityFormatKey
import app.n_zik.android.enums.ExoPlayerDiskDownloadCacheMaxSize
import app.n_zik.android.models.Format
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.autoDownloadSongKey
import app.n_zik.android.utils.autoDownloadSongWhenAlbumBookmarkedKey
import app.n_zik.android.utils.autoDownloadSongWhenLikedKey
import app.n_zik.android.utils.downloadSyncedLyrics
import app.n_zik.android.utils.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.isConnectionMetered
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.android.utils.preferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import app.n_zik.android.utils.ExternalUris
import app.n_zik.android.core.coil.ImageCacheFactory

import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.asExecutor
import timber.log.Timber
import kotlin.io.path.createTempDirectory
import app.n_zik.android.hasExplicitPrefix
import app.n_zik.android.utils.isExplicit
import app.n_zik.android.cleanPrefix
import app.n_zik.android.R
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.innertube.YtMusic
import app.n_zik.android.utils.autoDownloadSongWhenPlaylistBookmarkedKey
import app.n_zik.android.core.ondevice.isDeviceAlbumId
import app.n_zik.android.core.database.playlistLinkKind
import app.n_zik.android.core.database.PlaylistLinkKind
import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.components.playlist.loadPlaylistSource

@UnstableApi
/**
 * The resolved (cache dir, index DB name) of a profile's downloads
 * (spec-profile-data-separation): [dir] is null when the download cache is Disabled —
 * the caller then uses a process-local temp dir named [tempDirName] that deletes itself
 * after close. [indexDbName] is the base `exoplayer_internal.db` when the downloads are
 * shared, the suffixed `exoplayer_internal_<id>.db` when they are separate.
 */
internal data class DownloadCacheLocation(
    val dir: File?,
    val tempDirName: String,
    val indexDbName: String,
)

object MyDownloadHelper {
    private val coroutineScope = NzikDispatchers.fireAndForget(
        NzikDispatchers.DATA +
                CoroutineName("MyDownloadService-Executor-Scope")
    )

    // Semaphore to limit concurrent download preparation (avoids overwhelming the API)
    private val downloadPreparationSemaphore = Semaphore(3)

    private class DownloadCommandLock {
        val mutex = Mutex()
        var users = 0
    }

    private val downloadCommandLocks = mutableMapOf<Pair<ProfileDownloadCommands, String>, DownloadCommandLock>()
    private val pendingDownloadAdds = mutableMapOf<Pair<ProfileDownloadCommands, String>, String>()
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
    private val cachedCleanupJobs = ConcurrentHashMap.newKeySet<DownloadRequest>()
    private class OfflineCleanup(val owner: ProfileDownloadCommands, val ids: Set<String>?) {
        fun matches(owner: ProfileDownloadCommands, id: String): Boolean =
            this.owner == owner && (ids == null || id in ids)
    }

    private val offlineCleanups = mutableSetOf<OfflineCleanup>()
    private val canonicalVideoId = Regex("[A-Za-z0-9_-]{11}")
    private val resolvedDownloadFormats = ConcurrentHashMap<DownloadRequest, DownloadStreamFormat>()
    private data class RestartReservation(val token: String, val lease: Closeable)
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

    // Scheduling seam lets the failure test exercise the real toast deterministically.
    internal var scheduleDownloadRequest: (ProfileDownloadCommands, Context, DownloadRequest) -> Result<Unit> =
        ProfileDownloadCommands::sendAdd

    // While the class is not a singleton (lifecycle), there should only be one download state at a time

    const val DOWNLOAD_NOTIFICATION_CHANNEL_ID = "download_channel"

    /** The base (unsuffixed) downloads directory name — see [ProfileDataDirNames.DOWNLOADS_DIR]. */
    const val CACHE_DIRNAME = ProfileDataDirNames.DOWNLOADS_DIR

    private lateinit var databaseProvider: DatabaseProvider
    lateinit var downloadCache: Cache
    private val downloadCacheSpace = DownloadCacheSpace()
    internal lateinit var downloadCacheBytes: Flow<Long>
        private set

    private lateinit var downloadManager: DownloadManager
    private lateinit var attemptIndex: DownloadAttemptIndex
    private lateinit var notificationCancellation: DownloadNotificationCancellation
    private val startupManager = MutableStateFlow<DownloadManager?>(null)
    @Volatile private var downloadManagerOwner: ProfileDownloadCommands? = null
    @Volatile lateinit var downloadQualityFormat: DownloadQualityFormat

    /** Non-null while the download-quality preferences listener is registered (registration guard). */
    private var downloadQualityPreferenceListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    // URL cache with LRU eviction (max 500 entries): uses StreamUrlCache for headers/client tracking
    internal val songUrlCache = app.n_zik.android.playback.services.StreamUrlCache()


    var downloads = MutableStateFlow<Map<String, Download>>(emptyMap())

    /** The maintenance row starts empty and tracks manager events for this process. */
    var sessionDownloads = MutableStateFlow<Map<String, Download>>(emptyMap())

    private val mutableProgresses = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progresses = mutableProgresses.asStateFlow()

    /** Defers the stale-download toast until the app window has focus. */
    internal val pendingStaleStartupCount = MutableStateFlow(0)

    // Batch download tracking for "download all" progress notification
    var batchTotal = 0
        private set
    var batchCompleted = 0
        private set
    var isBatchActive = false
        private set

    fun isSongDownloaded(songId: String): Boolean {
        return downloads.value.values.any {
            it.state == Download.STATE_COMPLETED && it.request.id == songId
        }
    }

    @Synchronized
    fun startBatchDownload(total: Int) {
        batchTotal = total
        batchCompleted = 0
        isBatchActive = true
        Timber.tag("MyDownloadHelper").d("startBatchDownload: total=$total")
    }

    @Synchronized
    fun incrementBatchCompleted() {
        if (!isBatchActive) return
        batchCompleted += 1
    }

    @Synchronized
    fun skipBatchCompleted(count: Int) {
        if (!isBatchActive) return
        batchCompleted += count
        Timber.tag("MyDownloadHelper").d("skipBatchCompleted: skipped=$count, completed=$batchCompleted")
    }

    @Synchronized
    fun resetBatch() {
        batchTotal = 0
        batchCompleted = 0
        isBatchActive = false
    }

    fun getDownload(songId: String): Flow<Download?> {
        return downloads.map { it[songId] }

    }

    @SuppressLint("LongLogTag")
    @Synchronized
    fun getDownloads() {
        val result = mutableMapOf<String, Download>()
        downloadManager.downloadIndex.getDownloads().use { cursor ->
            while (cursor.moveToNext()) {
                val download = cursor.download
                if (download.request.replacementSongId() == null && download.state != Download.STATE_REMOVING) {
                    result[download.request.id] = download.forDownloadQueue()
                }
            }
        }
        downloads.value = result

    }

    @Synchronized
    fun getDownloadManager(context: Context): DownloadManager {
        ensureDownloadManagerInitialized(context)
        return downloadManager
    }

    /**
     * The (cache dir, index DB name) of the ACTIVE profile's downloads
     * (spec-profile-data-separation): the profile's own suffixed folder + suffixed index
     * when the downloads are separate, the base folder + base index when they are shared
     * (governed by the BASE profile's settings — see [downloadsDir]); [DownloadCacheLocation.dir]
     * is null when the (effective) download cache is Disabled — the caller then uses a
     * process-local temp dir named [DownloadCacheLocation.tempDirName] that deletes itself
     * after close. Extracted from [initDownloadCache] so the resolution is unit-testable.
     */
    internal fun downloadCacheLocation( context: Context ): DownloadCacheLocation {
        val profileId = getActiveProfile( context )
        val names = resolveProfileDataDirNames( profileId, context.profileSharedItems( profileId ) )
        return DownloadCacheLocation( downloadsDir( context, profileId ), names.downloadsDir, names.downloadsIndexDb )
    }

    @Synchronized
    private fun initDownloadCache( context: Context ): Cache {
        val active = getActiveProfile(context)
        LegacyMediaAccess.reader(context, active, ProfileDataItem.DOWNLOADS)?.let { return it }
        val location = downloadCacheLocation( context )
        val owner = settingsProfileFor(context, active, ProfileDataItem.DOWNLOADS)
        val settings = profileDataPrefs(context, owner)
        val cacheSize = settings.getEnum(exoPlayerDiskDownloadCacheMaxSizeKey, ExoPlayerDiskDownloadCacheMaxSize.`2GB`)
        val quota = when (cacheSize) {
            ExoPlayerDiskDownloadCacheMaxSize.Unlimited -> Long.MAX_VALUE
            ExoPlayerDiskDownloadCacheMaxSize.Disabled -> 0L
            else -> cacheSize.bytes
        }
        val cacheDir = location.dir ?:
            // Temporary directory deletes itself after close
            // It means songs remain on device as long as it's open
            createTempDirectory( location.tempDirName ).toFile()

        // Ensure this location exists
        cacheDir.mkdirs()

        val evictor = if (location.dir == null) LeastRecentlyUsedCacheEvictor(cacheSize.bytes) else NoOpCacheEvictor()
        val cache = SimpleCache(
            cacheDir, downloadCacheSpace.evictor(evictor), getDatabaseProvider(context, location.indexDbName),
        )
        return if (location.dir == null || quota == Long.MAX_VALUE) cache
        else DownloadQuotaCache(cache, quota, cacheDir.canonicalFile)
    }

    @Synchronized
    fun getDownloadCache( context: Context ): Cache {
        if (!MyDownloadHelper::downloadCache.isInitialized) {
            downloadCache = initDownloadCache(context)
            downloadCacheBytes = downloadCacheSpace.bytes(downloadCache)
        }

        return downloadCache
    }

    @Synchronized
    internal fun boundDownloadCache(): Cache? =
        if (MyDownloadHelper::downloadCache.isInitialized) downloadCache else null

    @Synchronized
    private fun ensureDownloadManagerInitialized(context: Context) {
        downloadQualityFormat =
            context.preferences.getEnum(downloadQualityFormatKey, DownloadQualityFormat.Auto)

        registerDownloadQualityPreferenceListener(context)

        if (!MyDownloadHelper::downloadManager.isInitialized) {
            val active = getActiveProfile(context)
            val protected = LegacyMediaAccess.isProtected(context, active, ProfileDataItem.DOWNLOADS)
            val commandOwner = ProfileDownloadCommands.capture(context)
            downloadManagerOwner = commandOwner
            val cache = getDownloadCache(context)
            val executor = NzikDispatchers.DATA.asExecutor()
            val provider = getDatabaseProvider(context, LegacyMediaAccess.downloadIndex(context, active, downloadIndexDbName(context)))
            val isOwnerCurrent = {
                !protected && commandOwner != null && commandOwner == ProfileDownloadCommands.capture(context)
            }
            notificationCancellation = DownloadNotificationCancellation(isOwnerCurrent)
            attemptIndex = DownloadAttemptIndex(
                DefaultDownloadIndex(provider), provider, cache, notificationCancellation, isOwnerCurrent,
            )
            val progressTicker = DownloadProgressTicker()
            downloadManager = DownloadManager(
                context,
                attemptIndex,
                { request ->
                    val requestedQuality = downloadRequestQuality(request.data) ?: downloadQualityFormat
                    val pinnedQuality = downloadRequestEffectiveQuality(request.data)
                    val effectiveQuality = pinnedQuality ?: downloadQualityToInnerTubeX(requestedQuality, context.isConnectionMetered())
                    val videoId = request.replacementSongId() ?: request.id
                    val restored = attemptIndex.wasRestored(request)
                    val cdnRetry = DownloadCdnRetry()
                    fun createDownloader(): Downloader {
                        val upstream = createDownloadDataSourceFactory(
                            videoId, effectiveQuality, cache, request.cacheKey, cdnRetry, verifyResumedRanges = restored,
                            allowDurableAlternates = pinnedQuality != null,
                            isOwnerCurrent = isOwnerCurrent,
                        ) { resolved ->
                            cache.storeDownloadTechnicalFormat(request.cacheKey, videoId, resolved)
                            resolvedDownloadFormats[request] = resolved
                        }
                        val source = CacheDataSource.Factory()
                            .setCache(cache)
                            .setUpstreamDataSourceFactory(upstream)
                        val downloader = DefaultDownloaderFactory(source, executor).createDownloader(request)
                        return object : Downloader by downloader {
                            override fun download(progressListener: Downloader.ProgressListener?) {
                                downloader.download(progressListener)
                                if (!isOwnerCurrent()) throw IOException("The download owner changed")
                                val representation = cache.getContentMetadata(request.cacheKey)
                                    .get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
                                if (representation?.substringAfterLast('|')?.startsWith("sabr:") == true) {
                                    verifyCompletedRestoredDownload(videoId, cache, request.cacheKey)
                                }
                            }
                        }
                    }
                    if (restored) RestoredDownloader(
                        createDownloader = ::createDownloader,
                        verifyPartial = { verifyRestoredDownload(videoId, cache, request.cacheKey) },
                        verifyComplete = { verifyCompletedRestoredDownload(videoId, cache, request.cacheKey) },
                        discardPartial = {
                            if (commandOwner != ProfileDownloadCommands.capture(context)) {
                                throw IOException("The download owner changed")
                            }
                            cdnRetry.validateSession()
                            val key = request.cacheKey
                            val lease = StreamingCacheReaders.reserveIdle(cache, setOf(key))
                                ?: throw IOException("The interrupted download is in use")
                            lease.use { cache.removeResource(key) }
                            cdnRetry.onRestoredRangeDiscarded()
                            resolvedDownloadFormats.remove(request)
                        },
                    ) else createDownloader()
                },
            ).apply {
                maxParallelDownloads = 3
                minRetryCount = 2
                requirements = Requirements(Requirements.NETWORK)

                val wasPaused = ProfileDownloadCommands.capture(context)?.isPaused(context) == true
                if (wasPaused || protected) {
                    pauseDownloads()
                }

                addListener(notificationCancellation)
                addListener(
                    object : DownloadManager.Listener {

                        override fun onDownloadChanged(
                            downloadManager: DownloadManager,
                            download: Download,
                            finalException: Exception?
                        ) = run {
                            val replacementId = download.request.replacementSongId()
                            if (replacementId != null) {
                                onReplacementChanged(context, downloadManager, download, replacementId, commandOwner, cache)
                                return@run
                            }
                            // Invalidate in-flight online resolutions before exposing the offline completion.
                            if (download.state == Download.STATE_COMPLETED) {
                                streamUrlCache.invalidate(download.request.id)
                            }
                            syncDownloads(download, commandOwner)
                            if (download.state == Download.STATE_DOWNLOADING) {
                                progressTicker.onTransferStarted()
                            }
                            releaseRestartReservation(download)
                            when (download.state) {
                                Download.STATE_COMPLETED -> publishDownloadFormat(context, download, commandOwner)
                                Download.STATE_FAILED -> resolvedDownloadFormats.remove(download.request)
                            }
                        }

                        override fun onDownloadRemoved(
                            downloadManager: DownloadManager,
                            download: Download
                        ) = run {
                            resolvedDownloadFormats.remove(download.request)
                            val replacementId = download.request.replacementSongId()
                            if (replacementId != null) {
                                attemptIndex.finish(download.request.id)
                                releaseDownloadAdd(download.request.copyWithId(replacementId))
                                return@run
                            }
                            syncDownloads(download, commandOwner, removed = true)
                            releaseRestartReservation(download, removed = true)
                            // Clean up progress when removed
                            mutableProgresses.update { it.toMutableMap().apply { remove(download.request.id) } }
                        }
                    }
                )
            }

            // Centralized polling job
            coroutineScope.launch {
                while (isActive) {
                    val currentDownloads = try {
                        downloadManager.currentDownloads
                    } catch (e: Exception) {
                        emptyList<Download>()
                    }

                    if (currentDownloads.isNotEmpty()) {
                        mutableProgresses.update { progresses ->
                            val newMap = progresses.toMutableMap()
                            var changed = false
                            currentDownloads.filter { it.request.replacementSongId() == null }.forEach { download ->
                                val progress = if (download.contentLength > 0) {
                                    download.bytesDownloaded.toFloat() / download.contentLength
                                } else {
                                    0f
                                }
                                if (newMap[download.request.id] != progress) {
                                    newMap[download.request.id] = progress
                                    changed = true
                                }
                            }
                            if (changed) newMap else progresses
                        }
                    }

                    progressTicker.awaitNextSample(currentDownloads.isNotEmpty())
                }
            }
            try {
                getDownloads()
                // File checks cost one stat per span and must stay off Media3's application looper.
                if (!protected) coroutineScope.launch {
                    val manager = downloadManager
                    val verified = revalidateCompletedDownloads(context, manager, isOwnerCurrent)
                    if (commandOwner != null) {
                        for ((download, length) in verified) {
                            scheduleCachedCleanup(context, download, commandOwner)
                            try {
                                recoverCompletedDownloadFormat(cache, manager.downloadIndex, download, length) {
                                    isOwnerCurrent() && !isDownloadRemovalPending(commandOwner, download.request.id)
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                Timber.tag("MyDownloadHelper").w(error, "Unable to repair completed download metadata")
                            }
                        }
                    }
                }
            } catch (error: Exception) {
                Timber.tag("MyDownloadHelper").w(error, "Unable to seed the download library from the index")
            }
            val manager = downloadManager
            Handler(manager.applicationLooper).post {
                manager.whenInitialized {
                    // A cleanup callback cannot arrive for rejected rows removed directly from the index.
                    val pending = manager.currentDownloads.asSequence()
                        .filter { it.request.replacementSongId() == null && it.state != Download.STATE_REMOVING }
                        .associate { it.request.id to it.forDownloadQueue() }
                    downloads.update { rows -> rows.filterValues { it.isTerminalState } + pending }
                    startupManager.value = manager
                    if (!protected && commandOwner != null) coroutineScope.launch {
                        recoverAbandonedDownloads(context, commandOwner, manager.downloadIndex, cache)
                    }
                }
            }
        }
    }

    internal fun isBoundDownloadOwner(owner: ProfileDownloadCommands): Boolean = downloadManagerOwner == owner

    internal fun ownsPlaybackFormatPublication(songId: String, expected: Download?): Boolean {
        val index = startupManager.value?.downloadIndex ?: return false
        val current = index.getDownload(songId)
        if (expected == null) return current?.state != Download.STATE_COMPLETED
        return current?.state == Download.STATE_COMPLETED && !current.hasNotificationCancellation() &&
            current.request == expected.request && current.startTimeMs == expected.startTimeMs &&
            current.updateTimeMs == expected.updateTimeMs && current.contentLength == expected.contentLength
    }

    internal fun isNotificationCancellationPending(id: String): Boolean =
        ::notificationCancellation.isInitialized && notificationCancellation.isPending(id)

    internal fun cancelNotificationDownloads(context: Context, owner: ProfileDownloadCommands) {
        if (!isBoundDownloadOwner(owner)) return
        cancelOfflineDownloadCopies(owner)
        val manager = getDownloadManager(context)
        val cache = boundDownloadCache() ?: return
        manager.whenInitialized {
            val keysInUse = (manager.currentDownloads + downloads.value.values)
                .groupBy { it.request.progressiveCacheKey }
            notificationCancellation.cancelOngoing(manager) { row ->
                val request = row.request
                val key = request.progressiveCacheKey
                if (keysInUse[key].orEmpty().any { it.request.id != request.id }) null
                else reserveNotificationCancellation(owner, request, cache)
            }
        }
    }

    @Synchronized
    private fun reserveNotificationCancellation(
        owner: ProfileDownloadCommands,
        request: DownloadRequest,
        cache: Cache,
    ): Closeable? {
        val id = request.id
        val commandKey = owner to id
        if (commandKey in pendingDownloadAdds || commandKey in pendingDownloadRemovals) return null
        val restart = restartReservations[id]
        if (restart != null && restart.token == downloadAddToken(request.data).orEmpty()) {
            // The restart's worker still holds these keys. Transfer its lease to the cancellation.
            restartReservations.remove(id)
            return restart.lease
        }
        return StreamingCacheReaders.reserveIdle(cache, setOf(id, request.progressiveCacheKey))
    }

    internal suspend fun restoreDownloadsOnForeground(context: Context) {
        val manager = startupManager.first { it != null } ?: return
        val owner = ProfileDownloadCommands.capture(context)
        val protected = LegacyMediaAccess.isProtected(context, getActiveProfile(context), ProfileDataItem.DOWNLOADS)
        val paused = owner?.isPaused(context) == true
        val queue = if (protected || owner == null || !isBoundDownloadOwner(owner)) emptyList()
        else manager.currentDownloads
        DownloadProgressNotification(context).reconcilePaused(queue, paused, batchTotal, batchCompleted)
        if (!paused && owner != null && queue.any(Download::isPendingStartupTransfer)) {
            startRestoredDownloads(context, owner, manager)
        }
    }

    internal suspend fun startRestoredDownloads(context: Context, owner: ProfileDownloadCommands, manager: DownloadManager) {
        repeat(3) { attempt ->
            if (!isBoundDownloadOwner(owner) || owner != ProfileDownloadCommands.capture(context) ||
                owner.isPaused(context) || manager.currentDownloads.none(Download::isPendingStartupTransfer)
            ) return
            val error = owner.sendRestore(context).exceptionOrNull() ?: return
            if (error !is IllegalStateException || attempt == 2) {
                Timber.tag("MyDownloadHelper").w(error, "The pending download queue could not be started")
                return
            }
            delay(1_000L)
        }
    }

    /** Checks completed spans and SABR digests off the application looper at startup. */
    internal fun revalidateCompletedDownloads(
        context: Context,
        downloadManager: DownloadManager,
        isOwnerCurrent: () -> Boolean = { true },
    ): Map<Download, Long> {
        val cache = downloadCache
        val completed = downloads.value.values.filter { it.state == Download.STATE_COMPLETED }
        val unreadable = mutableSetOf<Download>()
        val verified = buildMap {
            for (download in completed) {
                if (!isOwnerCurrent()) return emptyMap()
                val key = download.request.cacheKey
                val length = DownloadValidator.validatedDownloadLength(cache, key, download.contentLength) ?: continue
                try {
                    if (cache.verifySabrDigest(key)) put(download, length)
                } catch (_: InterruptedIOException) {
                    return emptyMap()
                } catch (failure: IOException) {
                    unreadable.add(download)
                    Timber.tag("MyDownloadHelper").w(failure, "Could not revalidate completed audio")
                }
            }
        }
        val stale = synchronized(this) {
            if (!isOwnerCurrent()) return emptyMap()
            val activeCommands = (pendingDownloadAdds.keys + pendingQualityReplacements.keys + pendingDownloadRemovals.keys)
                .mapTo(mutableSetOf()) { it.second }
            val candidates = completed.filter { attempt ->
                attempt !in verified && attempt !in unreadable && downloads.value[attempt.request.id] === attempt &&
                    attempt.request.id !in activeCommands
            }
            if (candidates.isNotEmpty()) {
                val attemptsById = candidates.associateBy { it.request.id }
                downloads.update { map -> map.filterNot { (id, current) -> attemptsById[id] === current } }
                candidates.forEach { downloadManager.removeDownload(it.request.id) }
            }
            candidates
        }
        val staleIds = stale.map { it.request.id }
        if (staleIds.isEmpty()) {
            Timber.tag("MyDownloadHelper").d("Download re-validation: completed library intact")
            runCatching {
                MaintenanceStateStore.saveDownloadRevalidation(
                    context,
                    MaintenanceDownloadRevalidationState(System.currentTimeMillis(), 0, emptyList()),
                )
            }.onFailure { Timber.tag("MyDownloadHelper").w(it, "Failed to save the download re-validation state") }
            // The S2 row gets its dated startup state too — all five rows share the
            // "date · status" shape, a real self-heal overwrites the clean state
            saveSelfHealCleanRun(context)
            return verified
        }
        val removedTracks = stale.map { download ->
            DownloadRevalidationRecord(
                mediaId = download.request.id,
                title = download.request.data.decodeToString().takeIf { it.isNotBlank() } ?: download.request.id,
            )
        }
        Timber.tag("MyDownloadHelper").w(
            "Download re-validation: removing ${staleIds.size} stale completed entr${if (staleIds.size == 1) "y" else "ies"}: $staleIds"
        )
        runCatching {
            MaintenanceStateStore.saveDownloadRevalidation(
                context,
                MaintenanceDownloadRevalidationState(System.currentTimeMillis(), staleIds.size, removedTracks),
            )
        }.onFailure { Timber.tag("MyDownloadHelper").w(it, "Failed to save the download re-validation state") }
        // The dated S2 startup state on a removing run too (nothing to heal at startup)
        saveSelfHealCleanRun(context)
        pendingStaleStartupCount.value = staleIds.size
        return verified
    }

    /** Records the S2 startup clean run (empty mediaId = "nothing to heal") so the "Download self-heal" row carries a date like the other boot-pass rows — a real pre-playback self-heal overwrites it with the healed track. */
    private fun saveSelfHealCleanRun(context: Context) {
        runCatching {
            MaintenanceStateStore.saveDownloadSelfHeal(
                context,
                MaintenanceDownloadSelfHealState(System.currentTimeMillis(), "", ""),
            )
        }.onFailure { Timber.tag("MyDownloadHelper").w(it, "Failed to save the download self-heal state") }
    }

    /** Download-manager event sink — internal (not private) as the test seam MyDownloadHelperSessionDownloadsTest drives, so the session-row invariant is covered without a live [DownloadManager]. */
    @Synchronized
    internal fun syncDownloads(
        download: Download,
        owner: ProfileDownloadCommands? = null,
        removed: Boolean = false,
    ) {
        downloads.update { map ->
            map.toMutableMap().apply {
                if (removed || download.state == Download.STATE_REMOVING) {
                    remove(download.request.id)
                } else {
                    set(download.request.id, download.forDownloadQueue())
                }
            }
        }
        if (owner != null) {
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
        // Same event-driven update for the session row (never seeded from the index, so
        // the Downloads row resets to empty on every process start)
        sessionDownloads.update { map ->
            map.toMutableMap().apply {
                if (removed || download.state == Download.STATE_REMOVING) {
                    remove(download.request.id)
                } else {
                    set(download.request.id, download)
                }
            }
        }
        if (download.state == Download.STATE_COMPLETED || download.state == Download.STATE_FAILED) {
            mutableProgresses.update { it.toMutableMap().apply { remove(download.request.id) } }
        }
    }

    /** The Media3 index database of the ACTIVE profile's downloads (spec-profile-data-separation): the base `exoplayer_internal.db` when the downloads are shared (or the profile is the base), the suffixed `exoplayer_internal_<id>.db` when they are separate — same resolution as [downloadCacheLocation]. */
    private fun downloadIndexDbName(context: Context): String = downloadCacheLocation(context).indexDbName

    @Synchronized
    private fun getDatabaseProvider(context: Context, dbName: String): DatabaseProvider {
        if (!MyDownloadHelper::databaseProvider.isInitialized) databaseProvider =
            cacheDatabaseProvider(context, dbName)
        return databaseProvider
    }

    fun addDownload(context: Context, mediaItem: MediaItem) {
        addDownload(context, mediaItem, beforeEnqueue = null)
    }

    /** Runs optional preparation after admission checks and before queuing the download. */
    internal fun addDownload(context: Context, mediaItem: MediaItem, beforeEnqueue: (() -> Unit)?) {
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
    internal suspend fun addDownloadInBatch(
        context: Context,
        mediaItem: MediaItem,
        owner: ProfileDownloadCommands,
    ): Boolean {
        if (!canStartManualDownload(downloads.value[mediaItem.mediaId]?.state)) return false
        if (!canEnqueueDownload(context, mediaItem, owner)) return false
        if (owner != ProfileDownloadCommands.capture(context)) return false
        if (!isNetworkConnected(context)) {
            Toaster.noInternet()
            return false
        }
        val scheduled = withDownloadCommand(owner, mediaItem.mediaId) {
            if (!canStartManualDownload(downloads.value[mediaItem.mediaId]?.state)) return@withDownloadCommand false
            if (!isNetworkConnected(context)) {
                Toaster.noInternet()
                return@withDownloadCommand false
            }
            insertDownloadSong(context, mediaItem, owner)
            prepareAndScheduleDownload(context, mediaItem, owner)
        }
        if (scheduled) coroutineScope.launch { preloadDownloadMetadata(context, mediaItem, owner) }
        return scheduled
    }

    /** Copies already available audio without opening the Room writer or starting a Media3 batch. */
    internal suspend fun copyCachedDownloadBatch(
        context: Context,
        items: List<MediaItem>,
        owner: ProfileDownloadCommands,
        requestAllowed: () -> Boolean = { true },
    ) = withContext(NzikDispatchers.DATA) {
        if (!requestAllowed() || owner != ProfileDownloadCommands.capture(context)) return@withContext
        val targets = items.filterNot { it.isLocal }.distinctBy { it.mediaId }
        if (targets.isEmpty()) return@withContext
        val quality = context.preferences.getEnum(downloadQualityFormatKey, DownloadQualityFormat.Auto)
        val metered = context.isConnectionMetered()
        val admission = OfflineBatch(owner, targets.mapTo(mutableSetOf()) { it.mediaId })
        synchronized(offlineLock) {
            if (exiting || owner in pausedOfflineOwners || owner.isPaused(context)) return@withContext
            admission.pending.removeAll { id -> offlineCleanups.any { it.matches(owner, id) } }
            offlineBatches += admission
        }
        try {
            var copied = 0
            for (item in targets) {
                if (!requestAllowed() || owner != ProfileDownloadCommands.capture(context)) break
                val id = item.mediaId
                fun mayCopy() = requestAllowed() && synchronized(offlineLock) { id in admission.pending }
                if (!mayCopy()) continue
                val accepted = withDownloadCommand(owner, id) {
                    if (!mayCopy()) return@withDownloadCommand false
                    promoteOfflineDownload(
                        context, item, owner, announceRejection = false,
                        requestedQuality = quality, metered = metered, requestAllowed = ::mayCopy,
                    )
                }
                synchronized(offlineLock) { admission.pending.remove(id) }
                if (accepted) copied++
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

    private fun canEnqueueDownload(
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

    private fun isExplicitDownloadItem(mediaItem: MediaItem): Boolean {
        val title = mediaItem.mediaMetadata.title?.toString().orEmpty()
        return mediaItem.isExplicit || title.hasExplicitPrefix() || title.startsWith("\uD83C\uDD74 ")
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

    private fun insertDownloadSong(context: Context, mediaItem: MediaItem, owner: ProfileDownloadCommands) {
        Database.asyncTransaction {
            if (owner == ProfileDownloadCommands.capture(context)) insertIgnore(mediaItem, autoFix = false)
        }
    }

    /** Runs commands for the same profile and track in arrival order, with independent tracks using separate locks. */
    private suspend fun <T> withDownloadCommand(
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
                    command()
                }
            }
        } finally {
            synchronized(downloadCommandLocks) {
                if (--lock.users == 0) downloadCommandLocks.remove(key)
            }
        }
    }

    /** Preloads lyrics and artwork after the add command leaves the queue. */
    internal suspend fun addDownloadInternal(
        context: Context,
        mediaItem: MediaItem,
        owner: ProfileDownloadCommands? = ProfileDownloadCommands.capture(context),
        skipExisting: Boolean = false,
        submitted: Boolean = false,
    ) {
        if (owner == null) return
        val preload = withDownloadCommand(owner, mediaItem.mediaId) {
            if (owner != ProfileDownloadCommands.capture(context)) return@withDownloadCommand false
            if (submitted && !isNetworkConnected(context)) {
                if (!skipExisting) promoteOfflineDownload(context, mediaItem, owner)
                return@withDownloadCommand false
            }
            if (submitted) insertDownloadSong(context, mediaItem, owner)
            val scheduled = prepareAndScheduleDownload(context, mediaItem, owner, skipExisting)
            !skipExisting || scheduled
        }
        if (preload) preloadDownloadMetadata(context, mediaItem, owner)
    }

    private suspend fun promoteOfflineDownload(
        context: Context,
        mediaItem: MediaItem,
        owner: ProfileDownloadCommands,
        announceRejection: Boolean = true,
        requestedQuality: DownloadQualityFormat? = null,
        metered: Boolean = context.isConnectionMetered(),
        requestAllowed: () -> Boolean = { true },
    ): Boolean {
        val id = mediaItem.mediaId
        if (!requestAllowed() || downloads.value[id]?.state == Download.STATE_COMPLETED || owner.isPaused(context)) {
            return false
        }
        if (!id.matches(canonicalVideoId) || downloadCacheLocation(context).dir == null ||
            LegacyMediaAccess.isProtected(context, owner.consumer.id, ProfileDataItem.DOWNLOADS)
        ) {
            if (announceRejection) Toaster.noInternet()
            return false
        }

        val token = UUID.randomUUID().toString()
        val key = owner to id
        val admission = OfflineCopy()
        synchronized(this) {
            if (key in pendingDownloadAdds || key in pendingDownloadRemovals) return false
            synchronized(offlineLock) {
                if (exiting || owner in pausedOfflineOwners || key in offlineCopies ||
                    offlineCleanups.any { it.matches(owner, id) }
                ) return false
                offlineCopies[key] = admission
            }
        }
        fun isAdmitted(): Boolean = requestAllowed() && synchronized(offlineLock) { offlineCopies[key] === admission }
        fun isCurrent(): Boolean = isAdmitted() && owner == ProfileDownloadCommands.capture(context) && !owner.isPaused(context)

        try {
            val index = getDownloadManager(context).downloadIndex
            if (!isBoundDownloadOwner(owner) || !isCurrent()) return false
            val indexed = index.getDownload(id)
            // Wait until Media3's terminal event is reflected in the app before replacing its failure.
            if (indexed != null && downloads.value[id]?.matchesFailedDownload(indexed) != true) {
                if (announceRejection && indexed.state != Download.STATE_COMPLETED) Toaster.noInternet()
                return false
            }
            if (!canEnqueueDownload(context, mediaItem, owner, announceRejection)) return false
            val parental = context.preferences.getBoolean(parentalControlEnabledKey, false)
            if (parental && Database.songTable.findByIdDirect(id)?.title?.isExplicitPlaybackTitle() == true) {
                if (announceRejection) Toaster.w(R.string.parental_control_is_enabled)
                return false
            }

            val request = createDownloadRequest(context, mediaItem, token, requestedQuality, metered)
                .withCacheKey(downloadAttemptCacheKey(id, token))
            val quality = downloadRequestEffectiveQuality(request.data)?.name ?: return false
            var parentalAtPublication = parental
            var blocked = false
            val copied = DownloadCachePromotion.withOfflineSource(context, id, quality) { source, rendition, ownsSource ->
                copyOfflineDownload(downloadCache, request, source, rendition, ::isAdmitted, canPublish = admission@{
                    if (!isCurrent()) return@admission false
                    parentalAtPublication = context.preferences.getBoolean(parentalControlEnabledKey, false)
                    blocked = parentalAtPublication && (isExplicitDownloadItem(mediaItem) ||
                        Database.songTable.findByIdDirect(id)?.title?.isExplicitPlaybackTitle() == true)
                    if (blocked && announceRejection) Toaster.w(R.string.parental_control_is_enabled)
                    !blocked
                }) { download, onPublished ->
                    fun mayPublish(): Boolean = isCurrent() && ownsSource() && parentalAtPublication ==
                        context.preferences.getBoolean(parentalControlEnabledKey, false)
                    val published = attemptIndex.publishOfflineCopy(download, ::mayPublish, previousFailure = indexed) {
                        if (!mayPublish()) return@publishOfflineCopy false
                        synchronized(offlineLock) {
                            if (owner in pausedOfflineOwners || offlineCopies[key] !== admission) return@synchronized false
                            admission.publicationClaimed = true
                            true
                        }
                    }
                    if (published) {
                        onPublished()
                        streamUrlCache.invalidate(id)
                        if (owner == ProfileDownloadCommands.capture(context)) syncDownloads(download, owner)
                        indexed?.ownedFailedDownloadKey()?.let { retiredKey ->
                            coroutineScope.launch { removeRetiredDownloadKey(context, owner, index, downloadCache, retiredKey) }
                        }
                        val remove = synchronized(offlineLock) {
                            offlineCopies.remove(key, admission)
                            admission.removeAfterPublication
                        }
                        if (remove && owner == ProfileDownloadCommands.capture(context)) {
                            removeDownloadInternal(context, id, owner)
                        }
                    }
                }
            }
            if (copied && owner == ProfileDownloadCommands.capture(context)) {
                insertDownloadSong(context, mediaItem, owner)
                downloads.value[id]?.takeIf { it.request == request && it.state == Download.STATE_COMPLETED }
                    ?.let { download ->
                        publishDownloadFormat(context, download, owner, isCurrentIndexRow = {
                            !isDownloadRemovalPending(owner, id) &&
                                index.getDownload(id)?.let { it.state == Download.STATE_COMPLETED && it.request == request } == true
                        })
                    }
            } else if (announceRejection && !blocked && isCurrent()) {
                Toaster.noInternet()
            }
            return copied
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

    /** Consumes removal immediately or forwards it once the claimed row reaches Media3. */
    internal fun cancelOfflineDownloadCopy(owner: ProfileDownloadCommands, id: String): Boolean = synchronized(offlineLock) {
        val key = owner to id
        offlineBatches.forEach { if (it.owner == owner) it.pending.remove(id) }
        val admission = offlineCopies[key] ?: return@synchronized false
        if (admission.publicationClaimed) admission.removeAfterPublication = true else offlineCopies.remove(key)
        true
    }

    private fun cancelOfflineDownloadCopies(owner: ProfileDownloadCommands, ids: Set<String>? = null) = synchronized(offlineLock) {
        offlineBatches.forEach { batch ->
            if (batch.owner == owner) {
                if (ids == null) batch.pending.clear() else batch.pending.removeAll(ids)
            }
        }
        offlineCopies.entries.removeAll { (key, admission) ->
            !admission.publicationClaimed && owner == key.first && (ids == null || key.second in ids)
        }
    }

    internal fun pauseDownloadCommands(context: Context, owner: ProfileDownloadCommands) {
        synchronized(offlineLock) {
            pausedOfflineOwners += owner
            cancelOfflineDownloadCopies(owner)
        }
        owner.setPaused(context, true)
    }

    internal fun resumeDownloadCommands(context: Context, owner: ProfileDownloadCommands) {
        owner.setPaused(context, false)
        synchronized(offlineLock) { pausedOfflineOwners.remove(owner) }
    }

    /** Invalidates local stages before the process commits to exiting. */
    internal fun cancelOfflineDownloadsForExit() {
        synchronized(offlineLock) {
            exiting = true
            offlineBatches.forEach { it.pending.clear() }
            offlineCopies.entries.removeAll { !it.value.publicationClaimed }
        }
    }

    internal fun hasOfflineDownloadCopies(owner: ProfileDownloadCommands): Boolean =
        synchronized(offlineLock) {
            offlineCopies.keys.any { it.first == owner } || offlineBatches.any { it.owner == owner && it.pending.isNotEmpty() }
        }

    internal fun beginOfflineDownloadCleanup(owner: ProfileDownloadCommands, ids: Set<String>? = null): Closeable =
        synchronized(offlineLock) {
            val cleanup = OfflineCleanup(owner, ids)
            offlineCleanups += cleanup
            cancelOfflineDownloadCopies(owner, ids)
            Closeable { synchronized(offlineLock) { offlineCleanups.remove(cleanup) } }
        }

    @Synchronized
    private fun isDownloadRemovalPending(owner: ProfileDownloadCommands, id: String): Boolean =
        (owner to id) in pendingDownloadRemovals

    @Synchronized
    private fun isDownloadAlreadyRequested(owner: ProfileDownloadCommands, mediaId: String): Boolean {
        val key = owner to mediaId
        // Media3 may still show the previous request while a removal is queued.
        val pendingRemoval = pendingDownloadRemovals[key]
        val pendingAdd = pendingDownloadAdds[key]
        return (pendingAdd != null && pendingAdd != pendingRemoval?.supersededAdd) ||
            (pendingRemoval == null && !canAutoDownloadInState(downloads.value[mediaId]?.state))
    }

    @Synchronized
    private fun reserveDownloadAdd(
        owner: ProfileDownloadCommands,
        mediaId: String,
        token: String,
        skipExisting: Boolean,
    ): Boolean {
        if (skipExisting && isDownloadAlreadyRequested(owner, mediaId)) return false
        pendingDownloadAdds[owner to mediaId] = token
        return true
    }

    /**
     * Starts a fresh transfer only for an explicitly submitted failed or incompatible stopped request.
     * Media3 processes REMOVE before ADD and keeps the new request in RESTARTING until removal finishes.
     */
    @Synchronized
    internal fun prepareManualDownload(
        owner: ProfileDownloadCommands,
        request: DownloadRequest,
        manager: DownloadManager,
    ): DownloadRequest? {
        if (synchronized(offlineLock) { (owner to request.id) in offlineCopies }) return null
        val token = downloadAddToken(request.data)
        if (token != null && pendingDownloadAdds[owner to request.id] != token) return null
        val previous = downloads.value[request.id]
        val removalPending = pendingDownloadRemovals[owner to request.id] != null
        if (previous == null || removalPending) {
            if (removalPending && previous != null) {
                val cache = boundDownloadCache() ?: return null
                if (!cache.markDownloadRetired(previous.request.cacheKey)) return null
            }
            return request.withCacheKey(downloadAttemptCacheKey(request.id, token ?: UUID.randomUUID().toString()))
        }
        if (!canStartManualDownload(previous.state)) return null

        val previousKey = previous.request.cacheKey
        val cache = boundDownloadCache() ?: return null
        val spansPresent = cache.getCachedSpans(previousKey).isNotEmpty()
        val knownRepresentation = cache.getContentMetadata(previousKey)
            .get(DOWNLOAD_REPRESENTATION_KEY, null as String?) != null
        val restart = previous.state == Download.STATE_FAILED ||
            spansPresent && (!knownRepresentation ||
                downloadRequestEffectiveQuality(previous.request.data) != downloadRequestEffectiveQuality(request.data))
        val next = request.withCacheKey(previousKey)
        if (!restart) return next

        val lease = StreamingCacheReaders.reserveIdle(cache, setOf(request.id, previousKey)) ?: return null
        restartReservations[request.id] = RestartReservation(token.orEmpty(), lease)
        try {
            songUrlCache.invalidate(request.id)
            manager.removeDownload(request.id)
        } catch (error: RuntimeException) {
            restartReservations.remove(request.id)?.lease?.close()
            throw error
        }
        return next
    }

    @Synchronized
    private fun releaseRestartReservation(download: Download, removed: Boolean = false) {
        val id = download.request.id
        val reservation = restartReservations[id] ?: return
        val token = downloadAddToken(download.request.data).orEmpty()
        if (removed || token == reservation.token &&
            download.state != Download.STATE_RESTARTING && download.state != Download.STATE_REMOVING
        ) restartReservations.remove(id)?.lease?.close()
    }

    private fun publishDownloadFormat(
        context: Context,
        download: Download,
        owner: ProfileDownloadCommands?,
        sourceRequest: DownloadRequest = download.request,
        isCurrentIndexRow: () -> Boolean = { true },
    ) {
        if (owner != null) scheduleCachedCleanup(context, download, owner)
        val id = download.request.id
        val resolved = resolvedDownloadFormats.remove(sourceRequest)
        val cache = downloadCache
        fun isPublished(): Boolean = downloads.value[id]?.let {
            it.state == Download.STATE_COMPLETED && it.request == download.request
        } == true && owner != null && owner == ProfileDownloadCommands.capture(context) && isCurrentIndexRow()
        val quality = downloadRequestQuality(download.request.data)?.name
        coroutineScope.launch(NzikDispatchers.PLAYBACK) {
            if (!isPublished()) return@launch
            val length = cache.playbackDownloadLength(download) ?: return@launch
            if (resolved != null) upsertSongInfo(id)
            if (!publishCachedDownloadFormat(cache, download, resolved?.playbackUrl, ::isPublished) &&
                resolved != null && resolved.representation == null
            ) {
                upsertSongFormat(
                    id, resolved.format.copy(contentLength = length), resolved.perceptualLoudnessDb,
                    resolved.playbackUrl, resolved.loudnessDb, downloadQuality = quality, isCurrent = ::isPublished,
                )
            }
        }
    }

    private fun scheduleCachedCleanup(context: Context, download: Download, owner: ProfileDownloadCommands) {
        val request = download.request
        val id = request.id
        if (!id.matches(canonicalVideoId) || !cachedCleanupJobs.add(request)) return
        coroutineScope.launch {
            try {
                val cache = downloadCache
                val key = request.cacheKey
                if (cache.getContentMetadata(key).get(DOWNLOAD_CACHED_CLEANUP_KEY, 0L) != 1L) return@launch
                fun isSameCompletion(current: Download?): Boolean =
                    current != null && current.state == Download.STATE_COMPLETED && !current.hasNotificationCancellation() &&
                        current.request == request && current.startTimeMs == download.startTimeMs &&
                        current.updateTimeMs == download.updateTimeMs && current.contentLength == download.contentLength
                fun isCurrent(): Boolean = getActiveProfile(context) == owner.consumer.id &&
                    !isDownloadRemovalPending(owner, id) && isSameCompletion(downloads.value[id])
                fun ownsIndexRow(): Boolean = isCurrent() && owner == ProfileDownloadCommands.capture(context) &&
                    isSameCompletion(attemptIndex.getDownload(id))
                DownloadCachePromotion.removeDownloadedCopyWhenIdle(context, id, ::isCurrent) { evict ->
                    withDownloadCommand(owner, id) {
                        val reader = try {
                            StreamingCacheReaders.acquire(cache, key)
                        } catch (_: IOException) {
                            return@withDownloadCommand false
                        }
                        reader.use {
                            val cleaned = ownsIndexRow() && cache.playbackDownloadLength(download) != null &&
                                cache.matchesSabrDigest(key) && ownsIndexRow() && evict()
                            if (cleaned && ownsIndexRow()) {
                                cache.applyContentMetadataMutations(
                                    key, ContentMetadataMutations().remove(DOWNLOAD_CACHED_CLEANUP_KEY),
                                )
                            }
                            cleaned
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("MyDownloadHelper").w(error, "Unable to clean redundant cached audio")
            } finally {
                cachedCleanupJobs.remove(request)
            }
        }
    }

    internal fun stageQualityReplacement(
        context: Context,
        owner: ProfileDownloadCommands,
        request: DownloadRequest,
    ): DownloadRequest? {
        val previous = downloads.value[request.id]?.takeIf { it.state == Download.STATE_COMPLETED } ?: return null
        if (!admitQualityReplacement(owner, request)) return null
        val stage = request.stageReplacement()
        attemptIndex.admit(stage, previous.request) { owner == ProfileDownloadCommands.capture(context) }
        return stage
    }

    /** Cancels any uncommitted replacement before removing the logical download. */
    internal fun cancelQualityReplacements(manager: DownloadManager, id: String) {
        notificationCancellation.markExplicitRemoval(id)
        for (stage in attemptIndex.cancelStagesFor(id)) {
            notificationCancellation.markExplicitRemoval(stage)
            manager.removeDownload(stage)
        }
    }

    private fun onReplacementChanged(
        context: Context,
        manager: DownloadManager,
        download: Download,
        songId: String,
        owner: ProfileDownloadCommands?,
        cache: Cache,
    ) {
        if (!download.isTerminalState) return
        val stageId = download.request.id
        val promotion = attemptIndex.finish(stageId)
        if (promotion == null) {
            resolvedDownloadFormats.remove(download.request)
            releaseDownloadAdd(download.request.copyWithId(songId))
            manager.removeDownload(stageId)
            return
        }
        streamUrlCache.invalidate(songId)
        syncDownloads(promotion.download, owner)
        publishDownloadFormat(context, promotion.download, owner, download.request)
        if (owner != null) coroutineScope.launch {
            removeRetiredDownloadKey(context, owner, manager.downloadIndex, cache, promotion.previousCacheKey)
        }
    }

    private fun recoverAbandonedDownloads(
        context: Context,
        owner: ProfileDownloadCommands,
        index: DownloadIndex,
        cache: Cache,
    ) {
        for (key in cache.keys) {
            val metadata = cache.getContentMetadata(key)
            if (metadata.get(RETIRED_DOWNLOAD_KEY, 0L) == 1L ||
                metadata.get(OFFLINE_DOWNLOAD_RETIRED_KEY, 0L) == 1L ||
                metadata.get(OFFLINE_DOWNLOAD_STAGE_KEY, 0L) == 1L
            ) {
                coroutineScope.launch { removeRetiredDownloadKey(context, owner, index, cache, key) }
            }
        }
    }

    private suspend fun removeRetiredDownloadKey(
        context: Context,
        owner: ProfileDownloadCommands,
        index: DownloadIndex,
        cache: Cache,
        key: String,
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
                    !isCurrentPlaybackCacheKey(key) && owner == ProfileDownloadCommands.capture(context)
                }
            }
            return
        }
    }

    @Synchronized
    internal fun reserveQualityReplacement(owner: ProfileDownloadCommands, request: DownloadRequest): Boolean {
        val token = downloadAddToken(request.data) ?: return false
        val key = owner to request.id
        if (key in pendingDownloadAdds || key in pendingDownloadRemovals ||
            key in pendingQualityReplacements || !isSongDownloaded(request.id)
        ) return false
        pendingDownloadAdds[key] = token
        pendingQualityReplacements[key] = token
        return true
    }

    /** Consumes the authorization once, even if Android subsequently redelivers the intent. */
    @Synchronized
    internal fun admitQualityReplacement(owner: ProfileDownloadCommands, request: DownloadRequest): Boolean {
        val token = downloadAddToken(request.data) ?: return false
        val key = owner to request.id
        if (pendingDownloadAdds[key] != token || key in pendingDownloadRemovals || !isSongDownloaded(request.id)) return false
        return pendingQualityReplacements.remove(key, token)
    }

    @Synchronized
    internal fun releaseRejectedQualityReplacement(request: DownloadRequest): Boolean {
        val token = downloadAddToken(request.data) ?: return false
        val key = pendingQualityReplacements.entries.firstOrNull { it.key.second == request.id && it.value == token }?.key
            ?: return false
        pendingQualityReplacements.remove(key)
        pendingDownloadAdds.remove(key, token)
        return true
    }

    @Synchronized
    internal fun releaseDownloadAdd(request: DownloadRequest) {
        val token = downloadAddToken(request.data) ?: return
        pendingDownloadAdds.entries.removeAll { it.key.second == request.id && it.value == token }
    }

    private suspend fun prepareAndScheduleDownload(
        context: Context,
        mediaItem: MediaItem,
        owner: ProfileDownloadCommands,
        skipExisting: Boolean = false,
        replacementQuality: DownloadQualityFormat? = null,
    ): Boolean = downloadPreparationSemaphore.withPermit {
        if (owner != ProfileDownloadCommands.capture(context)) return@withPermit false
        if (skipExisting && isDownloadAlreadyRequested(owner, mediaItem.mediaId)) return@withPermit false
        val token = UUID.randomUUID().toString()
        val downloadRequest = createDownloadRequest(context, mediaItem, token, replacementQuality)
        if (owner != ProfileDownloadCommands.capture(context)) return@withPermit false

        val reserved = if (replacementQuality == null) {
            reserveDownloadAdd(owner, mediaItem.mediaId, token, skipExisting)
        } else {
            reserveQualityReplacement(owner, downloadRequest)
        }
        if (!reserved) return@withPermit false
        var accepted = false
        try {
            val submission = if (replacementQuality == null) {
                scheduleDownloadRequest(owner, context, downloadRequest)
            } else {
                owner.sendReplacement(context, downloadRequest, replacementQuality)
            }
            val error = submission.exceptionOrNull()
            if (error is CancellationException) throw error
            if (error != null) {
                Timber.tag("MyDownloadHelper").e(error, "Unable to schedule download")
                if (replacementQuality == null) Toaster.e(R.string.downloads_failed)
                return@withPermit false
            }
            accepted = true
            true
        } finally {
            if (!accepted) {
                if (replacementQuality == null) releaseDownloadAdd(downloadRequest)
                else releaseRejectedQualityReplacement(downloadRequest)
            }
        }
    }

    private suspend fun createDownloadRequest(
        context: Context,
        mediaItem: MediaItem,
        token: String,
        replacementQuality: DownloadQualityFormat?,
        metered: Boolean = context.isConnectionMetered(),
    ): DownloadRequest {
        val artistTextRaw = mediaItem.artistTextOrDb()
        val artistText = if (artistTextRaw == "null" || artistTextRaw.isBlank()) context.getString(R.string.metadata_unknown_artist) else artistTextRaw
        val titleTextRaw = cleanPrefix(mediaItem.mediaMetadata.title?.toString().orEmpty())
        val titleText = if (titleTextRaw == "null" || titleTextRaw.isBlank()) context.getString(R.string.metadata_unknown_title) else titleTextRaw
        val notificationTitle = "$artistText - $titleText"

        val requestedQuality = replacementQuality
            ?: context.preferences.getEnum(downloadQualityFormatKey, DownloadQualityFormat.Auto)
        return DownloadRequest
            .Builder(
                /* id      = */ mediaItem.mediaId,
                /* uri     = */ mediaItem.requestMetadata.mediaUri
                    ?: Uri.parse(ExternalUris.youtubeMusic(mediaItem.mediaId))
            )
            .setCustomCacheKey(mediaItem.mediaId)
            .setData(encodeDownloadDisplayName(
                notificationTitle, token, requestedQuality,
                downloadQualityToInnerTubeX(requestedQuality, metered),
            ))
            .build()
    }

    private suspend fun preloadDownloadMetadata(
        context: Context,
        mediaItem: MediaItem,
        owner: ProfileDownloadCommands,
    ) = withContext(NzikDispatchers.DATA) {
        if (owner != ProfileDownloadCommands.capture(context)) return@withContext
        downloadSyncedLyrics(mediaItem.asSong)
        if (owner != ProfileDownloadCommands.capture(context)) return@withContext
        ImageCacheFactory.preloadImage(mediaItem.mediaMetadata.artworkUri.toString())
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
    internal suspend fun requestDownloadRemoval(context: Context, mediaItem: MediaItem, owner: ProfileDownloadCommands) {
        require(!mediaItem.isLocal) { "A local track has no download to remove" }
        if (owner == ProfileDownloadCommands.capture(context) && cancelOfflineDownloadCopy(owner, mediaItem.mediaId)) return
        withDownloadCommand(owner, mediaItem.mediaId) {
            removeDownloadInternal(context, mediaItem.mediaId, owner)
        }
    }

    /** Orders independent service removal actions with helper commands for the same song. */
    internal fun queueRawDownloadRemoval(context: Context, mediaId: String, owner: ProfileDownloadCommands) {
        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            withDownloadCommand(owner, mediaId) {
                withContext(NzikDispatchers.UI) {
                    if (owner != ProfileDownloadCommands.capture(context) || !isBoundDownloadOwner(owner)) return@withContext
                    if (removalIntersectsCleanup(mediaId)) return@withContext
                    val manager = getDownloadManager(context)
                    synchronized(this@MyDownloadHelper) {
                        val key = owner to mediaId
                        val removal = makePendingRemoval(owner, mediaId)
                        cancelQualityReplacements(manager, mediaId)
                        manager.removeDownload(mediaId)
                        if (removal != null) pendingDownloadRemovals.putIfAbsent(key, removal)
                    }
                }
            }
        }
    }

    internal fun removalIntersectsCleanup(mediaId: String): Boolean {
        val cache = boundDownloadCache() ?: return false
        if (isNotificationCancellationPending(mediaId)) return false
        val cacheKey = downloads.value[mediaId]?.request?.cacheKey
        return StreamingCacheReaders.isReserved(cache, mediaId) ||
            cacheKey != null && StreamingCacheReaders.isReserved(cache, cacheKey)
    }

    @Synchronized
    private fun removeDownloadInternal(context: Context, mediaId: String, owner: ProfileDownloadCommands) {
        val removal = makePendingRemoval(owner, mediaId)
        owner.sendRemove(context, mediaId, removal?.token ?: UUID.randomUUID().toString()).getOrThrow()
        if (removal != null) pendingDownloadRemovals[owner to mediaId] = removal
    }

    private fun makePendingRemoval(owner: ProfileDownloadCommands, mediaId: String): PendingRemoval? {
        val key = owner to mediaId
        val pendingAdd = pendingDownloadAdds[key]
        val indexedDownload = downloads.value[mediaId]
        return if (pendingAdd != null || indexedDownload != null) {
            PendingRemoval(UUID.randomUUID().toString(), pendingAdd, indexedDownload?.request?.data?.let(::downloadAddToken))
        } else null
    }

    @Synchronized
    internal fun releaseDownloadRemoval(mediaId: String, token: String) {
        pendingDownloadRemovals.entries.removeAll { it.key.second == mediaId && it.value.token == token }
    }

    /** Refreshes [downloadQualityFormat] whenever the download quality setting changes so downloads scheduled after the change use the new quality immediately. */
    private fun registerDownloadQualityPreferenceListener(context: Context) {
        if (downloadQualityPreferenceListener != null) return
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == downloadQualityFormatKey) {
                downloadQualityFormat =
                    context.preferences.getEnum(downloadQualityFormatKey, DownloadQualityFormat.Auto)
                // URLs cached at the previous download quality are not reusable at the new one
                songUrlCache.clear()
                Timber.tag("MyDownloadHelper").d("Download quality changed to $downloadQualityFormat")
            }
        }
        context.preferences.registerOnSharedPreferenceChangeListener(listener)
        downloadQualityPreferenceListener = listener
    }

    /**
     * @return the ids of completed downloads that already have a [Format] row, i.e. the ones
     * whose download quality is tracked.
     */
    private suspend fun trackedCompletedSongIds(): List<String> =
        withContext( NzikDispatchers.DATA ) {
            val completedIds = downloads.value.values
                .filter { it.state == Download.STATE_COMPLETED }
                .map { it.request.id }
            if ( completedIds.isEmpty() ) return@withContext emptyList()

            Database.formatTable.findSongIdsWithFormat( completedIds )
        }

    /**
     * @return the ids of completed downloads whose recorded download quality (see
     * [app.n_zik.android.models.Format.downloadQuality]) does not match the current
     * [downloadQualityFormat]. A NULL tracking value (download made before quality tracking
     * existed) counts as non-compliant.
     */
    internal data class QualityRefresh(
        val owner: ProfileDownloadCommands,
        val quality: DownloadQualityFormat,
        val songIds: List<String>,
    )

    internal suspend fun prepareQualityRefresh(context: Context): QualityRefresh? =
        withContext(NzikDispatchers.DATA) {
            val owner = ProfileDownloadCommands.capture(context) ?: return@withContext null
            val quality = downloadQualityFormat
            val savedRequests = downloads.value.values.asSequence()
                .filter { it.state == Download.STATE_COMPLETED }
                .mapNotNull { item -> downloadRequestQuality(item.request.data)?.let { item.request.id to it } }
                .toMap()
            val legacyIds = trackedCompletedSongIds().filterNot(savedRequests::containsKey)
            val legacyTargets = if (legacyIds.isEmpty()) emptyList() else
                Database.formatTable.findNonCompliantSongIds(legacyIds, quality.name)
            val targets = savedRequests.filterValues { it != quality }.keys + legacyTargets
            if (owner == ProfileDownloadCommands.capture(context) && quality == downloadQualityFormat) {
                QualityRefresh(owner, quality, targets.toList())
            } else null
        }

    /**
     * Submits only the confirmed tracks. The service admits removal and re-add together
     * after checking that the profile, quality and network are still valid.
     * Returns the number of submitted requests, or null after reporting a guard failure before any submission.
     */
    internal suspend fun updateDownloads(context: Context, refresh: QualityRefresh): Int? {
        if (!isNetworkConnected(context)) {
            Toaster.noInternet()
            return null
        }
        val (owner, quality, targets) = refresh
        if (owner != ProfileDownloadCommands.capture(context) || quality != downloadQualityFormat || owner.isPaused(context)) {
            Toaster.e(R.string.downloads_failed)
            return null
        }
        if (targets.isEmpty()) return null

        Timber.tag("MyDownloadHelper").i("updateDownloads: re-downloading ${targets.size} downloads with $quality")
        startBatchDownload(targets.size)

        val submitted = mutableListOf<MediaItem>()
        try {
            for (songId in targets) {
                if (!isNetworkConnected(context)) {
                    if (submitted.isNotEmpty()) break
                    Toaster.noInternet()
                    return null
                }
                if (owner != ProfileDownloadCommands.capture(context) || quality != downloadQualityFormat) {
                    if (submitted.isNotEmpty()) break
                    Toaster.e(R.string.downloads_failed)
                    return null
                }
                val mediaItem = try {
                    withDownloadCommand(owner, songId) {
                        if (owner != ProfileDownloadCommands.capture(context)) return@withDownloadCommand null
                        val item = Database.songTable.findByIdDirect(songId)?.asMediaItem
                            ?: MediaItem.Builder()
                                .setMediaId(songId)
                                .setUri(Uri.parse(ExternalUris.youtubeMusic(songId)))
                                .build()
                        songUrlCache.invalidate(songId)
                        item.takeIf { prepareAndScheduleDownload(context, item, owner, replacementQuality = quality) }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Timber.tag("MyDownloadHelper").w(error, "Unable to submit a re-download request")
                    null
                }
                if (mediaItem == null) continue
                submitted += mediaItem
            }
        } finally {
            if (submitted.isEmpty()) {
                resetBatch()
            } else {
                skipBatchCompleted(targets.size - submitted.size)
                coroutineScope.launch {
                    for (mediaItem in submitted) {
                        try {
                            preloadDownloadMetadata(context, mediaItem, owner)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Timber.tag("MyDownloadHelper").w(error, "Unable to preload re-download metadata")
                        }
                    }
                }
            }
        }
        return submitted.size
    }

    fun resumeDownloads(context: Context) {
        val target = ProfileDownloadCommands.capture(context) ?: return
        context.startService(target.intent(context, DownloadService.ACTION_RESUME_DOWNLOADS))
    }

    /** Enqueues a newly liked title using the current profile's download settings. */
    internal fun downloadNewlyLiked(context: Context, mediaItem: MediaItem) {
        val owner = favoriteDownloadOwner(context, autoDownloadSongWhenLikedKey) ?: return
        enqueueDownload(context, mediaItem, owner, skipExisting = true)
    }

    /** Removes a title that leaves favorites when like-based downloads are enabled. */
    internal fun removeNewlyUnliked(context: Context, mediaItem: MediaItem) {
        if (favoriteDownloadOwner(context, autoDownloadSongWhenLikedKey) != null) {
            removeDownload(context, mediaItem)
        }
    }

    /** Uses cached tracks for a known album and fetches uncached online albums on demand. */
    internal fun downloadBookmarkedAlbum(context: Context, albumId: String, previousAlbumFetch: Long?) {
        if (isDeviceAlbumId(albumId)) return
        val owner = favoriteDownloadOwner(context, autoDownloadSongWhenAlbumBookmarkedKey) ?: return
        coroutineScope.launch {
            if (owner != ProfileDownloadCommands.capture(context)) return@launch
            val cached = Database.songAlbumMapTable.allSongsOfDirect(albumId).map { it.asMediaItem }
            val hasFullCache = cached.isNotEmpty() && previousAlbumFetch != null
            val mediaItems = if (hasFullCache) cached else {
                YtMusic.getAlbum(albumId.removePrefix(MODIFIED_PREFIX)).onFailure { error ->
                    if (error is CancellationException) throw error
                    Timber.tag("MyDownloadHelper").w(error, "Unable to load tracks for bookmarked album")
                }.getOrNull()?.songs?.map { it.asMediaItem } ?: cached
            }
            mediaItems.distinctBy(MediaItem::mediaId).forEach {
                enqueueDownload(context, it, owner, skipExisting = true)
            }
        }
    }

    /** Downloads the saved membership or loads the full remote source for a new music playlist. */
    internal suspend fun downloadBookmarkedPlaylist(
        context: Context,
        browseId: String?,
        playlist: Playlist? = null,
        completeTracks: List<MediaItem>? = null,
    ) {
        if (browseId == null || playlistLinkKind(browseId) != PlaylistLinkKind.YouTubePlaylist) return
        if (browseId.removePrefix("VL") in listOf("LM", "SE")) return
        val owner = favoriteDownloadOwner(context, autoDownloadSongWhenPlaylistBookmarkedKey) ?: return
        if (owner != ProfileDownloadCommands.capture(context)) return
        val saved = playlist?.let { Database.songPlaylistMapTable.songsByPositionDirect(it.id) }
            .orEmpty().map { it.asMediaItem }
        val mediaItems = completeTracks ?: if (playlist?.isEditable == true) saved else {
            val remote = loadPlaylistSource(browseId)
            if (owner != ProfileDownloadCommands.capture(context)) return
            chooseBookmarkedPlaylistTracks(remote, saved) {
                Timber.tag("MyDownloadHelper").w("Unable to load full tracks for bookmarked playlist")
                Toaster.e(R.string.downloads_failed)
            }
        }
        mediaItems.distinctBy(MediaItem::mediaId).forEach {
            enqueueDownload(context, it, owner, skipExisting = true)
        }
    }

    private fun favoriteDownloadOwner(context: Context, categoryKey: String): ProfileDownloadCommands? {
        if (!isFavoriteAutoDownloadEnabled(context.preferences, categoryKey) || !isNetworkConnected(context)) {
            return null
        }
        return ProfileDownloadCommands.capture(context)
    }

    fun handleDownload(context: Context, song: Song, removeIfDownloaded: Boolean = false ) {
        if( song.isLocal ) return

        val download = downloads.value.values.firstOrNull { it.request.id == song.id }
        val isDownloaded = download?.state == Download.STATE_COMPLETED
        val isDownloading = download?.state == Download.STATE_DOWNLOADING || 
                           download?.state == Download.STATE_QUEUED ||
                           download?.state == Download.STATE_RESTARTING

        when {
            // If currently downloading/queued → stop and remove
            isDownloading -> {
                removeDownload( context, song.asMediaItem )
            }
            // If completed and removeIfDownloaded → remove
            isDownloaded && removeIfDownloaded -> {
                removeDownload( context, song.asMediaItem )
            }
            // If not downloaded and not downloading → start download
            !isDownloaded && !isDownloading -> {
                addDownload( context, song.asMediaItem )
            }
        }
    }

}

/**
 * Off-Main initialization of the shared download manager (issue #606 N1).
 *
 * Callers must dispatch this on [NzikDispatchers.DATA] — it performs disk I/O (temp dir, cache,
 * database). Initialization failures are logged, never propagated: the composition must not
 * crash over a failed one-time init, and the `downloads` map simply stays unpopulated until a
 * later init attempt succeeds.
 */
internal suspend fun initDownloadManagerOffMain(context: Context) {
    runCatching {
        MyDownloadHelper.getDownloadManager(context)
    }.onFailure { e ->
        Timber.tag("MyDownloadHelper").e(e, "Download manager init failed")
    }
}




@UnstableApi
internal suspend fun publishCachedDownloadFormat(
    cache: Cache,
    download: Download,
    playbackUrl: String? = null,
    isPublished: () -> Boolean,
): Boolean {
    val quality = downloadRequestQuality(download.request.data)?.name
    if (!isPublished()) return false
    val id = download.request.id
    val length = cache.playbackDownloadLength(download) ?: return false
    val key = download.request.cacheKey
    val identity = cache.getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
    if (cache.playbackDownloadFormat(id, key, length) == null || !cache.matchesSabrDigest(key, identity)) return false
    publishDownloadMetadata(
        quality,
        isPublished = isPublished,
        readFormat = { cache.playbackDownloadFormat(id, key, length)?.copy(playbackUrl = playbackUrl) },
    )
    return true
}

/** Repairs Room from the completed attempt whose exact cache files already passed startup validation. */
@UnstableApi
internal suspend fun recoverCompletedDownloadFormat(
    cache: Cache,
    index: DownloadIndex,
    download: Download,
    verifiedLength: Long,
    isOwnerCurrent: () -> Boolean,
) {
    val request = download.request
    if (download.state != Download.STATE_COMPLETED || !request.hasPublishedAttemptKey() || !isOwnerCurrent()) return
    val quality = downloadRequestQuality(request.data)?.name
    val key = request.cacheKey
    val metadata = cache.getContentMetadata(key)
    val revision = metadata.get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
        ?.takeIf { it.substringAfterLast('|').isNotBlank() } ?: return

    fun isPublished(): Boolean {
        if (!isOwnerCurrent()) return false
        val current = index.getDownload(request.id) ?: return false
        if (current.state != Download.STATE_COMPLETED || current.hasNotificationCancellation() ||
            current.request != request || current.startTimeMs != download.startTimeMs ||
            current.updateTimeMs != download.updateTimeMs || current.contentLength != download.contentLength
        ) return false
        val currentMetadata = cache.getContentMetadata(key)
        val cacheLength = ContentMetadata.getContentLength(currentMetadata)
        return currentMetadata.get(RETIRED_DOWNLOAD_KEY, 0L) != 1L &&
            currentMetadata.get(DOWNLOAD_REPRESENTATION_KEY, null as String?) == revision &&
            (cacheLength <= 0L || cacheLength == verifiedLength)
    }

    if (!isPublished()) return
    if (expectedSabrDigest(revision) != null) {
        val format = cache.playbackDownloadFormat(request.id, key, verifiedLength) ?: return
        val previous = Database.formatTable.findBySongIdDirect(request.id)
        val proposed = format.withStoredDownloadTracking(previous, quality).copy(downloadQuality = quality)
        if (previous == proposed || previous != null && preserveLegacyDownloadFormat(previous, format, quality)) return
        if (!cache.matchesSabrDigest(key, revision)) return
    }
    publishDownloadMetadata(
        quality,
        recovering = true,
        isPublished = ::isPublished,
        readFormat = { cache.playbackDownloadFormat(request.id, key, verifiedLength) },
    )
}

private suspend fun publishDownloadMetadata(
    quality: String?,
    recovering: Boolean = false,
    isPublished: () -> Boolean,
    readFormat: () -> Format?,
) {
    try {
        Database.awaitWriteBatch {
            transaction {
                if (!isPublished()) return@transaction
                val format = readFormat() ?: return@transaction
                val id = format.songId
                val previous = formatTable.findBySongIdDirect(id)
                if (recovering && previous != null && preserveLegacyDownloadFormat(previous, format, quality)) {
                    return@transaction
                }
                if (previous == null) songTable.insertIgnore(Song.makePlaceholder(id))
                val published = format.withStoredDownloadTracking(previous, quality)
                    .copy(downloadQuality = quality)
                if (previous != published) formatTable.upsert(published)
                if (!isPublished()) throw DownloadMetadataSuperseded()
            }
        }
    } catch (_: DownloadMetadataSuperseded) {
        // An owner change during the Room writes rolls back only this attempt.
    }
}

private class DownloadMetadataSuperseded : RuntimeException()

internal fun isFavoriteAutoDownloadEnabled(preferences: SharedPreferences, categoryKey: String): Boolean =
    preferences.getBoolean(autoDownloadSongKey, false) && preferences.getBoolean(categoryKey, false)

internal fun canAutoDownloadInState(state: Int?): Boolean =
    state == null || state == Download.STATE_FAILED

@UnstableApi
internal fun canStartManualDownload(state: Int?): Boolean =
    canAutoDownloadInState(state) || state == Download.STATE_STOPPED

@UnstableApi
internal fun Map<String, Download>.unavailableBatchDownloadIds(): Set<String> =
    values.asSequence().filterNot { canStartManualDownload(it.state) }.mapTo(HashSet()) { it.request.id }

@UnstableApi
internal fun Map<String, Download>.completedDownloadRequestIds(): Set<String> = values.asSequence()
    .filter { it.state == Download.STATE_COMPLETED }
    .mapTo(HashSet()) { it.request.id }

internal fun chooseBookmarkedPlaylistTracks(
    remote: List<MediaItem>?,
    saved: List<MediaItem>,
    onIncomplete: () -> Unit,
): List<MediaItem> {
    if (remote != null) return remote
    onIncomplete()
    return saved.filterNot { it.isLocal }
}
