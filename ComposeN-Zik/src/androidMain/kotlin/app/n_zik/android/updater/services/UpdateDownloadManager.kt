package app.n_zik.android.updater.services

import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.JournalPermission
import app.n_zik.android.core.privacy.PermissionEventKind

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import app.n_zik.android.BuildConfig
import app.n_zik.android.MainActivity
import app.n_zik.android.R
import app.n_zik.android.core.notifications.ensureAppNotificationChannel
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.feature.settings.components.common.updates.hasAutoUpdate
import kotlinx.coroutines.CancellationException
import app.n_zik.android.data.settings.checkBetaUpdatesKey
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Request
import okhttp3.ResponseBody
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import okhttp3.CacheControl

/**
 * Manages APK downloads for in-app updates.
 *
 * Uses OkHttp (via [NetworkClientFactory]) to respect proxy settings.
 * Exposes download state via [downloadState] StateFlow for UI observation.
 */
object UpdateDownloadManager {

    sealed class DownloadState {
        data object Idle : DownloadState()
        data object Starting : DownloadState()
        data class Downloading(val progress: Float) : DownloadState()
        data class Completed(val filePath: String) : DownloadState()
        data class Failed(val error: String) : DownloadState()
    }

    private val _downloadState = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val downloadState: StateFlow<DownloadState> = _downloadState.asStateFlow()

    @Volatile
    var downloadingVersion: String? = null
        private set

    private var downloadJob: Job? = null
    private var activeCall: Call? = null
    private var installPendingIntent: PendingIntent? = null
    private var downloadGeneration = 0L
    private val updateFilesLock = Any()

    internal const val UPDATE_CHANNEL_ID = "update_channel"
    private const val UPDATE_NOTIFICATION_ID = 9999
    internal const val INSTALL_VERSION_EXTRA = "app.n_zik.update.install_version"
    internal const val OPEN_DOWNLOADED_UPDATE_ACTION = "app.n_zik.update.open_downloaded"

    /**
     * Starts downloading the APK from the given URL.
     * Progress is reported through [downloadState].
     */
    @Synchronized
    fun startDownload(context: Context, apkUrl: String, version: String) {
        if (!BuildConfig.IS_AUTOUPDATE) return

        cancelCurrentDownload(context)
        val generation = downloadGeneration
        downloadingVersion = version
        _downloadState.value = DownloadState.Starting

        ensureAppNotificationChannel(context, UPDATE_CHANNEL_ID)
        val notificationManager = NotificationManagerCompat.from(context)
        val notificationBuilder = NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
            .setSmallIcon(R.drawable.update)
            .setContentTitle(context.getString(R.string.updates_downloading_status))
            .setContentText(version)
            .setOngoing(true)
            .setProgress(100, 0, false)
            .setOnlyAlertOnce(true)
        postDownloadNotification(context, notificationManager, notificationBuilder)

        downloadJob = NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            var outputFile: File? = null
            var completed = false
            try {
                cleanupForDownloadGeneration(context, generation)
                ensureActive()
                val request = Request.Builder()
                    .url(apkUrl)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .build()
                val call = NetworkClientFactory.getClient().newCall(request)
                if (!withCurrentDownload(generation) { activeCall = call }) return@launch

                call.execute().use { response ->
                    if (!response.isSuccessful || response.body == null) {
                        val error = if (!response.isSuccessful) {
                            context.getString(R.string.updates_download_server_error, response.code.toString(), response.message)
                        } else {
                            context.getString(R.string.updates_download_empty_response)
                        }
                        withCurrentDownload(generation) {
                            cancelDownloadNotification(notificationManager)
                            _downloadState.value = DownloadState.Failed(error)
                        }
                        return@launch
                    }
                    val body = requireNotNull(response.body)
                    val downloadDir = File(
                        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                        "nzik_updates",
                    )
                    val file = synchronized(updateFilesLock) {
                        if (!isCurrentDownload(generation)) return@launch
                        downloadDir.mkdirs()
                        File.createTempFile("nzik-update-$version-", ".apk", downloadDir)
                    }
                    outputFile = file
                    if (!withCurrentDownload(generation) { _downloadState.value = DownloadState.Downloading(0f) }) {
                        return@launch
                    }
                    writeDownload(context, body, file, generation, notificationBuilder, notificationManager)
                    ensureActive()
                    withCurrentDownload(generation) {
                        notifyCompleted(context, file, version, notificationManager)
                        completed = true
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notifyFailure(context, generation, error, notificationManager)
            } finally {
                if (!completed) outputFile?.delete()
                withCurrentDownload(generation) { activeCall = null }
            }
        }
    }

    private fun CoroutineScope.writeDownload(
        context: Context,
        body: ResponseBody,
        file: File,
        generation: Long,
        notificationBuilder: NotificationCompat.Builder,
        notificationManager: NotificationManagerCompat,
    ) {
        val contentLength = body.contentLength()
        body.byteStream().use { input ->
            FileOutputStream(file).use { output ->
                val buffer = ByteArray(8192)
                var bytesRead: Int
                var totalBytesRead = 0L
                var lastProgressPercent = 0
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    ensureActive()
                    output.write(buffer, 0, bytesRead)
                    totalBytesRead += bytesRead
                    if (contentLength > 0) {
                        val progress = (totalBytesRead.toFloat() / contentLength).coerceIn(0f, 1f)
                        withCurrentDownload(generation) {
                            _downloadState.value = DownloadState.Downloading(progress)
                            val percent = (progress * 100).toInt()
                            if (percent != lastProgressPercent && percent % 2 == 0) {
                                lastProgressPercent = percent
                                notificationBuilder.setProgress(100, percent, false)
                                postDownloadNotification(context, notificationManager, notificationBuilder)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun notifyCompleted(
        context: Context,
        file: File,
        version: String,
        notificationManager: NotificationManagerCompat,
    ) {
        val action = Intent(context, UpdateInstallActivity::class.java)
            .setData(apkUri(context, file))
            .putExtra(INSTALL_VERSION_EXTRA, version)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, action,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        installPendingIntent = pendingIntent
        val completedNotification = NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
            .setSmallIcon(R.drawable.update)
            .setContentTitle(context.getString(R.string.updates_download_completed))
            .setContentText(context.getString(R.string.updates_action_open_download))
            // A tap only opens the updater. Keep the download recoverable until installation is requested.
            .setAutoCancel(false)
            .setContentIntent(pendingIntent)
            .addExtras(Bundle().apply { putString(INSTALL_VERSION_EXTRA, version) })
        postDownloadNotification(context, notificationManager, completedNotification)
        _downloadState.value = DownloadState.Completed(file.absolutePath)
    }

    private fun notifyFailure(
        context: Context,
        generation: Long,
        error: Exception,
        notificationManager: NotificationManagerCompat,
    ) {
        withCurrentDownload(generation) {
            Timber.tag("UpdateDownloadManager").e(error, "Update download failed")
            val failedNotification = NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
                .setSmallIcon(R.drawable.update)
                .setContentTitle(context.getString(R.string.updates_download_failed))
                .setContentText(context.getString(R.string.updates_download_failed))
            postDownloadNotification(context, notificationManager, failedNotification)
            _downloadState.value = DownloadState.Failed(context.getString(R.string.updates_download_failed))
        }
    }

    private fun withCurrentDownload(generation: Long, action: () -> Unit): Boolean = synchronized(this) {
        if (generation != downloadGeneration) return@synchronized false
        action()
        true
    }

    @Synchronized
    private fun isCurrentDownload(generation: Long): Boolean = generation == downloadGeneration

    private fun postDownloadNotification(
        context: Context,
        manager: NotificationManagerCompat,
        builder: NotificationCompat.Builder,
    ) {
        try {
            manager.notify(UPDATE_NOTIFICATION_ID, builder.build())
            PermissionUsageJournal.record(context, PermissionFeature.DOWNLOADS, JournalPermission.NOTIFICATIONS, PermissionEventKind.USED)
        } catch (error: Exception) {
            Timber.tag("UpdateDownloadManager").w(error, "Could not post update notification")
        }
    }

    private fun cancelDownloadNotification(manager: NotificationManagerCompat) {
        try {
            manager.cancel(UPDATE_NOTIFICATION_ID)
        } catch (error: Exception) {
            Timber.tag("UpdateDownloadManager").w(error, "Could not cancel update notification")
        }
    }

    @Synchronized
    internal fun reconcileUpdateDownload(context: Context, checkBetaUpdates: Boolean, channelChanged: Boolean) {
        val savedNotification = context.getSystemService(NotificationManager::class.java)
            ?.activeNotifications?.firstOrNull { it.id == UPDATE_NOTIFICATION_ID }?.notification
        val version = downloadingVersion ?: savedNotification?.extras?.getString(INSTALL_VERSION_EXTRA)
        if (version == BuildConfig.VERSION_NAME) return
        if (version == null && savedNotification == null) return
        if (!channelChanged && version != null && isInstallAllowed(version, checkBetaUpdates)) return

        val completed = _downloadState.value as? DownloadState.Completed
        savedNotification?.contentIntent?.cancel()
        cancelCurrentDownload(context)
        if (completed != null) {
            NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                val file = File(completed.filePath)
                if (!file.delete() && file.exists()) {
                    Timber.tag("UpdateDownloadManager").w("Could not delete invalidated update file ${file.name}")
                }
            }
        }
    }

    /** Cancels an ongoing download and clears its install action. */
    @Synchronized
    fun cancelDownload(context: Context) {
        cancelCurrentDownload(context)
        val generation = downloadGeneration
        val app = context.applicationContext
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            cleanupForDownloadGeneration(app, generation)
        }
    }

    private fun cancelCurrentDownload(context: Context) {
        ++downloadGeneration
        activeCall?.cancel()
        activeCall = null
        downloadJob?.cancel()
        downloadJob = null
        installPendingIntent?.cancel()
        installPendingIntent = null
        cancelDownloadNotification(NotificationManagerCompat.from(context))
        downloadingVersion = null
        _downloadState.value = DownloadState.Idle
    }

    @Synchronized
    fun resetFailure(failure: DownloadState.Failed) {
        if (_downloadState.value !== failure) return
        downloadingVersion = null
        _downloadState.value = DownloadState.Idle
    }

    private fun apkUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

    private fun getInstallIntent(uri: Uri): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    internal fun isInstallAllowed(version: String, checkBetaUpdates: Boolean): Boolean =
        version == BuildConfig.VERSION_NAME || checkBetaUpdates || !Updater.isBetaFamily(version)

    private fun Context.allowsInstall(version: String): Boolean =
        isInstallAllowed(version, preferences.getBoolean(checkBetaUpdatesKey, Updater.isBetaFamily(BuildConfig.VERSION_NAME)))

    /** Restores a trusted completed download so notification taps use the same install screen. */
    internal fun hasCompletedDownloadFor(version: String): Boolean =
        (downloadState.value as? DownloadState.Completed)?.let { downloadedVersion(it) } == version

    internal fun downloadedVersion(download: DownloadState.Completed): String? {
        val fileName = File(download.filePath).name
        if (!fileName.startsWith("nzik-update-") || !fileName.endsWith(".apk")) return null
        return fileName.removePrefix("nzik-update-").substringBeforeLast('-', "").takeIf { it.isNotBlank() }
    }

    internal fun prepareNotificationDownload(context: Context, action: Intent): Boolean {
        if (!hasAutoUpdate()) return false
        val version = action.getStringExtra(INSTALL_VERSION_EXTRA) ?: return false
        val uri = action.data ?: return false
        val name = uri.lastPathSegment?.takeIf { it.startsWith("nzik-update-$version-") && it.endsWith(".apk") && '/' !in it }
            ?: return false
        return try {
            if (!context.allowsInstall(version)) return false
            val parent = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return false
            val file = File(File(parent, "nzik_updates"), name)
            if (!file.isFile || apkUri(context, file) != uri) return false
            synchronized(this) {
                val state = _downloadState.value
                val recoveringAfterProcessStart = state == DownloadState.Idle && downloadGeneration == 0L
                val matchesCurrentDownload = state is DownloadState.Completed &&
                    state.filePath == file.absolutePath && downloadingVersion == version
                if (!recoveringAfterProcessStart && !matchesCurrentDownload) return false
                downloadingVersion = version
                _downloadState.value = DownloadState.Completed(file.absolutePath)
            }
            true
        } catch (error: Exception) {
            Timber.tag("UpdateDownloadManager").w(error, "Could not reopen the downloaded update")
            false
        }
    }

    internal fun updateScreenIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
        .setAction(OPEN_DOWNLOADED_UPDATE_ACTION)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /**
     * Triggers the Android package installer for the downloaded APK.
     */
    @Synchronized
    fun installApk(context: Context, filePath: String) {
        if (!BuildConfig.IS_AUTOUPDATE) return
        if ((_downloadState.value as? DownloadState.Completed)?.filePath != filePath) return

        try {
            val version = downloadingVersion ?: return
            if (!context.allowsInstall(version)) return
            val file = File(filePath)
            if (!file.exists()) {
                Timber.tag("UpdateDownloadManager").w("APK file not found at $filePath, skipping install")
                cancelCurrentDownload(context)
                Toaster.e(R.string.updates_install_generic_error)
                return
            }

            val installIntent = getInstallIntent(apkUri(context, file))
            context.startActivity(installIntent)
        } catch (e: Exception) {
            Timber.tag("UpdateDownloadManager").e(e, "Failed to launch APK installer")
            Toaster.e(R.string.updates_install_generic_error)
        }
    }

    /**
     * Clears all downloaded APKs from the cache directory.
     */
    fun clearCache(context: Context): Boolean = synchronized(updateFilesLock) {
        val generation = synchronized(this) {
            if (downloadJob?.isActive == true || _downloadState.value is DownloadState.Starting ||
                _downloadState.value is DownloadState.Downloading
            ) return false
            downloadGeneration
        }
        if (!cleanupTempFiles(context)) return false
        withCurrentDownload(generation) { cancelCurrentDownload(context) }
        true
    }

    private fun cleanupForDownloadGeneration(context: Context, generation: Long) {
        synchronized(updateFilesLock) {
            if (isCurrentDownload(generation)) cleanupTempFiles(context)
        }
    }

    private fun cleanupTempFiles(context: Context): Boolean =
        try {
            val downloadDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                "nzik_updates"
            )
            cleanupUpdateDir(downloadDir)
            !downloadDir.exists() || downloadDir.listFiles()?.isEmpty() == true
        } catch (e: Exception) {
            Timber.tag("UpdateDownloadManager").e(e, "Failed to cleanup temp files")
            false
        }

    /** File-based core of [cleanupTempFiles], separated so it can be unit-tested with temp dirs. */
    internal fun cleanupUpdateDir(downloadDir: File): Int {
        if (!downloadDir.exists()) return 0
        var deleted = 0
        downloadDir.listFiles()?.forEach { file ->
            if (file.delete()) {
                deleted++
            } else {
                Timber.tag("UpdateDownloadManager").w("Could not delete update file ${file.name}")
            }
        }
        return deleted
    }
}
