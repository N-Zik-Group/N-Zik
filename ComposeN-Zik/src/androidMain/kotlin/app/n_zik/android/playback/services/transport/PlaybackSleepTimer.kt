package app.n_zik.android.playback.services.transport

import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import app.n_zik.android.utils.coroutines.NzikDispatchers

@UnstableApi
internal fun Player.currentSleepTimerWindow(): Any? {
    val timeline = currentTimeline
    val index = currentMediaItemIndex
    return if (index in 0 until timeline.windowCount) timeline.getWindow(index, Timeline.Window()).uid else null
}

/** Estimated playing time left. Expiration itself is driven by the media-item boundary. */
internal fun endOfSongRemainingMs(duration: Long, position: Long, speed: Float): Long {
    if (duration <= 0L) return 0L
    val mediaRemaining = duration - position.coerceIn(0L, duration)
    val playbackSpeed = speed.takeIf { it.isFinite() && it > 0f } ?: 1f
    return kotlin.math.ceil(mediaRemaining / playbackSpeed.toDouble()).toLong()
}

internal class PlaybackSleepTimer(private val scope: CoroutineScope) {
    private val remaining = MutableStateFlow<Long?>(null)
    val millisLeft = remaining.asStateFlow()

    private var countdown: Job? = null

    private var armedWindow: Any? = null
    private var trackEnd: CompletableDeferred<Unit>? = null

    val isArmedForTrackEnd: Boolean
        @Synchronized get() = trackEnd != null

    @Synchronized
    fun start(delayMillis: Long, onExpiration: () -> Unit, onShutdown: () -> Unit) {
        armedWindow = null
        trackEnd = null
        replace(delayMillis, onExpiration, onShutdown) { publish ->
            var millis = delayMillis
            do {
                delay(1_000L)
                millis = if (millis > 1_000L) millis - 1_000L else 0L
                if (millis > 0L) publish(millis)
            } while (millis > 0L)
        }
    }

    @UnstableApi
    fun startAtCurrentTrackEnd(
        owner: Player,
        window: Any,
        onExpiration: () -> Unit,
        onShutdown: () -> Unit,
    ): Boolean {
        fun remaining() = endOfSongRemainingMs(owner.duration, owner.currentPosition, owner.playbackParameters.speed)
        val initialMillis = remaining()
        if (initialMillis <= 0L || owner.playbackState == Player.STATE_ENDED) return false
        startAtTrackEnd(window, initialMillis, readRemaining = {
            withContext(NzikDispatchers.UI) { remaining() }
        }, onExpiration = onExpiration, onShutdown = onShutdown)
        return true
    }

    /** Only the player's media boundary expires this mode. Position samples update its display. */
    @Synchronized
    fun startAtTrackEnd(
        window: Any,
        initialMillis: Long,
        readRemaining: suspend () -> Long,
        onExpiration: () -> Unit,
        onShutdown: () -> Unit,
    ) {
        val boundary = CompletableDeferred<Unit>()
        trackEnd = boundary
        armedWindow = window
        replace(initialMillis, onExpiration, onShutdown) { publish ->
            while (withTimeoutOrNull(1_000L) { boundary.await(); true } == null) {
                publish(readRemaining())
            }
        }
    }

    @Synchronized
    fun reachedTrackEnd(window: Any?): Boolean {
        val boundary = trackEnd ?: return false
        if (window != armedWindow) return false
        boundary.complete(Unit)
        return true
    }

    /** A manual skip or removal abandons the selected occurrence. A reorder preserves its UID. */
    @Synchronized
    fun trackChanged(currentWindow: Any?, naturalTransition: Boolean): Boolean {
        if (trackEnd == null) return false
        if (naturalTransition) return reachedTrackEnd(armedWindow)
        if (currentWindow != armedWindow) cancel()
        return false
    }

    private fun replace(
        initialMillis: Long,
        onExpiration: () -> Unit,
        onShutdown: () -> Unit,
        waitForExpiry: suspend ((Long) -> Unit) -> Unit,
    ) {
        val previous = countdown
        val replacement = scope.launch(start = CoroutineStart.LAZY) {
            val owner = coroutineContext.job
            waitForExpiry { millis ->
                synchronized(this@PlaybackSleepTimer) {
                    if (countdown === owner) remaining.value = millis
                }
            }
            synchronized(this@PlaybackSleepTimer) {
                if (countdown !== owner) return@launch
                remaining.value = null
                if (countdown === owner) onExpiration()
            }
            delay(1_000L)
            synchronized(this@PlaybackSleepTimer) {
                if (countdown === owner) onShutdown()
            }
        }
        countdown = replacement
        remaining.value = initialMillis
        previous?.cancel()
        replacement.invokeOnCompletion {
            synchronized(this) {
                if (countdown === replacement) {
                    countdown = null
                    trackEnd = null
                    armedWindow = null
                    remaining.value = null
                }
            }
        }
        replacement.start()
    }

    @Synchronized
    fun cancel() {
        val previous = countdown
        countdown = null
        trackEnd = null
        armedWindow = null
        remaining.value = null
        previous?.cancel()
    }
}
