package app.n_zik.android.download.utils

import java.io.Closeable

import android.content.Context
import android.os.Handler
import androidx.media3.exoplayer.offline.DownloadManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.download.services.ProfileDownloadCommands

/** Serialized on Media3's application looper, independent of the stored manual pause. */
internal class OfflineDownloadPause(initiallyOffline: Boolean) {
    var suspended = initiallyOffline
        private set

    private val cleanups = MutableStateFlow(0)
    val cleaning: Boolean get() = cleanups.value > 0

    suspend fun awaitCleanup() {
        cleanups.first { it == 0 }
    }
    private var resumePending = false

    fun observe(
        context: Context,
        manager: DownloadManager,
        owner: ProfileDownloadCommands,
        isOwnerCurrent: () -> Boolean,
        scope: CoroutineScope,
    ) {
        val handler = Handler(manager.applicationLooper)
        scope.launch {
            OfflineMode.enabledFlow(context).collect { offline ->
                handler.post {
                    update(
                        offline = offline,
                        canResume = { !OfflineMode.enabled(context) && isOwnerCurrent() && !owner.isPaused(context) },
                        pause = manager::pauseDownloads,
                        resume = manager::resumeDownloads,
                    )
                }
            }
        }
    }

    /** The service records the user's intent immediately, but Media3 must stay paused until cleanup finishes. */
    fun deferResumeForCleanup(): Boolean {
        if (!cleaning) return false
        resumePending = true
        return true
    }

    /** Hold reconnects even when an offline pause already stopped the manager. */
    fun holdForCleanup(manager: DownloadManager, canResume: () -> Boolean): Closeable {
        if (!manager.downloadsPaused) {
            manager.pauseDownloads()
            resumePending = true
        }
        cleanups.value++
        var closed = false
        return Closeable {
            if (closed) return@Closeable
            closed = true
            cleanups.value--
            if (!cleaning && resumePending) {
                resumePending = false
                if (!suspended && manager.downloadsPaused && canResume()) manager.resumeDownloads()
            }
        }
    }

    fun update(offline: Boolean, canResume: () -> Boolean, pause: () -> Unit, resume: () -> Unit) {
        val wasSuspended = suspended
        suspended = offline
        if (offline) {
            pause()
        } else if (wasSuspended && canResume()) {
            if (!deferResumeForCleanup()) resume()
        }
    }
}
