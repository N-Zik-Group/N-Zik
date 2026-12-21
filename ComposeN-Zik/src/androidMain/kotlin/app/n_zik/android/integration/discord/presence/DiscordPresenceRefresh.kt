package app.n_zik.android.integration.discord.presence

import androidx.media3.common.MediaItem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

internal class DiscordPresenceRefresh(
    private val scope: CoroutineScope,
    private val tag: String,
    private val intervalMs: () -> Long,
    private val isStopped: () -> Boolean,
    private val livePlayingProvider: () -> (() -> Boolean)?,
    private val playerStateDispatcher: CoroutineDispatcher,
    private val currentMediaItem: () -> MediaItem?,
    private val refreshPosition: suspend () -> Unit,
    private val armIdleClose: () -> Unit,
    private val isNetworkAvailable: () -> Boolean,
    private val sendPresence: suspend (MediaItem) -> Unit,
) {
    private var refreshJob: Job? = null

    fun start() {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            while (isActive && !isStopped()) {
                delay(intervalMs())
                if (isStopped()) break
                val isPlaying = livePlayingProvider()
                if (isPlaying == null) {
                    Timber.tag(tag).w("Refresh tick: no live isPlaying provider - stopping the refresh loop")
                    break
                }
                // ExoPlayer allows state reads only on its application thread.
                if (!withContext(playerStateDispatcher) { isPlaying() }) break
                val media = currentMediaItem() ?: break
                refreshPosition()
                armIdleClose()
                if (!isNetworkAvailable()) {
                    Timber.tag(tag).w("Network unavailable - refresh tick skipped, re-armed on the next tick")
                    continue
                }
                sendPresence(media)
            }
        }
    }

    fun stop() {
        refreshJob?.cancel()
        refreshJob = null
    }
}
