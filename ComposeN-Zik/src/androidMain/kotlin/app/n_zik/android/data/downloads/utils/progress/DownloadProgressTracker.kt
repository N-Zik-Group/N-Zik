package app.n_zik.android.data.downloads.utils.progress

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.data.downloads.utils.manager.download
import app.n_zik.android.data.downloads.utils.submission.replacementSongId
import app.n_zik.android.core.coroutines.NzikDispatchers

/** Owns the live progress shared by the app and Bridge readers. */
@UnstableApi
internal class DownloadProgressTracker {
    private val mutableProgresses = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progresses = mutableProgresses.asStateFlow()

    suspend fun track(manager: DownloadManager, ticker: DownloadProgressTicker) {
        withContext(NzikDispatchers.forLooper(manager.applicationLooper)) {
            track(ticker) { manager.currentDownloads }
        }
    }

    suspend fun track(ticker: DownloadProgressTicker, readCurrentDownloads: () -> List<Download>) {
        while (currentCoroutineContext().isActive) {
            val currentDownloads = try {
                readCurrentDownloads()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("DownloadProgressTracker").w(error, "Unable to sample current downloads")
                emptyList()
            }

            if (currentDownloads.isNotEmpty()) publishSample(currentDownloads)
            ticker.awaitNextSample(currentDownloads.isNotEmpty())
        }
    }

    fun remove(id: String) {
        mutableProgresses.update { it.toMutableMap().apply { remove(id) } }
    }

    private fun publishSample(currentDownloads: List<Download>) {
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
}
