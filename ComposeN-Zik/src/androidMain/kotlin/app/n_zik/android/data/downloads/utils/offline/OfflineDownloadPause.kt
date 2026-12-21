package app.n_zik.android.data.downloads.utils.offline

import java.io.Closeable

import android.content.Context
import android.os.Handler
import androidx.media3.exoplayer.offline.DownloadManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.network.downloadNetworkBlocked
import app.n_zik.android.data.downloads.utils.network.downloadPolicyChanges
import app.n_zik.android.data.downloads.utils.submission.onMetadataPolicyChanged
import app.n_zik.android.core.coroutines.NzikDispatchers

/** Serialized on Media3's application looper, independent of the stored manual pause. */
internal class OfflineDownloadPause(initiallyOffline: Boolean) {
    @Volatile var suspended = initiallyOffline
        private set

    @Volatile private var observing = false
    val observedNetworkBlock: Boolean? get() = suspended.takeIf { observing }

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
            downloadPolicyChanges(context) { observing = it }.collect {
                handler.post {
                    val current = isOwnerCurrent()
                    val blocked = !current || downloadNetworkBlocked(context)
                    if (!current || !blocked) scope.launch(NzikDispatchers.DATA) {
                        onMetadataPolicyChanged(context, owner, current)
                    }
                    update(
                        offline = blocked,
                        canResume = { !owner.isPaused(context) },
                        pause = manager::pauseDownloads,
                        resume = manager::resumeDownloads,
                    )
                }
            }
        }
    }

    /** A service command can observe a restriction before the network callback reaches the looper. */
    fun suspendIfBlocked(context: Context, manager: DownloadManager): Boolean {
        if (!downloadNetworkBlocked(context)) return false
        suspended = true
        manager.pauseDownloads()
        return true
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
