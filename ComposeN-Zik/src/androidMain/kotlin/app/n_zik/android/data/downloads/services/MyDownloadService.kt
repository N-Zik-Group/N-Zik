package app.n_zik.android.data.downloads.services

import java.io.InterruptedIOException
import java.net.SocketException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException

import android.app.Notification
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.util.NotificationUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.PlatformScheduler
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.awaitLibraryReady
import app.n_zik.android.data.backup.startup.LibraryStartupException
import app.n_zik.android.data.backup.startup.isLibraryReady
import app.n_zik.android.core.notifications.channelId
import app.n_zik.android.data.profiles.legacy.LegacyMediaAccess
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.MyDownloadHelper.DOWNLOAD_NOTIFICATION_CHANNEL_ID
import app.n_zik.android.data.downloads.utils.MyDownloadHelper.batchCompleted
import app.n_zik.android.data.downloads.utils.MyDownloadHelper.batchTotal
import app.n_zik.android.data.downloads.utils.MyDownloadHelper.completeBatchAttempt
import app.n_zik.android.data.downloads.utils.MyDownloadHelper.resetIdleBatch
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.data.downloads.utils.metadata.downloadDisplayName
import app.n_zik.android.data.downloads.utils.startup.isPendingStartupTransfer
import app.n_zik.android.data.downloads.utils.submission.replacementSongId
import app.n_zik.android.data.downloads.utils.startup.whenInitialized
import app.n_zik.android.integration.audiobar.utils.WaveformExtractor
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.playback.exceptions.LoginRequiredException
import app.n_zik.android.playback.exceptions.NoInternetException
import app.n_zik.android.playback.exceptions.PlayableFormatNonSupported
import app.n_zik.android.playback.exceptions.PlayableFormatNotFoundException
import app.n_zik.android.playback.exceptions.StreamResolutionOfflineException
import app.n_zik.android.playback.exceptions.TimeoutException
import app.n_zik.android.playback.exceptions.UnknownException
import app.n_zik.android.playback.exceptions.UnplayableException
import app.n_zik.android.playback.exceptions.VideoIdMismatchException
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.core.network.connectivity.isNetworkConnected

private const val JOB_ID = 8888
const val FOREGROUND_NOTIFICATION_ID = 8989

@UnstableApi
class MyDownloadService : DownloadService(
    FOREGROUND_NOTIFICATION_ID,
    DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
) {

    companion object {
        internal const val ACTION_RESTORE_QUEUE = "app.n_zik.android.download.action.RESTORE_QUEUE"
        const val ACTION_CANCEL_ONGOING = "app.n_zik.android.download.action.CANCEL_ONGOING"
        // Media3's scheduler uses this private action without setting KEY_FOREGROUND.
        private const val SCHEDULED_RESTART = "androidx.media3.exoplayer.downloadService.action.RESTART"
    }

    private data class PendingStart(val intent: Intent?, val flags: Int, val id: Int)

    private val pausedStop = PausedDownloadStop(this)
    private var cleanupPauseOwner: ProfileDownloadCommands? = null
    private val pendingStarts = ArrayDeque<PendingStart>()
    private var startupJob: Job? = null
    private var downloadManagerStarted = false
    private var waitingForeground = false
    private var commands: ProfileDownloadCommands? = null
    private var legacyStorageProtected = false
    private var dispatchedStart = false

    override fun onCreate() {
        // Media3 resumes the manager inside super.onCreate(), before it sees the first intent.
        val ready = isLibraryReady()
        if (ready && MyDownloadHelper.activeCleanup == null) {
            initializeDownloadManager()
            return
        }
        waitForStartup(ready)
    }

    private fun waitForStartup(ready: Boolean) {
        startupJob = NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            try {
                if (!ready) awaitLibraryReady()
            } catch (error: LibraryStartupException) {
                Timber.tag("MyDownloadService").e(error, "Library is unavailable for downloads")
                pendingStarts.forEach { releaseRejectedCommand(it.intent) }
                pendingStarts.clear()
                stopSelf()
                return@launch
            }
            // Recheck on the UI looper in case another cleanup started while this service waited.
            while (true) (MyDownloadHelper.activeCleanup ?: break).awaitCleanup()
            pendingStarts.lastOrNull { it.intent?.action == ACTION_PAUSE_DOWNLOADS }?.intent?.let {
                if (cleanupPauseOwner == null) cleanupPauseOwner = recordPendingPause(it)
            }
            val owner = cleanupPauseOwner ?: captureDownloadOwner(this@MyDownloadService)
            val service = this@MyDownloadService
            val paused = owner != null && owner == captureDownloadOwner(service) &&
                owner.isPaused(service) && MyDownloadHelper.isBoundDownloadOwner(owner) &&
                pendingStarts.lastOrNull { owner.isPlaybackToggle(it.intent) }?.intent?.action != ACTION_RESUME_DOWNLOADS
            initializeDownloadManager(attach = !paused)
            if (legacyStorageProtected) {
                pendingStarts.forEach { releaseRejectedCommand(it.intent) }
                pendingStarts.clear()
                return@launch
            }
            drainStarts(paused)
        }
    }

    private suspend fun drainStarts(paused: Boolean): Int {
        var result = START_NOT_STICKY
        var lastId = 0
        val detachedThrough = if (paused) pendingStarts.lastOrNull()?.id else null
        while (pendingStarts.isNotEmpty() && lastId != detachedThrough) {
            // Keep the in-flight command visible to onDestroy while disk work is suspended.
            val pending = pendingStarts.first()
            lastId = pending.id
            if (paused && pending.intent?.action == ACTION_RESUME_DOWNLOADS) {
                pendingStarts.removeFirst()
                continue
            }
            result = dispatchStart(pending.intent, pending.flags, lastId)
            pendingStarts.removeFirst()
        }
        if (pendingStarts.isNotEmpty()) waitForStartup(isLibraryReady())
        else if (paused && lastId != 0) pausedStop.schedule(MyDownloadHelper.getDownloadManager(this), lastId)
        return result
    }

    private fun initializeDownloadManager(attach: Boolean = true) {
        commands = captureDownloadOwner(this)
        legacyStorageProtected = commands == null ||
            LegacyMediaAccess.isProtected(this, getActiveProfile(this), ProfileDataItem.DOWNLOADS)
        if (legacyStorageProtected) {
            stopSelf()
            return
        }
        if (!attach) return
        super.onCreate()
        downloadManagerStarted = true
        val manager = MyDownloadHelper.getDownloadManager(this)
        if (commands?.isPaused(this) == true) manager.pauseDownloads()
        else MyDownloadHelper.suspendForDownloadNetwork(this, manager)
    }

    override fun onStartCommand(command: Intent?, flags: Int, startId: Int): Int {
        pausedStop.cancel()
        val intent = command
        if (legacyStorageProtected) {
            releaseRejectedCommand(intent)
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        if (!downloadManagerStarted || startupJob?.isActive == true) {
            if (!waitingForeground &&
                (intent?.getBooleanExtra(KEY_FOREGROUND, false) == true || intent?.action == SCHEDULED_RESTART)
            ) {
                showDownloadStartupNotification()
                waitingForeground = true
            }
            if (intent?.action == ACTION_PAUSE_DOWNLOADS && isLibraryReady()) {
                recordPendingPause(intent)?.let { cleanupPauseOwner = it }
            }
            pendingStarts.addLast(PendingStart(intent, flags, startId))
            // Android can already have issued a newer start when stopSelfResult runs.
            if (startupJob?.isActive != true) waitForStartup(isLibraryReady())
            return if (intent == null) START_STICKY else START_REDELIVER_INTENT
        }
        pendingStarts.addLast(PendingStart(intent, flags, startId))
        var result = START_REDELIVER_INTENT
        startupJob = NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch(start = CoroutineStart.UNDISPATCHED) {
            result = drainStarts(paused = false)
        }
        if (startupJob?.isActive == true && intent?.getBooleanExtra(KEY_FOREGROUND, false) == true && !waitingForeground) {
            showDownloadStartupNotification()
            waitingForeground = true
        }
        return result
    }

    private suspend fun dispatchStart(command: Intent?, flags: Int, startId: Int): Int {
        // A stale notification must never delete audio, but Media3 still needs its start ID.
        val intent = if (command?.action == ACTION_REMOVE_ALL_DOWNLOADS) {
            Intent(command).setAction(ACTION_INIT)
        } else command
        if (intent != null && intent.data == null && (intent.action == ACTION_ADD_DOWNLOAD || intent.action == ACTION_REMOVE_DOWNLOAD)) {
            // Unowned starts, including previously redelivered ones, cannot be attributed.
            return rejectStart(intent, startId)
        }
        if (command == null || command.action == SCHEDULED_RESTART || command.action == ACTION_INIT) {
            commands?.takeIf { intent?.data == null || it.matches(intent) }?.let(::releaseStartupTransfers)
        }
        var admittedIntent = intent
        when (intent?.action) {
            ACTION_RESTORE_QUEUE -> {
                val target = commands
                if (target != null && target.matches(intent) && target == captureDownloadOwner(this) &&
                    !target.isPaused(this)
                ) {
                    releaseStartupTransfers(target)
                }
                admittedIntent = Intent(intent).setAction(ACTION_INIT)
            }
            ACTION_CANCEL_ONGOING, ACTION_PAUSE_DOWNLOADS, ACTION_RESUME_DOWNLOADS,
            ACTION_ADD_DOWNLOAD, ACTION_REMOVE_DOWNLOAD, ACTION_SET_STOP_REASON, ACTION_SET_REQUIREMENTS -> {
                val target = commands
                val owner = if (intent.action == ACTION_ADD_DOWNLOAD) {
                    withContext(NzikDispatchers.DATA) { captureDownloadOwner(this@MyDownloadService) }
                } else captureDownloadOwner(this)
                if (target == null || !target.matches(intent) || target != owner) {
                    return rejectStart(intent, startId)
                }
                if (intent.intersectsCleanup()) return rejectStart(intent, startId)
                when (intent.action) {
                    ACTION_CANCEL_ONGOING -> {
                        MyDownloadHelper.cancelNotificationDownloads(applicationContext, target)
                        admittedIntent = Intent(intent).setAction(ACTION_INIT)
                    }
                    ACTION_PAUSE_DOWNLOADS -> MyDownloadHelper.pauseDownloadCommands(this, target)
                    ACTION_RESUME_DOWNLOADS -> {
                        MyDownloadHelper.resumeDownloadCommands(this, target)
                        if (MyDownloadHelper.offlinePause.deferResumeForCleanup() ||
                            MyDownloadHelper.suspendForDownloadNetwork(this, MyDownloadHelper.getDownloadManager(this))
                        ) {
                            admittedIntent = Intent(intent).setAction(ACTION_INIT)
                        }
                        releaseStartupTransfers(target)
                    }
                    ACTION_ADD_DOWNLOAD -> {
                        @Suppress("DEPRECATION")
                        val request = intent.getParcelableExtra<DownloadRequest>(KEY_DOWNLOAD_REQUEST)
                            ?: return rejectStart(intent, startId)
                        if (request.replacementSongId() != null) return rejectStart(intent, startId)
                        val replacementQuality = intent.getStringExtra(DOWNLOAD_REPLACEMENT_QUALITY_EXTRA)
                        val prepared = if (replacementQuality == null) {
                            MyDownloadHelper.prepareManualDownload(this, target, request, MyDownloadHelper.getDownloadManager(this)) {
                                target.consumer.id == getActiveProfile(this) && pendingStarts.none {
                                    val later = it.intent
                                    later != null && target.matches(later) && (later.action == ACTION_CANCEL_ONGOING ||
                                        later.action == ACTION_REMOVE_DOWNLOAD && later.getStringExtra(KEY_CONTENT_ID) == request.id)
                                }
                            }
                        } else {
                            prepareDownloadReplacement(request, target, replacementQuality)
                        } ?: return rejectStart(intent, startId)
                        admittedIntent = Intent(intent).putExtra(KEY_DOWNLOAD_REQUEST, prepared)
                    }
                    ACTION_REMOVE_DOWNLOAD -> {
                        val mediaId = intent.getStringExtra(KEY_CONTENT_ID) ?: return rejectStart(intent, startId)
                        if (MyDownloadHelper.cancelOfflineDownloadCopy(target, mediaId)) {
                            releaseRejectedCommand(intent)
                            admittedIntent = Intent(intent).setAction(ACTION_INIT)
                        } else if (!intent.hasExtra(DOWNLOAD_REMOVE_TOKEN_EXTRA)) {
                            MyDownloadHelper.queueRawDownloadRemoval(applicationContext, mediaId, target)
                            admittedIntent = Intent(intent).setAction(ACTION_INIT)
                        } else {
                            MyDownloadHelper.cancelQualityReplacements(MyDownloadHelper.getDownloadManager(this), mediaId)
                        }
                    }
                }
            }
        }
        if (!downloadManagerStarted) {
            MyDownloadHelper.getDownloadManager(this).applyPausedCommand(admittedIntent)
            return START_NOT_STICKY
        }
        dispatchedStart = true
        return super.onStartCommand(admittedIntent, flags, startId)
    }

    private fun releaseStartupTransfers(target: ProfileDownloadCommands) {
        val manager = MyDownloadHelper.getDownloadManager(this)
        val context = applicationContext
        manager.whenInitialized {
            if (target != captureDownloadOwner(context) || target.isPaused(context) ||
                !MyDownloadHelper.isBoundDownloadOwner(target)
            ) return@whenInitialized
            for (row in manager.currentDownloads) {
                val id = row.request.id
                if (row.isPendingStartupTransfer() && !MyDownloadHelper.isNotificationCancellationPending(id)) {
                    manager.setStopReason(id, Download.STOP_REASON_NONE)
                }
            }
        }
    }

    private fun rejectStart(intent: Intent, startId: Int): Int {
        releaseRejectedCommand(intent)
        if (downloadManagerStarted && dispatchedStart) {
            return super.onStartCommand(Intent(intent).setAction(ACTION_INIT), 0, startId)
        }
        if (downloadManagerStarted) stopSelfResult(startId)
        return START_NOT_STICKY
    }

    private fun prepareDownloadReplacement(
        request: DownloadRequest,
        target: ProfileDownloadCommands,
        quality: String,
    ): DownloadRequest? {
        if (!isNetworkConnected(this)) {
            Toaster.noInternet()
            return null
        }
        if (target.isPaused(this) || MyDownloadHelper.downloadQualityFormat.name != quality) {
            Toaster.e(R.string.downloads_failed)
            return null
        }
        return MyDownloadHelper.stageQualityReplacement(this, target, request)
    }

    override fun onDestroy() {
        pausedStop.cancel()
        startupJob?.cancel()
        pendingStarts.forEach { releaseRejectedCommand(it.intent) }
        pendingStarts.clear()
        // DownloadService dereferences its manager helper, which is only attached by its onCreate.
        if (downloadManagerStarted) super.onDestroy()
    }

    override fun getDownloadManager(): DownloadManager {
        // Media3 caches the helper per service class.
        val downloadManager: DownloadManager = MyDownloadHelper.getDownloadManager(this)
        downloadManager.addListener(
            TerminalStateNotificationHelper(
                applicationContext,
                FOREGROUND_NOTIFICATION_ID + 1
            )
        )
        return downloadManager
    }

    override fun getScheduler(): PlatformScheduler? {
        return PlatformScheduler(this, JOB_ID)
    }

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int
    ): Notification {
        return DownloadProgressNotification(applicationContext).build(
            downloads,
            MyDownloadHelper.getDownloadManager(applicationContext).downloadsPaused,
            batchTotal,
            batchCompleted
        )
    }

    /** Retains only the application context because Media3 keeps this listener after service destruction. */
    internal class TerminalStateNotificationHelper(
        context: Context,
        private val notificationId: Int
    ) : DownloadManager.Listener {
        private val context = context.applicationContext
        private val progressNotification = DownloadProgressNotification(this.context)
        private var completedCount = 0
        private var failedCount = 0
        private var lastName = ""

        override fun onDownloadChanged(
            downloadManager: DownloadManager,
            download: Download,
            finalException: Exception?
        ) {
            val stagedSongId = download.request.replacementSongId()
            val stagePublished = stagedSongId == null ||
                MyDownloadHelper.downloads.value[stagedSongId]?.request?.cacheKey == download.request.cacheKey
            if (download.state == Download.STATE_COMPLETED && stagePublished) {
                completedCount++
                completeBatchAttempt(download.request)
                WaveformExtractor.deleteWaveform(context, stagedSongId ?: download.request.id)
                lastName = Util.fromUtf8Bytes(download.request.data)
            } else if (download.state == Download.STATE_REMOVING && stagedSongId == null) {
                WaveformExtractor.deleteWaveform(context, download.request.id)
            } else if (download.state == Download.STATE_FAILED ||
                download.state == Download.STATE_COMPLETED && !stagePublished
            ) {
                completeBatchAttempt(download.request)
                failedCount++
                lastName = Util.fromUtf8Bytes(download.request.data)

                val currentCause = finalException
                var rootCause: Throwable? = currentCause
                var httpCode: Int? = null
                while (rootCause != null) {
                    if (rootCause is HttpDataSource.InvalidResponseCodeException) {
                        httpCode = rootCause.responseCode
                    }
                    rootCause = rootCause.cause
                }

                val specificCause = findSpecificDownloadCause(currentCause)

                if (specificCause is ExplicitContentException) {
                    Toaster.w(R.string.parental_control_is_enabled)
                } else {
                    Toaster.e(downloadFailureToastRes(httpCode, specificCause))
                }
            }
        }

        override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
            completeBatchAttempt(download.request)
        }

        override fun onIdle(downloadManager: DownloadManager) {
            val downloads = downloadManager.currentDownloads
            val hasPaused = downloadManager.downloadsPaused
            val hadCompletedOrFailed = (completedCount > 0 || failedCount > 0)

            if (hadCompletedOrFailed) {
                val strings = ContextCompat.getContextForLanguage(context).resources
                val title = if (failedCount > 0) {
                    strings.getString(R.string.downloads_completed_with_failed, completedCount, failedCount)
                } else {
                    strings.getString(R.string.downloads_completed, completedCount)
                }

                val notification = NotificationCompat.Builder(context, channelId(DOWNLOAD_NOTIFICATION_CHANNEL_ID, getActiveProfile(context)))
                    .setSmallIcon(if (failedCount == 0) R.drawable.downloaded else R.drawable.alert_circle_not_filled)
                    .setContentTitle(strings.getString(R.string.downloads_title))
                    .setContentText(title)
                    .setSubText(downloadDisplayName(lastName))
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .build()

                NotificationUtil.setNotification(context, notificationId, notification)

                completedCount = 0
                failedCount = 0
                lastName = ""
            }

            progressNotification.reconcilePaused(downloads, hasPaused, batchTotal, batchCompleted)
            if (hasPaused || downloads.isEmpty()) {
                NotificationManagerCompat.from(context).cancel(FOREGROUND_NOTIFICATION_ID)
            }
            if (downloads.isEmpty()) resetIdleBatch()
        }
    }

}

internal fun findSpecificDownloadCause(finalException: Exception?): Throwable? =
    generateSequence<Throwable>(finalException) { it.cause }.firstOrNull {
        it is ExplicitContentException ||
        it is UnresolvedAddressException ||
        it is UnknownHostException ||
        it is PlayableFormatNotFoundException ||
        it is UnplayableException ||
        it is LoginRequiredException ||
        it is VideoIdMismatchException ||
        it is PlayableFormatNonSupported ||
        it is NoInternetException ||
        it is StreamResolutionOfflineException ||
        it is TimeoutException ||
        it is UnknownException ||
        it is InterruptedIOException ||
        it is SocketException
    }

internal fun downloadFailureToastRes(httpCode: Int?, specificCause: Throwable?): Int =
    if (httpCode == 403) R.string.downloads_error_server_restriction
    else when (specificCause) {
        is UnresolvedAddressException, is UnknownHostException -> R.string.downloads_error_network
        is PlayableFormatNotFoundException -> R.string.player_error_no_playable_format
        is UnplayableException -> R.string.player_error_source_deleted
        is LoginRequiredException -> R.string.downloads_error_server_restriction
        is VideoIdMismatchException -> R.string.player_error_video_id_mismatch
        is PlayableFormatNonSupported -> R.string.player_error_unsupported_format
        is NoInternetException, is StreamResolutionOfflineException -> R.string.common_error_no_internet
        is TimeoutException -> R.string.common_error_connection_timeout
        is InterruptedIOException, is SocketException -> R.string.downloads_error_network
        else -> R.string.downloads_failed
    }
