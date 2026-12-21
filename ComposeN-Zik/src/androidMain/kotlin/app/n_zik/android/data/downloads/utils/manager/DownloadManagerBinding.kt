package app.n_zik.android.data.downloads.utils.manager

import java.util.concurrent.ConcurrentHashMap

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.scheduler.Requirements
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.cacheDatabaseProvider
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.legacy.LegacyMediaAccess
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.cache.DownloadCacheSpace
import app.n_zik.android.data.downloads.utils.cache.DownloadRetiredCacheCleanup
import app.n_zik.android.data.downloads.utils.cache.createDownloadCache
import app.n_zik.android.data.downloads.utils.cache.recoverAbandonedDownloads
import app.n_zik.android.data.downloads.utils.cache.removeRetiredDownloadKey
import app.n_zik.android.data.downloads.utils.offline.OfflineDownloadPause
import app.n_zik.android.data.downloads.utils.offline.retireRedundantStreamingCopy
import app.n_zik.android.data.downloads.utils.progress.DownloadProgressTicker
import app.n_zik.android.data.downloads.utils.progress.DownloadProgressTracker
import app.n_zik.android.data.downloads.utils.startup.StartupDownloadAccounting
import app.n_zik.android.data.downloads.utils.startup.forDownloadQueue
import app.n_zik.android.data.downloads.utils.startup.restoreDownloadsOnForeground
import app.n_zik.android.data.downloads.utils.startup.whenInitialized
import app.n_zik.android.data.downloads.utils.submission.DownloadAttemptIndex
import app.n_zik.android.data.downloads.utils.submission.DownloadCommandLedger
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.data.downloads.utils.submission.forgetDownloadMetadata
import app.n_zik.android.data.downloads.utils.submission.prepareDownloadMetadataResume
import app.n_zik.android.data.downloads.utils.submission.replacementSongId
import app.n_zik.android.data.downloads.utils.submission.restoreDownloadMetadata
import app.n_zik.android.data.downloads.utils.submission.resumeDownloadMetadata
import app.n_zik.android.data.downloads.utils.submission.stageReplacement
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.core.media.options.downloadQualityFormatKey
import app.n_zik.android.playback.services.download.DownloadStreamFormat
import app.n_zik.android.playback.services.sabr.SabrIntegrity
import app.n_zik.android.playback.services.streaming.isCurrentPlaybackCacheKey
import app.n_zik.android.playback.services.streaming.playbackDownloadLength
import app.n_zik.android.playback.services.streaming.streamUrlCache
import app.n_zik.android.playback.services.streaming.upsertSongFormat
import app.n_zik.android.playback.services.streaming.upsertSongInfo
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.metadata.downloadRequestQuality
import app.n_zik.android.data.downloads.utils.metadata.isCanonicalDownloadId
import app.n_zik.android.data.downloads.utils.metadata.publishCachedDownloadFormat
import app.n_zik.android.data.downloads.utils.metadata.recoverCompletedDownloadFormat
import app.n_zik.android.data.downloads.utils.network.downloadNetworkBlocked
import app.n_zik.android.data.downloads.utils.notifications.DownloadNotificationCancellation
import app.n_zik.android.data.downloads.utils.notifications.coordinateDownloadNotificationCancellation
import app.n_zik.android.data.downloads.utils.notifications.hasNotificationCancellation
import app.n_zik.android.data.downloads.utils.validation.DownloadCorruptionRecovery
import app.n_zik.android.data.downloads.utils.validation.DownloadValidator
import app.n_zik.android.data.downloads.utils.validation.matchesCompletedAttempt

/** Binds the process download index and Media3 callbacks under the helper's initialization monitor. */
internal class DownloadManagerBinding(
    private val helper: MyDownloadHelper,
    private val coroutineScope: CoroutineScope,
    private val ledger: DownloadCommandLedger,
    private val progressTracker: DownloadProgressTracker,
) {
    private val recovery = DownloadCorruptionRecovery(helper, ledger)
    private val retiredCacheCleanup = DownloadRetiredCacheCleanup(coroutineScope)

    private val resolvedDownloadFormats = ConcurrentHashMap<DownloadRequest, DownloadStreamFormat>()

    private lateinit var databaseProvider: DatabaseProvider

    private lateinit var downloadManager: DownloadManager
    @Volatile lateinit var offlinePause: OfflineDownloadPause
        private set
    val networkPause: OfflineDownloadPause? get() = if (::offlinePause.isInitialized) offlinePause else null
    val activeCleanup: OfflineDownloadPause?
        get() = if (::offlinePause.isInitialized && offlinePause.cleaning) offlinePause else null

    private lateinit var attemptIndex: DownloadAttemptIndex
    private lateinit var notificationCancellation: DownloadNotificationCancellation
    private val startupManager = MutableStateFlow<DownloadManager?>(null)
    @Volatile private var downloadManagerOwner: ProfileDownloadCommands? = null

    private var downloadQualityPreferenceListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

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
        helper.downloads.value = result
    }

    fun getDownloadManager(context: Context): DownloadManager {
        ensureDownloadManagerInitialized(context)
        return downloadManager
    }

    fun initDownloadCache(context: Context, space: DownloadCacheSpace): Cache =
        createDownloadCache(context, space, ::getDatabaseProvider)

    private fun ensureDownloadManagerInitialized(context: Context) {
        helper.downloadQualityFormat =
            context.preferences.getEnum(downloadQualityFormatKey, DownloadQualityFormat.Auto)

        registerDownloadQualityPreferenceListener(context)

        if (!::downloadManager.isInitialized) {
            val active = getActiveProfile(context)
            val protected = LegacyMediaAccess.isProtected(context, active, ProfileDataItem.DOWNLOADS)
            val commandOwner = ProfileDownloadCommands.capture(context)
            downloadManagerOwner = commandOwner
            val cache = helper.getDownloadCache(context)
            val executor = NzikDispatchers.DATA.asExecutor()
            val provider = getDatabaseProvider(context, LegacyMediaAccess.downloadIndex(context, active, downloadIndexDbName(context)))
            notificationCancellation = DownloadNotificationCancellation.forOwner(context, commandOwner, protected)
            val isOwnerCurrent = notificationCancellation.isOwnerCurrent
            attemptIndex = DownloadAttemptIndex(
                DefaultDownloadIndex(provider), provider, cache, notificationCancellation,
                restoreMetadata = { requests ->
                    if (commandOwner != null) {
                        restoreDownloadMetadata(context, commandOwner, requests) { request ->
                            val current = attemptIndex.getDownload(request.id)
                            current?.request == request && current.state != Download.STATE_REMOVING &&
                                current.state != Download.STATE_FAILED && !current.hasNotificationCancellation() &&
                                !ledger.isDownloadRemovalPending(commandOwner, request.id) &&
                                !notificationCancellation.isPending(request.id)
                        }
                    }
                },
                mayRestore = isOwnerCurrent,
            )
            val progressTicker = DownloadProgressTicker()
            offlinePause = OfflineDownloadPause(downloadNetworkBlocked(context))
            downloadManager = DownloadManager(
                context,
                attemptIndex,
                createProfileDownloaderFactory(
                    context = context,
                    cache = cache,
                    executor = executor,
                    commandOwner = commandOwner,
                    isOwnerCurrent = isOwnerCurrent,
                    fallbackQuality = { helper.downloadQualityFormat },
                    wasRestored = { attemptIndex.wasRestored(it) },
                    resolvedDownloadFormats = resolvedDownloadFormats,
                ),
            ).apply {
                maxParallelDownloads = 3
                minRetryCount = 2
                requirements = Requirements(Requirements.NETWORK)

                if (commandOwner == null || commandOwner.isPaused(context) || protected || offlinePause.suspended) {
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
                            val completed = download.state == Download.STATE_COMPLETED
                            if (!completed) SabrIntegrity.invalidate(cache, download.request.cacheKey, download = true)
                            if (commandOwner != null &&
                                (download.state == Download.STATE_FAILED || download.state == Download.STATE_REMOVING ||
                                    download.hasNotificationCancellation())
                            ) {
                                forgetDownloadMetadata(commandOwner, download.request)
                            }
                            if (commandOwner != null && (download.state == Download.STATE_DOWNLOADING || completed) &&
                                isOwnerCurrent() && prepareDownloadMetadataResume(
                                    commandOwner, download.request, attemptIndex.claimRestoredMetadata(download.request),
                                )
                            ) {
                                coroutineScope.launch(NzikDispatchers.DATA) {
                                    try {
                                        resumeDownloadMetadata(context, commandOwner, download.request)
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        Timber.tag("MyDownloadHelper").w(error, "Unable to resume download metadata")
                                    }
                                }
                            }
                            if (replacementId != null) {
                                onReplacementChanged(context, downloadManager, download, replacementId, commandOwner, cache)
                                return@run
                            }
                            // Invalidate in-flight online resolutions before exposing the offline completion.
                            if (download.state == Download.STATE_COMPLETED) {
                                streamUrlCache.invalidate(download.request.id)
                            }
                            helper.syncDownloads(download, commandOwner)
                            if (download.state == Download.STATE_DOWNLOADING) {
                                progressTicker.onTransferStarted()
                            }
                            when (download.state) {
                                Download.STATE_COMPLETED -> publishDownloadFormat(context, download, commandOwner)
                                Download.STATE_FAILED -> resolvedDownloadFormats.remove(download.request)
                            }
                        }

                        override fun onDownloadRemoved(
                            downloadManager: DownloadManager,
                            download: Download
                        ) = run {
                            SabrIntegrity.invalidate(cache, download.request.cacheKey, download = true)
                            resolvedDownloadFormats.remove(download.request)
                            val replacementId = download.request.replacementSongId()
                            if (commandOwner != null) forgetDownloadMetadata(commandOwner, download.request)
                            if (replacementId != null) {
                                attemptIndex.finish(download.request.id)
                                ledger.releaseDownloadAdd(download.request.copyWithId(replacementId))
                                return@run
                            }
                            helper.syncDownloads(download, commandOwner, removed = true)
                            progressTracker.remove(download.request.id)
                        }
                    }
                )
            }

            val manager = downloadManager
            if (commandOwner != null && !protected) {
                recovery.observe(cache, coroutineScope, startupManager, isOwnerCurrent)
                offlinePause.observe(context.applicationContext, manager, commandOwner, isOwnerCurrent, coroutineScope)
            }
            coroutineScope.launch {
                progressTracker.track(manager, progressTicker)
            }
            try {
                helper.getDownloads()
                // File checks cost one stat per span and must stay off Media3's application looper.
                if (!protected) coroutineScope.launch(NzikDispatchers.DATA) {
                    startupManager.first { it != null }
                    val verified = revalidateCompletedDownloads(context, manager, isOwnerCurrent)
                    if (commandOwner != null) {
                        for ((download, length) in verified) {
                            scheduleCachedCleanup(context, download, commandOwner)
                            try {
                                recoverCompletedDownloadFormat(cache, manager.downloadIndex, download, length) {
                                    isOwnerCurrent() && !ledger.isDownloadRemovalPending(commandOwner, download.request.id)
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                Timber.tag("MyDownloadHelper").w(error, "Unable to repair completed download metadata")
                            }
                        }
                        // Completed rows never emit a fresh transfer callback after process death.
                        for (download in verified.keys) {
                            if (!isOwnerCurrent()) break
                            try {
                                resumeDownloadMetadata(context, commandOwner, download.request)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                Timber.tag("MyDownloadHelper").w(error, "Unable to restore download metadata")
                            }
                        }
                    }
                }
            } catch (error: Exception) {
                Timber.tag("MyDownloadHelper").w(error, "Unable to seed the download library from the index")
            }
            Handler(manager.applicationLooper).post {
                manager.whenInitialized {
                    // A cleanup callback cannot arrive for rejected rows removed directly from the index.
                    val pending = manager.currentDownloads.asSequence()
                        .filter { it.request.replacementSongId() == null && it.state != Download.STATE_REMOVING }
                        .associate { it.request.id to it.forDownloadQueue() }
                    helper.downloads.update { rows -> rows.filterValues { it.isTerminalState } + pending }
                    startupManager.value = manager
                    if (!protected && commandOwner != null) coroutineScope.launch {
                        recoverAbandonedDownloads(
                            context, commandOwner, manager.downloadIndex, cache, coroutineScope, ::isCurrentPlaybackCacheKey, ledger.uncertainCopies,
                        )
                    }
                }
            }
        }
    }

    fun isBoundDownloadOwner(owner: ProfileDownloadCommands): Boolean = downloadManagerOwner == owner

    fun ownsPlaybackFormatPublication(
        songId: String,
        expected: Download?,
        allowUninitializedIndex: Boolean = false,
    ): Boolean {
        val index = startupManager.value?.downloadIndex
            ?: return allowUninitializedIndex && expected == null && helper.downloads.value[songId]?.state != Download.STATE_COMPLETED
        val current = index.getDownload(songId)
        if (expected == null) return current?.state != Download.STATE_COMPLETED
        return current.matchesCompletedAttempt(expected)
    }

    fun isNotificationCancellationPending(id: String): Boolean =
        ::notificationCancellation.isInitialized && notificationCancellation.isPending(id)

    fun cancelNotificationDownloads(context: Context, owner: ProfileDownloadCommands, cancelCopies: () -> Unit) {
        coordinateDownloadNotificationCancellation(
            isBoundOwner = { isBoundDownloadOwner(owner) },
            cancelCopies = cancelCopies,
            getManager = { helper.getDownloadManager(context) },
            boundCache = helper::boundDownloadCache,
            publishedDownloads = { helper.downloads.value.values },
            cancellation = { notificationCancellation },
            reserve = { request, cache -> ledger.reserveNotificationCancellation(owner, request, cache) },
        )
    }

    suspend fun restoreDownloadsOnForeground(context: Context) =
        helper.restoreDownloadsOnForeground(context, startupManager)

    /** Checks completed spans and SABR digests off the application looper at startup. */
    suspend fun revalidateCompletedDownloads(
        context: Context,
        downloadManager: DownloadManager,
        isOwnerCurrent: () -> Boolean,
    ): Map<Download, Long> {
        val cache = helper.downloadCache
        val completed = helper.downloads.value.values.filter { it.state == Download.STATE_COMPLETED }
        val (verified, damaged, uncertain) = DownloadValidator.verifyCompletedDownloads(cache, completed, isOwnerCurrent)
            ?: return emptyMap()
        for (attempt in uncertain) {
            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                recovery.offerManualRetry(downloadManager, cache, attempt, isOwnerCurrent)
            }
        }
        StartupDownloadAccounting(context, helper, damaged.size) {
            isOwnerCurrent() && helper.boundDownloadCache() === cache
        }.track(coroutineScope, damaged) { attempt, identity ->
            recovery.retireAtStartup(downloadManager, cache, attempt, identity, isOwnerCurrent)
        }
        if (!isOwnerCurrent() || helper.boundDownloadCache() !== cache) return emptyMap()
        return verified
    }

    fun syncDownloads(download: Download, owner: ProfileDownloadCommands?, removed: Boolean) {
        helper.downloads.update { map ->
            map.toMutableMap().apply {
                if (removed || download.state == Download.STATE_REMOVING) {
                    remove(download.request.id)
                } else {
                    set(download.request.id, download.forDownloadQueue())
                }
            }
        }
        if (owner != null) ledger.acknowledgeDownload(owner, download, removed)
        // Keep restored index rows out of this session's list.
        helper.sessionDownloads.update { map ->
            map.toMutableMap().apply {
                if (removed || download.state == Download.STATE_REMOVING) {
                    remove(download.request.id)
                } else {
                    set(download.request.id, download)
                }
            }
        }
        ledger.releaseRestartReservation(download, removed)
        if (download.state == Download.STATE_COMPLETED || download.state == Download.STATE_FAILED) {
            progressTracker.remove(download.request.id)
        }
    }

    private fun downloadIndexDbName(context: Context): String = helper.downloadCacheLocation(context).indexDbName

    private fun getDatabaseProvider(context: Context, dbName: String): DatabaseProvider {
        if (!::databaseProvider.isInitialized) databaseProvider = cacheDatabaseProvider(context, dbName)
        return databaseProvider
    }

    fun publishOfflineCopy(
        download: Download,
        isOwnerCurrent: () -> Boolean,
        previousFailure: Download?,
        claimPublication: () -> Boolean,
    ): Boolean = attemptIndex.publishOfflineCopy(download, isOwnerCurrent, previousFailure, claimPublication)

    fun publishDownloadFormat(
        context: Context, download: Download,
        owner: ProfileDownloadCommands?,
        sourceRequest: DownloadRequest = download.request,
        isCurrentIndexRow: () -> Boolean = { true },
    ) {
        if (owner != null) {
            scheduleCachedCleanup(context, download, owner)
            ledger.uncertainCopies.checkReplacement(
                context, owner, attemptIndex, helper.downloadCache, coroutineScope, download.request.id, ::isCurrentPlaybackCacheKey,
            )
        }
        val id = download.request.id
        val resolved = resolvedDownloadFormats.remove(sourceRequest)
        val cache = helper.downloadCache
        fun isPublished(): Boolean = helper.downloads.value[id]?.let {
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
        val id = download.request.id
        if (!isCanonicalDownloadId(id)) return
        retiredCacheCleanup.schedule(download.request) {
            retireRedundantStreamingCopy(
                cache = helper.downloadCache, context = context, download = download, owner = owner,
                isRemovalPending = { ledger.isDownloadRemovalPending(owner, id) },
                publishedDownload = { helper.downloads.value[id] },
                indexedDownload = { attemptIndex.getDownload(id) },
                withCommand = { command -> ledger.withDownloadCommand(owner, id, command) },
            )
        }
    }

    fun stageQualityReplacement(
        context: Context, owner: ProfileDownloadCommands,
        request: DownloadRequest,
    ): DownloadRequest? {
        val previous = helper.downloads.value[request.id]?.takeIf { it.state == Download.STATE_COMPLETED } ?: return null
        if (!ledger.admitQualityReplacement(owner, request)) return null
        val stage = request.stageReplacement()
        attemptIndex.admit(stage, previous.request) { owner == ProfileDownloadCommands.capture(context) }
        return stage
    }

    fun cancelQualityReplacements(manager: DownloadManager, id: String) {
        notificationCancellation.markExplicitRemoval(id)
        for (stage in attemptIndex.cancelStagesFor(id)) {
            notificationCancellation.markExplicitRemoval(stage)
            manager.removeDownload(stage)
        }
    }

    private fun onReplacementChanged(
        context: Context, manager: DownloadManager,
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
            ledger.releaseDownloadAdd(download.request.copyWithId(songId))
            manager.removeDownload(stageId)
            return
        }
        streamUrlCache.invalidate(songId)
        helper.syncDownloads(promotion.download, owner)
        publishDownloadFormat(context, promotion.download, owner, download.request)
        if (owner != null) coroutineScope.launch {
            removeRetiredDownloadKey(
                context, owner, manager.downloadIndex, cache, promotion.previousCacheKey, ::isCurrentPlaybackCacheKey,
            )
        }
    }

    private fun registerDownloadQualityPreferenceListener(context: Context) {
        if (downloadQualityPreferenceListener != null) return
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == downloadQualityFormatKey) {
                helper.downloadQualityFormat =
                    context.preferences.getEnum(downloadQualityFormatKey, DownloadQualityFormat.Auto)
                helper.songUrlCache.clear()
                Timber.tag("MyDownloadHelper").d("Download quality changed to ${helper.downloadQualityFormat}")
            }
        }
        context.preferences.registerOnSharedPreferenceChangeListener(listener)
        downloadQualityPreferenceListener = listener
    }
}
